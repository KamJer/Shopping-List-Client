package pl.kamjer.shoppinglist.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Before;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import pl.kamjer.shoppinglist.model.dto.TokenDto;
import pl.kamjer.shoppinglist.model.user.User;
import pl.kamjer.shoppinglist.util.exception.TokenRefreshRejectedException;

/**
 * Unit tests for {@link TokenAuthenticator} - see fix_plan 1.4 (/log + /user excluded from the
 * refresh flow), 1.5 (user == null must never crash) and 1.6 (single-flight via refreshSupplier +
 * epoch guard). Pure JVM: OkHttp Request/Response are plain objects, no server required.
 */
public class TokenAuthenticatorTest {

    private TokenAuthenticator authenticator;
    private User user;
    private AtomicInteger refreshCount;
    private AtomicInteger onRefreshFailedCount;
    private AtomicInteger onRefreshTokenPersistedCount;
    private AtomicInteger onTokenRefreshedCount;
    private AtomicLong epoch;

    private static final String LOGIN_URL = "http://localhost:4443/user/log";
    private static final String REGISTER_URL = "http://localhost:4443/user";
    private static final String REFRESH_URL = "http://localhost:4443/user/refresh";
    private static final String SHOPPING_URL = "http://localhost:5443/shopping";

    @Before
    public void setUp() {
        authenticator = new TokenAuthenticator();
        user = User.builder()
                .userName("kamjer")
                .refreshToken("oldRefresh")
                .build();
        refreshCount = new AtomicInteger();
        onRefreshFailedCount = new AtomicInteger();
        onRefreshTokenPersistedCount = new AtomicInteger();
        onTokenRefreshedCount = new AtomicInteger();
        epoch = new AtomicLong(0);

        authenticator.setUser(user);
        authenticator.setRefreshSupplier(() -> {
            refreshCount.incrementAndGet();
            return TokenDto.builder().refreshToken("newRefresh").accessToken("newAccess").build();
        });
        authenticator.setCurrentEpochSupplier(epoch::get);
        authenticator.setOnRefreshFailed(onRefreshFailedCount::incrementAndGet);
        authenticator.setOnRefreshTokenPersisted(onRefreshTokenPersistedCount::incrementAndGet);
        authenticator.setOnTokenRefreshed(onTokenRefreshedCount::incrementAndGet);
    }

    private static Response buildResponse(String url, int code, Response priorResponse) {
        Request request = new Request.Builder().url(url).build();
        Response.Builder builder = new Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(code == 401 ? "Unauthorized" : "OK");
        if (priorResponse != null) {
            builder.priorResponse(priorResponse);
        }
        return builder.build();
    }

    private static Response buildResponse(String url, int code) {
        return buildResponse(url, code, null);
    }

//    ---- fix_plan 1.4: /log and /user must never trigger the refresh chain ----

    @Test
    public void login401_neverRefreshes_andNeverCallsOnRefreshFailed() throws Exception {
        assertNull(authenticator.authenticate(null, buildResponse(LOGIN_URL, 401)));
        assertEquals(0, refreshCount.get());
        assertEquals(0, onRefreshFailedCount.get());
    }

    @Test
    public void registration401_neverRefreshes_andNeverCallsOnRefreshFailed() throws Exception {
        assertNull(authenticator.authenticate(null, buildResponse(REGISTER_URL, 401)));
        assertEquals(0, refreshCount.get());
        assertEquals(0, onRefreshFailedCount.get());
    }

//    ---- fix_plan 1.4/1.6: /refresh must not recurse ----

    @Test
    public void refreshEndpoint401_returnsNull_callsOnRefreshFailed_butNeverRefreshes() throws Exception {
        assertNull(authenticator.authenticate(null, buildResponse(REFRESH_URL, 401)));
        assertEquals(0, refreshCount.get());
        assertEquals(1, onRefreshFailedCount.get());
    }

//    ---- retry guard (responseChain >= 2) ----

    @Test
    public void retriedResponse_returnsNull_withoutRefreshing() throws Exception {
        Response retried = buildResponse(SHOPPING_URL, 401, buildResponse(SHOPPING_URL, 401));
        assertNull(authenticator.authenticate(null, retried));
        assertEquals(0, refreshCount.get());
    }

//    ---- success path ----

