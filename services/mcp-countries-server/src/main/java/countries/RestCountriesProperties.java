package countries;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;
/**
 * Type-safe binding for {@code app.restcountries.*} properties.
 *
 * @param baseUrl HTTP base URL of restcountries.com (configurable for tests / WireMock)
 * @param timeout overall HTTP timeout per request
 * @param apiKey  Bearer token for restcountries.com v5 (legacy v1-v4 were shut down — see module README).
 *                Empty/blank → no {@code Authorization} header sent (useful for WireMock-backed tests).
 */
@ConfigurationProperties(prefix = "app.restcountries")
public record RestCountriesProperties(String baseUrl, Duration timeout, String apiKey) {
}
