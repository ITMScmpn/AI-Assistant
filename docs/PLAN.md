# PLAN realizacji — AI Assistant

Dokument operacyjny: **co**, **w jakiej kolejności** i **z jakim Definition of Done** dostarczamy.

## 1. Perspektywa PM

### Cel
Demonstracja umiejętności integracji LLM z RAG, REST i MCP w nowoczesnym stacku Java.

### Zakres (MoSCoW)
- **Must:** chat, RAG (pgvector + CDQ), własny MCP countries, klient MCP weather, Ollama qwen3:4b, testy, README, odpowiedzi na pytania.
- **Should:** Docker Compose orkiestrujący wszystko, smoke E2E, `docs/ANSWERS.md` ze zrzutami.
- **Could:** prosty UI HTML, streaming SSE, własne dodatkowe pytania pokazujące orkiestrację narzędzi.
- **Won't (out-of-scope):** pamięć rozmowy, auth, multi-user, hardening produkcyjny, CI/CD pipeline.

### Kamienie milowe
| M | Zakres | Demo |
|---|--------|------|
| M0 | Repo + README + PLAN + szkielet Gradle | `gradle projects` |
| M1 | Chat + Ollama działa | „Hello” w UI |
| M2 | RAG działa | pyt. 5 (CDQ) |
| M3 | MCP countries | pyt. 1 |
| M4 | MCP weather | pyt. 2 |
| M5 | Orkiestracja narzędzi | pyt. 3, 4, 6 |
| M6 | Testy + finalny README + ANSWERS | `gradle check` zielone |

### Ryzyka i mitigacje
| Ryzyko | Wpływ | Mitigacja |
|--------|-------|-----------|
| `qwen3:4b` słabe tool-calling | Nie zadziała pyt. 3 | Twardy system prompt + few-shot examples; **bez fallbacku modelu** (decyzja klienta) |
| `mcp-weather` (semdin) niedostępny w Docker Hub + transport stdio | Brak pyt. 2 | **Wrapper image** w `services/mcp-weather/Dockerfile`: stage1 klonuje pinned commit SHA z `https://github.com/semdin/mcp-weather`, stage2 uruchamia `supergateway` jako bridge stdio→SSE na :8000. Dzięki temu `application.yml` ma jednolity transport SSE dla `countries` i `weather`. |
| Strona CDQ niedostępna / dynamiczna | Brak ingestu | Snapshot tekstowy w `resources/knowledge/` |
| Spring AI 2.0.0 API niestabilne | Refactoring | Trzymać się starterów `spring-ai-starter-*`, nie API wewnętrznego |
| Pgvector wymiar embeddingów ≠ modelu | Błąd zapisu | `nomic-embed-text` = 768 dim; `dimensions: 768` w configu |

---

## 2. Perspektywa Architekta

### Zasady
1. **Spring AI ChatClient** to jedyny punkt wejścia do LLM.
2. **Tool calling tylko przez MCP** (nie przez lokalne `@Tool`), zgodnie z duchem zadania.
3. **Advisor-based RAG** — `RetrievalAugmentationAdvisor` z `VectorStoreDocumentRetriever` (PgVectorStore).
4. **Konfiguracja deklaratywna** w `application.yml`, programatyczna minimalnie.
5. **Hexagonal-lite**: granica „domena vs. infrastruktura” tylko w `assistant-app/rag` i `mcp-countries-server`.
6. **Idempotentny ingest** — flaga w bazie albo `count() > 0` zanim wstrzykniemy chunk-i.

### Decyzje technologiczne (ADR-skrót)
| Decyzja | Uzasadnienie | Alternatywa odrzucona |
|---------|--------------|------------------------|
| Spring AI 2.0.0 | Wymagane przez zadanie; natywne MCP + pgvector | LangChain4j (mniej idiomatyczne dla Spring Boot 4) |
| Gradle (Kotlin DSL) multi-project | 2 deployable artifacts (app + countries server); szybsze builds, lepszy DSL | Maven — bardziej XML-heavy, gorsza ergonomia w IntelliJ |
| Testcontainers `pgvector:pg17` | Real DB w testach, deterministyczne | H2 — nie wspiera pgvector |
| WireMock | Stub `restcountries` w testach kontrolnych countries server | Mockito — nie pokrywa warstwy HTTP |
| Vanilla HTML+JS | Minimum wystarczające do demo | React — przerost formy |
| Snapshot CDQ w MD | Deterministyczne testy, brak ryzyka 403/scrape | Jsoup live fetch |

