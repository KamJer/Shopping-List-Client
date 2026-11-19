package pl.kamjer.shoppinglist.websocketconnect;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.google.gson.Gson;

import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import lombok.Getter;
import lombok.extern.java.Log;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import pl.kamjer.shoppinglist.BuildConfig;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnClosedAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnConnectChangeAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnFailureAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnMessageAction;
import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnOpenAction;
import pl.kamjer.shoppinglist.websocketconnect.message.Command;
import pl.kamjer.shoppinglist.websocketconnect.message.Header;
import pl.kamjer.shoppinglist.websocketconnect.message.Message;
import pl.kamjer.shoppinglist.websocketconnect.message.SubscribeMessage;

@Getter
@Log
public class WebSocket {

    private static final String NO_SUCH_SUBS_EXCEPTION_MESSAGE = "There is no subscription with such id";
    private static final boolean LOG_MESSAGES = BuildConfig.DEBUG;

    private final Request.Builder request;
    private String baseUrl;
    private final WebSocketConnectorListener webSocketListener;
    private final MutableLiveData<HashMap<String, SubscribeMessage>> subscribeMessagesLiveData;
    private final MutableLiveData<Message> connectedLiveData;
    private final OnMessageHolder onMessageHolder;
    private final Queue<Message> messageQueue = new ConcurrentLinkedQueue<>();

    private volatile okhttp3.WebSocket okHttpWebSocket;

    private OnConnectChangeAction onConnectAction;
    private volatile boolean connected;
    private volatile String sessionId;
    private volatile boolean connecting;
    private boolean observersRegistered;

    private final Observer<HashMap<String, SubscribeMessage>> subscribeMessagesLiveDataObserver = subscriptions -> {
        if (connected) {
            sendSavedSubs(subscriptions);
        }
    };

    private final Observer<Message> connectedLiveDataObserver = openMessage -> {
        connected = openMessage != null;
        connecting = false;
        if (openMessage != null) {
            sessionId = openMessage.getHeaders().get(Header.ID);
            sendSavedSubs(getSubscribeMessageValue());
            sendQueuedMessages();
        } else {
            sessionId = null;
        }
        Optional.ofNullable(onConnectAction).ifPresent(action -> action.action(connected));
    };

    public WebSocket(String baseUrl) {
        this.request = new Request.Builder();
        this.baseUrl = baseUrl;
        this.webSocketListener = new WebSocketConnectorListener();
        this.subscribeMessagesLiveData = new MutableLiveData<>(new HashMap<>());
        this.connectedLiveData = new MutableLiveData<>();
        this.onMessageHolder = new OnMessageHolder(new HashMap<>(), new HashMap<>(), null);

        request.url(baseUrl);
    }

    void sendSavedSubs(Map<String, SubscribeMessage> subscriptions) {
        if (okHttpWebSocket == null) {
            return;
        }
        Iterator<SubscribeMessage> iterator = subscriptions.values().iterator();
        while (iterator.hasNext()) {
            SubscribeMessage subscription = iterator.next();
            if (subscription.isSend() && subscription.isUnsubscribed()) {
                if (LOG_MESSAGES) {
                    log.info("Sending message by websocket connection:\n" +
                            subscription.getUnsubscribeMessage() + "\n");
                }
                okHttpWebSocket.send(subscription.getUnsubscribeMessage());
                iterator.remove();
                getOnMessageHolder().removeOnMessageAction(subscription.getBaseUrl());
            } else if (!subscription.isSend()) {
                if (LOG_MESSAGES) {
                    log.info("Sending message by websocket connection:\n" +
                            subscription.getSubscribeMessage() + "\n");
                }
                okHttpWebSocket.send(subscription.getSubscribeMessage());
                subscription.setSend(true);
                subscription.setUnsubscribed(false);
            }
        }
    }

    private void sendQueuedMessages() {
        Message message;
        while ((message = messageQueue.poll()) != null) {
            sendMessage(message);
        }
    }

    private void sendMessage(Message message) {
        if (LOG_MESSAGES) {
            log.info("Sending message by websocket connection:\n" + message.jsonyfy());
        }
        if (sessionId != null) {
            message.getHeaders().put(Header.ID, sessionId);
        }
        Optional.ofNullable(okHttpWebSocket).ifPresent(webSocket -> webSocket.send(message.jsonyfy()));
    }

    public WebSocket basicWebsocketHeader() {
        request.url(baseUrl)
                .header("Connection", "Upgrade")
                .header("Upgrade", "websocket")
                .header("Sec-WebSocket-Version", "13");
        return this;
    }

    public WebSocket header(String key, String value) {
        request.header(key, value);
        return this;
    }

