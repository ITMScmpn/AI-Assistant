package countries.client;

import countries.client.dto.ApiResponse;
import countries.client.dto.CountryDto;
import countries.tools.CountryNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;

/**
 * Thin {@link RestClient} wrapper around {@code api.restcountries.com/countries/v5}.
 * <p>
 * Endpoints follow {@code /<field>/<value>?response_fields=<csv>}; we use
 * {@code names.common} for name lookups and {@code capitals} for reverse lookups.
 * <p>
 * Failure modes:
 * <ul>
 *   <li>HTTP 404 or HTTP 200 with empty {@code objects} → {@link CountryNotFoundException}.</li>
 *   <li>Other 4xx (401/429/...) → propagated as {@link RestClientResponseException}
 *       so operators see real failures instead of silent "not found".</li>
 * </ul>
 */
@Component
public class RestCountriesClient {

    private static final Logger log = LoggerFactory.getLogger(RestCountriesClient.class);

    /** Trim payload to the fields the MCP tools actually consume. Full schema is ~80 fields / ~5 KB. */
    private static final String RESPONSE_FIELDS =
            "names.common,names.official,capitals,region,subregion,languages,currencies,population";

    private static final ParameterizedTypeReference<ApiResponse<CountryDto>> COUNTRY_RESPONSE =
            new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public RestCountriesClient(RestClient restCountriesRestClient) {
        this.http = restCountriesRestClient;
    }

    /**
     * Fetch a country by its common name (case-insensitive, exact match).
     *
     * @throws CountryNotFoundException when no record matches
     */
    public CountryDto getByName(String name) {
        return firstOrThrow(name, fetch("names.common/" + name, b -> b
                .pathSegment("names.common", name)
                .queryParam("response_fields", RESPONSE_FIELDS)
                .build()));
    }

    /**
     * Fetch the country whose capital matches {@code capital} (exact, case-insensitive).
     * Enables city-first questions like "What do you know about Berlin?".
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

    private ApiResponse<CountryDto> fetch(String requestDescription, Function<UriBuilder, java.net.URI> uriFn) {
        long start = System.currentTimeMillis();
        // RestClient stops at the first matching onStatus predicate, so order matters:
        // 404 is swallowed (mapped to empty envelope below); other 4xx escalate.
        var entity = http.get()
                .uri(uriFn)
                .retrieve()
                .onStatus(status -> status.value() == 404, (req, res) -> { })
                .onStatus(status -> status.is4xxClientError() && status.value() != 404,
                        (req, res) -> {
                            String body = res.getBody() == null
                                    ? ""
                                    : new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
                            log.warn("HTTP {} from restcountries.com for {} (body length={})",
                                    res.getStatusCode(), req.getURI(), body.length());
                            throw new RestClientResponseException(
                                    "restcountries.com returned " + res.getStatusCode()
                                            + " for " + req.getURI(),
                                    res.getStatusCode().value(),
                                    res.getStatusText(),
                                    res.getHeaders(),
                                    body.getBytes(StandardCharsets.UTF_8),
                                    StandardCharsets.UTF_8);
                        })
                .toEntity(COUNTRY_RESPONSE);

        long took = System.currentTimeMillis() - start;
        int status = entity.getStatusCode().value();
        if (status == 404 || entity.getBody() == null) {
            log.info("HTTP GET {} -> {} in {} ms (items=0)", requestDescription, status, took);
            return ApiResponse.empty();
        }
        int items = entity.getBody().data() != null && entity.getBody().data().objects() != null
                ? entity.getBody().data().objects().size()
                : 0;
        log.info("HTTP GET {} -> {} in {} ms (items={})", requestDescription, status, took, items);
        return entity.getBody();
    }
}
