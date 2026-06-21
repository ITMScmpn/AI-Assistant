package countries;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Boots the full application context — guards against bean-wiring regressions. */
@SpringBootTest(properties = "app.restcountries.base-url=http://localhost:0")
class CountriesMcpServerSmokeTest {

    @Test
    void contextLoads() {
    }
}