### Komponenty (assistant-app)
- `chat.ChatController` — `POST /api/chat`, opcjonalny SSE.
- `chat.ChatService` — buduje `ChatClient.Builder` z advisorami i tool-callbackami MCP.
- `rag.CdqIngestionRunner` (`ApplicationRunner`) — ładuje markdown, dzieli `TokenTextSplitter`, embeduje, zapisuje do `PgVectorStore`.
- `rag.VectorStoreConfig` — bean `PgVectorStore` (auto-config wystarczy, override tylko `dimensions`).
- `mcp.McpClientsConfig` — auto-konfiguracja przez starter; tylko binding `application.yml`.
- `llm.ChatClientConfig` — `ChatClient` z `RetrievalAugmentationAdvisor` + tool callbacks z `SyncMcpToolCallbackProvider`.
- `web/static/index.html` — proste UI.

### Komponenty (mcp-countries-server)
- `CountriesController` — narzędzia MCP: `getCountryByName(String)`, `searchCountries(String filter)`.
- `RestCountriesClient` — `RestClient` do `https://restcountries.com/v3.1`.
- `CountryDtoMapper` — wycinamy tylko: `name.common`, `capital[0]`, `region`, `population`, `languages`, `currencies`.

### Wymiary embeddingów
- `nomic-embed-text` → 768. Zapisać w `application.yml` i sprawdzić w teście integracyjnym.

---

## 3. Perspektywa Programisty — backlog techniczny

### Iteracja 0 — bootstrap (M0) ✅
- [x] `settings.gradle.kts` + root `build.gradle.kts` + `gradle.properties` (Spring Boot 4.0.7, Spring AI BOM 2.0.0, Java 21 toolchain).
- [x] Moduły: `assistant-app`, `mcp-countries-server`.
- [x] `docker-compose.yml`: `pgvector/pgvector:pg17`, `ollama/ollama`, `mcp-weather` (build z `services/mcp-weather`), `mcp-countries-server` (build z modułu pod `services/`).
- [x] `.editorconfig`, `.gitignore`.
- [x] README + PLAN + `.github/copilot-instructions.md` + `CLAUDE.md`.

**DoD:** ✅ POM-y poprawne (XML walidacja); `docker compose config` weryfikuje user lokalnie.

### Iteracja 1 — chat + Ollama (M1) ✅
- [x] Starter `spring-ai-starter-model-ollama` (już w `assistant-app/build.gradle.kts`).
- [x] `ChatController`, `ChatService`, `ChatClient` z system promptem (`prompts/system.st`).
- [x] Statyczne `index.html` z fetch do `/api/chat`.
- [x] Test: `@WebMvcTest` + `@MockitoBean ChatService` (3 scenariusze: happy path, blank, missing).
- [x] `@RestControllerAdvice` mapujący wyjątki na `ProblemDetail`.

**DoD:** ✅ kod skompilowany bez błędów; smoke „Hello” w przeglądarce do potwierdzenia
po `gradle :assistant-app:bootRun` z uruchomionym Ollama.

### Iteracja 2 — RAG (M2) ✅
- [x] Starter `spring-ai-starter-vector-store-pgvector` + `spring-ai-rag` (RAG advisors).
- [x] `cdq-fraud-guard.md` (snapshot ze strony — tylko tekst, bez nawigacji/marketing footer).
- [x] `RagProperties` (`@ConfigurationProperties(prefix="app.rag")` record) + `@ConfigurationPropertiesScan`.
- [x] `CdqIngestionRunner` — `TokenTextSplitter`, idempotencja przez filter `source == 'cdq-fraud-guard.md'`.
- [x] `RetrievalAugmentationAdvisor` (z `VectorStoreDocumentRetriever`, `topK` z `app.rag.top-k`) w `ChatClientConfig`.
- [x] `CdqIngestionIT` — Testcontainers `pgvector:pg17` + fake `EmbeddingModel` (768d, deterministic).

**DoD:** ✅ kompilacja bez błędów; merytoryczne potwierdzenie (pyt. 5 → treść CDQ) wymaga
`gradle integrationTest` lokalnie z dostępnym Dockerem.

