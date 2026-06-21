package countries.tools;

import countries.client.RestCountriesClient;
import countries.client.dto.CountryDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * MCP-exposed tools backed by {@link RestCountriesClient}.
 * <p>
 * Tool descriptions are <strong>contractual</strong> — the LLM picks tools by their
 * natural-language description, so wording directly affects orchestration quality.
 * <p>
 * v5 has no native substring search (endpoints are exact-match {@code /<field>/<value>}),
 * so a fuzzy "search" tool would require fetching all ~250 countries and filtering
 * client-side — out of scope for the demo.
 */
@Service
public class CountriesTools {

    private static final Logger log = LoggerFactory.getLogger(CountriesTools.class);

    private final RestCountriesClient client;

    public CountriesTools(RestCountriesClient client) {
        this.client = Objects.requireNonNull(client, "client");
    }

    @Tool(description = """
            Look up COUNTRY facts by exact country name (case-insensitive): capital,
            region, languages, currencies, population.
            For COUNTRY questions only. Not for weather, temperature, or forecast.""")
    public CountrySummary getCountryByName(
            @ToolParam(description = "Country name in English, e.g. 'Germany', 'Japan'.")
            String name
    ) {
        log.info("tool getCountryByName(name='{}')", name);
        try {
            CountrySummary summary = CountrySummary.from(client.getByName(name));
            log.info("tool getCountryByName(name='{}') -> capital='{}', region='{}'",
                    name, summary.capital(), summary.region());
            return summary;
        } catch (CountryNotFoundException ex) {
            log.info("tool getCountryByName(name='{}') -> NOT FOUND", name);
            throw ex;
        } catch (RuntimeException ex) {
            log.error("tool getCountryByName(name='{}') -> FAILED: {}", name, ex.toString());
            throw ex;
        }
    }

    @Tool(description = """
            Reverse-lookup: given a NATIONAL CAPITAL name, return its country with
            region, languages, currencies, population. Fails for anything that is
            not a recognized national capital.
            For COUNTRY questions only. Not for weather, temperature, or forecast.""")
    public CountrySummary getCountryByCapital(
            @ToolParam(description = "National capital name in English, e.g. 'Berlin', 'Tokyo', 'Paris'.")
            String capital
    ) {
        log.info("tool getCountryByCapital(capital='{}')", capital);
        try {
            CountrySummary summary = CountrySummary.from(client.getByCapital(capital));
            log.info("tool getCountryByCapital(capital='{}') -> country='{}', region='{}'",
                    capital, summary.name(), summary.region());
            return summary;
        } catch (CountryNotFoundException ex) {
            log.info("tool getCountryByCapital(capital='{}') -> NOT FOUND", capital);
            throw ex;
        } catch (RuntimeException ex) {
            log.error("tool getCountryByCapital(capital='{}') -> FAILED: {}", capital, ex.toString());
            throw ex;
        }
    }

    /**
     * MCP-friendly projection of {@link CountryDto}. Languages and currencies are
     * flattened to ordered ISO-code → name maps (smaller LLM-facing JSON, stable order).
     */
    public record CountrySummary(
            String name,
            String officialName,
            String capital,
            String region,
            String subregion,
            Map<String, String> languages,
            Map<String, String> currencies,
            Long population
    ) {
        static CountrySummary from(CountryDto c) {
            Objects.requireNonNull(c, "country");
            CountryDto.Names names = c.names();
            String common = names == null ? null : names.common();
            String official = names == null ? null : names.official();
            return new CountrySummary(
                    common,
                    official,
                    primaryCapital(c.capitals()),
                    c.region(),
                    c.subregion(),
                    languages(c.languages()),
                    currencies(c.currencies()),
                    c.population()
            );
        }

        /** Pick the capital flagged {@code attributes.primary == true}; fall back to the first entry. */
        private static String primaryCapital(List<CountryDto.Capital> capitals) {
            if (capitals == null || capitals.isEmpty()) return null;
            for (CountryDto.Capital cap : capitals) {
                if (cap == null) continue;
                if (cap.attributes() != null && Boolean.TRUE.equals(cap.attributes().primary())) {
                    return cap.name();
                }
            }
            return capitals.getFirst() == null ? null : capitals.getFirst().name();
        }

        private static Map<String, String> languages(List<CountryDto.Language> langs) {
            if (langs == null || langs.isEmpty()) return Map.of();
            Map<String, String> out = new LinkedHashMap<>();
            for (CountryDto.Language l : langs) {
                if (l == null || l.name() == null) continue;
                String key = l.iso639_1() != null && !l.iso639_1().isBlank() ? l.iso639_1() : l.name();
                out.putIfAbsent(key, l.name());
            }
            return out;
        }

        private static Map<String, String> currencies(List<CountryDto.Currency> currs) {
            if (currs == null || currs.isEmpty()) return Map.of();
            Map<String, String> out = new LinkedHashMap<>();
            for (CountryDto.Currency c : currs) {
                if (c == null || c.code() == null) continue;
                out.putIfAbsent(c.code(), c.name() == null ? "" : c.name());
            }
            return out;
        }
    }
}
