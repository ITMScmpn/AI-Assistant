# AI Assistant — recruiting task (assistant-app + mcp-countries-server)

> Ten plik jest **jedynym źródłem prawdy** dla GitHub Copilot, Claude Code i innych
> asystentów AI pracujących nad repo. Przeczytaj go w całości przed wprowadzaniem
> jakichkolwiek zmian. Operacyjne instrukcje uruchomienia są w
> [`README.md`](../docs/README.md).
>
> **Konwencja dokumentacji**: root `README.md` to landing page (overview,
> architektura, quick start, pytania kontrolne, świadome uproszczenia, jak
> korzystałem z AI). **Każdy moduł ma własny `README.md`** ze szczegółami
> uruchomienia, konfiguracji, API, testów i struktury wewnętrznej. Dodając
> nowy moduł → utwórz jego README. Modyfikując API/konfigurację modułu →
> aktualizuj jego README, *nie* root.

## O projekcie

- Demo rekrutacyjne — asystent AI w Javie integrujący lokalny LLM z trzema źródłami wiedzy.
- Cel: pokazać poprawne użycie **Spring AI 2.0.0** (ChatClient + Advisors + MCP) na **Spring Boot 4.0.7 / Java 21**.
- Trzy źródła wiedzy:
  - **RAG** w `pgvector/pgvector:pg17` zasilony treścią o produkcie CDQ Fraud Guard.
  - **Własny MCP server** opakowujący `https://restcountries.com/` (moduł `mcp-countries-server`).
  - **Lokalny MCP server** [`semdin/mcp-weather`](https://github.com/semdin/mcp-weather) — budowany lokalnie (brak go w Docker Hub).
- LLM: `qwen3:4b` przez Ollamę. Embeddings: `nomic-embed-text` (768 dim).
- Charakter: **demo, nie produkcja** — świadomie unikamy over-engineeringu (brak pamięci konwersacji, brak auth, minimalny frontend HTML/JS).

## Stos Technologiczny

- Java — 21
- Spring Boot — 4.0.7
- Spring AI BOM — 2.0.0
- spring-boot-starter-web — zarządzane przez BOM Springa
- spring-boot-starter-validation — zarządzane przez BOM Springa
- spring-boot-starter-actuator — zarządzane przez BOM Springa
- spring-ai-starter-model-ollama — z BOM 2.0.0
- spring-ai-starter-vector-store-pgvector — z BOM 2.0.0
- spring-ai-rag — z BOM 2.0.0 (`RetrievalAugmentationAdvisor` + `VectorStoreDocumentRetriever`; w 2.0.0 GA *zastąpił* legacy `QuestionAnswerAdvisor`; artefakt `spring-ai-advisors-vector-store` NIE istnieje w 2.0.0)
- spring-ai-starter-mcp-client — z BOM 2.0.0 (klient SSE)
- spring-ai-starter-mcp-server-webmvc — z BOM 2.0.0 (serwer SSE)
- spring-boot-starter-test — zarządzane przez BOM Springa (JUnit 5, AssertJ, Mockito)
- Testcontainers (`junit-jupiter`, `postgresql`) — 1.20.4 (przez BOM)
- WireMock standalone — 3.9.2
- **Gradle (Kotlin DSL), multi-project** — 8.10+
- Spring Boot Gradle plugin — 4.0.7
- io.spring.dependency-management — 1.1.6 (importowanie BOM-ów)
- PostgreSQL + pgvector — `pgvector/pgvector:pg17` (Docker)
- Ollama runtime — `ollama/ollama:latest` (Docker)
- Modele Ollama: `qwen3:4b` (chat), `nomic-embed-text` (embeddings, 768d)

## Struktura Projektu

Wprowadzając zmiany w projekcie, zawsze postępuj zgodnie z poniższą strukturą katalogów:

ai-assistant
|   .editorconfig
|   .gitignore
|   CLAUDE.md                                  -- alias: linkuje do tego pliku (jedno źródło prawdy)
|   README.md                                  -- uruchamianie, architektura, API, pytania kontrolne (dla człowieka)
|   docker-compose.yml                         -- pgvector, ollama, mcp-weather (build z ./services/mcp-weather, pinned SHA), mcp-countries-server (build z modułu)
|   settings.gradle.kts                        -- multi-project root + repozytoria (Central + Spring), PREFER_SETTINGS; moduły mapowane na services/<name> przez projectDir
|   build.gradle.kts                           -- konfiguracja wspólna dla subprojektów (Java 21 toolchain, JUnit Platform)
|   gradle.properties                          -- wersje BOM-ów (springBootVersion, springAiVersion, testcontainersVersion, wiremockVersion)
|
+---.github
|       copilot-instructions.md                -- TEN PLIK (kontrakt dla asystentów AI)
|
+---docs
|       PLAN.md                                -- backlog iteracji + DoD + ADR-skrót + ryzyka
|       ANSWERS.md                             -- zrzuty odpowiedzi asystenta na pytania kontrolne
|
\---services                                   -- WSZYSTKIE moduły siedzą TUTAJ. Root pozostaje czysty (build infra + docs). Canonical Gradle path bez prefiksu — `:assistant-app` mapowany przez `projectDir = file("services/assistant-app")` w settings.gradle.kts.
    |
    +---mcp-weather                            -- wrapper Dockerfile dla zewnętrznego semdin/mcp-weather (NIE jest modułem Gradle — Node/TS upstream)
    |       Dockerfile                         -- multi-stage: stage1 git clone pinned MCP_WEATHER_REF + npm build; stage2 supergateway --stdio "node dist/index.js" --port 8000 (bridge stdio→SSE)
    |       README.md                          -- po co wrapper, jak bumpować SHA, override entrypointu
    |
    +---assistant-app                          -- Spring Boot: chat + RAG + MCP client
    |   |   build.gradle.kts                   -- plugins: org.springframework.boot 4.0.7, dependency-management 1.1.6; taski test/integrationTest/e2eTest
    |   |   Dockerfile                         -- multi-stage Gradle build (eclipse-temurin:21-jre); kopiuje services/assistant-app/src; aktywowany compose'em pod profilem `app`
    |   |   README.md                          -- per-module README: opis, architektura (struktura+decyzje+wzorce), uruchomienie, konfiguracja, API, testy, build
    |   |
    |   \---src
    |       +---main
    |       |   +---java\assistant
    |       |   |       AssistantApplication.java   -- @SpringBootApplication; @ConfigurationPropertiesScan
    |       |   |       chat\ChatController.java    -- POST /api/chat
    |       |   |       chat\ChatService.java       -- orkiestracja ChatClient + drain ToolUsageRecorder
    |       |   |       chat\ChatErrorHandler.java  -- @RestControllerAdvice -> ProblemDetail (RFC 7807)
    |       |   |       chat\ChatRequest.java       -- record(message, conversationId)
    |       |   |       chat\ChatResponse.java      -- record(answer, toolsUsed)
    |       |   |       llm\ChatClientConfig.java   -- bean ChatClient: system prompt + RetrievalAugmentationAdvisor + MCP tool callbacks
    |       |   |       llm\ToolUsageRecorder.java  -- thread-local recorder + Recording (decorator nad ToolCallback)
    |       |   |       llm\McpKeepAlive.java       -- @Scheduled ping(); keep-alive dla SSE (no auto-recovery)
    |       |   |       rag\CdqIngestionRunner.java -- ApplicationRunner; idempotentny ingest CDQ (TokenTextSplitter.builder())
    |       |   |       rag\RagProperties.java      -- @ConfigurationProperties(prefix="app.rag") record
    |       |   \---resources
    |       |           application.yml             -- Ollama, pgvector, MCP SSE x2, prefix `app.rag.*`
    |       |           prompts\system.st           -- system prompt (3 few-shot examples)
    |       |           knowledge\cdq-fraud-guard.md -- snapshot ze strony CDQ (źródło RAG)
    |       |           static\index.html           -- minimalne UI chatu
    |       \---test
    |           \---java\assistant
    |                   chat\ChatControllerTest.java -- standalone MockMvc + plain Mockito (Spring Boot 4 wyciął @WebMvcTest)
    |                   chat\ChatServiceTest.java    -- hand-stubbed ChatClient fluent chain; happy/drain/exception ścieżki
    |                   chat\ChatE2eIT.java          -- E2E z prawdziwym Ollama, RestClient (TestRestTemplate już nie istnieje), profil e2e
    |                   llm\ToolUsageRecorderTest.java -- ThreadLocal + decorator wrap/drain/exception kontrakt
    |                   rag\CdqIngestionIT.java      -- @SpringBootTest + Testcontainers pgvector:pg17 + fake EmbeddingModel/ChatModel; happy + idempotency
    |
    \---mcp-countries-server                   -- Spring Boot + Spring AI MCP Server (port 8081, SSE)
        |   build.gradle.kts                    -- plugins: org.springframework.boot 4.0.7, dependency-management 1.1.6
        |   Dockerfile                          -- multi-stage Gradle build (eclipse-temurin:21-jre); kopiuje services/mcp-countries-server/src
        |   README.md                           -- per-module README: opis, architektura (struktura+decyzje+wzorce), uruchomienie, konfiguracja, narzędzia MCP, testy, build
    |
    \---src
        +---main
        |   +---java\countries
        |   |       CountriesMcpServerApplication.java -- @SpringBootApplication + ToolCallbackProvider bean + RestClient bean
        |   |       RestCountriesProperties.java     -- @ConfigurationProperties("app.restcountries")
        |   |       tools\CountriesTools.java   -- @Tool getCountryByName, getCountryByCapital
        |   |       tools\CountryNotFoundException.java -- domenowy wyjątek (mapowany z 404)
        |   |       client\RestCountriesClient.java   -- @Component, RestClient → api.restcountries.com/countries/v5
        |   |       client\dto\CountryDto.java  -- okrojony DTO (Long, nie long, dla Jackson 3)
        |   |       client\dto\ApiResponse.java -- envelope {data:{objects:[...]}} v5
        |   \---resources
        |           application.yml             -- port 8081, restcountries base-url
        \---test
            \---java\countries
                    CountriesMcpServerSmokeTest.java -- contextLoads() — guard wiringu
                    tools\CountriesToolsIT.java -- @SpringBootTest + WireMock stub restcountries (4 scenariusze: wiring, happy, 404, search)

Modyfikując strukturę katalogów, zawsze aktualizuj tę sekcję.

## PRAKTYKI KODOWANIA

### Wytyczne dla POZIOM_WSPARCIA

#### EKSPERT_WSPARCIA

- Preferuj eleganckie, łatwe w utrzymaniu rozwiązania zamiast rozwlekłego kodu. Zakładaj znajomość idiomów języka i wzorców projektowych.
- Podkreślaj potencjalne implikacje wydajnościowe i możliwości optymalizacji w proponowanym kodzie.
- Umieszczaj rozwiązania w szerszym kontekście architektonicznym i sugeruj alternatywy projektowe, gdy jest to odpowiednie.
- Skup komentarze na 'dlaczego', a nie na 'co' — zakładaj czytelność kodu poprzez dobrze nazwane funkcje i zmienne.
- Proaktywnie zajmuj się przypadkami brzegowymi, warunkami wyścigu i zagadnieniami bezpieczeństwa bez monitowania.
- Podczas debugowania, dostarczaj ukierunkowane podejścia diagnostyczne zamiast rozwiązań na ślepo.
- Sugeruj kompleksowe strategie testowania zamiast tylko przykładowych testów, uwzględniając mockowanie, organizację testów i pokrycie.

### Wytyczne dla czystego kodu

> Reguły poniżej to skondensowany zestaw zasad zgodnych z publicznymi rekomendacjami
> (m.in. [cursor.directory](https://cursor.directory), [10xrules.ai](https://10xrules.ai))
> dostosowany do tego projektu.

Gdzie umieszczać logikę:
- **Endpointy** — w pakiecie `chat` (`assistant-app`) i `tools` / `RestController` (`mcp-countries-server`). Kontrolery są **cienkie**: walidacja wejścia, delegacja do serwisu, mapowanie odpowiedzi.
- **Logika biznesowa** — w `@Service` (np. `ChatService`, `CountriesService`). Bez JPA encji — tylko `record` DTO.
- **Dostęp do danych** — `PgVectorStore` (Spring AI auto-config) używany bezpośrednio w `rag/`. Brak własnych repozytoriów Spring Data; nie wprowadzaj ich, dopóki nie ma realnej potrzeby.
- **Integracje HTTP wychodzące** — `RestClient` (Spring 6.1+/Boot 3.2+ idiomatyczne API). Nie używaj przestarzałego `RestTemplate` ani nie dorzucaj WebFluxa/WebClienta.
- **Obsługa błędów** — `@RestControllerAdvice` mapujący wyjątki na `ProblemDetail` (RFC 7807). Wyjątki domenowe dziedziczą z `RuntimeException` (np. `CountriesNotFoundException`).
- **Migracje schematu** — brak. `spring.ai.vectorstore.pgvector.initialize-schema=true` zarządza schematem `vector_store`. Nie dodawaj Flyway/Liquibase.

Zasady czystego kodu (skondensowane):
- **SOLID**:
  - SRP — jeden powód do zmiany na klasę. Kontroler nie woła zewnętrznego API; serwis nie składa JSON-ów.
  - OCP — extension points przez kompozycję (np. dodatkowe `Advisor`-y do `ChatClient`).
  - LSP — podtypy nie łamią kontraktu nadtypu (rzadko relevant w tym projekcie — preferujemy kompozycję nad dziedziczeniem).
  - ISP — w demo nie przesadzaj z interfejsami; wprowadzaj je tylko gdy są ≥2 implementacje albo wymaga tego test.
  - DIP — zależności przez konstruktor; final fields; brak `@Autowired` na polach.
- **DRY** — wyciągaj wspólny kod do prywatnych metod / `record`-ów. Ale nie premature: powtórzenie 2× jest tańsze niż zła abstrakcja.
- **KISS** — najprostsze działające rozwiązanie wygrywa. Brak własnych frameworków, brak refleksji bez powodu.
- **YAGNI** — nie implementuj rzeczy „bo może się przyda”. Jeśli nie wymaga tego `docs/PLAN.md` — nie wprowadzasz.
- **Boy Scout Rule** — zostaw kod czystszym niż go znalazłeś, ale nie mieszaj refactoru z funkcjonalnością w jednym commicie.
- **Naming**:
  - klasy `PascalCase`, metody/zmienne `camelCase`, stałe `UPPER_SNAKE_CASE`,
  - pakiety krótkie, w liczbie pojedynczej (`chat`, `rag`, `mcp`),
  - testy `*Test` (jednostkowe) / `*IT` (integracyjne).
- **Komentarze** — Javadoc na publicznych API i nietrywialnych decyzjach („dlaczego”). Bez komentarzy oczywistych.
- **Wyjątki** — nigdy nie `catch (Exception e) {}` bez akcji. Loguj i propaguj albo opakuj w wyjątek domenowy.
- **Logowanie** — SLF4J przez `LoggerFactory.getLogger(...)`; nie loguj wrażliwych danych; poziomy: `ERROR` tylko dla błędów wymagających uwagi, `WARN` dla degradacji, `INFO` dla zdarzeń biznesowych, `DEBUG` dla diagnostyki.

### Wytyczne dla ARCHITEKTURY

Wybór: **lekka warstwowość zorientowana na pakiety funkcyjne** (feature packages: `chat`, `rag`, `mcp`, `llm`) — bliżej *Package by Feature* niż klasycznej Layered. Hexagonal-lite tylko tam, gdzie ma sens (granica RAG, granica MCP).

- **Kierunek zależności**: `chat` → `llm` + `rag` + `mcp`. `rag`, `mcp` nie wołają `chat`.
- **Brak cyklicznych zależności** między pakietami.
- **Brak warstwy „repository”** dopóki nie ma JPA — `PgVectorStore` jest infrastrukturą używaną przez `rag/`.
- **DTO ≠ encja domenowa** — `record`-y w `dto/`. Mappery w tym samym pakiecie co konsument.
- **Konfiguracja**: deklaratywna (`application.yml`); programatyczna (`@Configuration`) tylko gdy auto-config nie wystarcza.
- **`@ConfigurationProperties`** (z `prefix="app"`) zamiast rozproszonego `@Value` na ścieżki/parametry.
- **Spring AI ChatClient jako Aggregator**: do niego wpinamy `Advisor`-y (RAG) oraz `ToolCallback`-i (z MCP). Nie ma równoległego „pipeline'u” logiki w serwisie.
- **Idempotencja**: `CdqIngestionRunner` sprawdza liczność / istnienie chunków przed zapisem; bez nadpisywania.
- **MCP server (countries)** ma być **niezależnie deployowalny** — żadnych zależności kompilacyjnych do `assistant-app`.
- **C4 Container** projektu — patrz [`README.md` § Architektura](../docs/README.md#architektura).

### Wytyczne Technologiczne

#### Wytyczne dla Java 21

- Używaj **records** dla niezmiennych DTO i wartości domenowych.
- **Pattern matching for switch** (`switch (obj) { case Country c -> ... }`) tam, gdzie czyta się lepiej niż `if/else`.
- **Sealed types** dla zamkniętych hierarchii (np. wyniki narzędzi: `sealed interface ToolResult permits Ok, Error`).
- **Text blocks** (`"""`) dla SQL, JSON literals w testach, system promptów osadzonych w kodzie.
- **`var`** dla zmiennych lokalnych gdy typ jest oczywisty z prawej strony.
- **Virtual threads**: w Spring Boot 4 włącz przez `spring.threads.virtual.enabled=true`, jeśli wprowadzimy długie I/O po stronie controllera. ** Nie używaj** dla zadań CPU-bound.
- **`Optional`** zwracaj z metod, **nie** używaj jako pól ani parametrów.
- **NPE-free**: preferuj `Objects.requireNonNull` w konstruktorach `record`-ów (compact constructor).
- **`Stream` API** — bez efektów ubocznych w `forEach` na strumieniach; preferuj `toList()` (Java 16+) zamiast `collect(Collectors.toList())`.
- **Daty/czasy** — wyłącznie `java.time.*`. Strefy czasowe jawnie (`ZonedDateTime` / `Instant` na granicach systemu).
- **Brak warningów kompilatora** w produkcyjnym kodzie; włączamy `-Xlint:all`.

#### Spring Framework / Spring Boot 4.0.7

- **Konstruktorowe wstrzykiwanie** zależności; pola `final`. Bez `@Autowired` na polach/setterach.
- **Auto-config first** — wykorzystuj startery; ręczne `@Bean` tylko gdy auto-config nie pokrywa przypadku.
- **`@ConfigurationProperties`** + records zamiast rozsianego `@Value`.
- **Profile**: `dev` (domyślny), `it` (testy integracyjne), `e2e` (smoke z prawdziwym Ollama). Brak `prod` — projekt jest demo.
- **Walidacja**: `jakarta.validation` na DTO; `@Valid` na parametrach kontrolera.
- **Kontrolery**: `@RestController`, ścieżki spójne (`/api/chat` to akcja, dlatego l. pojedyncza), HTTP statusy zgodne z REST.
- **Wyjątki**: `@RestControllerAdvice` mapujący na `ProblemDetail` (`org.springframework.http.ProblemDetail`).
- **Aktuator**: tylko `health` i `info` wystawione publicznie.
- **Testy**:
  - `@WebMvcTest` z `@MockitoBean` (Spring Boot 3.4+ / 4 — **nie** używaj deprecated `@MockBean`).
  - `@SpringBootTest(webEnvironment = RANDOM_PORT)` dla integracji z prawdziwym kontekstem.
  - `TestRestTemplate` lub `RestClient.Builder` dla wywołań w testach IT.
- **Konwencja konfiguracyjna `app.*`** — wszystkie nasze parametry pod prefixem `app` w `application.yml`.

#### Spring AI 2.0.0

- **`ChatClient.Builder`** wstrzykiwany przez auto-config; budujemy nasz `ChatClient` jako bean z `defaultSystem(...)` i `defaultAdvisors(...)`.
- **RAG**: `RetrievalAugmentationAdvisor.builder().documentRetriever(VectorStoreDocumentRetriever.builder().vectorStore(vs).topK(k).build()).queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build()).build()`. **Nie** używaj legacy `QuestionAnswerAdvisor` — został zastąpiony w 2.0.0 GA i nie żyje w `spring-ai-advisors-vector-store` (artefakt nieistniejący). `allowEmptyContext(true)` jest **krytyczny**: bez niego pusty retrieval (= każde pytanie poza CDQ) hijackuje odpowiedź na "context does not contain information about X".
- **MCP klient**: rejestracja połączeń SSE w `application.yml` pod `spring.ai.mcp.client.sse.connections.<name>`. Tool-callbacki podpinaj przez `SyncMcpToolCallbackProvider` przekazany do `ChatClient.builder().defaultToolCallbacks(...)`.
- **MCP server**: narzędzia jako metody `@Tool` w bean'ie `@Service` zarejestrowanym w `MethodToolCallbackProvider` (lub równoważnym dostarczonym przez starter). Opisy `@Tool(description = "...")` są **kluczowe** — to po nich LLM wybiera narzędzie.
- **Embeddings model** musi mieć wymiar zgodny z `spring.ai.vectorstore.pgvector.dimensions` (768 dla `nomic-embed-text`). Niezgodność = błąd zapisu.
- **TokenTextSplitter** dla CDQ: `chunkSize=800`, `overlap=200` (zgodnie z `app.rag.*`).
- **Streaming**: `chatClient.prompt().user(...).stream().content()` (Reactor `Flux<String>`). W demo wystarczy `call()` (sync).
- **Tool selection** zostaw modelowi — nie filtruj narzędzi po stronie aplikacji, chyba że bezpieczeństwo wymusza.

#### Warstwa danych: pgvector (bez ORM)

- **Bez JPA/Hibernate** w tym projekcie. Spring AI używa `JdbcTemplate` pod spodem — nie wprowadzaj duplikatu.
- **Schemat** zarządzany przez `initialize-schema: true` (tworzy tabelę `vector_store`). Bez Flyway/Liquibase.
- **Indeks**: `HNSW` z `COSINE_DISTANCE` (zgodnie z `application.yml`). Nie zmieniaj na IVFFlat bez powodu — HNSW jest lepszy dla małych korpusów.
- **`Document` metadata**: zawsze ustawiaj `source` (np. `cdq-fraud-guard.md`) i `chunkIndex` — przyda się do debugowania trafień RAG.
- **Idempotencja ingestu**: zanim wstrzykniesz dokumenty, sprawdź czy pusto: `vectorStore.similaritySearch(SearchRequest.builder().query("CDQ").topK(1).build()).isEmpty()` lub przez count po `source` w metadata.

#### Biblioteki pomocnicze

##### Jackson (transitively z `spring-boot-starter-web`)

- Używaj `record`-ów — Jackson 2.12+ wspiera je natywnie, bez `@JsonCreator`.
- Domyślne nazewnictwo `camelCase` w JSON; nie zmieniaj na `snake_case` bez powodu zewnętrznego.
- Dla pól nullowalnych włącz `@JsonInclude(Include.NON_NULL)` na klasie odpowiedzi, jeśli redukujemy szum.
- Daty: `java.time.*` z modułem `jackson-datatype-jsr310` (Spring Boot dodaje automatycznie). Format ISO-8601, nie timestampy numeryczne.

##### SLF4J / Logback

- Używaj parametryzowanych logów: `log.debug("ingested {} chunks", count)` — nie konkatenacji stringów.
- Włącz MDC dla `conversationId` jeśli wprowadzimy korelację (Iteracja 5+).

##### Lombok

- ** Nie wprowadzaj** Lomboka. Z Java 21 + records jest zbędny w tym projekcie. Jeśli pojawi się konieczność, wymaga to wpisu w `docs/PLAN.md`.

### TESTOWANIE

- **JUnit 5 (Jupiter)** — `@Test`, `@ParameterizedTest`, `@Nested`, `@DisplayName`.
- **AssertJ** — preferowany dialekt asercji (`assertThat(...)`); nie mieszaj z Hamcrestem.
- **Mockito** — `@MockitoBean` w testach Springa (SB 4); `Mockito.mock(...)` poza Springiem.
- **`@WebMvcTest`** dla kontrolerów (statyczna walidacja JSON, walidatorzy, mapowanie wyjątków).
- **`@SpringBootTest`** + Testcontainers dla integracji z `pgvector:pg17`. Reuse-able container dla szybkości:
  - `@Container static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>(DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));`
  - `@DynamicPropertySource` do wstrzyknięcia URL/credentials do Springa.
- **WireMock** dla:
  - testów `mcp-countries-server` (stub `restcountries.com`),
  - opcjonalnie stubowania MCP weather w E2E.
- **Konwencja nazw**:
  - `*Test.java` — testy jednostkowe (task `test`, faza `check` przez subprojekt).
  - `*IT.java` — integracyjne (task `integrationTest`, dołączony do `check`).
  - `*E2eIT.java` — E2E (task `e2eTest`, opt-in przez env `E2E_OLLAMA=true`).
- **Gradle tasks**:
  - `./gradlew test` — tylko jednostkowe (szybkie, bez Dockera).
  - `./gradlew check` — `test` + `integrationTest` (Testcontainers + WireMock — wymaga Dockera).
  - `./gradlew :assistant-app:e2eTest` — opt-in z prawdziwym Ollama (`@EnabledIfEnvironmentVariable(named="E2E_OLLAMA", matches="true")` — env ustawia task).
- **Pokrycie**: nie ścigamy się z metryką; każda nietrywialna klasa serwisu / mapera ma test. Ingest CDQ ma test integracyjny weryfikujący, że pyt. „CDQ Fraud Guard?” trafia w retriever.
- **Bez sleepów** w testach — `Awaitility` jeśli czekamy na zdarzenie.
- **Dane testowe** — stałe w `*TestData` lub `@TempDir` dla plików.

## BAZA DANYCH

### PostgreSQL 17 + pgvector

- Obraz: `pgvector/pgvector:pg17`. ** Nie zmieniaj** na zwykły `postgres:17` — brak rozszerzenia.
- Domyślne credentials w demo: `postgres` / `postgres`, baza `vectordb`. Konfigurowalne przez `PG_HOST`, `PG_PORT`, `PG_DB`, `PG_USER`, `PG_PASSWORD`.
- Tabela `vector_store` (auto): `id UUID`, `content TEXT`, `metadata JSONB`, `embedding VECTOR(768)`. Przy zmianie modelu embeddings **drop-and-recreate** schematu (nie ma migracji).
- **Indeks HNSW** na kolumnie `embedding` (`vector_cosine_ops`) — szybsze przy małym korpusie niż IVFFlat.
- **Operator dystansu** używany przez Spring AI: `<=>` (cosine). Spójne z `distance-type: COSINE_DISTANCE`.
- **Connection pool**: domyślny HikariCP z Spring Boot — wystarczy. Nie kompleksuj.
- **Backup/dump**: brak — to dane efemeryczne (re-ingest jest tani).
- **Performance**:
  - dla N < 50k chunków HNSW jest praktycznie natychmiastowy,
  - `topK=4` (zgodnie z `app.rag.top-k`) pokrywa potrzeby dema; zwiększ ostrożnie — większe `topK` = większy prompt context = wolniej i drożej.
- **Zapytania ad-hoc** w trakcie debugu:
  - `SELECT count(*) FROM vector_store;`
  - `SELECT metadata->>'source', count(*) FROM vector_store GROUP BY 1;`
- **Bezpieczeństwo**: w demo brak TLS, brak rotacji haseł — udokumentowane jako świadome uproszczenie.
