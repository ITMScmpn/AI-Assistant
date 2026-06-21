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
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * MCP server exposing tools that wrap {@code https://restcountries.com/}.
 * Communicates with MCP clients via SSE on port 8081 (see {@code application.yml}).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CountriesMcpServerApplication {

    private static final Logger log = LoggerFactory.getLogger(CountriesMcpServerApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(CountriesMcpServerApplication.class, args);
    }

    /** Registers all {@code @Tool}-annotated methods on {@link CountriesTools} as MCP tools. */
    @Bean
    ToolCallbackProvider countriesToolCallbacks(CountriesTools tools) {
        return MethodToolCallbackProvider.builder().toolObjects(tools).build();
    }

    /**
     * RestClient for restcountries.com v5. Bearer auth is set as a default header when an
     * API key is configured; blank key → no header (so WireMock-backed tests stay secret-free).
     * Explicit read timeout prevents a hung upstream from blocking the MCP tool call.
     */
    @Bean
    RestClient restCountriesRestClient(RestCountriesProperties props) {
        var requestFactory = new JdkClientHttpRequestFactory();
        if (props.timeout() != null) {
            requestFactory.setReadTimeout(props.timeout());
        }
        var builder = RestClient.builder()
                .baseUrl(props.baseUrl())
                .requestFactory(requestFactory);
        boolean authConfigured = props.apiKey() != null && !props.apiKey().isBlank();
        if (authConfigured) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey());
        }
        builder.requestInterceptor((request, body, execution) -> {
            log.info("OUTGOING {} {} (Authorization present: {})",
                    request.getMethod(),
                    request.getURI(),
                    request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION) != null);
            return execution.execute(request, body);
        });
        log.info("RestCountries client wired: baseUrl={}, timeout={}, authConfigured={}, apiKeyLen={}",
                props.baseUrl(), props.timeout(), authConfigured,
                props.apiKey() == null ? 0 : props.apiKey().length());
        return builder.build();
    }
}
