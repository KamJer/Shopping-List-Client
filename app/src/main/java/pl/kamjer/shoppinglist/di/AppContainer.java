package pl.kamjer.shoppinglist.di;

import android.content.Context;

import androidx.lifecycle.MutableLiveData;

import java.security.InvalidAlgorithmParameterException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;

import pl.kamjer.shoppinglist.repository.SharedRepository;
import pl.kamjer.shoppinglist.repository.ShoppingRepository;
import pl.kamjer.shoppinglist.repository.ShoppingServiceRepository;

/**
 * Manual Dependency-Injection container (fix_plan 2.3 Krok 2 - krotkoterminowy).
 * Single composition root owning the app-wide singletons. The repository statics and
 * the bootstrap code depend on this container instead of each other's statics, which
 * gives tests a single seam to replace real implementations.
 */
public class AppContainer {

    private static volatile AppContainer instance;

    private volatile ShoppingRepository shoppingRepository;
    private volatile ShoppingServiceRepository shoppingServiceRepository;
    private volatile SharedRepository sharedRepository;

    private AppContainer() {
    }

    public static AppContainer getInstance() {
        AppContainer result = instance;
        if (result != null) {
            return result;
        }
        synchronized (AppContainer.class) {
            if (instance == null) {
                instance = new AppContainer();
            }
            return instance;
        }
    }

    /**
     * test seam: lets a test swap the whole container for one wired to test doubles
     */
    public static void setInstanceForTesting(AppContainer appContainer) {
        instance = appContainer;
    }

    public ShoppingRepository getShoppingRepository() {
        ShoppingRepository result = shoppingRepository;
        if (result == null) {
            synchronized (this) {
                if (shoppingRepository == null) {
                    shoppingRepository = new ShoppingRepository(new MutableLiveData<>());
                }
                result = shoppingRepository;
            }
        }
        return result;
    }

    public ShoppingServiceRepository getShoppingServiceRepository() {
        ShoppingServiceRepository result = shoppingServiceRepository;
        if (result == null) {
            synchronized (this) {
                if (shoppingServiceRepository == null) {
                    shoppingServiceRepository = new ShoppingServiceRepository();
                }
                result = shoppingServiceRepository;
            }
        }
        return result;
    }

    public SharedRepository getSharedRepository() {
        SharedRepository result = sharedRepository;
        if (result == null) {
            synchronized (this) {
                if (sharedRepository == null) {
                    sharedRepository = new SharedRepository();
                }
                result = sharedRepository;
            }
        }
        return result;
    }

    /**
     * Bootstraps every repository in dependency order:
     * 1. {@link ShoppingServiceRepository} (server / WebSocket / auth),
     * 2. {@link SharedRepository} (shared preferences),
     * 3. {@link ShoppingRepository} (Room + SQLCipher database).
     *
     * @param appContext application context
     */
    public void initialize(Context appContext) throws InvalidAlgorithmParameterException, NoSuchAlgorithmException, NoSuchProviderException {
        getShoppingServiceRepository().initialize(appContext);
        getSharedRepository().initialize(appContext);
        getShoppingRepository().initialize(appContext, getShoppingServiceRepository());
    }
}