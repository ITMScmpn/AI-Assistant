package countries;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Type-safe binding for {@code app.restcountries.*}.
 *
 * @param apiKey Bearer token for restcountries.com v5. Blank → no Authorization header
 *               (useful for WireMock-backed tests).
 */
@ConfigurationProperties(prefix = "app.restcountries")
public record RestCountriesProperties(String baseUrl, Duration timeout, String apiKey) {
}