    @Test
    public void successfulRefresh_returnsRetriedRequest_andUpdatesTokens() throws Exception {
        Request retried = authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401));

        assertNotNull(retried);
        assertEquals("Bearer newAccess", retried.header("Authorization"));
        assertEquals("newAccess", user.getAccessToken());
        assertEquals("newRefresh", user.getRefreshToken());
        assertEquals(1, refreshCount.get());
        assertEquals(1, onRefreshTokenPersistedCount.get());
        assertEquals(1, onTokenRefreshedCount.get());
        assertEquals(0, onRefreshFailedCount.get());
    }

    @Test
    public void successfulRefresh_withoutNewRefreshToken_keepsOldRefreshToken() throws Exception {
        authenticator.setRefreshSupplier(() -> {
            refreshCount.incrementAndGet();
            return TokenDto.builder().refreshToken(null).accessToken("newAccess").build();
        });

        Request retried = authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401));

        assertNotNull(retried);
        assertEquals("Bearer newAccess", retried.header("Authorization"));
        assertEquals("newAccess", user.getAccessToken());
        assertEquals("oldRefresh", user.getRefreshToken());
    }

//    ---- rejection path (401/403 on the refresh endpoint itself) ----

    @Test
    public void rejectedRefresh_callsOnRefreshFailed_whenSessionUnchanged() throws Exception {
        authenticator.setRefreshSupplier(() -> {
            refreshCount.incrementAndGet();
            throw new TokenRefreshRejectedException();
        });

        assertNull(authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401)));
        assertEquals(1, refreshCount.get());
        assertEquals(1, onRefreshFailedCount.get());
        assertNull(user.getAccessToken());
        assertEquals("oldRefresh", user.getRefreshToken());
    }

    @Test
    public void rejectedRefresh_doesNotCallOnRefreshFailed_whenSessionChangedMidFlight() throws Exception {
        authenticator.setRefreshSupplier(() -> {
            refreshCount.incrementAndGet();
            epoch.incrementAndGet();
            throw new TokenRefreshRejectedException();
        });

        assertNull(authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401)));
        assertEquals(1, refreshCount.get());
        assertEquals(0, onRefreshFailedCount.get());
    }

//    ---- epoch guard (fix_plan 1.6): a result from a dead session must not touch the new one ----

    @Test
    public void successfulRefresh_epochChangedMidFlight_returnsNull_andKeepsOldTokens() throws Exception {
        authenticator.setRefreshSupplier(() -> {
            refreshCount.incrementAndGet();
            epoch.incrementAndGet();
            return TokenDto.builder().refreshToken("newRefresh").accessToken("newAccess").build();
        });

        assertNull(authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401)));
        assertEquals(1, refreshCount.get());
        assertNull(user.getAccessToken());
        assertEquals("oldRefresh", user.getRefreshToken());
        assertEquals(0, onRefreshTokenPersistedCount.get());
        assertEquals(0, onTokenRefreshedCount.get());
        assertEquals(0, onRefreshFailedCount.get());
    }

//    ---- network/other error: give up on this request, no re-auth kick ----

    @Test
    public void networkError_returnsNull_withoutOnRefreshFailed() throws Exception {
        authenticator.setRefreshSupplier(() -> {
            refreshCount.incrementAndGet();
            throw new RuntimeException("connection lost");
        });

        assertNull(authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401)));
        assertEquals(1, refreshCount.get());
        assertEquals(0, onRefreshFailedCount.get());
    }

//    ---- guards (fix_plan 1.5): no user / no refresh supplier -> never crash, just fail ----

    @Test
    public void noUser_returnsNull_withoutRefreshing() throws Exception {
        authenticator.setUser(null);

        assertNull(authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401)));
        assertEquals(0, refreshCount.get());
        assertEquals(0, onRefreshFailedCount.get());
    }

    @Test
    public void noRefreshSupplier_returnsNull() throws Exception {
        authenticator.setRefreshSupplier(null);

        assertNull(authenticator.authenticate(null, buildResponse(SHOPPING_URL, 401)));
        assertEquals(0, onRefreshFailedCount.get());
    }
}