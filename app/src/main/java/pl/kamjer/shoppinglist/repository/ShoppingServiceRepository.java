package pl.kamjer.shoppinglist.repository;

import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.java.Log;
import okhttp3.OkHttpClient;
import pl.kamjer.shoppinglist.BuildConfig;
import pl.kamjer.shoppinglist.R;
import pl.kamjer.shoppinglist.activity.logindialog.LoginDialogForcedLogin;
import pl.kamjer.shoppinglist.di.AppContainer;
import pl.kamjer.shoppinglist.gsonconverter.LocalDateTimeDeserializer;
import pl.kamjer.shoppinglist.gsonconverter.LocalDateTimeSerializer;
import pl.kamjer.shoppinglist.model.dto.AllDto;
import pl.kamjer.shoppinglist.model.dto.AmountTypeDto;
import pl.kamjer.shoppinglist.model.dto.CategoryDto;
import pl.kamjer.shoppinglist.model.dto.ExceptionDto;
import pl.kamjer.shoppinglist.model.dto.RecipeDto;
import pl.kamjer.shoppinglist.model.dto.ShoppingItemDto;
import pl.kamjer.shoppinglist.model.dto.TokenDto;
import pl.kamjer.shoppinglist.model.user.User;
import pl.kamjer.shoppinglist.repository.SharedRepository;
import pl.kamjer.shoppinglist.repository.ShoppingRepository;
import pl.kamjer.shoppinglist.service.JwtTokenInterceptor;
import pl.kamjer.shoppinglist.service.SSLUtil;
import pl.kamjer.shoppinglist.service.TokenAuthenticator;
import pl.kamjer.shoppinglist.service.service.RecipeService;
import pl.kamjer.shoppinglist.service.service.UserService;
import pl.kamjer.shoppinglist.service.service.UtilService;
import pl.kamjer.shoppinglist.util.NetworkReceiver;
import pl.kamjer.shoppinglist.util.ServiceUtil;
import pl.kamjer.shoppinglist.util.exception.TokenRefreshRejectedException;
import pl.kamjer.shoppinglist.util.funcinterface.OnConnectAction;
import pl.kamjer.shoppinglist.websocketconnect.WebSocket;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnConnectChangeAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnFailureAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnMessageAction;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import retrofit2.converter.scalars.ScalarsConverterFactory;

@Log
public class ShoppingServiceRepository {

    public static final int PAGE_SIZE = 10;
    public static final String CONNECTION_FAILED_MESSAGE = "Connection failed: Http code:";

    private String shoppingListDomain;
    private String userDomain;
    private String recipeDomain;

    private final static String BASE_URL = BuildConfig.HTTP_BASE_URL;
    private final static String WEBSOCKET_BASE_URL = BuildConfig.WEBSOCKET_BASE_URL;

    private UserService userService;
    private UtilService utilService;
    @Getter
    private RecipeService recipeService;

    @Getter
    private WebSocket webSocket;

    @Setter
    private OnMessageAction<AllDto> onMessageActionSynchronize;
    @Setter
    private OnMessageAction<String> onMessageActionPip;
    @Setter
    private OnMessageAction<AmountTypeDto> onMessageActionAddAmountType;
    @Setter
    private OnMessageAction<AmountTypeDto> onMessageActionUpdateAmountType;
    @Setter
    private OnMessageAction<AmountTypeDto> onMessageActionDeleteAmountType;
    @Setter
    private OnMessageAction<CategoryDto> onMessageActionAddCategory;
    @Setter
    private OnMessageAction<CategoryDto> onMessageActionUpdateCategory;
    @Setter
    private OnMessageAction<CategoryDto> onMessageActionDeleteCategory;
    @Setter
    private OnMessageAction<ShoppingItemDto> onMessageActionAddShoppingItem;
    @Setter
    private OnMessageAction<ShoppingItemDto> onMessageActionUpdateShoppingItem;
    @Setter
    private OnMessageAction<ShoppingItemDto> onMessageActionDeleteShoppingItem;
    @Setter
    private OnMessageAction<String> onErrorAction;
    @Setter
    private OnFailureAction onFailureAction;

    private final List<OnConnectChangeAction> onConnectChangeAction = new ArrayList<>();

