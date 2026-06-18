package countries.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Slim DTO mapped from {@code api.restcountries.com/countries/v5} JSON.
 * <p>
 * v5 ships a deeply hierarchical schema (~80 fields per country). We accept only
 * what the MCP tools actually surface — Jackson ignores the rest to stay resilient
 * against upstream additions.
 * <p>
 * Notable shape differences from legacy v3.1:
 * <ul>
 *   <li>{@code name} (singular, object) → {@code names} (still object, same fields)</li>
 *   <li>{@code capital} (list of strings) → {@code capitals} (list of objects with
 *       {@code name}, {@code attributes.primary}, {@code coordinates})</li>
 *   <li>{@code languages} (ISO-code-keyed map) → list of objects with {@code name},
 *       {@code iso639_1} etc.</li>
 *   <li>{@code currencies} (ISO-code-keyed map) → list of objects with {@code code},
 *       {@code name}, {@code symbol}</li>
 * </ul>
 *
 * @param names      country names (common + official)
 * @param capitals   list of capital cities — usually one, but some sovereigns have
 *                   multiple (e.g. South Africa). {@link Capital#attributes()}
 *                   {@code .primary()} flags the de-facto capital.
 * @param region     UN region (e.g. {@code "Europe"})
 * @param subregion  finer-grained region (nullable in upstream)
 * @param languages  list of official/regional languages
 * @param currencies list of legal-tender currencies
 * @param population population count (boxed to tolerate missing field — Jackson 3
 *                   in Spring Boot 4 fails on {@code null → primitive long})
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CountryDto(
        Names names,
        List<Capital> capitals,
        String region,
        String subregion,
        List<Language> languages,
        List<Currency> currencies,
        Long population
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Names(String common, String official) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Capital(String name, CapitalAttributes attributes) { }

    /**
     * Only {@code primary} is consumed today; rest (administrative/judicial/...)
     * are kept off the record so adding them later requires no migration.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CapitalAttributes(Boolean primary) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Language(String name, String iso639_1) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Currency(String code, String name, String symbol) { }
}

