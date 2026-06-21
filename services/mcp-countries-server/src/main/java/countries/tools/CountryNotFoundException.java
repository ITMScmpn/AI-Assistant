package countries.tools;

/** Thrown when restcountries.com has no exact match for a given name/capital. */
public class CountryNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public CountryNotFoundException(String lookup) {
        super("No country found for: " + lookup);
    }
}