    private TokenAuthenticator tokenAuthenticator = new TokenAuthenticator();

//    single-flight /user/refresh: at most one refresh request may be in flight at a time,
//    so a token rotation can never be triggered in parallel (see fix_plan 1.6)
    private final Object refreshLock = new Object();
    private CompletableFuture<RefreshOutcome> inFlightRefresh;
    private long sessionEpoch = 0;
    private boolean sessionExpiredHandled = false;

    @Getter
    @Setter
    private boolean initializedWithUser;

    private User user;
    private Context appContext;

    private OkHttpClient okHttpClientShopping;
    private OkHttpClient okHttpClientRecipe;

//    currently registered NetworkCallback for connectivity watching - must be unregistered on
//    session teardown and re-registration, otherwise callbacks accumulate and leak (fix_plan 1.3)
    private ConnectivityManager.NetworkCallback registeredNetworkCallback;

    private Gson gson;

    /**
     * Result of a /user/refresh call, shared by every refresh path in the app
     * (startup, WS reconnect, REST retry, OkHttp Authenticator).
     */
    public static class RefreshOutcome {

        public final TokenDto token;
        public final boolean rejected;
        public final int code;
        public final String message;
        public final Throwable error;

        private RefreshOutcome(TokenDto token, boolean rejected, int code, String message, Throwable error) {
            this.token = token;
            this.rejected = rejected;
            this.code = code;
            this.message = message;
            this.error = error;
        }

        public static RefreshOutcome success(TokenDto token) {
            return new RefreshOutcome(token, false, 200, null, null);
        }

        public static RefreshOutcome rejected(int code, String message) {
            return new RefreshOutcome(null, true, code, message, null);
        }

        public static RefreshOutcome httpError(int code, String message) {
            return new RefreshOutcome(null, false, code, message, null);
        }

        public static RefreshOutcome networkError(Throwable error) {
            return new RefreshOutcome(null, false, 0, null, error);
        }
    }

    public static ShoppingServiceRepository getShoppingServiceRepository() {
        return AppContainer.getInstance().getShoppingServiceRepository();
    }