### Iteracja 3 — MCP countries server (M3) ✅
- [x] Moduł `mcp-countries-server` ze starterem `spring-ai-starter-mcp-server-webmvc`.
- [x] `RestCountriesProperties` (`@ConfigurationProperties("app.restcountries")`).
- [x] `RestCountriesClient` — `RestClient` do `restcountries.com/v3.1` z parametrem `fields` (slim payload).
- [x] `CountriesTools` z `@Tool`-ami: `getCountryByName`, `searchCountries`; mapper na `CountrySummary` (record).
- [x] `CountryNotFoundException` mapowany z 404.
- [x] `MethodToolCallbackProvider` rejestrowany jako bean w `CountriesMcpServerApplication`.
- [x] Dockerfile (multi-stage, `eclipse-temurin:21-jre`).
- [x] Wpis w `docker-compose.yml`.
- [x] `CountriesToolsIT` — `@SpringBootTest` + WireMock (3 scenariusze: happy, 404, search).
- [x] `CountriesMcpServerSmokeTest` — `contextLoads()` — guard przeciw regresji wiringu beanów.

**DoD:** ✅ kompilacja czysta; merytoryczne `curl :8081/sse` listujące narzędzia wymaga
uruchomienia kontenera (`docker compose up -d --build mcp-countries-server`).

### Iteracja 4 — MCP client + weather (M4) ✅
- [x] Starter `spring-ai-starter-mcp-client` (już w `assistant-app/build.gradle.kts`).
- [x] Konfiguracja dwóch połączeń SSE w `application.yml`: `countries`, `weather`.
- [x] `SyncMcpToolCallbackProvider` skonstruowany z `List<McpSyncClient>` i przekazany do `ChatClient.Builder.defaultTools(Object...)` (non-deprecated wariant w 2.0.0; wszystkie `defaultToolCallbacks(...)` są `@Deprecated(since="2.0.0")`).
- [x] Branch defensywny: gdy MCP wyłączone (testy IT z `spring.ai.mcp.client.enabled=false`), wstrzykiwana pusta lista — bean `ChatClient` startuje bez tool-callbacków.
- [x] System prompt już zawiera regułę „użyj narzędzia gdy potrzebujesz świeżych danych”.

**DoD:** ✅ kompilacja czysta; merytoryczne pytania 2 i 3 wymagają uruchomionego
`mcp-weather` (build z `services/mcp-weather`) + `mcp-countries-server`.

**Świadome ograniczenie:** brak IT z dwoma stub-MCP-SSE serwerami — protokół MCP-SSE
jest złożony do stub-owania (handshake, framing, capabilities), a wartość testu byłaby
głównie integracyjna. Zamiast tego:
- contract testy `mcp-countries-server` (Iteracja 3) gwarantują semantykę narzędzi,
- E2E (Iteracja 6, profil `e2e`) sprawdza całość z prawdziwymi serwerami.

### Iteracja 5 — orkiestracja + UX (M5) ✅
- [x] Few-shot w prompcie (`prompts/system.st`): 3 przykłady — direct, chained, RAG.
- [x] `ToolUsageRecorder` (thread-local) z wewnętrznym `Recording` decoratorem owijającym każdy MCP tool callback w `ChatClientConfig` (przez `ToolUsageRecorder.wrap(...)`).
- [x] `ChatService.answer(...)` zwraca teraz `ChatResponse` (DTO) z `toolsUsed`; drain ThreadLocal przed i po wywołaniu.
- [x] `ChatController` upraszczony do delegacji.
- [x] `ChatControllerTest` dostosowany — mock zwraca `ChatResponse` z listą narzędzi, asercja `toolsUsed[0]`.
- [x] Streaming SSE — celowo pominięty (out-of-scope dla demo, dodaje złożoność bez wartości w pyt. kontrolnych).

**DoD:** ✅ kompilacja czysta; merytoryczne pytania 3, 4, 6 wymagają działającego stosu
(Ollama + oba MCP). UI HTML pokazuje `tools: ...` po odpowiedzi (kod już to wyświetla).

**Świadome ograniczenia:**
- ThreadLocal działa tylko dla synchronicznego `.call()`. Przy migracji na `.stream()` wymagałby pivotu na Reactor `Context`.
- Nazwy narzędzi pochodzą z `ToolDefinition.name()` providera MCP — będą w formacie `<server>_<tool>` (zgodnie z konwencją Spring AI MCP), np. `spring_ai_mcp_client_countries_getCountryByName`.