    public synchronized WebSocket connect(OkHttpClient okHttpClient) {
        if (connected || connecting) {
            return this;
        }
        connecting = true;
        new Handler(Looper.getMainLooper()).post(() -> {
            if (!observersRegistered) {
                subscribeMessagesLiveData.observeForever(subscribeMessagesLiveDataObserver);
                connectedLiveData.observeForever(connectedLiveDataObserver);
                observersRegistered = true;
            }
            webSocketListener.setMessageBroker(new MessageBroker(getSubscribeMessageValue(), connectedLiveData, onMessageHolder));
            webSocketListener.setGson(new Gson());
            okHttpWebSocket = okHttpClient.newWebSocket(request.build(), webSocketListener);
        });
        return this;
    }

    public WebSocket disconnect() {
        connected = false;
        connecting = false;
        sessionId = null;
        okhttp3.WebSocket socket = okHttpWebSocket;
        okHttpWebSocket = null;
        Optional.ofNullable(socket).ifPresent(webSocket -> webSocket.close(1000, "finished"));
        resetSubscriptions();
        connectedLiveData.postValue(null);
        return this;
    }

    private void resetSubscriptions() {
        getSubscribeMessageValue().values().forEach(subscription -> {
            subscription.setSend(false);
            subscription.setUnsubscribed(true);
        });
    }

    public WebSocket onOpen(OnOpenAction action) {
        webSocketListener.setOnOpenAction(action);
        return this;
    }

    public WebSocket onClosed(OnClosedAction action) {
        webSocketListener.setOnClosedAction(action);
        return this;
    }

    public WebSocket onClosing(OnClosedAction action) {
        webSocketListener.setOnClosingAction(action);
        return this;
    }

    public WebSocket onFailure(OnFailureAction action) {
        webSocketListener.setOnFailureAction(action);
        return this;
    }

    public WebSocket onError(OnMessageAction<String> action) {
        getOnMessageHolder().setOnErrorAction(action);
        return this;
    }

    /**
     * Registers a topic with the default Gson instance.
     */
    public WebSocket subscribe(String subscribeUrl, Type type, OnMessageAction<?> onMassageAction) {
        return subscribe(new Gson(), subscribeUrl, type, onMassageAction);
    }

    /**
     * Registers a topic. The given Gson is used for (de)serialization of its messages.
     */
    public WebSocket subscribe(Gson gson, String subscribeUrl, Type type, OnMessageAction<?> onMassageAction, String... parameters) {
        SubscribeMessage subscribeMessage = new SubscribeMessage(subscribeUrl, type, false, false, parameters);
        if (subscribeUrl.length() - subscribeUrl.replace("}", "").length() != parameters.length) {
            throw new IllegalStateException("Wrong number of parameters");
        }
        getOnMessageHolder().addOnMessageAction(subscribeMessage.getBaseUrl(), onMassageAction);
        getOnMessageHolder().putGsonForSubs(subscribeMessage.getBaseUrl(), gson);
        addSubscribeMessagesValue(subscribeMessage);
        return this;
    }

    public WebSocket unsubscribe(String subscribeUrl) {
        Optional.ofNullable(getSubscribeMessageValue().get(subscribeUrl))
                .ifPresentOrElse(
                        subscription -> {
                            subscription.setUnsubscribed(true);
                            subscribeMessagesLiveData.postValue(getSubscribeMessageValue());
                        },
                        () -> {
                            throw new IllegalStateException(NO_SUCH_SUBS_EXCEPTION_MESSAGE);
                        });
        return this;
    }

    public WebSocket send(Gson gson, String dest, Object body, String... parameters) {
        HashMap<Header, String> headers = new HashMap<>();
        headers.put(Header.DEST, dest);
        headers.put(Header.BODY, gson.toJson(body));
        StringBuilder parameterBuilder = new StringBuilder();
        for (String parameter : parameters) {
            parameterBuilder.append(parameter).append(';');
        }
        headers.put(Header.PARA, parameterBuilder.toString());

        Message message = new Message(Command.MESSAGE, headers);
        if (connected && okHttpWebSocket != null) {
            sendMessage(message);
        } else {
            messageQueue.add(message);
        }
        return this;
    }

    public WebSocket updateBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
        request.url(baseUrl);
        return this;
    }

    public WebSocket onConnectAction(OnConnectChangeAction action) {
        onConnectAction = action;
        return this;
    }

    public boolean isConnected() {
        return connected;
    }

    private HashMap<String, SubscribeMessage> getSubscribeMessageValue() {
        return Optional.ofNullable(subscribeMessagesLiveData.getValue()).orElseGet(HashMap::new);
    }

    private void addSubscribeMessagesValue(SubscribeMessage subscribeMessage) {
        HashMap<String, SubscribeMessage> subscriptions = getSubscribeMessageValue();
        subscriptions.put(subscribeMessage.getSubscribeUrl(), subscribeMessage);
        subscribeMessagesLiveData.postValue(subscriptions);
    }
}
