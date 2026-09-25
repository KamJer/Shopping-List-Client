package pl.kamjer.shoppinglist.util.exception;

public class TokenRefreshRejectedException extends RuntimeException {

    public TokenRefreshRejectedException() {
        super("Refresh token rejected by server (401/403)");
    }

    public TokenRefreshRejectedException(String message) {
        super(message);
    }
}