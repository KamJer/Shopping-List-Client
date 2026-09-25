package pl.kamjer.shoppinglist.viewmodel;

import android.content.Context;

import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.viewmodel.ViewModelInitializer;

import java.io.IOException;
import java.security.InvalidAlgorithmParameterException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;

import lombok.extern.java.Log;
import pl.kamjer.shoppinglist.R;
import pl.kamjer.shoppinglist.di.AppContainer;
import pl.kamjer.shoppinglist.model.dto.TokenDto;
import pl.kamjer.shoppinglist.model.user.User;
import pl.kamjer.shoppinglist.repository.SharedRepository;
import pl.kamjer.shoppinglist.repository.ShoppingRepository;
import pl.kamjer.shoppinglist.repository.ShoppingServiceRepository;
import pl.kamjer.shoppinglist.util.exception.handler.ShoppingListExceptionHandler;
import pl.kamjer.shoppinglist.util.loadManager.ServerMessageCoordinator;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnFailureAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnMessageAction;
import retrofit2.Callback;
import retrofit2.Response;

@Log
public class InitializerViewModel extends CustomViewModel {

    /**
     * MutableLiveData that holds the initialization progress label text
     * Used to communicate the current initialization step to the UI
     */
    private final MutableLiveData<String> initializerLabelLiveData;

    /**
     * Constructor for InitializerViewModel
     * @param shoppingRepository Repository for shopping data operations
     * @param shoppingServiceRepository Repository for shopping service operations
     * @param sharedRepository Repository for shared preferences and application data
     * @param initializerLabelLiveData MutableLiveData to track initialization progress
     */
    public InitializerViewModel(ShoppingRepository shoppingRepository,
                                ShoppingServiceRepository shoppingServiceRepository,
                                SharedRepository sharedRepository,
                                MutableLiveData<String> initializerLabelLiveData) {
        super(shoppingRepository, shoppingServiceRepository, sharedRepository);
        this.initializerLabelLiveData = initializerLabelLiveData;
    }

    /**
     * ViewModel initializer that creates a new instance of InitializerViewModel
     * with proper dependencies using singleton repositories
     */
    public static final ViewModelInitializer<InitializerViewModel> initializer =
            new ViewModelInitializer<>(InitializerViewModel.class,
                    creationExtras -> new InitializerViewModel(ShoppingRepository.getShoppingRepository(),
                            ShoppingServiceRepository.getShoppingServiceRepository(),
                            SharedRepository.getSharedRepository(),
                            new MutableLiveData<>()));

    /**
     * Initializes the application components in the correct order
     * @param appContext Application context for initialization
     * @throws InvalidAlgorithmParameterException if cryptographic algorithm parameter is invalid
     * @throws NoSuchAlgorithmException if cryptographic algorithm is not available
     * @throws NoSuchProviderException if cryptographic provider is not available
     */
    public boolean initialize(Context appContext) throws InvalidAlgorithmParameterException, NoSuchAlgorithmException, NoSuchProviderException {
        // Set up global exception handler for uncaught exceptions
        Thread.setDefaultUncaughtExceptionHandler(new ShoppingListExceptionHandler(
                appContext,
                AppContainer.getInstance().getShoppingServiceRepository()));

        // Set initialization progress label to connection initialization
        setInitializerLabelLiveDataValue(appContext.getString(R.string.initializing_connection_to_server_label));

        // Set initialization progress label to inner files initialization
        setInitializerLabelLiveDataValue(appContext.getString(R.string.initializing_inner_files_label));

        // Set initialization progress label to database initialization
        setInitializerLabelLiveDataValue(appContext.getString(R.string.initializing_database_label));

//        single composition root wires every repository in dependency order (fix_plan 2.3 Krok 2)
        AppContainer.getInstance().initialize(appContext);

        return shoppingRepository.isKeyWasReset();
    }

    /**
     * Adds an observer to the user live data to monitor user changes
     * @param observer Observer that will be notified when user data changes
     */
    public void setUserLiveDataObserver(Observer<User> observer) {
        userLiveData.observeForever(observer);
        userLiveData.postValue(userLiveData.getValue());
    }

    /**
     * Updates the initialization progress label value
     * @param value The new progress label text to display
     */
    public void setInitializerLabelLiveDataValue(String value) {
        initializerLabelLiveData.postValue(value);
    }

    /**
     * Adds an observer to the initialization progress label live data
     * @param owner Lifecycle owner that will observe the progress updates
     * @param observer Observer that will be notified when progress changes
     */
    public void setInitializerLabelLiveDataObserver(LifecycleOwner owner, Observer<String> observer) {
        initializerLabelLiveData.observe(owner, observer);
    }

    /**
     * Logs the user off by clearing the logged user and deleting the user data
     * @param user The user to log off
     */
    public void logUserOff(User user) {
        shoppingRepository.setLoggedUser(null);
        shoppingRepository.deleteUser(user);
    }

    /**
     * Initializes WebSocket message handling for the specified user
     * @param user The user for whom to register WebSocket message handling
     * @param onErrorAction Action to perform when an error occurs during message handling
     * @param failure Action to perform when a failure occurs during connection
     */
    public void initializeOnMessageAction(User user,
                                          OnMessageAction<String> onErrorAction,
                                          OnFailureAction failure) {
        ServerMessageCoordinator serverMessageCoordinator = new ServerMessageCoordinator(shoppingRepository, shoppingServiceRepository);
        serverMessageCoordinator.register(user, onErrorAction, failure);
    }

    /**
     * Disconnects the WebSocket connection
     */
    public void websocketDisconnect() {
        shoppingServiceRepository.disconnect();
    }

    /**
     * Checks if a user's credentials are correct by making a network call to the server.
     * The result is returned through the callback.
     *
     * @param user     The user whose credentials need to be verified
     * @param callback The callback to receive the result
     */
    public void loginUser(User user, Callback<TokenDto> callback) {
        shoppingServiceRepository.loginUser(user, callback);
    }

    /**
     * Refreshes the tokens through the repository's single-flight refresh and translates the
     * outcome back into the {@link Callback} contract expected by the initializer.
     */
    public void refreshUser(Callback<TokenDto> callback) {
        long epoch = shoppingServiceRepository.captureEpoch();
        shoppingServiceRepository.refreshTokens().whenComplete((outcome, ignored) -> {
//            a session change while the refresh was in flight invalidates the result (epoch guard,
//            see fix_plan 1.6) - the outcome belongs to a session that is already gone
            if (shoppingServiceRepository.captureEpoch() != epoch) {
                return;
            }
            if (outcome.token != null) {
                callback.onResponse(null, Response.success(outcome.token));
            } else if (outcome.rejected) {
                callback.onResponse(null, Response.error(outcome.code, null));
            } else if (outcome.error != null) {
                callback.onFailure(null, outcome.error);
            } else {
                callback.onFailure(null, new IOException("Token refresh failed, http code " + outcome.code));
            }
        });
    }

    /**
     * Inserts a user into both shared preferences and the local database.
     * This method should be called after successfully logging user on the server.
     *
     * @param user The user to be inserted locally
     */
    public void insertUser(User user) {
        sharedRepository.insertUser(user);
        shoppingRepository.insertUser(user);
    }

    public void updateRefreshToken(User user) {
        shoppingRepository.updateRefreshToken(user);
    }

    public void initializeWebsocketConnection(Context context, User user) {
        shoppingServiceRepository.initializeWebSocket(context, user);
    }
}
