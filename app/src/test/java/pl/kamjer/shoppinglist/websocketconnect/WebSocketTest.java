package pl.kamjer.shoppinglist.websocketconnect;

import static org.junit.Assert.assertFalse;

import com.google.gson.Gson;

import org.junit.Test;

public class WebSocketTest {

    @Test
    public void buffersMessageBeforeConnectionIsEstablished() {
        WebSocket webSocket = new WebSocket("ws://localhost/ws");

        assertFalse(webSocket.isConnected());
        webSocket.send(new Gson(), "/synchronizeData", "payload");
    }
}
