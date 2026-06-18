package countries;

import countries.tools.CountriesTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

/**
 * MCP server exposing tools that wrap {@code https://restcountries.com/}.
 * <p>
 * Communicates with MCP clients via SSE on port 8081 (see {@code application.yml}).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CountriesMcpServerApplication {

    private static final Logger log = LoggerFactory.getLogger(CountriesMcpServerApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(CountriesMcpServerApplication.class, args);
    }

    /**
     * Registers all {@code @Tool}-annotated methods on {@link CountriesTools} as MCP tools.
     * The Spring AI MCP server starter picks up any {@link ToolCallbackProvider} bean.
     */
    @Bean
    ToolCallbackProvider countriesToolCallbacks(CountriesTools tools) {
        return MethodToolCallbackProvider.builder().toolObjects(tools).build();
    }

    /**
     * RestClient for the public restcountries.com API. Spring Boot 4 dropped the
     * auto-configured {@code RestClient.Builder} from {@code spring-boot-starter-web};
     * we build one explicitly here.
     * <p>
     * restcountries v5 requires {@code Authorization: Bearer <key>}; we set it as a
     * default header when an API key is configured. Blank key → no header (so tests
     * pointing the client at WireMock keep working without secrets).
     * <p>
     * Logs a single startup line summarising what the client was built with — invaluable
     * when chasing "got 404 / 401 from upstream" issues (you can tell at a glance
     * whether the key was bound at all and which base URL is in effect, without
     * leaking the secret).
     */
    @Bean
    RestClient restCountriesRestClient(RestCountriesProperties props) {
        var builder = RestClient.builder().baseUrl(props.baseUrl());
        boolean authConfigured = props.apiKey() != null && !props.apiKey().isBlank();
        if (authConfigured) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey());
        }
        // Outbound request log: full effective URI + boolean for Authorization presence.
        // Critical when "200 from curl, 404 from app" — proves whether the default
        // header survives the call (some Spring 4 / JDK HttpClient interactions
        // silently drop default headers per-request).
        builder.requestInterceptor((request, body, execution) -> {
            log.info("OUTGOING {} {} (Authorization present: {})",
                    request.getMethod(),
                    request.getURI(),
                    request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION) != null);
            return execution.execute(request, body);
        });
        log.info("RestCountries client wired: baseUrl={}, authConfigured={}, apiKeyLen={}",
                props.baseUrl(), authConfigured,
                props.apiKey() == null ? 0 : props.apiKey().length());
        return builder.build();
    }
}


