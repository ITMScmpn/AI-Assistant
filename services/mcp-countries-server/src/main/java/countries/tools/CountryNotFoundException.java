package countries.tools;

/**
 * Domain exception — thrown when restcountries.com has no exact match for a given name.
 * <p>
 * Surfaced through the MCP tool layer; the LLM sees a structured error message and can
 * react gracefully (e.g. ask the user to disambiguate).
 */
public class CountryNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public CountryNotFoundException(String lookup) {
        super("No country found for: " + lookup);
    }
}

