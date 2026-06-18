package countries.client;

import countries.client.dto.ApiResponse;
import countries.client.dto.CountryDto;
import countries.tools.CountryNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import java.util.List;
import java.util.function.Function;

/**
 * Thin {@link RestClient} wrapper around {@code api.restcountries.com/countries/v5}.
 * <p>
 * v5 endpoints follow the pattern {@code /<field>/<value>?response_fields=<csv>}.
 * We use the {@code names.common} field for exact-name lookups; v5 has no native
 * substring search, so a "search" tool is out of scope (would require fetching all
 * 250 countries and filtering client-side — wasteful for this demo).
 * <p>
 * Response envelope: <code>{ "data": { "objects": [...] }, "meta": {...} }</code>.
 * Failure modes:
 * <ul>
 *   <li>HTTP 404 → {@link CountryNotFoundException}</li>
 *   <li>HTTP 200 with empty {@code objects} array → {@link CountryNotFoundException}
 *       (defensive — restcountries currently 404s on miss, but the envelope shape
 *       permits an empty result and we'd rather not return {@code null})</li>
 *   <li>HTTP 401 (invalid/missing key) / 429 (rate limit) / other 4xx →
 *       propagated as {@link RestClientResponseException} so operators see a real
 *       failure instead of a silent "not found"</li>
 * </ul>
 * The {@code RestClient} bean (with the {@code Authorization: Bearer <key>} default header)
 * is provided by {@link countries.CountriesMcpServerApplication#restCountriesRestClient}.
 */
@Component
public class RestCountriesClient {

    private static final Logger log = LoggerFactory.getLogger(RestCountriesClient.class);

    /**
     * Comma-separated list of v5 response fields the MCP {@code getCountryByName}
     * tool actually consumes. Keeps payloads small (the full schema is ~80 fields
     * per country, ~5 KB) and avoids polluting the LLM tool-result with unused data.
     */
    private static final String RESPONSE_FIELDS =
            "names.common,names.official,capitals,region,subregion,languages,currencies,population";

    private static final ParameterizedTypeReference<ApiResponse<CountryDto>> COUNTRY_RESPONSE =
            new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public RestCountriesClient(RestClient restCountriesRestClient) {
        this.http = restCountriesRestClient;
    }

    /**
     * Fetch a country by its (common) name via v5's exact-match endpoint
     * {@code /names.common/{name}}. Case-insensitive on the upstream side.
     *
     * @throws CountryNotFoundException when no record matches (HTTP 404 or empty envelope)
     */
    public CountryDto getByName(String name) {
        // pathSegment() APPENDS to the baseUrl path and URL-encodes the value
        // (so "South Africa" → "South%20Africa"). Using UriComponentsBuilder.fromPath("/...")
        // produced an absolute path which — per RFC 3986 §5.2.2 — *replaces* the base
        // URI's path, silently dropping "/countries/v5" and hitting a non-existent
        // endpoint that always 404s. Hence "No country found" for every input.
        return firstOrThrow(name, fetch("names.common/" + name, b -> b
                .pathSegment("names.common", name)
                .queryParam("response_fields", RESPONSE_FIELDS)
                .build()));
    }

    /**
     * Fetch the country whose capital matches {@code capital} (exact, case-insensitive)
     * via v5's {@code /capitals/{name}} endpoint (per restcountries.com docs, "By capital
     * city" example: {@code GET /countries/v5/capitals/Tokyo}). The earlier guesses
     * {@code /capital/{name}} (singular) and {@code /capitals.name/{name}} (dotted)
     * both 404 — v5 takes the plural field name as the URL segment for array-backed
     * lookups, no dot-notation needed.
     * <p>
     * Enables city-first questions like "What do you know about Berlin?" → resolves to
     * Germany's record (which includes Berlin as the capital plus region/languages/
     * currencies/population).
     *
     * @throws CountryNotFoundException when no country has that capital
     */
    public CountryDto getByCapital(String capital) {
        return firstOrThrow(capital, fetch("capitals/" + capital, b -> b
                .pathSegment("capitals", capital)
                .queryParam("response_fields", RESPONSE_FIELDS)
                .build()));
    }

    private static CountryDto firstOrThrow(String lookup, ApiResponse<CountryDto> envelope) {
        List<CountryDto> objects = envelope == null || envelope.data() == null
                ? null : envelope.data().objects();
        if (objects == null || objects.isEmpty()) {
            throw new CountryNotFoundException(lookup);
        }
        return objects.getFirst();
    }

    /**
     * Shared GET that absorbs 404 (→ synthetic empty envelope so the caller decides
     * whether to throw or return empty) and propagates other 4xx (401/429/...) as
     * {@link RestClientResponseException} for operator visibility.
     */
    private ApiResponse<CountryDto> fetch(String requestDescription, Function<UriBuilder, java.net.URI> uriFn) {
        long start = System.currentTimeMillis();
        log.debug("HTTP GET {}", requestDescription);
        var entity = http.get()
                .uri(uriFn)
                .retrieve()
                .onStatus(status -> status.value() == 404, (req, res) -> { /* swallow; handled below */ })
                .onStatus(HttpStatusCode::is4xxClientError,
                        (req, res) -> {
                            log.warn("HTTP {} from restcountries.com for {}",
                                    res.getStatusCode(), req.getURI());
                            throw new RestClientResponseException(
                                    "restcountries.com returned " + res.getStatusCode()
                                            + " for " + req.getURI(),
                                    res.getStatusCode().value(),
                                    res.getStatusText(),
                                    res.getHeaders(),
                                    null,
                                    null);
                        })
                .toEntity(COUNTRY_RESPONSE);

        long took = System.currentTimeMillis() - start;
        int status = entity.getStatusCode().value();
        int items = entity.getBody() != null && entity.getBody().data() != null
                && entity.getBody().data().objects() != null
                ? entity.getBody().data().objects().size()
                : 0;
        log.info("HTTP GET {} -> {} in {} ms (items={})", requestDescription, status, took, items);

        if (status == 404 || entity.getBody() == null) {
            return new ApiResponse<>(new ApiResponse.Data<>(List.of()));
        }
        return entity.getBody();
    }
}
