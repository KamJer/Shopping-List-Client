package pl.kamjer.shoppinglist.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import lombok.NoArgsConstructor;
import lombok.Setter;
import okhttp3.Authenticator;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;
import pl.kamjer.shoppinglist.model.dto.TokenDto;
import pl.kamjer.shoppinglist.model.user.User;
import pl.kamjer.shoppinglist.util.exception.TokenRefreshRejectedException;

@NoArgsConstructor
@Setter
public class TokenAuthenticator implements Authenticator {

    private User user;
//    shared single-flight refresh provided by ShoppingServiceRepository (see fix_plan 1.6),
//    used instead of a private execute() so the refresh token can never be used in parallel
    private Supplier<TokenDto> refreshSupplier;
    private LongSupplier currentEpochSupplier;
    private Runnable onTokenRefreshed;
    private Runnable onRefreshTokenPersisted;
    private Runnable onRefreshFailed;

    @Nullable
    @Override
    public Request authenticate(Route route, @NonNull Response response) throws IOException {

        if (user == null || refreshSupplier == null) {
            return null;
        }

        if (responseCount(response) >= 2) {
            return null;
        }

//        if the refresh endpoint itself returns 401 it means the refresh token is no longer valid,
//        trying to refresh again would only cause unbounded recursion
        if (response.request().url().toString().contains("/refresh")) {
            if (onRefreshFailed != null) {
                onRefreshFailed.run();
            }
            return null;
        }

//        login (401/403 on POST /user/log = wrong credentials) and registration (POST /user) are their own
//        auth flows - a failure there must surface to the UI instead of triggering this refresh/re-auth chain
//        (a stale refresh token left in this authenticator would otherwise bounce the user back to the login
//        window through sessionExpired() without any message - see fix_plan 1.4)
        String url = response.request().url().toString();
        if (url.contains("/log") || url.endsWith("/user")) {
            return null;
        }

        synchronized (this) {
            if (responseCount(response) >= 2) {
                return null;
            }

//            snapshot the session epoch before the blocking refresh; if the session changes while the
//            refresh is in flight the tokens must never touch the new session (epoch guard, fix_plan 1.6)
            long epoch = currentEpochSupplier != null ? currentEpochSupplier.getAsLong() : -1;

            try {
//                single-flight refresh shared with the rest of the app - parallel refreshes with the
//                same refresh token are impossible now (they would rotate the token twice and make the
//                server revoke the freshly issued one, see fix_plan 1.6)
                TokenDto refreshedToken = refreshSupplier.get();

                if (currentEpochSupplier != null && currentEpochSupplier.getAsLong() != epoch) {
                    return null;
                }

                user.setAccessToken(refreshedToken.getAccessToken());
                if (refreshedToken.getRefreshToken() != null) {
                    user.setRefreshToken(refreshedToken.getRefreshToken());
                }

                if (onRefreshTokenPersisted != null) {
                    onRefreshTokenPersisted.run();
                }

                if (onTokenRefreshed != null) {
                    onTokenRefreshed.run();
                }

                Request.Builder requestBuilder = response.request().newBuilder();

//                WebSocket handshake (shopping server) and REST calls (sec/recipe servers) both read the token
//                from the Authorization header; the "token" query parameter is only used by the Web client
                requestBuilder.header("Authorization", "Bearer " + refreshedToken.getAccessToken());

                return requestBuilder.build();
            } catch (TokenRefreshRejectedException e) {
//                the refresh endpoint itself responded wth 401/403, which means the refresh token is no
//                longer valid (expired or revoked). There is nothing to retry with, so the user has to log
//                in again - but only if the session is still the one that started this refresh
                if (currentEpochSupplier == null || currentEpochSupplier.getAsLong() == epoch) {
                    if (onRefreshFailed != null) {
                        onRefreshFailed.run();
                    }
                }
                return null;
            } catch (Exception e) {
//                network/other failure - give up on this request; the normal refresh paths
//                (WS reconnect, REST retry, startup) will retry the refresh later
                return null;
            }
        }
    }

    private int responseCount(Response response) {
        int result = 1;
        while ((response = response.priorResponse()) != null) {
            result++;
        }
        return result;
    }
}
