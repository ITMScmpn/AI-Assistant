# AI Assistant — zadanie rekrutacyjne

Lokalny asystent AI w Javie demonstrujący integrację LLM (Ollama / `qwen3:4b-instruct`) z trzema
źródłami wiedzy:

1. **RAG** w bazie wektorowej `pgvector/pgvector:pg17` — zasilony treścią produktu
   [CDQ Fraud Guard](https://www.cdq.com/products/cdq-fraud-guard).
2. **Własny MCP server** opakowujący publiczne REST API
   [restcountries.com](https://restcountries.com/).
3. **Lokalny MCP server `mcp-weather`** ([semdin/mcp-weather](https://mcpservers.org/servers/semdin/mcp-weather)).

Stack: **Java 21**, **Spring Boot 4.0.7**, **Spring AI 2.0.0**, **Gradle 8.10 (Kotlin DSL)**,
Docker Compose, Testcontainers, JUnit 5.

> Projekt ma charakter demonstracyjny (zadanie rekrutacyjne), nie produkcyjny.
> Świadomie stosujemy uproszczenia tam, gdzie pełna implementacja produkcyjna byłaby
> przerostem formy nad treścią — zaznaczono je w sekcji [Świadome uproszczenia](#świadome-uproszczenia).

---

## Spis treści

- [Architektura](#architektura)
  - [Diagram (C4 — kontenery)](#diagram-c4--kontenery)
  - [Struktura repozytorium](#struktura-repozytorium)
  - [Decyzje architektoniczne (ADR-skrót)](#decyzje-architektoniczne-adr-skrót)
  - [Styl architektoniczny](#styl-architektoniczny)
- [Wymagania](#wymagania)
- [Szybki start](#szybki-start)
- [Pytania kontrolne i odpowiedzi](#pytania-kontrolne-i-odpowiedzi)
- [Testy](#testy)
- [Świadome uproszczenia](#świadome-uproszczenia)
- [Jak korzystałem z AI](#jak-korzystałem-z-ai)

> **Szczegóły konfiguracji, API i wewnętrznej struktury per moduł** — w README
> samego modułu:
> - [`services/assistant-app/README.md`](services/assistant-app/README.md) — chat HTTP, RAG, klient MCP.
> - [`services/mcp-countries-server/README.md`](services/mcp-countries-server/README.md) — własny MCP server (SSE) → restcountries.com.
> - [`services/mcp-weather/README.md`](services/mcp-weather/README.md) — wrapper Dockerfile dla `semdin/mcp-weather` (stdio→SSE).

---

## Architektura

### Diagram (C4 — kontenery)

```
        ┌──────────────┐         HTTP/SSE          ┌────────────────────────┐
        │   Browser    │ ─────────────────────────►│      assistant-app     │
        │  (chat UI)   │ ◄───────────────────────  │   (Spring Boot 4.0.7)  │
        └──────────────┘                           │   Spring AI ChatClient │
                                                   │   + Advisors (RAG)     │
                                                   │   + MCP tool calling   │
                                                   └──────┬─────────┬───────┘
                                                          │         │
                          ┌───────────────────────────────┘         │
                          │                                         │
                          ▼                                         ▼
                ┌───────────────────┐                    ┌──────────────────────┐
                │      Ollama       │                    │ pgvector (Postgres17)│
                │  qwen3:4b-instruct chat    │                    │  embeddings store    │
                │  nomic-embed-text │                    │  (CDQ Fraud Guard)   │
                └───────────────────┘                    └──────────────────────┘
                          ▲                                         ▲
                          │ MCP (SSE)                               │ JDBC
                          │                                         │
                          │           ┌──────────────────────────┐  │
                          ├──────────►│  mcp-countries-server    │──┘ (no)
                          │           │  Spring AI MCP Server    │
                          │           │  → restcountries.com     │
                          │           └──────────────────────────┘
                          │
                          │           ┌──────────────────────────┐
                          └──────────►│  mcp-weather (semdin)    │
                                      │  uruchamiany w Docker    │
                                      └──────────────────────────┘
```

Przepływ pytania `"Jaka jest temperatura w stolicy Niemiec?"`:

1. ChatClient otrzymuje wiadomość → wybiera narzędzie `countries.getCountryByName("Germany")`
   przez MCP → otrzymuje `capital = "Berlin"`.
2. ChatClient woła `weather.getCurrentWeather("Berlin")` przez MCP.
3. Generuje końcową odpowiedź językową z połączonych danych.

### Struktura repozytorium

```
ai-assistant/
├── docker-compose.yml             # pgvector, ollama, mcp-weather, mcp-countries-server
├── settings.gradle.kts            # multi-project root + repozytoria; moduły mapowane do services/<name>
├── build.gradle.kts               # konfiguracja wspólna dla subprojektów (Java 21)
├── gradle.properties              # wersje BOM-ów (Spring Boot, Spring AI, Testcontainers)
├── README.md / CLAUDE.md          # ten plik (landing) + alias dla Claude Code
├── services/                      # wszystkie moduły siedzą TUTAJ — root pozostaje czysty
│   ├── assistant-app/             # → README modułu: build, run, API, testy
│   ├── mcp-countries-server/      # → README modułu: narzędzia MCP, restcountries client
│   └── mcp-weather/               # → README modułu: wrapper supergateway (stdio→SSE)
├── docs/
│   ├── PLAN.md                    # backlog iteracji + DoD + ADR
│   └── ANSWERS.md                 # zrzuty odpowiedzi asystenta
└── .github/
    └── copilot-instructions.md    # kontrakt dla asystentów AI (jedno źródło prawdy)
```

Każdy katalog modułu ma **własny README** ze szczegółami uruchomienia,
konfiguracji i testów. Ten plik to landing page — overview, architektura,
quick start orkiestrujący wszystkie moduły, oraz cross-cutting concerns
(pytania kontrolne, świadome uproszczenia, użycie AI).

> Moduły siedzą pod `services/`, a nie na roocie — root trzymamy czysty,
> z plikami project-level (gradlew, docker-compose, settings, docs).
> Canonical Gradle path *nie* jest zagnieżdżony — `:assistant-app` i
> `:mcp-countries-server` (bez prefiksu `services:`) — bo `settings.gradle.kts`
> mapuje moduły przez `projectDir = file("services/...")`. Dzięki temu
> wszystkie polecenia w README (`gradlew :assistant-app:bootRun`) działają
> bez znajomości fizycznego layoutu.

Pełna struktura (z plikami źródłowymi i ich rolą) — patrz
[`.github/copilot-instructions.md`](.github/copilot-instructions.md).

### Decyzje architektoniczne (ADR-skrót)

| Decyzja | Uzasadnienie | Alternatywa odrzucona |
|---------|--------------|-----------------------|
| **Spring AI 2.0.0 + Spring Boot 4.0.7 / Java 21** | Wymóg zadania; natywne wsparcie MCP + pgvector + Ollama przez startery | LangChain4j — mniej idiomatyczne dla Spring Boot |
| **Multi-project Gradle (Kotlin DSL)**, dwa moduły Java + jeden wrapper Docker | `mcp-countries-server` musi być niezależnie deployowalny; trzymamy repo monorepo, ale moduły osobno | Maven — XML-heavy; jeden moduł — łamie deployability boundary |
| **Tool calling tylko przez MCP**, brak lokalnych `@Tool`-i w `assistant-app` | Pokazujemy poprawne użycie protokołu MCP — sedno zadania | Lokalne `@Tool` — szybciej, ale myli intencję dema |
| **MCP transport: SSE dla obu serwerów** (countries + weather przez supergateway) | Jednolita konfiguracja `application.yml`, symetria w compose | stdio dla weather + SSE dla countries — split configu |
| **RAG przez `RetrievalAugmentationAdvisor`** (Spring AI 2.0.0) z `PgVectorStore` | Idiomatic w 2.0.0 (legacy `QuestionAnswerAdvisor` nie istnieje) | Custom retriever — duplikat auto-configu |
| **Snapshot CDQ w `resources/knowledge/`** zamiast scrapowania na żywo | Deterministyczne testy, niezależność od dostępności strony | Jsoup live fetch — flaky, ryzyko 403 |
| **Pinning `mcp-weather` po commit SHA** | Ciche zmiany upstream nie wywalają dema | `main`/tag — niedeterministyczne |
| **Bez pamięci konwersacji, auth, streaming SSE** | Out-of-scope wg `TASK_DESCRIPTION` — nie ścigamy się z produkcją | Reactor + `chatClient.stream()` — koszt vs wartość w demo |

### Styl architektoniczny

Na poziomie systemu — **kontenerowa kompozycja niezależnie deployowalnych
serwisów** (compose orchestration). Każdy serwis ma własny port, własny
obraz Dockera, własny lifecycle, i komunikuje się tylko po sieci (HTTP/SSE
dla MCP, JDBC dla pgvector). Jest to *mikroserwis-lite*: brak service
discovery, brak service mesha, brak shared kernela — bo dla 4 kontenerów
to byłby przerost.

Na poziomie modułu Java (`assistant-app`, `mcp-countries-server`) — **Package
by Feature + Hexagonal-lite**:

- **Package by Feature** — pakiety odzwierciedlają capabilities (`chat`,
  `llm`, `rag` w `assistant-app`; `tools`, `client` w `mcp-countries-server`),
  nie warstwy techniczne (`controller/service/repository`). Łatwiej dodać
  nowy feature bez przebudowy struktury.
- **Hexagonal-lite (Ports & Adapters)** *tylko na granicach domena vs
  infrastruktura*:
  - `assistant-app/rag/` to port do retrievalu, `PgVectorStore`
    (auto-config) to adapter dla pgvector,
  - `mcp-countries-server/tools/` to port (LLM-facing), `client/` to
    adapter HTTP do `restcountries.com`,
  - `mcp-weather` jest fizycznym adapterem na poziomie infrastruktury
    (sidecar bridguje stdio→SSE) — `assistant-app` widzi go tak samo jak
    `mcp-countries-server`.

Dlaczego *lite*, nie pełna heksagonalność: brak osobnych pakietów `domain/`,
`port/`, `adapter/`, brak interfejsów `*Repository` z multiple
implementations — to projekt demo z jedną prawdziwą integracją per granicę
(YAGNI). Granica koncepcyjnie istnieje (kierunek zależności pakietów,
nazwy `tools` vs `client`), co wystarcza do testowalności (WireMock dla
`client/`, fake `EmbeddingModel` dla `rag/`).

Konfiguracja jest **deklaratywna** (`application.yml` +
`@ConfigurationProperties` pod prefiksem `app.*`). Programatyczne
`@Configuration` pojawia się tylko tam, gdzie auto-config nie wystarcza
(sklejanie `ChatClient` z prompt + advisor + tool callbacks).

Szczegóły implementacyjne i konwencje kodu — patrz
[`docs/PLAN.md`](docs/PLAN.md) oraz
[`.github/copilot-instructions.md`](.github/copilot-instructions.md).

---

## Wymagania

- **Java 21+** (Temurin / Liberica) — `JAVA_HOME` ustawiony.
- **Gradle** — *opcjonalnie* (IntelliJ ma wbudowany Gradle; alternatywnie wygeneruj wrapper
  jednorazowo komendą `gradle wrapper` z poziomu IDE).
- **Docker Desktop / Docker Engine + Compose v2** *lub* **Podman Desktop ≥ 4.5** (Windows/Linux/macOS — patrz [Podman na Windows](#podman-na-windows-zamiennik-dockera)).
- ~6 GB wolnej pamięci (Ollama + qwen3:4b-instruct + pgvector).

Brak wymagań co do dostępnego klucza API — wszystko działa lokalnie, jedynie
`mcp-countries-server` woła publiczne `restcountries.com`.

### Repozytoria (omijanie firmowego nexusa)

W `settings.gradle.kts` jest:

```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories { mavenCentral(); maven("https://repo.spring.io/milestone"); }
}
```

Tryb `PREFER_SETTINGS` wymusza repozytoria zdefiniowane w settings, nawet jeśli ktoś
ma firmowy `~/.gradle/init.gradle` z innym mirrorem. Jeśli build mimo to próbuje pobierać
z firmowego repo, sprawdź `~/.gradle/init.d/` i tymczasowo wyłącz korporacyjne skrypty.

### Import w IntelliJ IDEA

`File → Open → settings.gradle.kts → Open as Project`.
IntelliJ pobierze Gradle distribution i zaciągnie zależności automatycznie.
W razie potrzeby: prawym klikiem na `settings.gradle.kts` → `Link Gradle Project`.

> **Po pobraniu repo / zmianie `build.gradle.kts`** zrób
> `View → Tool Windows → Gradle → ⟳ Reload All Gradle Projects` żeby IntelliJ
> zauważył nowe zależności (np. `spring-ai-rag`). Bez tego IDE pokazuje
> czerwone „Cannot resolve symbol", mimo że `gradle build` jest zielony.

---

## Szybki start

```powershell
# 1. Klon repo
git clone <repo-url> ; cd ai-assistant

# 2. Sekrety: API keys do dwóch zewnętrznych źródeł danych użytych przez MCP.
#    a) restcountries.com v5 — free tier 500 req/mo (https://restcountries.com)
#    b) weatherapi.com       — free tier 1M req/mo (https://www.weatherapi.com/)
#    Skopiuj szablon i wklej oba klucze do .env (plik jest w .gitignore):
Copy-Item .env.example .env
notepad .env   # ustaw RESTCOUNTRIES_API_KEY=rc_live_xxx oraz WEATHER_API_KEY=xxx

# 3. Wszystko: build obrazów + start infry + pull modeli + start aplikacji
docker compose up -d --build
```

To wystarczy. Compose w jednym przebiegu:

1. zbuduje obrazy `mcp-weather` (z pinned commit SHA upstream), `mcp-countries-server` i `assistant-app`,
2. wystartuje `pgvector` i `ollama`,
3. uruchomi jednorazowy sidecar `ollama-models`, który pobierze `qwen3:4b-instruct` i `nomic-embed-text` (~3 GB, tylko za pierwszym razem — potem trafia w wolumin `ollama-data`),
4. wystartuje `assistant-app` dopiero gdy modele są gotowe (`condition: service_completed_successfully`).

Pierwszy start trwa kilka–kilkanaście minut (build Gradle w obrazie + pobieranie modeli). Kolejne `docker compose up -d` startują w sekundach.

> **Bump SHA upstream `mcp-weather`** (gdy chcesz nowszą wersję):
> `git ls-remote https://github.com/semdin/mcp-weather HEAD`, wklej SHA do
> `docker-compose.yml` (`services.mcp-weather.build.args.MCP_WEATHER_REF`)
> albo nadpisz jednorazowo: `$env:MCP_WEATHER_REF="<sha>"; docker compose build mcp-weather`.

### Tryby uruchomienia

| Tryb | Komenda | Kiedy używać |
|------|---------|--------------|
| **Pełny kontener (default)** | `docker compose up -d --build` | Demo end-to-end, weryfikacja na świeżej maszynie, brak Javy na hoście |
| **Hybrydowy (dev)** | `docker compose up -d --build pgvector ollama ollama-models mcp-weather mcp-countries-server` + `gradlew :assistant-app:bootRun` | Szybka iteracja w IDE, debug Javy, edycja `system.st` bez rebuildu obrazu |

### Podman na Windows (zamiennik Dockera)

`docker-compose.yml` jest runtime-agnostic — działa pod Podmanem bez zmian.
Wymagania: **Podman Desktop ≥ 4.5** (obejmuje Compose v2 jako provider).

```powershell
# 1. Jednorazowo: maszyna WSL pod Podmana (4–6 GB RAM, ~40 GB dysku zalecane)
podman machine init --cpus 4 --memory 6144 --disk-size 60
podman machine start

# 2. Reszta — identyczna ścieżka, tylko `podman` zamiast `docker`
podman compose up -d --build
```

Co warto wiedzieć:

- **`podman compose` vs `podman-compose`** — używaj `podman compose` (built-in, deleguje do Compose v2). Pythonowe `podman-compose` ma luki w `service_completed_successfully` na starszych wersjach; nasz sidecar `ollama-models` tego wymaga.
- **Short-name resolution** — Podman domyślnie pyta o registry przy `pgvector/pgvector` itp. Podman Desktop ma w `containers.conf` `unqualified-search-registries = ["docker.io"]`, więc działa bez prefiksów. Jeśli mimo to widzisz prompt: `podman pull docker.io/pgvector/pgvector:pg17` ręcznie albo dodaj `docker.io/` w `image:`.
- **Porty** — wszystkie nasze (5432, 8000, 8080, 8081, 11434) są > 1024, działają w trybie rootless bez dodatkowej konfiguracji.
- **Hybrydowy tryb (Java z hosta)** — `localhost:5432`, `localhost:11434` itd. działają tak samo jak pod Dockerem; Podman Desktop forwarduje porty przez WSL automatycznie.
- **GPU (NVIDIA)** — pod Windows + WSL2 wymaga konfiguracji CDI (`podman machine` z `--rootful` + `nvidia-ctk cdi generate`). Out of scope dla dema; zostaw CPU-only.
- **Alias `docker`** — Podman Desktop instaluje `docker.exe` jako shim do Podmana, jeśli zaznaczysz „Docker Compatibility" w ustawieniach. Wtedy komendy `docker compose ...` z całego README działają 1:1.

Po starcie:
- UI chatu: <http://localhost:8080>
- API: `POST http://localhost:8080/api/chat`
- MCP countries: <http://localhost:8081/sse>
- MCP weather: <http://localhost:8000/sse>
- pgvector: `localhost:5432` (db: `vectordb`, user/pass: `postgres/postgres`)

Przy pierwszym starcie aplikacja wykona ingest CDQ (idempotentnie) i zarejestruje
się jako klient obu serwerów MCP.

> **Konfiguracja, API, struktura wewnętrzna** — patrz
> [`assistant-app/README.md`](assistant-app/README.md). Specyfika serwerów MCP —
> [`mcp-countries-server/README.md`](mcp-countries-server/README.md) i
> [`mcp-weather/README.md`](mcp-weather/README.md).

---

## Pytania kontrolne i odpowiedzi

Pełne zrzuty odpowiedzi w [`docs/ANSWERS.md`](ANSWERS.md).

| # | Pytanie | Wykorzystane źródło |
|---|---------|---------------------|
| 1 | What is the capital city of Germany? | MCP `countries` |
| 2 | What is the temperature currently in Munich? | MCP `weather` |
| 3 | What is the temperature of the capital of Germany currently? | MCP `countries` → MCP `weather` |
| 4 | What do you know about Berlin? | LLM + MCP `countries` |
| 5 | *(własne)* Which languages are official in Switzerland and what is the weather in its capital? | MCP `countries` + `weather` |

### Smoke test pytań kontrolnych

```powershell
$base = "http://localhost:8080/api/chat"
$h    = @{ "Content-Type" = "application/json" }

Invoke-RestMethod -Method Post -Uri $base -Headers $h -Body '{"message":"What is the capital city of Germany?"}'
Invoke-RestMethod -Method Post -Uri $base -Headers $h -Body '{"message":"What is the temperature currently in Munich?"}'
Invoke-RestMethod -Method Post -Uri $base -Headers $h -Body '{"message":"What is the temperature of the capital of Germany currently?"}'
Invoke-RestMethod -Method Post -Uri $base -Headers $h -Body '{"message":"What do you know about Berlin?"}'
Invoke-RestMethod -Method Post -Uri $base -Headers $h -Body '{"message":"What is CDQ Fraud Guard and which problems does it solve?"}'
Invoke-RestMethod -Method Post -Uri $base -Headers $h -Body '{"message":"Which languages are official in Switzerland and what is the weather in its capital?"}'
```

> Linux/macOS: `curl -s -X POST $base -H 'Content-Type: application/json' -d '...'`.
> Pole `answer` → `docs/ANSWERS.md`; pole `toolsUsed` pokazuje, jakie narzędzia
> LLM faktycznie wywołał (przez `ToolUsageRecorder`).

---

## Testy

```powershell
# Wszystkie moduły, jednostkowe (fast, bez Dockera)
.\gradlew.bat test

# Wszystkie moduły, jednostkowe + integracyjne (Testcontainers + WireMock — wymaga Dockera)
.\gradlew.bat check

# Smoke E2E z prawdziwym Ollama (opt-in, gated env-varem ustawianym przez task)
.\gradlew.bat :assistant-app:e2eTest
```

> Linux/macOS: `./gradlew test`, `./gradlew check`, `./gradlew :assistant-app:e2eTest`.
> Konwencja nazw plików: `*Test.java` (jednostkowe), `*IT.java` (integracyjne),
> `*E2eIT.java` (E2E). Filtry zdefiniowane w build.gradle.kts każdego modułu —
> zero magii.

**Stan testów (zweryfikowane lokalnie):**
- `gradle check` — **8/8 zielone** (3× `ChatControllerTest`, 3× `CountriesToolsIT`
  WireMock, `CdqIngestionIT` Testcontainers pgvector, `CountriesMcpServerSmokeTest`).
- `gradle :assistant-app:e2eTest` — opt-in, wymaga uruchomionego Ollama z `qwen3:4b-instruct`.

> Per-module szczegóły (co konkretnie testuje każda klasa, jak są stub-owane
> integracje) — patrz [`assistant-app/README.md`](assistant-app/README.md#testy)
> oraz [`mcp-countries-server/README.md`](mcp-countries-server/README.md#testy).

---

## Świadome uproszczenia

- **Snapshot CDQ** zamiast scrapowania na żywo — `cdq-fraud-guard.md` w `resources`.
  Daje deterministyczne testy i niezależność od dostępności strony.
- **Brak pamięci konwersacji** (out-of-scope wg zadania) — `conversationId` rezerwowane na przyszłość.
- **Brak autoryzacji / rate-limitingu** — projekt demo lokalny.
- **MCP weather** — obraz **nie istnieje w Docker Hub**, budujemy go lokalnie z repo
  [`semdin/mcp-weather`](https://github.com/semdin/mcp-weather). Upstream mówi
  **stdio**, więc wewnątrz kontenera używamy
  [`supergateway`](https://github.com/supercorp-ai/supergateway) jako mostka
  stdio→SSE — dzięki temu `assistant-app` widzi jednolity transport SSE
  identyczny jak dla `mcp-countries-server`. Pinning po commit SHA jest
  zaszyty jako wartość domyślna w `docker-compose.yml`
  (`services.mcp-weather.build.args.MCP_WEATHER_REF`); bumping = jedna linia
  + `docker compose build mcp-weather`. Szczegóły:
  [`mcp-weather/README.md`](services/mcp-weather/README.md).
- **Frontend** to minimalna strona HTML/JS — nie React/Angular, bo to zaciemniałoby istotę zadania.
- **Tool-calling przez MCP** — nie implementujemy własnych `@Tool`-i, żeby pokazać
  poprawne użycie protokołu MCP zamiast lokalnych skrótów.

---

## Jak korzystałem z AI

Cały projekt powstał z asystą AI (GitHub Copilot / Claude Code) — zadanie
wprost dopuszcza takie podejście. Sposób użycia był ustrukturyzowany:

**Co delegowałem do AI:**
- szkielety klas Spring (controllery, configi, DTO record-y),
- boilerplate Testcontainers + WireMock,
- system prompt z few-shot examples,
- formatowanie dokumentacji Markdown (README, PLAN, ANSWERS),
- sekcje JavaDoc na publicznych API.

**Co wymagało ręcznej korekty / decyzji projektowej:**
- dobór wersji starterów Spring AI 2.0.0 (`spring-ai-rag` z `RetrievalAugmentationAdvisor`,
  `spring-ai-starter-mcp-client/server-webmvc`) — AI typowo proponuje przestarzałe
  nazwy z 1.x / wczesnych milestone'ów (np. `spring-ai-advisors-vector-store`,
  `QuestionAnswerAdvisor`), które w 2.0.0 GA nie istnieją lub zostały zastąpione,
- decyzja o **multi-project Gradle (Kotlin DSL)** zamiast jednego modułu (uzasadniona
  niezależnym deploymentem `mcp-countries-server`),
- ThreadLocal-based tool tracking (`ToolUsageRecorder` z wewnętrznym `Recording` decoratorem)
  zamiast nieistniejącego advisora — AI sugerowało nieistniejące API, pivot wymagał
  zrozumienia interfejsu `ToolCallback`,
- decyzja o snapshotcie CDQ zamiast scrapowania na żywo,
- dobór parametrów `restcountries` (`fields`, `fullText=true`) — bez tego payload
  i precyzja tool-callingu są dramatycznie gorsze,
- granice odpowiedzialności pakietów (`chat` / `llm` / `rag` / `mcp`) i konwencje nazewnictwa.

**Co napisałem samodzielnie:**
- architektura (C4, kierunki zależności, hexagonal-lite tylko gdzie ma sens),
- backlog iteracji + DoD w `docs/PLAN.md`,
- decyzje technologiczne (Spring AI vs LangChain4j, RestClient vs WebClient,
  brak Lombok-a, brak Flyway),
- mapping pytań kontrolnych → źródeł wiedzy.

Plik [`.github/copilot-instructions.md`](.github/copilot-instructions.md) jest
**kontraktem dla AI** — opisuje stos, strukturę katalogów i konwencje, dzięki
czemu kolejne sesje z asystentem AI dawały spójne wyniki bez konieczności
za każdym razem odtwarzania kontekstu.







