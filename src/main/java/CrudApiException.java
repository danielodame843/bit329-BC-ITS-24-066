/**
 * Service-layer failure carrying the HTTP status code the API should respond with.
 * Follows the same pattern as {@link AuthService.AuthException}.
 */
public class CrudApiException extends RuntimeException {

    public static final int BAD_REQUEST = 400;
    public static final int UNAUTHORIZED = 401;
    public static final int FORBIDDEN = 403;
    public static final int NOT_FOUND = 404;
    public static final int CONFLICT = 409;
    public static final int UNPROCESSABLE = 422;
    public static final int INTERNAL = 500;

    private final int statusCode;

    public CrudApiException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
