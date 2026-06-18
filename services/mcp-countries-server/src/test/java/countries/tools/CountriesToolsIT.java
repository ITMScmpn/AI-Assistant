package countries.tools;

import com.github.tomakehurst.wiremock.WireMockServer;
import countries.client.RestCountriesClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the MCP-facing tool layer end-to-end against a stubbed restcountries.com.
 * <p>
 * Boots the full Spring context (so {@code @Tool}-annotated methods, REST client, and
 * configuration properties are wired exactly as in production) but redirects HTTP traffic
 * to an in-process WireMock server.
 */
@SpringBootTest
class CountriesToolsIT {

    private static WireMockServer wm;

    @BeforeAll
    static void startWireMock() {
        wm = new WireMockServer(options().dynamicPort());
        wm.start();
    }

    @AfterAll
    static void stopWireMock() {
        if (wm != null) wm.stop();
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry reg) {
        reg.add("app.restcountries.base-url", () -> wm.baseUrl());
        // MCP server SSE endpoint is exposed but we don't need a client here — the test
        // exercises the @Tool-annotated bean directly, not the wire protocol.
    }

    @Autowired
    CountriesTools tools;

    @Autowired
    RestCountriesClient client;

    @Test
    void wiringSanity() {
        // Smoke check that the @Tool bean and its REST client are both autowired.
        // Catches regressions like missing @Component or RestClient.Builder change in Spring Boot 4.
        assertThat(tools).isNotNull();
        assertThat(client).isNotNull();
    }

    @Test
    void getCountryByName_returnsMappedSummary() {
        wm.stubFor(get(urlPathEqualTo("/names.common/Germany"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "data": {
                                    "objects": [{
                                      "names": {"common":"Germany","official":"Federal Republic of Germany"},
                                      "capitals": [
                                        {"name":"Berlin","attributes":{"primary":true}}
                                      ],
                                      "region": "Europe",
                                      "subregion": "Western Europe",
                                      "languages": [
                                        {"name":"German","iso639_1":"de"}
                                      ],
                                      "currencies": [
                                        {"code":"EUR","name":"Euro","symbol":"€"}
                                      ],
                                      "population": 83240525
                                    }],
                                    "meta": {"total":1}
                                  }
                                }
                                """)));

        var summary = tools.getCountryByName("Germany");

        assertThat(summary.name()).isEqualTo("Germany");
        assertThat(summary.officialName()).isEqualTo("Federal Republic of Germany");
        assertThat(summary.capital()).isEqualTo("Berlin");
        assertThat(summary.region()).isEqualTo("Europe");
        assertThat(summary.subregion()).isEqualTo("Western Europe");
        assertThat(summary.languages()).containsEntry("de", "German");
        assertThat(summary.currencies()).containsEntry("EUR", "Euro");
        assertThat(summary.population()).isEqualTo(83_240_525L);
    }

    @Test
    void getCountryByName_picksPrimaryCapitalWhenMultiple() {
        // South Africa is the textbook multi-capital case (admin/legislative/judicial).
        // Only the one with attributes.primary=true should bubble up to CountrySummary.
        wm.stubFor(get(urlPathEqualTo("/names.common/South%20Africa"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "data": {
                                    "objects": [{
                                      "names": {"common":"South Africa","official":"Republic of South Africa"},
                                      "capitals": [
                                        {"name":"Cape Town","attributes":{"primary":false}},
                                        {"name":"Pretoria","attributes":{"primary":true}},
                                        {"name":"Bloemfontein","attributes":{"primary":false}}
                                      ],
                                      "region": "Africa"
                                    }],
                                    "meta": {"total":1}
                                  }
                                }
                                """)));

        var summary = tools.getCountryByName("South Africa");

        assertThat(summary.capital()).isEqualTo("Pretoria");
    }

    @Test
    void getCountryByName_throwsOn404() {
        wm.stubFor(get(urlPathEqualTo("/names.common/Atlantis"))
                .willReturn(aResponse()
                        .withStatus(404)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"errors":[{"message":"Not found"}]}
                                """)));

        assertThatThrownBy(() -> tools.getCountryByName("Atlantis"))
                .isInstanceOf(CountryNotFoundException.class)
                .hasMessageContaining("Atlantis");
    }

    @Test
    void getCountryByName_throwsOnEmptyObjects() {
        // Defensive — v5 currently 404s on miss, but the envelope shape permits
        // {data:{objects:[]}} with HTTP 200, and we treat it the same way.
        wm.stubFor(get(urlPathEqualTo("/names.common/Westeros"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"data": {"objects": [], "meta": {"total":0}}}
                                """)));

        assertThatThrownBy(() -> tools.getCountryByName("Westeros"))
                .isInstanceOf(CountryNotFoundException.class)
                .hasMessageContaining("Westeros");
    }

    @Test
    void getCountryByCapital_returnsParentCountry() {
        // City-first lookup: "Berlin" → Germany. v5 uses /capitals/{name}
        // (plural — see restcountries.com docs, "By capital city" example
        // /countries/v5/capitals/Tokyo). /capital/{name} and /capitals.name/{name} both 404.
        wm.stubFor(get(urlPathEqualTo("/capitals/Berlin"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "data": {
                                    "objects": [{
                                      "names": {"common":"Germany","official":"Federal Republic of Germany"},
                                      "capitals": [
                                        {"name":"Berlin","attributes":{"primary":true}}
                                      ],
                                      "region": "Europe",
                                      "languages": [{"name":"German","iso639_1":"de"}],
                                      "currencies": [{"code":"EUR","name":"Euro","symbol":"€"}],
                                      "population": 83240525
                                    }],
                                    "meta": {"total":1}
                                  }
                                }
                                """)));

        var summary = tools.getCountryByCapital("Berlin");

        assertThat(summary.name()).isEqualTo("Germany");
        assertThat(summary.capital()).isEqualTo("Berlin");
        assertThat(summary.region()).isEqualTo("Europe");
        assertThat(summary.languages()).containsEntry("de", "German");
        assertThat(summary.currencies()).containsEntry("EUR", "Euro");
    }

    @Test
    void getCountryByCapital_throwsOn404() {
        wm.stubFor(get(urlPathEqualTo("/capitals/Atlantis"))
                .willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> tools.getCountryByCapital("Atlantis"))
                .isInstanceOf(CountryNotFoundException.class)
                .hasMessageContaining("Atlantis");
    }
}
