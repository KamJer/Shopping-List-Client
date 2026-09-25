package pl.kamjer.shoppinglist.websocketconnect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.lifecycle.MutableLiveData;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.junit.Test;

import pl.kamjer.shoppinglist.websocketconnect.funcIntarface.OnMessageAction;
import pl.kamjer.shoppinglist.websocketconnect.message.Command;
import pl.kamjer.shoppinglist.websocketconnect.message.Header;
import pl.kamjer.shoppinglist.websocketconnect.message.Message;
import pl.kamjer.shoppinglist.websocketconnect.message.SubscribeMessage;

public class MessageBrokerTest {

    private static class TestPayload {
        String name;
    }

    private MessageBroker brokerWithSubscription(String dest, List<Object> received) {
        HashMap<String, SubscribeMessage> subscribeMessages = new HashMap<>();
        HashMap<String, Gson> gsons = new HashMap<>();
        HashMap<String, OnMessageAction<?>> actions = new HashMap<>();
        gsons.put(dest, new Gson());
        actions.put(dest, new OnMessageAction<TestPayload>() {
            @Override
            public void action(okhttp3.WebSocket webSocket, TestPayload object) {
                received.add(object);
            }
        });
        subscribeMessages.put(dest, new SubscribeMessage(dest, TestPayload.class, true, false));
        OnMessageHolder holder = new OnMessageHolder(gsons, actions, null);
        return new MessageBroker(subscribeMessages, new MutableLiveData<>(), holder);
    }

    @Test
    public void messageForUnknownDestinationDoesNotThrowOrDeliver() {
        List<Object> received = new ArrayList<>();
        MessageBroker broker = brokerWithSubscription("/known", received);
        HashMap<Header, String> headers = new HashMap<>();
        headers.put(Header.DEST, "/unknown");
        headers.put(Header.BODY, "{\"name\":\"apples\"}");

        broker.directMessage(null, new Message(Command.MESSAGE, headers));

        assertTrue(received.isEmpty());
    }

    @Test
    public void messageForSubscribedDestinationInvokesActionWithParsedBody() {
        List<Object> received = new ArrayList<>();
        MessageBroker broker = brokerWithSubscription("/known", received);
        HashMap<Header, String> headers = new HashMap<>();
        headers.put(Header.DEST, "/known");
        headers.put(Header.BODY, "{\"name\":\"apples\"}");

        broker.directMessage(null, new Message(Command.MESSAGE, headers));

        assertEquals(1, received.size());
        TestPayload payload = (TestPayload) received.get(0);
        assertEquals("apples", payload.name);
    }

    @Test
    public void errorWithNullSubscriptionsDoesNotThrow() {
        MessageBroker broker = new MessageBroker(null, new MutableLiveData<>(), new OnMessageHolder(new HashMap<>(), new HashMap<>(), null));
        HashMap<Header, String> headers = new HashMap<>();
        headers.put(Header.BODY, "some error");

        broker.directMessage(null, new Message(Command.ERROR, headers));
    }
}