    public void initialize() {
        shoppingListDomain = BuildConfig.SHOPPING_URL;
        userDomain = BuildConfig.USER_URL;
        recipeDomain = BuildConfig.RECIPE_URL;

        Gson gson = new GsonBuilder()
                .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeSerializer())
                .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeDeserializer())
                .create();
        OkHttpClient okHttpClientUser = createClientWithOutUser();
        Retrofit retrofit = new Retrofit.Builder()
                .baseUrl(BASE_URL + userDomain)
                .client(okHttpClientUser)
                .addConverterFactory(ScalarsConverterFactory.create())
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build();
        userService = retrofit.create(UserService.class);
        initializedWithUser = false;
        resetSessionState();
    }

    public void initialize(Context appContext) {
        this.appContext = appContext;
        initialize();
    }

    /**
     * Invalidates every refresh result still in flight and re-arms the session-expiry handler.
     * Trusted at initialization and at every re-login: an ongoing refresh belongs to the
     * previous session and must not write tokens into the new one (epoch guard, see fix_plan 1.6).
     */
    private void resetSessionState() {
        synchronized (refreshLock) {
            sessionEpoch++;
            sessionExpiredHandled = false;
        }
    }

    public void reInitializeWithUser(User user) {
        this.user = user;
        gson = new GsonBuilder()
                .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeSerializer())
                .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeDeserializer())
                .create();
        okHttpClientShopping = createClient(user);
        OkHttpClient okHttpClientUser = createClient(user);
        okHttpClientRecipe = createClient(user);

        Retrofit retrofitUser = new Retrofit.Builder()
                .baseUrl(BASE_URL + userDomain)
                .client(okHttpClientUser)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build();
        Retrofit retrofitShoppingList = new Retrofit.Builder()
                .baseUrl(BASE_URL + shoppingListDomain)
                .client(okHttpClientShopping)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build();
        Retrofit retrofitRecipe = new Retrofit.Builder()
                .baseUrl(BASE_URL + recipeDomain)
                .client(okHttpClientRecipe)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build();
        userService = retrofitUser.create(UserService.class);
        utilService = retrofitShoppingList.create(UtilService.class);
        recipeService = retrofitRecipe.create(RecipeService.class);
        tokenAuthenticator.setUser(user);
        tokenAuthenticator.setRefreshSupplier(this::refreshTokensBlocking);
        tokenAuthenticator.setCurrentEpochSupplier(this::captureEpoch);
        tokenAuthenticator.setOnRefreshTokenPersisted(() -> ShoppingRepository.getShoppingRepository().updateRefreshToken(user));
        tokenAuthenticator.setOnRefreshFailed(this::sessionExpired);
        initializedWithUser = true;
        resetSessionState();
    }

    public void initializeWebSocket(Context appContext, User user) {
        this.appContext = appContext;
        webSocket = new WebSocket(WEBSOCKET_BASE_URL + shoppingListDomain + "/ws")
                .basicWebsocketHeader()
                .onConnectAction((connected) -> onConnectChangeAction.forEach(onConnectChangeAction1 -> onConnectChangeAction1.action(connected)))
                .onFailure((webSocket1, t, response) -> {
                    if (response != null && (response.code() == 401 || response.code() == 403)) {
                        refreshAndReconnect();
                    } else if (onFailureAction != null) {
                        onFailureAction.action(webSocket1, t, response);
                    }
                })
                .onError((webSocket1, errorMessage) -> onErrorAction.action(webSocket1, errorMessage))
//                registering util endpoints
                .subscribe(gson, "/synchronizeData", AllDto.class, onMessageActionSynchronize)
                .subscribe(gson, "/{userName}/pip", String.class, onMessageActionPip, user.getUserName())
//                registering amount type endpoints
                .subscribe(gson, "/{userName}/putAmountType", AmountTypeDto.class, onMessageActionAddAmountType, user.getUserName())
                .subscribe(gson, "/{userName}/postAmountType", AmountTypeDto.class, onMessageActionUpdateAmountType, user.getUserName())
                .subscribe(gson, "/{userName}/deleteAmountType", AmountTypeDto.class, onMessageActionDeleteAmountType, user.getUserName())
//                registering category endpoints
                .subscribe(gson, "/{userName}/putCategory", CategoryDto.class, onMessageActionAddCategory, user.getUserName())
                .subscribe(gson, "/{userName}/postCategory", CategoryDto.class, onMessageActionUpdateCategory, user.getUserName())
                .subscribe(gson, "/{userName}/deleteCategory", CategoryDto.class, onMessageActionDeleteCategory, user.getUserName())
//                registering shopping item endpoints
                .subscribe(gson, "/{userName}/putShoppingItem", ShoppingItemDto.class, onMessageActionAddShoppingItem, user.getUserName())
                .subscribe(gson, "/{userName}/postShoppingItem", ShoppingItemDto.class, onMessageActionUpdateShoppingItem, user.getUserName())
                .subscribe(gson, "/{userName}/deleteShoppingItem", ShoppingItemDto.class, onMessageActionDeleteShoppingItem, user.getUserName());
        NetworkReceiver.unregister(appContext, registeredNetworkCallback);
        registeredNetworkCallback = NetworkReceiver.register(appContext,
                network -> {
                    log.info("connected");
                    webSocket.connect(okHttpClientShopping);
                },
                network -> {
                    log.info("lost");
                    webSocket.disconnect();
                });
    }

    public boolean isConnected() {
        if (webSocket == null) {
            return false;
        }
        return webSocket.isConnected();
    }

    public void disconnect() {
        if (webSocket == null) {
            return;
        }
        webSocket.disconnect();
    }

    /**
     * Drops all in-memory state belonging to the currently active user after an explicit logout
     * from the saved-account list. Unlike {@link #sessionExpired()} this does NOT delete the Room
     * row, show a toast or navigate away - the caller owns those decisions.
     */
    public void clearActiveSession() {
        synchronized (refreshLock) {
            // invalidate in-flight refreshes and suppress their sessionExpired() callbacks
            sessionEpoch++;
            sessionExpiredHandled = true;
        }
        user = null;
        tokenAuthenticator.setUser(null);
        disconnect();
        if (appContext != null) {
            NetworkReceiver.unregister(appContext, registeredNetworkCallback);
            registeredNetworkCallback = null;
        }
    }

    public void reconnectWebsocket() {
        if (webSocket != null) {
            webSocket.connect(okHttpClientShopping);
        }
    }

    private void reconnectWebsocketWithNewToken() {
        if (webSocket != null) {
            webSocket.disconnect();
            webSocket.updateBaseUrl(WEBSOCKET_BASE_URL + shoppingListDomain + "/ws");
            webSocket.basicWebsocketHeader();
            webSocket.connect(okHttpClientShopping);
        }
    }

    public void refreshAndReconnect() {
        if (user == null) {
            return;
        }
        long epoch = captureEpoch();
        refreshTokens().whenComplete((outcome, ignored) -> {
//            a session change (logout/sessionExpired/re-login) while the refresh was in flight
//            invalidates the result - never write tokens into a different session (epoch guard)
            if (captureEpoch() != epoch || user == null) {
                return;
            }
            if (outcome.token != null) {
                applyRefreshedTokens(outcome.token);
                reconnectWebsocketWithNewToken();
            } else if (outcome.rejected) {
                sessionExpired();
            } else {
                log.warning("Token refresh failed: " + (outcome.error != null ? outcome.error : "http " + outcome.code));
            }
        });
    }

    public void sessionExpired() {
        synchronized (refreshLock) {
//            idempotent: several refresh paths may observe the same 401/403 - the user must be kicked
//            to the login window once, not N times (see fix_plan 1.6)
            if (sessionExpiredHandled) {
                return;
            }
            sessionExpiredHandled = true;
//            bump the epoch so that refresh results still in flight are dropped instead of being
//            written into the dead session (epoch guard, see fix_plan 1.6)
            sessionEpoch++;
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            if (appContext != null) {
//                the user must never be kicked back to the login window in silence - show why it happened
//                (see fix_plan 1.4)
                Toast.makeText(appContext, appContext.getString(R.string.session_expired_message), Toast.LENGTH_LONG).show();
            }
            if (user != null) {
                ShoppingRepository.getShoppingRepository().setLoggedUser(null);
                ShoppingRepository.getShoppingRepository().deleteUser(user);
                user = null;
            }
//            drop the stale tokens held by the authenticator so that a later 401 (e.g. from the login flow)
//            cannot trigger a refresh with an already-invalid refresh token
            tokenAuthenticator.setUser(null);
            SharedRepository.getSharedRepository().deleteUser();
            disconnect();
//            stop watching connectivity for the dead session - the next login registers a fresh callback
            NetworkReceiver.unregister(appContext, registeredNetworkCallback);
            registeredNetworkCallback = null;
            if (appContext != null) {
                Intent loginDialogIntent = new Intent(appContext, LoginDialogForcedLogin.class);
                loginDialogIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                appContext.startActivity(loginDialogIntent);
            }
        });
    }

    private void ifDisconnectedConnect() {
        if (!isConnected()) {
            reconnectWebsocket();
        }
    }

    public void websocketSynchronize(AllDto allDto, User user) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/synchronizeData", allDto, user.getUserName());
    }

    public void websocketPutAmountType(AmountTypeDto amountTypeDto, User user) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/putAmountType", amountTypeDto, user.getUserName());
    }

    public void websocketPostAmountType(AmountTypeDto amountTypeDto, User user) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/postAmountType", amountTypeDto, user.getUserName());
    }

    public void websocketDeleteAmountType(AmountTypeDto amountTypeDto, User user) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/deleteAmountType", amountTypeDto, user.getUserName());
    }

    public void websocketPutCategory(CategoryDto categoryDto, User user) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/putCategory", categoryDto, user.getUserName());
    }

    public void websocketPostCategory(CategoryDto categoryDto, User userValue) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/postCategory", categoryDto, userValue.getUserName());
    }

    public void websocketDeleteCategory(CategoryDto categoryDto, User userValue) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/deleteCategory", categoryDto, userValue.getUserName());
    }

    public void websocketPutShoppingItem(ShoppingItemDto shoppingItemDto, User user) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/putShoppingItem", shoppingItemDto, user.getUserName());
    }

    public void websocketPostShoppingItem(ShoppingItemDto shoppingItemDto, User userValue) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/postShoppingItem", shoppingItemDto, userValue.getUserName());
    }

    public void websocketDeleteShoppingItem(ShoppingItemDto shoppingItemDto, User userValue) {
        ifDisconnectedConnect();
        webSocket.send(gson, "/{userName}/deleteShoppingItem", shoppingItemDto, userValue.getUserName());
    }

    private OkHttpClient createClientWithOutUser() {
        OkHttpClient.Builder okHttpClientBuilder = SSLUtil.getSSLContext();
        return okHttpClientBuilder.build();
    }

    private OkHttpClient createClient(User user) {
        OkHttpClient.Builder okHttpClientBuilder = SSLUtil.getSSLContext();
        okHttpClientBuilder.addInterceptor(new JwtTokenInterceptor(user));
        okHttpClientBuilder.authenticator(tokenAuthenticator);
        return okHttpClientBuilder.build();
    }

    public void insertUser(User user, Callback<LocalDateTime> callback) {
        Call<LocalDateTime> call = userService.postUser(ServiceUtil.userToUserDto(user));
        call.enqueue(callback);
    }

    public void synchronizeData(AllDto allDto, Callback<AllDto> callback) {
        Call<AllDto> call = utilService.synchronizeData(allDto);
        call.enqueue(callback);
    }

    public void sendLog(ExceptionDto e, OnConnectAction action) {
        Call<Void> call = utilService.sendLog(e);
        call.enqueue(new Callback<>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                action.action();
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                action.action();
            }
        });
    }

    public void addOnConnectionChangedAction(OnConnectChangeAction action) {
        onConnectChangeAction.add(action);
    }

    public void loginUser(User user, Callback<TokenDto> callback) {
        Call<TokenDto> call = userService.loginUser(ServiceUtil.userToUserDto(user));
        call.enqueue(callback);
    }

    /**
     * Best-effort server-side logout for a saved user. The auth service reads the refresh token
     * only from the {@code refreshToken} cookie, while Android keeps it in Room and has no
     * CookieJar, so the cookie is set explicitly. The outcome is deliberately ignored: the caller
     * removes the account locally regardless of network success ("fire and forget").
     */
    public void logoutUser(User user) {
        if (userService == null || user.getRefreshToken() == null || user.getRefreshToken().isEmpty()) {
            return;
        }
        String cookie = "refreshToken=" + user.getRefreshToken();
        userService.logoutUser(cookie).enqueue(new Callback<>() {
            @Override
            public void onResponse(@NonNull Call<Boolean> call, @NonNull Response<Boolean> response) {
                // Intentionally ignored - local removal must not depend on the server response.
            }

            @Override
            public void onFailure(@NonNull Call<Boolean> call, @NonNull Throwable t) {
                // Intentionally ignored - the refresh token is deleted from the device anyway.
            }
        });
    }

    /**
     * Current session generation. Any refresh started when {@code captureEpoch()} returned N
     * must verify the epoch is still N before applying its result; otherwise the tokens belong
     * to a session that is already gone (epoch guard, see fix_plan 1.6).
     */
    public long captureEpoch() {
        synchronized (refreshLock) {
            return sessionEpoch;
        }
    }

    /**
     * Single-flight /user/refresh. All refresh paths (startup, WS reconnect, REST retry, OkHttp
     * Authenticator) share one in-flight future, so the refresh token is never used in parallel -
     * a parallel second refresh would 401 (token already rotated) and make the server revoke the
     * freshly issued token (see fix_plan 1.6).
     */
    public CompletableFuture<RefreshOutcome> refreshTokens() {
        CompletableFuture<RefreshOutcome> toAwait;
        synchronized (refreshLock) {
            if (inFlightRefresh != null) {
                return inFlightRefresh;
            }
            toAwait = new CompletableFuture<>();
            inFlightRefresh = toAwait;
        }
        userService.refreshUser().enqueue(new Callback<>() {
            @Override
            public void onResponse(@NonNull Call<TokenDto> call, @NonNull Response<TokenDto> response) {
                RefreshOutcome outcome;
                if (response.isSuccessful() && response.body() != null) {
                    outcome = RefreshOutcome.success(response.body());
                } else if (response.code() == 401 || response.code() == 403) {
                    outcome = RefreshOutcome.rejected(response.code(), response.message());
                } else {
                    outcome = RefreshOutcome.httpError(response.code(), response.message());
                }
                toAwait.complete(outcome);
                clearInFlightRefresh(toAwait);
            }

            @Override
            public void onFailure(@NonNull Call<TokenDto> call, @NonNull Throwable t) {
                toAwait.complete(RefreshOutcome.networkError(t));
                clearInFlightRefresh(toAwait);
            }
        });
        return toAwait;
    }

    private void clearInFlightRefresh(CompletableFuture<RefreshOutcome> future) {
        synchronized (refreshLock) {
            if (inFlightRefresh == future) {
                inFlightRefresh = null;
            }
        }
    }

    /**
     * Blocking variant used by the OkHttp Authenticator (runs on OkHttp's callback thread).
     * Throws {@link TokenRefreshRejectedException} when the refresh token itself was rejected,
     * so the authenticator fails the request instead of retrying with it again.
     */
    private TokenDto refreshTokensBlocking() {
        RefreshOutcome outcome;
        try {
            outcome = refreshTokens().get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e);
        }
        if (outcome.token != null) {
            return outcome.token;
        }
        if (outcome.rejected) {
            throw new TokenRefreshRejectedException();
        }
        throw new RuntimeException(outcome.error != null
                ? outcome.error
                : new IOException("Token refresh failed, http code " + outcome.code));
    }

    private void applyRefreshedTokens(TokenDto token) {
        if (user == null) {
            return;
        }
        if (token.getAccessToken() != null) {
            user.setAccessToken(token.getAccessToken());
        }
        if (token.getRefreshToken() != null) {
            user.setRefreshToken(token.getRefreshToken());
        }
        ShoppingRepository.getShoppingRepository().updateRefreshToken(user);
    }

    public void insertRecipe(RecipeDto recipeDto, Callback<RecipeDto> callback) {
        Call<RecipeDto> call = recipeService.putRecipe(recipeDto);
        enqueueWithRefreshRetry(call, callback);
    }

    public void updateRecipe(RecipeDto recipeDto, Callback<Boolean> callback) {
        Call<Boolean> call = recipeService.postRecipe(recipeDto);
        enqueueWithRefreshRetry(call, callback);
    }

    public void deleteRecipe(Long id, Callback<Boolean> callback) {
        Call<Boolean> call = recipeService.deleteRecipe(id);
        enqueueWithRefreshRetry(call, callback);
    }

