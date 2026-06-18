# assistant-app

Główna aplikacja: chat HTTP + Spring AI ChatClient z RAG (pgvector) i
klientem MCP łączącym się z `mcp-countries-server` oraz `mcp-weather`.

> Część projektu **AI Assistant** — overview i diagram architektury w
> [`../../README.md`](../../README.md). Ten plik trzyma się wspólnego szkieletu
> per-module README (Opis → Architektura → Uruchomienie → Konfiguracja →
> API → Testy → Build).

---

## Spis treści

- [Opis](#opis)
- [Architektura](#architektura)
  - [Struktura](#struktura)
  - [Decyzje architektoniczne](#decyzje-architektoniczne)
  - [Styl architektoniczny](#styl-architektoniczny)
- [Uruchomienie](#uruchomienie)
- [Konfiguracja](#konfiguracja)
- [API](#api)
- [Testy](#testy)
- [Build i Docker](#build-i-docker)

---

## Opis

- Wystawia HTTP API chatu (`POST /api/chat`) i statyczne UI (`/`).
- Trzyma **jedyny** w projekcie `ChatClient` (Spring AI) — wstrzyknięty system
  prompt + `RetrievalAugmentationAdvisor` (RAG) + tool callbacks z dwóch
  serwerów MCP.
- Idempotentnie ładuje snapshot CDQ Fraud Guard do pgvector przy starcie
  (`CdqIngestionRunner`).
- Rejestruje `ToolUsageRecorder` żeby `ChatResponse.toolsUsed` pokazywało, co
  LLM faktycznie wywołał.

Świadomie **nie ma**: pamięci konwersacji, autoryzacji, własnych `@Tool`-i
(tool calling tylko przez MCP), własnych repozytoriów Spring Data
(`PgVectorStore` + auto-config wystarczy).

---

## Architektura

### Struktura

```
services/assistant-app/src/main/java/assistant/
├── AssistantApplication.java     # @SpringBootApplication + @ConfigurationPropertiesScan
├── chat/
│   ├── ChatController.java       # POST /api/chat — cienki kontroler
│   ├── ChatService.java          # orkiestracja ChatClient + drain ToolUsageRecorder
│   ├── ChatErrorHandler.java     # @RestControllerAdvice -> ProblemDetail (RFC 7807)
│   ├── ChatRequest.java          # record(message, conversationId)
│   └── ChatResponse.java         # record(answer, toolsUsed)
├── llm/
│   ├── ChatClientConfig.java     # bean ChatClient: prompt + RAG advisor + MCP tools
│   └── ToolUsageRecorder.java    # ThreadLocal recorder + Recording (decorator nad ToolCallback)
└── rag/
    ├── CdqIngestionRunner.java   # ApplicationRunner; idempotentny ingest CDQ
    └── RagProperties.java        # @ConfigurationProperties("app.rag") record
```

Plus `src/main/resources/`:

```
├── application.yml                       # Ollama, pgvector, MCP SSE x2, app.rag.*
├── prompts/system.st                     # system prompt + 3 few-shot examples
├── knowledge/cdq-fraud-guard.md          # snapshot źródła RAG
└── static/index.html                     # minimalne UI chatu (vanilla JS)
```

Kierunek zależności: `chat` → `llm` + `rag`. Nic z `llm`/`rag` nie woła
`chat`. Brak cykli.

### Decyzje architektoniczne

| Decyzja | Uzasadnienie | Alternatywa odrzucona |
|---------|--------------|-----------------------|
| **`ChatClient` jako jedyny punkt wejścia do LLM** (bean z prompt + advisorami + tool callbackami) | Spring AI to skleja — jeden bean, jedna ścieżka pytania | Manualne składanie promptu w `ChatService` — duplikacja auto-configu |
| **RAG przez `RetrievalAugmentationAdvisor` + `VectorStoreDocumentRetriever`** | Idiomatic dla Spring AI 2.0.0 (legacy `QuestionAnswerAdvisor` zastąpiony) | Custom retriever w `ChatService` — zaszywa logikę RAG w warstwie aplikacyjnej |
| **Tool calling wyłącznie przez MCP** (countries + weather), zero lokalnych `@Tool`-i | Pokazujemy poprawne użycie protokołu MCP — to clue zadania | Lokalne `@Tool` — szybciej w dev, ale myli intencję dema |
| **`PgVectorStore` + auto-config, bez JPA/Flyway** | Spring AI sam tworzy schema (`initialize-schema: true`), embeddings idą przez `JdbcTemplate` | JPA — duplikat infrastrukturalny; Flyway — zbędny dla 1 tabeli |
| **`ToolUsageRecorder` jako ThreadLocal + Decorator nad `ToolCallback`** | Spring AI nie ma natywnego API do "co LLM wywołał" — Decorator jest nieinwazyjny | Custom advisor — proponowałby AI, ale takie API nie istnieje |
| **Ingestion CDQ idempotentny** (`similaritySearch` + filtr na `metadata.source`) | Restart aplikacji nie duplikuje chunków | Flag w bazie / count(*) — bardziej skomplikowane bez wartości |
| **Standalone MockMvc + plain Mockito** w `ChatControllerTest` | Spring Boot 4 wyciął `@WebMvcTest` z naszego stosu | `@WebMvcTest` — nie istnieje; `@SpringBootTest` — wolniej |
| **`@MockitoBean` w testach Springa**, nie `@MockBean` (deprecated) | Konwencja SB 3.4+/4 | `@MockBean` — deprecated, znika |

### Styl architektoniczny

**Package-by-feature + Hexagonal-lite na granicy RAG/MCP**:

- **Package-by-feature** — pakiety to capabilities (`chat`, `llm`, `rag`),
  nie warstwy (`controller`, `service`, `repository`). Każdy pakiet ma
  własny entry point i kohezję wokół jednego celu. Łatwo dodać kolejny
  feature (np. `audit`) bez przebudowy struktury.
- **Hexagonal-lite (Ports & Adapters)** *tylko* na granicach, gdzie ma
  sens domenowy:
  - `rag/` jest portem do warstwy retrieval; konkretną technologię
    (pgvector przez `PgVectorStore`) wstrzykuje Spring AI auto-config —
    wymiana wektorówki na inny store to zmiana w `application.yml`, nie
    w kodzie,
  - `llm/` to port do LLM-a; ChatClient wstrzykiwany jako bean,
    konkretny model/transport (Ollama/qwen3) konfigurowany deklaratywnie,
  - tool callbacks z MCP są dostarczane przez Spring AI auto-config —
    `assistant-app` nie wie, *jak* `mcp-countries-server` rozmawia z
    restcountries; widzi tylko narzędzia z `tools/list` po SSE.
- **Cienki kontroler** — `ChatController` waliduje wejście, deleguje do
  `ChatService` i mapuje odpowiedź. Logika żyje w serwisie i konfiguracji
  ChatClient, nie w kontrolerze.

Dlaczego *lite*, nie pełna heksagonalność: brak osobnych pakietów
`domain/`, `port/`, `adapter/` ani interfejsów `*Repository` — to demo,
projekt nie ma drugiej implementacji LLM-a ani vector store'a, więc
abstrahowanie "na zapas" byłoby przerostem (YAGNI). Granica istnieje
jednak konceptualnie i jest egzekwowana przez kierunek zależności pakietów.

Konfiguracja jest **deklaratywna** (`application.yml` + `@ConfigurationProperties`)
— programatyczne `@Configuration` (`ChatClientConfig`) pojawia się tylko
tam, gdzie auto-config nie wystarcza (sklejenie advisora RAG i tool
callbacków z MCP w jedną instancję `ChatClient`).

---

## Uruchomienie

Wymaga uruchomionych: **pgvector**, **Ollama** (z modelami `qwen3:4b-instruct` i
`nomic-embed-text`), oraz dwóch serwerów MCP — patrz
[Szybki start w root README](../../README.md#szybki-start).

```powershell
# Z roota repo:
.\gradlew.bat :assistant-app:bootRun
```

Aplikacja słucha na `http://localhost:8080`. Pierwszy start wykona ingest
CDQ (idempotentny — kolejne starty pomijają, jeśli dokumenty już są w
pgvector).

### Profile

| Profil   | Kiedy aktywować | Co zmienia |
|----------|-----------------|------------|
| *(brak)* | Default dev     | Łączy się ze wszystkimi serwisami pod `localhost` (porty z `application.yml`) |
| `it`     | Testy IT (`integrationTest`) | Wyłącza MCP klienta (`spring.ai.mcp.client.enabled=false`), używa Testcontainers pgvector |
| `e2e`    | `e2eTest`       | Smoke z prawdziwą Ollamą (gated env `E2E_OLLAMA=true`) |

---

## Konfiguracja

| Klucz | Domyślna | Env override | Po co |
|-------|----------|--------------|-------|
| `spring.ai.ollama.base-url` | `http://localhost:11434` | `OLLAMA_BASE_URL` | URL runtime'u Ollamy |
| `spring.ai.ollama.chat.model` | `qwen3:4b-instruct` | – | Model chatu |
| `spring.ai.ollama.embedding.model` | `nomic-embed-text` | – | Model embeddingów (768d) |
| `spring.datasource.url` | `jdbc:postgresql://localhost:5432/vectordb` | `PG_HOST`, `PG_PORT`, `PG_DB` | pgvector |
| `spring.ai.vectorstore.pgvector.dimensions` | `768` | – | **Musi się zgadzać** z embedding model — niezgodność = błąd zapisu |
| `spring.ai.mcp.client.sse.connections.countries.url` | `http://localhost:8081` | `MCP_COUNTRIES_URL` | Własny MCP server |
| `spring.ai.mcp.client.sse.connections.weather.url` | `http://localhost:8000` | `MCP_WEATHER_URL` | Wrapper `mcp-weather` (stdio→SSE) |
| `app.rag.knowledge-path` | `classpath:knowledge/cdq-fraud-guard.md` | – | Snapshot CDQ |
| `app.rag.chunk-size` / `overlap` | `800` / `200` | – | `TokenTextSplitter` |
| `app.rag.top-k` | `4` | – | Retriever — większe `topK` = większy prompt = wolniej |

Wszystkie nasze parametry siedzą pod `app.*` i są bindowane do
`assistant.rag.RagProperties` (record) przez `@ConfigurationPropertiesScan`.

---

## API

### `POST /api/chat`

Request:
```json
{ "message": "What is the capital city of Germany?", "conversationId": "demo-1" }
```

Response:
```json
{ "answer": "The capital city of Germany is Berlin.", "toolsUsed": ["spring_ai_mcp_client_countries_getCountryByName"] }
```

`conversationId` jest opcjonalny — w demo nie ma pamięci konwersacji
(out-of-scope). Format nazw narzędzi w `toolsUsed` pochodzi z
`ToolDefinition.name()` providera MCP (Spring AI dorzuca prefiks
`spring_ai_mcp_client_<server>_<tool>`).

Walidacja wejścia (`@Valid` + jakarta.validation) — błędy mapowane na
`ProblemDetail` (RFC 7807) przez `ChatErrorHandler`.

### `GET /` i statyki

Minimalne UI w `src/main/resources/static/index.html` — vanilla HTML+JS,
fetch do `/api/chat`, pokazuje `answer` i listę `toolsUsed`.

### Actuator

Wystawione publicznie tylko `/actuator/health` i `/actuator/info`.

---

## Testy

```powershell
.\gradlew.bat :assistant-app:test            # tylko *Test (jednostkowe, fast)
.\gradlew.bat :assistant-app:integrationTest # *IT (Testcontainers pgvector)
.\gradlew.bat :assistant-app:check           # test + integrationTest
.\gradlew.bat :assistant-app:e2eTest         # *E2eIT (real Ollama, opt-in)
```

| Plik | Co testuje | Jak |
|------|------------|-----|
| `chat/ChatControllerTest.java` | Walidacja, mapowanie wyjątków, JSON shape | Standalone MockMvc + plain Mockito (Spring Boot 4 wyciął `@WebMvcTest`) |
| `rag/CdqIngestionIT.java` | Ingest do pgvector + idempotencja | `@SpringBootTest` + Testcontainers `pgvector:pg17` + fake `EmbeddingModel` (768d) |
| `chat/ChatE2eIT.java` | Smoke z prawdziwą Ollamą | `@SpringBootTest(RANDOM_PORT)` + `RestClient` (TestRestTemplate już nie istnieje); gated `@EnabledIfEnvironmentVariable("E2E_OLLAMA","true")` |

**Czego nie testujemy** (świadomie):
- MCP-SSE handshake — protokół (transport SSE + JSON-RPC framing) jest
  złożony do stub-owania, wartość testu byłaby głównie integracyjna.
  Pokrycie zapewnia contract test `mcp-countries-server` (WireMock) +
  opcjonalny E2E.

---

## Build i Docker

```powershell
.\gradlew.bat :assistant-app:bootJar         # tłusty JAR -> services/assistant-app/build/libs/
.\gradlew.bat :assistant-app:bootBuildImage  # OCI image (Paketo buildpacks)
```

Plus `Dockerfile` w tym katalogu (multi-stage Gradle build →
`eclipse-temurin:21-jre`). Aktywowany tylko przy uruchomieniu compose'a z
profilem `app`:

```powershell
docker compose --profile app up -d --build assistant-app
```

Compose ustawia env-y (`OLLAMA_BASE_URL`, `PG_HOST`, `MCP_COUNTRIES_URL`,
`MCP_WEATHER_URL`) tak, żeby aplikacja widziała wszystkie usługi pod
nazwami DNS Dockera.