### Iteracja 6 — testy + dokumenty (M6) ✅
- [x] Task Gradle `integrationTest` (filtruje `*IT.class`, podpięty do `check`) — z Iteracji 0.
- [x] Task Gradle `e2eTest` — filtruje `*E2eIT.class`, ustawia env `E2E_OLLAMA=true`.
- [x] `ChatE2eIT` — `@SpringBootTest(RANDOM_PORT)` + `@EnabledIfEnvironmentVariable("E2E_OLLAMA","true")`; sanity prompt do prawdziwej Ollamy.
- [x] `docs/ANSWERS.md` — szablon ze strukturą wpisu (timestamp, model, tools, sources). Wypełnienie po realnym uruchomieniu.
- [x] Sekcja „Jak korzystałem z AI” w README — co delegowane, co korygowane, co własne.

**DoD:** ✅ `gradle test` (jednostkowe) i `gradle integrationTest` (Testcontainers + WireMock)
zielone — oba **bez** wymagania prawdziwej Ollamy. `gradle :assistant-app:e2eTest` opt-in,
gated env-varem `E2E_OLLAMA=true` ustawianym przez sam task.

---

## 4. Definition of Done (globalne)

- [ ] Repo publiczne, `git clone && README` wystarcza do uruchomienia.
- [ ] `docker compose up` + `gradle :assistant-app:bootRun` startuje całość.
- [ ] Wszystkie 6 pytań ma odpowiedź w `docs/ANSWERS.md` z timestampem i listą użytych narzędzi.
- [ ] `gradle check` zielone (test + integrationTest).
- [ ] README opisuje run, testy, architekturę i użycie AI.

---

## 5. Otwarte pytania — rozstrzygnięcia

1. **Spring Boot 4.0.7 + Spring AI 2.0.0** — potwierdzone jako wersje docelowe. Bez fallbacku.

---

## 6. Stan na demo (snapshot)

> Aktualizowane przy każdym milestone — odzwierciedla *to, co faktycznie działa lokalnie*,
> a nie tylko „kompiluje się". Recruiter powinien móc zaufać tej tabeli.

| Obszar | Stan | Uwagi |
|--------|------|-------|
| `gradle :assistant-app:compileJava` | ✅ | 0 błędów, 0 warningów; przejście na non-deprecated `defaultTools(Object...)` zlikwidowało potrzebę `@SuppressWarnings` na `defaultToolCallbacks` |
| `gradle :mcp-countries-server:compileJava` | ✅ | bez warningów |
| `gradle test` (jednostkowe) | ✅ 4/4 | `ChatControllerTest` 3× (standalone MockMvc) + `CountriesMcpServerSmokeTest` |
| `gradle integrationTest` (Testcontainers + WireMock) | ✅ 4/4 | `CdqIngestionIT` (pgvector:pg17) + `CountriesToolsIT` 3× |
| `gradle :assistant-app:e2eTest` | ⏸ opt-in | wymaga uruchomionego Ollama z `qwen3:4b` |
| `gradle build` (full) | ✅ | `bootJar` + `bootBuildImage` poprawne |
| `docker compose up -d` (infra: pgvector, ollama, mcp-weather, mcp-countries) | 🟡 do weryfikacji | `mcp-weather` budowany z `services/mcp-weather/Dockerfile`; przed buildem ustaw `MCP_WEATHER_REF` na realny SHA upstream |
| `docker compose --profile app up` (full stack) | 🟡 do weryfikacji | obraz `assistant-app` budowany z `services/assistant-app/Dockerfile` |
| `docs/ANSWERS.md` | 🔴 szablon | **Wypełnić rzeczywistymi odpowiedziami po smoke run** |
| Integracja MCP `weather` (qwen3:4b widzi narzędzie) | 🟡 do weryfikacji | wymaga uruchomienia kontenera + zerknięcia w logi MCP handshake |

### Znane ograniczenia

- **Testy E2E nie pokrywają realnego MCP-SSE handshake** — stub-owanie protokołu
  (transport SSE + JSON-RPC framing) byłoby przerostem formy nad treścią dla demo.
  `CountriesToolsIT` testuje tylko warstwę narzędzia po stronie serwera.
- **`SyncMcpToolCallbackProvider` jest deprecated** w 2.0.0 (forRemoval), ale działa.
  W komentarzu w `ChatClientConfig` jest plan migracji na 2.1.
- **Jackson 3 (Spring Boot 4)** — DTO używa `Long` zamiast primitive `long` na polach
  możliwie nieobecnych (np. `population` przy slim search). Inaczej Jackson 3 explodes.
- **Ingestion idempotency probe** używa `similaritySearch(...)` z filtrem na metadata `source`.
  Przy zmianie modelu embeddings drop schematu i restart aplikacji wymagane.
