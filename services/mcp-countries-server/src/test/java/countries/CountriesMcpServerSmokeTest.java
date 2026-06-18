package countries;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Boots the full application context — guards against bean-wiring regressions
 * (e.g. missing {@code ToolCallbackProvider}, missing properties).
 */
@SpringBootTest(properties = "app.restcountries.base-url=http://localhost:0")
class CountriesMcpServerSmokeTest {

    @Test
    void contextLoads() {
        // Empty body — Spring's container failure would fail the test on its own.
    }
}

