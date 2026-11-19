package pl.kamjer.shoppinglist.util.loadManager;

import android.content.Context;

import pl.kamjer.shoppinglist.model.user.User;
import pl.kamjer.shoppinglist.repository.ShoppingRepository;
import pl.kamjer.shoppinglist.repository.ShoppingServiceRepository;
import pl.kamjer.shoppinglist.util.ServiceUtil;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnFailureAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnMessageAction;

/**
 * Uruchamia sesję WebSocket w jednym miejscu - przy starcie aplikacji i po zalogowaniu.
 * Rejestruje obsługę wiadomości, otwiera połączenie i wysyła pierwszą synchronizację.
 */
public final class WebSocketSessionStarter {

    private WebSocketSessionStarter() {
    }

    public static void start(Context appContext, User user,
                             OnMessageAction<String> onErrorAction,
                             OnFailureAction onFailureAction) {
        ShoppingServiceRepository serviceRepository = ShoppingServiceRepository.getShoppingServiceRepository();
        new ServerMessageCoordinator(ShoppingRepository.getShoppingRepository(), serviceRepository)
                .register(user, onErrorAction, onFailureAction);
        serviceRepository.initializeWebSocket(appContext, user);
        ShoppingRepository.getShoppingRepository().getAllDataAndAct(user, (amountTypes, categories, shoppingItems) ->
                serviceRepository.websocketSynchronize(
                        ServiceUtil.collectEntitiyToAllDto(user, amountTypes, categories, shoppingItems), user));
    }
}
