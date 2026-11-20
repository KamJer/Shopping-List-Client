package pl.kamjer.shoppinglist.activity.logindialog;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.IOException;
import java.security.InvalidAlgorithmParameterException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.util.ArrayList;
import java.util.Optional;

import lombok.extern.java.Log;
import pl.kamjer.shoppinglist.R;
import pl.kamjer.shoppinglist.activity.GenericActivity;
import pl.kamjer.shoppinglist.activity.ShoppingListActionBar;
import pl.kamjer.shoppinglist.activity.logindialog.usersrecyclerview.UsersRecyclerViewAdapter;
import pl.kamjer.shoppinglist.activity.shoppinglistactiviti.ShoppingListActivity;
import pl.kamjer.shoppinglist.di.AppContainer;
import pl.kamjer.shoppinglist.model.dto.TokenDto;
import pl.kamjer.shoppinglist.model.user.User;
import pl.kamjer.shoppinglist.repository.ShoppingRepository;
import pl.kamjer.shoppinglist.repository.ShoppingServiceRepository;
import pl.kamjer.shoppinglist.util.funcinterface.DeleteUserAction;
import pl.kamjer.shoppinglist.util.loadManager.WebSocketSessionStarter;
import pl.kamjer.shoppinglist.util.validation.UserValidator;
import pl.kamjer.shoppinglist.viewmodel.LoginDialogViewModel;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

@Log
public class LoginDialogOptionalLogin extends GenericActivity {

    protected LoginDialogViewModel loginDialogViewModel;

    protected EditText userNameEditText;
    protected EditText passwordEditText;
    protected ShoppingListActionBar shoppingListActionBar;

    protected RecyclerView usersRecyclerView;
    protected UsersRecyclerViewAdapter usersRecyclerViewAdapter;

    protected final View.OnClickListener onLoginButtonAction = (v) -> {
        String userName = userNameEditText.getText().toString();
        String password = passwordEditText.getText().toString();
        User user = User.builder()
                .userName(userName)
                .password(password)
                .build();
        if (!UserValidator.isUserValid(user)) {
            createToast(getString(R.string.user_name_can_not_be_empty_message));
            return;
        }

        loginDialogViewModel.loginUser(user, new Callback<>() {
            @Override
            public void onResponse(@NonNull Call<TokenDto> call, @NonNull Response<TokenDto> response) {
                if (response.isSuccessful() && response.body() != null) {
                    TokenDto tokenDto = response.body();
                    if (tokenDto.getRefreshToken() != null && tokenDto.getAccessToken() != null) {
                        startSessionWithTokens(user, tokenDto);
                    } else {
                        actOnErrorLogin(response);
                    }
                } else {
                    actOnErrorLogin(response);
                }
            }

            @Override
            public void onFailure(@NonNull Call<TokenDto> call, @NonNull Throwable t) {
                createToast(t.getMessage());
            }
        });
    };

    protected final View.OnClickListener onRegisterButtonAction = (v) -> {
        String userName = userNameEditText.getText().toString();
        String password = passwordEditText.getText().toString();
        User user = User.builder()
                .userName(userName)
                .password(password)
                .build();
        if (!UserValidator.isUserValid(user)) {
            createToast(getString(R.string.user_name_can_not_be_empty_message));
            return;
        }
        loginDialogViewModel.initializeShoppingServiceRepository();
        loginDialogViewModel.insertUser(
                user,
                connectionFailedAction);
    };

    protected final DeleteUserAction deleteUserAction = user ->
            loginDialogViewModel.deleteUser(user);
    protected final DeleteUserAction logUserAction = this::logSavedUserIn;

    /**
     * Logowanie zapisanym użytkownikiem. Dane z Room nie zawierają access tokenu
     * ({@code User.accessToken} ma adnotację {@code @Ignore}), więc przed uruchomieniem sesji
     * trzeba odnowić tokeny przez {@code /user/refresh}. Bez tego interceptor odrzuca żądania
     * komunikatem „JWT token is missing”.
     */
    protected void logSavedUserIn(User user) {
        if (user.getRefreshToken() == null || user.getRefreshToken().isEmpty()) {
            actOnExpiredSavedSession(user);
            return;
        }

        // interceptor /user/refresh czyta refresh token z tego obiektu User
        ShoppingServiceRepository.getShoppingServiceRepository().reInitializeWithUser(user);
        loginDialogViewModel.refreshUser(new Callback<>() {
            @Override
            public void onResponse(@NonNull Call<TokenDto> call, @NonNull Response<TokenDto> response) {
                runOnUiThread(() -> {
                    if (response.isSuccessful() && response.body() != null) {
                        TokenDto tokenDto = response.body();
                        if (tokenDto.getAccessToken() != null && tokenDto.getRefreshToken() != null) {
                            startSessionWithTokens(user, tokenDto);
                        } else {
                            actOnErrorLogin(response);
                        }
                    } else if (response.code() == 401 || response.code() == 403) {
                        actOnExpiredSavedSession(user);
                    } else {
                        actOnErrorLogin(response);
                    }
                });
            }

            @Override
            public void onFailure(@NonNull Call<TokenDto> call, @NonNull Throwable t) {
                runOnUiThread(() -> createToast(t.getMessage()));
            }
        });
    }

