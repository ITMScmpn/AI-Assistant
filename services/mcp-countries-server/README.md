# mcp-countries-server

Własny **MCP server** (Spring AI 2.0.0, transport **SSE**, port `8081`)
opakowujący publiczne REST API
[restcountries.com v5](https://restcountries.com/docs) jako narzędzia dla
LLM-a w `assistant-app`.

> Część projektu **AI Assistant** — overview i diagram architektury w
> [`../../README.md`](../../README.md). Ten plik trzyma się wspólnego szkieletu
> per-module README (Opis → Architektura → Uruchomienie → Konfiguracja →
> Kontrakt → Testy → Build).

---

## Spis treści

- [Opis](#opis)
- [Architektura](#architektura)
  - [Struktura](#struktura)
  - [Decyzje architektoniczne](#decyzje-architektoniczne)
  - [Styl architektoniczny](#styl-architektoniczny)
- [Uruchomienie](#uruchomienie)
- [Konfiguracja](#konfiguracja)
- [Kontrakt narzędzi MCP](#kontrakt-narzędzi-mcp)
- [Testy](#testy)
- [Build i Docker](#build-i-docker)

---

## Opis

Serwer MCP eksponujący narzędzia, których LLM używa do pytań o dane krajów
(stolica, region, języki, populacja). Sam nie trzyma żadnego stanu —
deleguje do `restcountries.com` przez `RestClient`, mapuje odpowiedź na slim
DTO i odsyła do klienta MCP po SSE.

Niezależnie deployowalny: zero zależności kompilacyjnych do `assistant-app`,
własny port, własny `application.yml`, własny obraz Dockera.

---

## Architektura

### Struktura

```
services/mcp-countries-server/src/main/java/countries/
├── CountriesMcpServerApplication.java   # @SpringBootApplication + ToolCallbackProvider bean + RestClient bean (Bearer auth default header)
├── RestCountriesProperties.java         # @ConfigurationProperties("app.restcountries") — base-url, timeout, api-key
├── tools/
│   ├── CountriesTools.java              # @Tool getCountryByName (LLM-facing port)
│   └── CountryNotFoundException.java    # domenowy wyjątek (mapowany z 404)
└── client/
    ├── RestCountriesClient.java         # @Component, RestClient -> api.restcountries.com/countries/v5 (HTTP adapter)
    └── dto/
        ├── ApiResponse.java             # envelope {data:{objects:[...]}}
        └── CountryDto.java              # okrojony DTO (Long zamiast long — wymóg Jackson 3 dla pól nullable)
```

Kierunek zależności: `tools/` → `client/`. `client/` nie wie o istnieniu
narzędzi MCP — wymienialny w izolacji (np. mock w testach).

### Decyzje architektoniczne

| Decyzja | Uzasadnienie | Alternatywa odrzucona |
|---------|--------------|-----------------------|
| **MCP server po SSE (`spring-ai-starter-mcp-server-webmvc`)** | Symetria z `mcp-weather` (też SSE), Spring AI auto-config robi handshake i routing | stdio — wymagałoby uruchomienia jako podproces, gorsza separacja |
| **`RestClient` (Spring 6.1+) zamiast `WebClient`** | Aplikacja jest synchroniczna; `RestClient` jest idiomatic dla Spring Boot 3.2+/4 i pozwala uniknąć WebFluxa | `WebClient` — przerost; `RestTemplate` — deprecated style |
| **restcountries.com v5** (wymóg po wyłączeniu v1–v4 w 2026) | Jedyna aktywna wersja API; wymaga Bearer API key (free 500 req/mo) | brak alternatywy w tej samej domenie; mledoze/countries (raw JSON CDN) odrzucone — chcemy zachować integrację REST |
| **Endpoint `/names.common/{name}`** (exact match) zamiast wcześniejszego `/name/{name}` | v5 ma pattern `/<field>/<value>` — exact-match po dowolnym polu schematu. `names.common` to "common name in English" (np. "Germany") | `/names.official` — wymaga pełnej nazwy ("Federal Republic of Germany"); `/all` + filter — wolne i marnotrawne |
| **Brak narzędzia `searchCountries` (substring search)** | v5 nie ma substring search — endpointy są exact-match. Naiwne `/all?fields=names.common` + client-side filter to 250 wpisów na każdy search → marnowanie tokenów i czasu w demo. | Implementacja klient-side — pisanie filtrowania pod każdy keyword (`startsWith`, `contains`) gdy MCP nie precyzuje semantyki |
| **`response_fields=...` zamiast pełnego payloadu** | Pełny obiekt to ~80 pól / ~5 KB; ograniczamy do 8 pól używanych przez tool → mniej szumu w prompt context, szybsze deserialize | Pełny payload — degraduje accuracy modelu i wydłuża round-trip |
| **`@Tool` z opisami w description** | LLM wybiera narzędzie po opisie — bez tego model strzela na chybił trafił | Domyślne nazwy metod — niewystarczające |
| **404 → `CountryNotFoundException` (domenowy wyjątek)** | Czytelny błąd dla LLM-a; ucieczka od `HttpClientErrorException` w warstwie tools | Catch-all — łyka też 5xx co byłoby ukryciem awarii |
| **Inne 4xx (401/429) propagowane jako `RestClientResponseException`** | Operator widzi prawdziwy błąd zamiast cichego "not found" (np. wygasły API key) | Mapping wszystkich 4xx na `CountryNotFoundException` — ukrywa awarie infrastrukturalne |
| **Brak cache'a / rate-limita po naszej stronie** | restcountries ma własny rate limit (500/mo free) i jest szybkie; demo nie generuje hot-spotów | Caffeine — YAGNI |

### Styl architektoniczny

**Hexagonal-lite (Ports & Adapters)**:

- **Port** (LLM-facing) — `tools/CountriesTools` z metodami `@Tool`. To
  kontrakt, który Spring AI MCP server publikuje przez SSE.
- **Adapter** (egress, HTTP) — `client/RestCountriesClient` + `dto/CountryDto`
  + `dto/ApiResponse` (envelope `{success, data, errors}` z v5).
  Konwertuje semantykę domenową (*"daj kraj o nazwie X"*) na wywołanie
  `api.restcountries.com/v5/name/X?fields=...` i mapuje JSON na nasze typy.
- **Domena** — minimalna: rekordy DTO w `tools/` (np. `CountrySummary`)
  i jeden wyjątek (`CountryNotFoundException`).

Dlaczego *lite*, a nie pełna heksagonalność: brak osobnego pakietu `domain/`,
brak osobnych interfejsów portów (`CountriesService`/`Repository`) — w
projekcie demo z jedną prawdziwą integracją (restcountries) wprowadzanie
abstrakcji "na zapas" byłoby przerostem (YAGNI). Granica adapter/port
istnieje wprost w nazwach pakietów (`tools/` vs `client/`), co wystarczy
żeby:
- testy IT mockowały `client/` przez WireMock bez dotykania `tools/`,
- ewentualne dodanie drugiego źródła (np. cache lokalny, fallback) nie
  wymagałoby refactoru `tools/`.

Pakiety są **package-by-feature**, nie *by-layer* — `tools/` to feature
(LLM-facing capability), `client/` to feature (HTTP integration), a nie
warstwy `service/repository/controller`.

---

## Uruchomienie

```powershell
# Lokalnie (z hosta), z roota repo:
.\gradlew.bat :mcp-countries-server:bootRun

# W kontenerze (zalecane w trybie hybrydowym — assistant-app łączy się po localhost):
docker compose up -d --build mcp-countries-server
```

Smoke check (handshake SSE z listą narzędzi):

```powershell
curl -N http://localhost:8081/sse
# Ctrl+C kończy nasłuch.
```

Linux/macOS: `./gradlew :mcp-countries-server:bootRun`.

---

## Konfiguracja

| Klucz | Domyślna | Env override | Po co |
|-------|----------|--------------|-------|
| `server.port` | `8081` | – | Port HTTP/SSE |
| `spring.ai.mcp.server.name` | `countries` | – | Nazwa widoczna dla klienta MCP w handshake'u |
| `spring.ai.mcp.server.type` | `SYNC` | – | Tryb wywołań (SYNC wystarczy) |
| `app.restcountries.base-url` | `https://api.restcountries.com/countries/v5` | `RESTCOUNTRIES_BASE_URL` | Bazowe URL — override w testach IT (WireMock) |
| `app.restcountries.timeout` | `10s` | – | HTTP timeout `RestClient`-a |
| `app.restcountries.api-key` | *(empty)* | `RESTCOUNTRIES_API_KEY` | **Wymagany** dla realnych zapytań. v5 zwraca 401 bez Bearer auth. Tymczasowo można użyć `rc_live_demo` do weryfikacji wiringu — wtedy każda odpowiedź to zmockowana Kanada. |

Wszystkie nasze parametry siedzą pod `app.*` i są bindowane do
`countries.RestCountriesProperties` (record).

> **Pozyskanie klucza:** zarejestruj się na <https://restcountries.com/sign-up>
> (free tier: 500 req/mo, wystarczy z naddatkiem na demo). Wklej do
> `.env` w roocie repo (`RESTCOUNTRIES_API_KEY=rk_live_xxx`) — compose
> automatycznie wstrzyknie do kontenera.

---

## Kontrakt narzędzi MCP

| Tool | Sygnatura (uproszczona) | Co robi |
|------|-------------------------|---------|
| `getCountryByName` | `(String name) → CountrySummary` | Exact-match lookup po `names.common` (case-insensitive po stronie upstream). Rzuca `CountryNotFoundException` przy 404 lub pustym `objects[]`. |

`CountrySummary` jest minimalny celowo (`name`, `officialName`, `capital`,
`region`, `subregion`, `languages` ISO→name, `currencies` code→name,
`population`) — duży payload psuje precyzję tool callingu w qwen3:4b-instruct.

Mapping z `CountryDto` (raw v5) → `CountrySummary` żyje w `CountriesTools` i
realizuje dwa drobne uproszczenia:

- **Capital**: gdy państwo ma wiele stolic (np. RPA: Pretoria/Cape Town/
  Bloemfontein), wybieramy tę z flagą `attributes.primary == true`; fallback
  do pierwszej z listy.
- **Languages / Currencies**: spłaszczamy listę obiektów do `LinkedHashMap`
  (klucz: ISO 639-1 / ISO 4217; wartość: angielska nazwa). Zachowuje
  kolejność z upstreama i daje LLM-owi czystsze JSON-y do echo.

LLM widzi te narzędzia **wyłącznie** przez handshake MCP-SSE (port `8081`,
endpoint `/sse`). Nie ma żadnego REST API tego serwera dla człowieka — to
nie błąd, to istota MCP. W `assistant-app` narzędzia są dostępne pod nazwą
`spring_ai_mcp_client_countries_<toolName>` (prefix nadaje Spring AI).

---

## Testy

```powershell
.\gradlew.bat :mcp-countries-server:test             # *Test (jednostkowe)
.\gradlew.bat :mcp-countries-server:integrationTest  # *IT (WireMock)
.\gradlew.bat :mcp-countries-server:check            # test + integrationTest
```

| Plik | Co testuje | Jak |
|------|------------|-----|
| `CountriesMcpServerSmokeTest.java` | `contextLoads()` — guard wiringu beanów | `@SpringBootTest` |
| `tools/CountriesToolsIT.java` | Narzędzia MCP po stronie servera (4 scenariusze: wiring, happy path, multi-capital primary selection, 404, pusta `objects[]`) | `@SpringBootTest` + WireMock stub `restcountries.com` |

**Czego nie testujemy**: stub-owanie protokołu MCP-SSE od strony klienta —
to robi `assistant-app` E2E. Tutaj testujemy *kontrakt narzędzi*
niezależnie od transportu.

---

## Build i Docker

```powershell
.\gradlew.bat :mcp-countries-server:bootJar         # tłusty JAR -> services/mcp-countries-server/build/libs/
.\gradlew.bat :mcp-countries-server:bootBuildImage  # OCI image (Paketo)
```

Plus `Dockerfile` w tym katalogu (multi-stage Gradle build →
`eclipse-temurin:21-jre`), używany przez `docker-compose.yml`:

```yaml
mcp-countries-server:
  build:
    context: .
    dockerfile: services/mcp-countries-server/Dockerfile
  ports: ["8081:8081"]
```

Build context to **root repo** (nie ten katalog) — `Dockerfile` potrzebuje
dostępu do `settings.gradle.kts` i obu plików `build.gradle.kts` modułów,
bo Gradle resolves cały model multi-project naraz.