//    If the recipe server responds with 401/403 it usually means the access token has expired and the request
//    has not been retried by the Authenticator (OkHttp only reacts to 401, and the recipe server returns 403
//    for unauthenticated requests). Refresh the tokens and retry the call once.
    private <T> void enqueueWithRefreshRetry(Call<T> call, Callback<T> callback) {
        call.enqueue(new Callback<>() {
            private boolean retried = false;

            @Override
            public void onResponse(@NonNull Call<T> c, @NonNull Response<T> response) {
                if ((response.code() == 401 || response.code() == 403) && !retried) {
                    retried = true;
                    refreshAndRetry(c.clone(), callback, response);
                } else {
                    callback.onResponse(c, response);
                }
            }

            @Override
            public void onFailure(@NonNull Call<T> c, @NonNull Throwable t) {
                callback.onFailure(c, t);
            }
        });
    }

    private <T> void refreshAndRetry(Call<T> call, Callback<T> callback, Response<T> originalResponse) {
        if (user == null) {
            return;
        }
        long epoch = captureEpoch();
        refreshTokens().whenComplete((outcome, ignored) -> {
            if (captureEpoch() != epoch || user == null) {
                return;
            }
            if (outcome.token != null) {
                applyRefreshedTokens(outcome.token);
                call.enqueue(callback);
            } else if (outcome.rejected) {
                sessionExpired();
            } else if (outcome.error != null) {
                callback.onFailure(call, outcome.error);
            } else {
                callback.onResponse(call, originalResponse);
            }
        });
    }

    public void getAllTags(Callback<Set<String>> callback) {
        Call<Set<String>> call = recipeService.getAllTags();
        call.enqueue(callback);
    }
}