    /** Ustawia tokeny, tworzy klientów z nowym access tokenem i uruchamia sesję. */
    private void startSessionWithTokens(User user, TokenDto tokenDto) {
        user.setAccessToken(tokenDto.getAccessToken());
        user.setRefreshToken(tokenDto.getRefreshToken());
        ShoppingServiceRepository.getShoppingServiceRepository().reInitializeWithUser(user);
        logUserInAndInitialize(user);
    }

    /** Nie kasujemy konta z listy — użytkownik może podać hasło i zalogować się ponownie. */
    private void actOnExpiredSavedSession(User user) {
        createToast(getString(R.string.session_expired_message));
        userNameEditText.setText(user.getUserName());
    }

    protected void logUserInAndInitialize(User user) {
        loginDialogViewModel.insertUser(user);
        // insertUser() wstawia wiersz tylko gdy nie istnieje — świeży refresh token trzeba zapisać osobno
        loginDialogViewModel.updateRefreshToken(user);
        WebSocketSessionStarter.start(getApplicationContext(), user,
                (webSocket, message) -> createToast(message),
                (webSocket, throwable, response) -> createToast(throwable.getMessage()));
        startShoppingListActivity();
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        inflate(R.layout.login_dialog_layout, R.id.login_dialog_id);

        if (ShoppingRepository.getShoppingRepository().getExecutorService() == null) {
            try {
                AppContainer.getInstance().initialize(getApplicationContext());
            } catch (InvalidAlgorithmParameterException | NoSuchAlgorithmException |
                     NoSuchProviderException e) {
                throw new RuntimeException(e);
            }
        }

        loginDialogViewModel = new ViewModelProvider(
                this,
                ViewModelProvider.Factory.from(LoginDialogViewModel.initializer)
        ).get(LoginDialogViewModel.class);

        loginDialogViewModel.loadAllUsers();

//        setting action bar
        shoppingListActionBar = findViewById(R.id.appBar);
        shoppingListActionBar.create(this);
        setSupportActionBar(shoppingListActionBar.getToolbar());
        Optional.ofNullable(getSupportActionBar()).ifPresent(actionBar -> actionBar.setDisplayShowTitleEnabled(false));

        Optional.ofNullable(getSupportActionBar()).ifPresent(actionBar -> actionBar.setDisplayHomeAsUpEnabled(true));

        userNameEditText = findViewById(R.id.userNameEditText);
        passwordEditText = findViewById(R.id.passwordEditText);
        usersRecyclerView = findViewById(R.id.usersRecyclerView);

        Button loginButton = findViewById(R.id.loginButton);
        loginButton.setOnClickListener(onLoginButtonAction);
        Button registerButton = findViewById(R.id.registerButton);
        registerButton.setOnClickListener(onRegisterButtonAction);

        usersRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        usersRecyclerView.setAdapter(usersRecyclerViewAdapter = new UsersRecyclerViewAdapter(
                new ArrayList<>(),
                deleteUserAction,
                logUserAction
        ));

        loginDialogViewModel.setOnUsersObserver(this, users -> usersRecyclerViewAdapter.setUsers(users));
    }

    private void actOnErrorLogin(@Nullable Response<TokenDto> response) {
        String message = Optional.ofNullable(response)
                .flatMap(r -> Optional.ofNullable(r.errorBody()))
                .map(responseBody -> {
                    try {
                        return responseBody.string();
                    } catch (IOException e) {
                        return null;
                    }
                })
                .filter(s -> !s.isEmpty())
                .orElse(getString(R.string.no_such_user_exists_message));
        createToast(message);
    }

    /**
     * Starts the shopping list activity after successful initialization.
     * Reinitialize the shopping service repository with the user and synchronizes data.
     */
    private void startShoppingListActivity() {
        Intent shoppingListActivity = new Intent(this, ShoppingListActivity.class);
        this.startActivity(shoppingListActivity);
    }
}
