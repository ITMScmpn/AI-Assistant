package countries.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Generic envelope wrapping every restcountries v5 response: {@code {"data":{"objects":[...]}}}.
 * Failure is signalled by HTTP status — see {@link countries.client.RestCountriesClient}.
 *
 * @param <T> shape of each element under {@code data.objects}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ApiResponse<T>(Data<T> data) {

    /** Synthetic empty envelope — used when upstream replies 404 or body is null. */
    public static <T> ApiResponse<T> empty() {
        return new ApiResponse<>(new Data<>(List.of()));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data<T>(List<T> objects) { }
}
