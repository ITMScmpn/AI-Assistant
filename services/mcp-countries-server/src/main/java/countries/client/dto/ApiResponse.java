package countries.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Generic envelope wrapping every {@code api.restcountries.com/countries/v5} response:
 * <pre>
 * { "data": { "objects": [ &lt;payload items&gt; ], "meta": { ... } } }
 * </pre>
 * Failure is signalled by HTTP status (404 / 401 / 429 etc.) with a flat
 * {@code {"errors":[{"message":"..."}]}} body — NOT by a {@code success}
 * field (that was a misread of the legacy v4 shape). Status code is the
 * source of truth in {@link countries.client.RestCountriesClient}, so this
 * envelope intentionally has no error fields.
 *
 * @param <T> shape of each element under {@code data.objects}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ApiResponse<T>(Data<T> data) {

    /**
     * Inner {@code data} envelope. Skipped fields (ignored by Jackson):
     * <ul>
     *   <li>{@code _demo} — present only when using the {@code rc_live_demo} key
     *       (alongside a fake Canada object); we don't surface it.</li>
     *   <li>{@code meta} — pagination + request_id; not needed for tool calls.</li>
     * </ul>
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data<T>(List<T> objects) { }
}

