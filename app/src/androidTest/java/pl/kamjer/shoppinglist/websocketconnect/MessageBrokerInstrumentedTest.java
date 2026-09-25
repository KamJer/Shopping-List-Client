package pl.kamjer.shoppinglist.websocketconnect;

import static org.junit.Assert.assertTrue;

import androidx.lifecycle.MutableLiveData;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;

import pl.kamjer.shoppinglist.websocketconnect.message.Command;
import pl.kamjer.shoppinglist.websocketconnect.message.Header;
import pl.kamjer.shoppinglist.websocketconnect.message.Message;

@RunWith(AndroidJUnit4.class)
public class MessageBrokerInstrumentedTest {

    @Test
    public void failureWithNullSubscriptionsDoesNotThrow() {
        MessageBroker broker = new MessageBroker(null, new MutableLiveData<>(), new OnMessageHolder(new HashMap<>(), new HashMap<>(), null));

        broker.handleFailure(null, new RuntimeException("boom"), null);

        assertTrue("failure with no subscriptions must not crash", true);
    }

    @Test
    public void errorWithNullSubscriptionsDoesNotThrow() {
        MessageBroker broker = new MessageBroker(null, new MutableLiveData<>(), new OnMessageHolder(new HashMap<>(), new HashMap<>(), null));
        HashMap<Header, String> headers = new HashMap<>();
        headers.put(Header.BODY, "some error");

        broker.directMessage(null, new Message(Command.ERROR, headers));
    }
}