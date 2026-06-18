# mcp-weather (wrapper)

Lokalnie budowany kontener dla zewnętrznego MCP servera
[`semdin/mcp-weather`](https://github.com/semdin/mcp-weather), wystawiający
narzędzia pogodowe LLM-owi przez SSE.

> Część projektu **AI Assistant** — overview i diagram architektury w
> [`../../README.md`](../../README.md). Ten plik trzyma się wspólnego szkieletu
> per-module README (Opis → Architektura → Uruchomienie → Konfiguracja →
> Kontrakt → Testy → Build).
>
> Ten katalog **nie jest** modułem Gradle — upstream jest w Node/TypeScript.
> Stoi pod `services/` na tych samych prawach co `assistant-app/` i
> `mcp-countries-server/` (niezależnie deployowalna usługa MCP nad SSE).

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

`assistant-app` potrzebuje narzędzi pogodowych dla pytań typu *"What is the
temperature in Munich?"*. Najprostszą drogą jest reużyć gotowy MCP server
[`semdin/mcp-weather`](https://github.com/semdin/mcp-weather) — niestety
upstream:

1. **nie jest publikowany w Docker Hubie** — musimy zbudować obraz sami,
2. **mówi stdio**, a reszta naszego stosu (Spring AI klient w `assistant-app`,
   `mcp-countries-server`) używa **MCP nad SSE**. Łączenie transportów
   forsowałoby split konfiguracji (`spring.ai.mcp.client.stdio.*` vs `.sse.*`).

Ten moduł rozwiązuje oba problemy w jednym kontenerze: klonuje upstream w
build-time i uruchamia go za bridgem stdio→SSE.

---

## Architektura

### Struktura

```
services/mcp-weather/
├── Dockerfile     # multi-stage: stage1 git clone+npm build, stage2 supergateway
└── README.md      # ten plik
```

Brak `package.json`, `src/`, kodu Java — to jest **wrapper infrastruktury**, nie
moduł aplikacyjny. Cały kod żyje w upstream repo, pobieranym przy buildzie.

### Decyzje architektoniczne

| Decyzja | Uzasadnienie | Alternatywa odrzucona |
|---------|--------------|-----------------------|
| **Bridge stdio→SSE w jednym kontenerze** ([`supergateway`](https://github.com/supercorp-ai/supergateway), **pinned `3.4.3`**) | Spring AI klient mówi SSE — zachowujemy spójność z `mcp-countries-server`, zero zmian w `application.yml`. Pin po wersji bo `npx -y supergateway` (bez wersji) bierze `:latest` w runtime, co (a) łamie reproducibility i (b) wystawia nas na regresje typu *"Already connected to a transport"* (znana wyścig w starszych wersjach przy rekonekcie SSE). | Dwa kontenery (stdio + osobny adapter); uruchamianie stdio z `assistant-app` — wymaga Node w obrazie Java |
| **HTTP healthcheck na `/healthz`** (supergateway 3.x flag `--healthEndpoint /healthz`) zamiast `nc -z 8000` | `nc -z` testuje tylko że Express bindnął port — co zachodzi **przed** wystartowaniem upstream stdio MCP. Compose markował serwis jako healthy za wcześnie, assistant-app łapał `ConnectException` na SSE handshake. `/healthz` zwraca 200 dopiero gdy supergateway jest realnie gotowy. | TCP probe — false-positive race; HTTP probe na `/sse` — zawisa, bo to long-lived stream |
| **Pinning po commit SHA** (`MCP_WEATHER_REF` build arg, fail-fast jeśli pusty) | Reprodukowalny build; ciche zmiany w upstream nie wywalają nam dema | `main`/tag — niedeterministyczne |
| **Klonowanie w build-time, nie git submodule / `external/`** | `docker compose build` wystarcza po świeżym `git clone` repo asystenta | Submoduł — wymaga ręcznego `submodule update`; `external/` — krok manualny |
| **Nie wendorujemy upstream kodu** | Aktualizacja = bump SHA, zero ręcznego mergowania | Fork w naszym monorepo |
| **Multi-stage Docker (`node:22-alpine`)** | Build w stage1 (git, `npm ci`); runtime kopiuje gotowe `node_modules` + `src/` zamiast pobierać po sieci | Single-stage — większy obraz, network call w runtime |
| **`npm start --silent` jako entrypoint stdio**, nie hard-coded `node dist/...` | Upstream uruchamia TS przez `tsx src/index.ts` (brak compile step, brak `dist/`); delegacja do `package.json` jest odporna na refactor upstream | `node dist/index.js` — załamuje się na obecnym layoucie; `tsx src/index.ts` — duplikuje wiedzę o entry-poincie |
| **Bez `npm prune --omit=dev`** | `tsx` siedzi w `devDependencies`, ale jest wymagane w runtime — prune wywaliłby produkcję | Prune — szczuplejszy obraz, ale crash przy starcie |

### Styl architektoniczny

Na poziomie kodu nie ma stylu w klasycznym sensie (brak źródeł Java/TS w tym
katalogu). Na poziomie **topologii systemu** rola tego modułu to **Sidecar /
Protocol-Bridging Container**:

- z perspektywy `assistant-app` to oddzielny serwis spięty siecią Dockera,
  ze swoim cyklem życia, healthcheckiem i wersją (commit SHA upstream),
- bridguje tylko transport (stdio → SSE), bez własnej logiki domenowej —
  czyli zachowuje się jak **infrastrukturalny adapter** dla cudzego
  serwera, identycznie jak `mcp-countries-server` jest adapterem dla
  `restcountries.com`. Symetria celowa: dla LLM-a oba serwery MCP wyglądają
  tak samo (nazwa + lista narzędzi po SSE).

Wybór tego stylu wynika z **KISS**: nie wendorujemy upstream, nie utrzymujemy
forka, nie piszemy własnego MCP servera w Javie. Wymiana upstream = bump SHA.

---

## Uruchomienie

```powershell
# Z roota repo. Domyślny SHA upstream jest zaszyty w docker-compose.yml
# (services.mcp-weather.build.args.MCP_WEATHER_REF). Bumping = patrz niżej.
docker compose up -d --build mcp-weather

# Smoke: handshake MCP-SSE (lista narzędzi). Ctrl+C kończy nasłuch.
curl -N http://localhost:8000/sse
```

Bump SHA upstream:

```powershell
git ls-remote https://github.com/semdin/mcp-weather HEAD
# wklej nowy SHA do docker-compose.yml -> MCP_WEATHER_REF, potem:
docker compose build --no-cache mcp-weather
```

Linux/macOS: identycznie. Build trwa ~1–2 min (clone + `npm ci` + `npm run build`).

---

## Konfiguracja

| Parametr | Gdzie ustawiasz | Domyślna | Po co |
|----------|-----------------|----------|-------|
| `MCP_WEATHER_REF` | `docker-compose.yml` → build args | *(SHA zaszyty domyślnie; nadpisz env-em `MCP_WEATHER_REF=<sha>`)* | Pinning upstream po commit SHA |
| `MCP_WEATHER_REPO` | build args (rzadko nadpisywane) | `https://github.com/semdin/mcp-weather.git` | Override źródła (fork) |
| `MCP_WEATHER_CMD` | build args | `npm start --silent` | Komenda stdio uruchamiana przez `supergateway`. Default deleguje do upstream `package.json` (`scripts.start = "tsx src/index.ts"`); override jeśli upstream zmieni model uruchamiania (np. doda compile step → `node dist/index.js`). |
| `SUPERGATEWAY_VERSION` | build args | `3.4.3` | Pin wersji bridgea. Bumping: zaktualizuj wartość, `docker compose build --no-cache mcp-weather`. |
| `WEATHER_API_URL` | `docker-compose.yml` → `environment` (lub `.env`) | `https://api.weatherapi.com/v1/current.json` | URL bazowy [weatherapi.com](https://www.weatherapi.com/). Upstream sklada request jako `${WEATHER_API_URL}?key=${WEATHER_API_KEY}&q=${city}&aqi=no` — **bez fallbacku**, więc brak wartości daje runtime błąd *"Failed to parse URL from undefined?key=undefined&q=..."*. |
| `WEATHER_API_KEY` | `.env` (zalecane) lub shell env | *(puste)* | Free klucz z [weatherapi.com](https://www.weatherapi.com/) (1M req/mo). Bez niego `get-weather` zwraca błąd po stronie tool calla. |
| port hosta | `docker-compose.yml` → ports | `8000:8000` | SSE endpoint dla klienta MCP w `assistant-app` |

**`.env` minimum** (root repo):

```dotenv
RESTCOUNTRIES_API_KEY=rc_live_…
WEATHER_API_KEY=…   # https://www.weatherapi.com/ → My Account → API key
```

---

## Kontrakt narzędzi MCP

Narzędzia (`getCurrentWeather`, geolokacja itp.) **definiuje upstream** —
celowo nie duplikujemy ich tutaj, bo bumping SHA mógłby odkleić dokumentację
od rzeczywistości. Aktualną listę zobaczysz w handshake'u SSE:

```powershell
curl -N http://localhost:8000/sse
# event: message
# data: {"method":"tools/list", ... }
```

W `assistant-app` narzędzia są dostępne pod nazwą
`spring_ai_mcp_client_weather_<toolName>` (prefix nadaje Spring AI).

---

## Testy

**Brak testów własnych** — świadomie. Kontrakt narzędzi jest po stronie
upstream; testowanie cudzego kodu w naszym repo to przerost. Pokrycie
zapewnia E2E w `assistant-app` (`ChatE2eIT`, gated env-varem `E2E_OLLAMA=true`)
— pyt. 2 i 3 z `docs/ANSWERS.md`.

---

## Build i Docker

```powershell
# Pełny rebuild z czystego cache (np. po bump SHA)
docker compose build --no-cache mcp-weather

# Inspekcja zaszytego SHA upstream w obrazie
docker run --rm aia-mcp-weather cat /app/.upstream-commit
```

Layout Dockerfile (skrót):

| Stage | Bazowy obraz | Co robi |
|-------|--------------|---------|
| `builder` | `node:22-alpine` + `git` | `git clone` na `MCP_WEATHER_REF`, `npm ci` (pełny dep tree — devDeps zostają, bo `tsx` jest runtime) |
| `runtime` | `node:22-alpine` | Kopiuje `package*.json`, `tsconfig.json`, `node_modules/`, `src/`, zaszyty `.upstream-commit`. ENTRYPOINT: `supergateway --stdio "$MCP_WEATHER_CMD" --port 8000` (default `MCP_WEATHER_CMD="npm start --silent"`) |

Pełne komentarze ADR w samym `Dockerfile`.

---

## Znane ograniczenia (świadome uproszczenia)

### Crash supergateway przy rekonekcie SSE

Supergateway 3.4.3 (i wszystkie wcześniejsze 3.x) zawiera **upstream race
condition** w `stdioToSse.js`: gdy klient SSE rozłączy się i podłączy ponownie
do tego samego procesu, `Server.connect()` w `@modelcontextprotocol/sdk` rzuca
`Error: Already connected to a transport. Call close() before connecting to a
new transport`. Cały proces Node pada, kontener restartuje się.

**Objawy w logach:**

```text
[supergateway] New SSE connection from ::ffff:10.89.0.11
            throw new Error('Already connected to a transport. ...')
Error: Already connected to a transport. ...
    at Server.connect (.../@modelcontextprotocol/sdk/.../protocol.js:217:19)
```

**Co się dzieje po stronie `assistant-app`:** klient MCP traci sesję,
`McpKeepAlive` zaczyna widzieć `ping FAILED`, każde kolejne wywołanie
`tools/call` wisi 20 s i rzuca `RuntimeException: Client failed to initialize
calling tool`. MCP Java SDK 2.0.0 **nie pozwala** w bezpieczny sposób
zrekonstruować `McpSyncClient` — po pierwszym takim błędzie cały klient jest
trwale w stanie `FAILED`.

**Workaround (manual):**

```powershell
podman compose restart mcp-weather assistant-app
```

**Dlaczego nie naprawiamy w kodzie:**

- To **upstream bug** supergatewaya, nie naszego dema.
- Pełna naprawa po naszej stronie wymagałaby napisania własnego managera
  klientów MCP (`AtomicReference<McpSyncClient>` per-endpoint, własny
  `ToolCallback` resolving dynamiczny client per call, wyłączona Spring AI
  MCP autoconfig) — to godziny pracy, ~150 LOC + testy, czyli dokładnie ten
  rodzaj over-engineeringu którego `copilot-instructions.md` każe unikać w
  demo.
- Wcześniejsza próba „lekkiego” fixu (`McpSessionGuard.reinitAll()` —
  `closeGracefully()` + `initialize()` na istniejącym kliencie) okazała się
  *gorsza niż brak naprawy*: kaskadowo zabijała zdrowe klienty (np.
  `countries`), bo `LifecycleInitializer` SDK ma terminalny stan `FAILED`.
  Kod został usunięty.

**Ścieżki rozwiązania na przyszłość (nie w demo):**

1. Bump supergatewaya gdy upstream opublikuje fix (issue w trackerze
   [`supercorp-ai/supergateway`](https://github.com/supercorp-ai/supergateway)).
2. Zamienić bridge na własny minimalistyczny stdio→SSE w Pythonie (~50 LOC).
3. Po stronie `assistant-app` zbudować własny `McpClientRegistry` zarządzający
   `AtomicReference<McpSyncClient>` per-endpoint z prawdziwym recreate
   (drop transport, drop client, fresh build).
