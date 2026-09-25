package pl.kamjer.shoppinglist.util;


import static android.content.Context.CONNECTIVITY_SERVICE;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import androidx.annotation.NonNull;

import lombok.AllArgsConstructor;
import lombok.extern.java.Log;
import pl.kamjer.shoppinglist.util.funcinterface.ConnectionStateChange;

@Log
@AllArgsConstructor
public class NetworkReceiver {

    public static ConnectivityManager.NetworkCallback register(Context context,
                                                               ConnectionStateChange connectAction,
                                                               ConnectionStateChange failureAction) {

        ConnectivityManager connectivityManager = (ConnectivityManager) context.getSystemService(CONNECTIVITY_SERVICE);

        ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                connectAction.change(network);
            }

            @Override
            public void onLost(@NonNull Network network) {
                failureAction.change(network);
            }
        };

        NetworkRequest networkRequest = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        connectivityManager.registerNetworkCallback(networkRequest, networkCallback);
        return networkCallback;
    }

    public static void unregister(Context context, ConnectivityManager.NetworkCallback networkCallback) {
        if (context != null && networkCallback != null) {
//            removes the previously registered callback from the ConnectivityService (fix_plan 1.3);
//            must be the exact instance that was registered
            ConnectivityManager connectivityManager = (ConnectivityManager) context.getSystemService(CONNECTIVITY_SERVICE);
            connectivityManager.unregisterNetworkCallback(networkCallback);
        }
    }

}
