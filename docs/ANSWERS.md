# Odpowiedzi asystenta na pytania kontrolne

> **Status:** szablon gotowy. Wypełnij po uruchomieniu pełnego stosu
> (`docker compose up -d` + `gradle :assistant-app:bootRun`).
> Skopiuj odpowiedzi z UI (`http://localhost:8080`) — pole `tools: ...`
> w logu UI to lista narzędzi MCP, którą zwraca API w `toolsUsed`.

Format wpisu:

```text
## Q<N>: <treść pytania>
- timestamp: <ISO-8601>
- model: qwen3:4b
- tools used: [<lista>]
- sources: [<lista, np. countries.getCountryByName, weather.getCurrentWeather, RAG:cdq-fraud-guard.md>]

> <odpowiedź asystenta>
```

---

## Q1: What is the capital city of Germany?
*TThe capital city of Germany is Berlin.*

## Q2: What is the temperature currently in Munich?
*It is currently 25.1°C in Munich.*

## Q3: What is the temperature of the capital of Germany currently?
*It is currently 25.2°C in Berlin, the capital of Germany.*

## Q4: What do you know about Berlin?
*Berlin is the capital of Germany. It is located in Europe, specifically in Western Europe. The official language is German, and the currency is the Euro (EUR). Germany has a population of approximately 83.5 million.*

## Q5: Which languages are official in Switzerland and what is the weather in its capital?
*The official languages in Switzerland are French, Swiss German, Italian, and Romansh. The weather in Bern, the capital of Switzerland, is currently 25.1°C*

