# Plan napraw - ShoppingList (Android)

**Data utworzenia:** 2026-09-23
**Stack:** Java 17, Gradle, Room + SQLCipher, OkHttp 3 (WebSocket), Retrofit

---

## PRIORYTET 1: Bezpieczenstwo (KRYTYCZNE)

### 1.1. Token w Authorization header zamiast query param ✅ 2026-10-10

**Problem:** Token w URL WebSocket (`/ws?token=...`) pojawia sie w logach sieciowych, server logs.
**Lokalizacja:** `repository/ShoppingServiceRepository.java:197, 257`

**Kontekst:** OkHttp `okhttp3.WebSocket` obsluguje custom headers przez `requestBuilder.header(key, value)` — ale obecny kod jawnie usuwa `Authorization` header z komentarzem "server ignores it". Po zmianie backendu mozna przeslac token w naglowku lub w CONNECT message.

**Plan:**

Krok 1: Usunac token z URL WebSocket
- `ShoppingServiceRepository.java:197` — usunac `+ "/ws?token=" + user.getAccessToken()`
- `ShoppingServiceRepository.java:257` — usunac `.setQueryParameter("token", newAccessToken)`
- URL: `WEBSOCKET_BASE_URL + shoppingListDomain + "/ws"`

Krok 2: Przekazac token w CONNECT message
- Projekt juz uzywa wlasnego protokolu na null-bytes z message broker
- CONNECT message jest juz wysylany — wystarczy dodac `Authorization` header do message headers
- `WebSocket.java` — method `sendConnect()` powinna wysylac token w naglowku
- Lub: dodac token jako pole w CONNECT payload JSON

Krok 3: Zaktualizowac TokenAuthenticator
- `TokenAuthenticator.java:79-90` — usunac `.removeHeader("Authorization")`
- Usunac `.setQueryParameter("token", newAccessToken)` — token przesylany w message

Krok 4: Usunac comment z TokenAuthenticator
- Obecny komentarz: "the token is passed only via the 'token' query parameter, the server ignores the Authorization header, so it is removed from the request"
- Zmienic na dokumentacje nowego sposobu

**Testy do napisania:** ✅ 2026-10-10
- ~~Manual test: polaczenie WS bez token w URL, z token w CONNECT message~~ ✅
- ~~Unit test: `ShoppingServiceRepository.initializeWebSocket()` — URL bez token~~ ✅

**Zrealizowane ✅ 2026-10-10 — session opencode:**
- `ShoppingServiceRepository` (initializeWebSocket, reconnectWebsocketWithNewToken) — URL WebSocket bez `?token=`, czyli `/ws`. Token trafia przez `Authorization: Bearer` dodawany przez `JwtTokenInterceptor` (klient `okHttpClientShopping`).
- `TokenAuthenticator` — po 401 na handshake WS odswieza token i ustawia nowy `Authorization` header, zamiast usuwac header i wstrzykiwac query param. Usunieto galez i import `HttpUrl`.
- Token NIE jest przenoszony do wiadomosci CONNECT (zgodnie z decyzja w AGENTS.md — Android uzywa headera).
- Wymaga backendu z `ShoppingListService` 1.1 (akceptuje oba kanały) — wdrazac backend najpierw.

---

### 1.2. JWT w User.password polu

**Problem:** `User` entity ma pole `password` ktore przechowywac ma access token — myli dane uwierzytelniajace z tokenem.
**Lokalizacja:** `model/user/User.java` (pole `password`)

**Plan:**

Krok 1: Zmienic nazwe pola
- `User.java` — zmienic `String password` na `String accessToken`
- Aktualizowac wszystkie referencje (getter/setter)
- Dodac migration Room jesoli pole jest w database schema

Krok 2: Usunac niejasne uzycie password pola
- Sprawdzic gdzie `user.password` jest uzywane jako access token

---

### 1.3. Memory leak — NetworkReceiver nieodrejestrowany ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc

**Problem:** `NetworkReceiver` rejestrowany w `InitializerActivity` ale nigdzie nieodrejestrwany — leak pamieci.
**Lokalizacja:** `activity/InitializerActivity.java`

**Zrealizowane ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**
- `NetworkReceiver.register()` zwraca `NetworkCallback`, dodano `NetworkReceiver.unregister()`.
- `ShoppingServiceRepository.initializeWebSocket()` odrejestruje poprzedni callback przed rejestracją nowego.

**Plan:**

Krok 1: Zarejestrowac unregister w `onDestroy()` lub `onStop()`
- `InitializerActivity.java` — dodac `unregisterReceiver(networkReceiver)`
- Lub: przeniesc receiver do Application class z proper lifecycle management

---

### 1.4. WebSocket niezainicjalizowany po logowaniu / starcie offline — pierwsza wiadomość ginie ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc

**Problem:** `webSocket` był tworzony tylko w `InitializerActivity`. Po zalogowaniu (`LoginDialogOptionalLogin`), przy starcie offline i po `sessionExpired()` użytkownik wchodził do listy bez WS — pierwsza operacja kończyła się `NullPointerException` (komunikat „Attempt to invoke virtual method ... WebSocket.connect(...)").

**Zrealizowane ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**
- Dodano `WebSocketSessionStarter.start()` — jedno miejsce rejestrujące obsługę wiadomości, otwierające WS i wysyłające pierwszą synchronizację.
- `InitializerActivity.logUserInAndInitialize()` i `LoginDialogOptionalLogin.logUserInAndInitialize()` używają startera; usunięto zbędne metody proxy z `InitializerViewModel`.
- `InitializerViewModel.setUserLiveDataObserver()` nie wysyła już `null` do obserwatora (`postValue(getValue())`) — to mogło wymusić ekran logowania mimo istniejącego użytkownika i podwójnie zainicjalizować sesję.
- `ShoppingServiceRepository.initializeWebSocket()` zamyka stary socket przy zmianie użytkownika; `reconnectWebsocket()` ma null-guard; handler `ERROR` ma null-guard.

---

## PRIORYTET 2: Jakosc kodu

### 2.1. O(n^2) lookup w ShoppingServiceRepository

**Problem:** `findItemById()` iteruje przez WSZYSTKIE kategorie i przedmioty — O(n^2).
**Lokalizacja:** `repository/ShoppingServiceRepository.java`

**Plan:**

Krok 1: Stworzyc HashMap dla fast lookup
- `Map<Long, Category> categoryMap`
- `Map<Long, ShoppingItem> itemMap`
- Aktualizowac przy kazdej zmianie stanu

Krok 2: Zmienic `findItemById()` na O(1) lookup

### 2.2. Filter w onBindViewHolder

**Problem:** Logika filtrowania (sendToBought/deleted) w `onBindViewHolder` — powinna byc w ViewModel/Repository.
**Lokalizacja:** Adapter shopping list

**Plan:**

Krok 1: Przeniesc filtrowanie do Repository/ViewModel
- Dodac `getVisibleItems()` w repository
- Adapter tylko mapuje dane na UI

### 2.3. Manual DI zamiast Hilt/Dagger

**Problem:** Reczne tworzenie zaleznosci (Repository, Service, ViewModel) — trudne do testowania.
**Lokalizacja:** `activity/InitializerActivity.java`, `activity/logindialog/LoginDialogOptionalLogin.java`

**Plan:**

Krok 1 (dlugoterminowy): Dodac Hilt/Dagger
- Zmienic manual DI na `@Inject` + `@HiltAndroidApp`
- Dodac `@AndroidEntryPoint` do Activities/ViewModels

Krok 2 (kratkoterminowy): Stworzyc `AppContainer` class
- Singleton z wszystkimi singleton-beans
- Łatwiej testowac i maintainowac

---

### 2.4. Wyścigi w WebSocket — gubienie pierwszej ramki i duplikaty połączeń ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc

**Problem:** `connect()` opierał się na asynchronicznym `LiveData` (po `disconnect()` stara wartość blokowała reconnect), rejestrował obserwatory przy każdym wywołaniu, a kolejka `LinkedList` w `LiveData` była mutowana z wątka DB i czytana z main thread.

**Zrealizowane ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**
- `WebSocket`: stan połączenia (`connected`, `sessionId`) synchroniczny z `volatile`; `connecting` zapobiega otwarciu dwóch socketów; obserwatory rejestrowane raz.
- Kolejka to `ConcurrentLinkedQueue`; usunięto `messageQueueLiveData` i zduplikowaną logikę flushu — wiadomości są wysyłane od razu gdy socket jest otwarty, otherwise buforowane i wysyłane po `CONNECTED` z właściwym `ID`.
- `MessageBroker.handleMessage()` sprawdza, czy temat ma subskrypcję i handler (brak NPE „Attempt to invoke virtual method ... SubscribeMessage"), a iteracja po subskrypcjach jest na kopii.

### 2.5. Podwójny refresh tokenu — wylogowanie użytkownika ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc

**Problem:** `TokenAuthenticator` i `refreshAndReconnect()` odświeżały ten sam jednorazowy refresh token równolegle; serwer wykrywał reuse i odwoływał wszystkie tokeny (`revokeAllForUser`).

**Zrealizowane ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**
- Jedna zsynchronizowana metoda `ShoppingServiceRepository.refreshTokensSync()` — używana zarówno przez `TokenAuthenticator`, jak i przez ścieżkę WS i retry dla przepisów (`refreshAsync`).
- Usunięto zbędne callbacki w `TokenAuthenticator` (`onTokenRefreshed`, `onRefreshTokenPersisted`, `onRefreshFailed`); token odczytywany jest z jednego źródła.

### 2.6. Usuwanie użytkownika z listy wywołuje logout na serwerze ✅ 2026-11-20 — sesja ses_e0d52adaeffehzxo4UILCfoIJc

**Problem:** `deleteUserButton` → `LoginDialogViewModel.deleteUser()` usuwał konto tylko z Room i preferences; serwer nie wiedział o wylogowaniu, więc refresh token pozostawał ważny. Dodatkowo `SharedRepository.deleteUser()` czyścił preferencję aktywnego użytkownika niezależnie od tego, który wiersz usunięto.

**Uwaga:** backend `ShoppingSecService` udostępnia `GET /user/logout` (nie `POST`) i czyta refresh token **wyłącznie z ciasteczka `refreshToken`**. Android nie ma `CookieJar`, a w Debug używa `http://`, więc nie wysłałby ciasteczka `Secure` — dlatego nagłówek `Cookie` jest ustawiany ręcznie z wartości zapisanej w Room.

**Zrealizowane ✅ 2026-11-20 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**

- ~~Krok 1: Dodać `UserService.logoutUser(@Header("Cookie") String)` mapujący `GET /user/logout`.~~ ✅
- ~~Krok 2: Dodać `ShoppingServiceRepository.logoutUser(User)` — fire-and-forget, wycisza błędy sieci, nie uzależnia usunięcia lokalnego od odpowiedzi.~~ ✅
- ~~Krok 3: W `LoginDialogViewModel.deleteUser()` wywołać logout przed usunięciem, a preferencję aktywnego użytkownika czyścić tylko gdy usuwany wiersz jest aktywny; dodać `clearActiveSession()` zamiast używania `sessionExpired()` (bez toastu, nawigacji i podwójnego usuwania wiersza).~~ ✅
- ~~Krok 4: Zweryfikować kompilację i testy jednostkowe, następnie przetestować na emulatorze usunięcie zapisanego użytkownika i sprawdzić w logach backendu brak błędów przy wywołaniu logoutu.~~ ✅

**Weryfikacja:** `testDebugUnitTest assembleDebug --offline` na JDK 21 → `BUILD SUCCESSFUL` (33 testy, 0 failures/errors). Build w katalogu tymczasowym (`build-dir-init.gradle`) z powodu problemów Nextcloud z linkami w `app/build`. Emulator `emulator-5554`: usunięcie `qa_logout_20261120_001` z listy zapisanych kont → zniknięcie wiersza z UI, `userName` w preferences wyczyszczone, w bazie `refresh_token` dla tego użytkownika `total=1, revoked=1`. Logcat (`redact: true`) bez błędów. Po dodaniu `clearActiveSession()` powtórzono test dla `qa_logout_20261120_004`: zielony WS przed usunięciem `(0,255,0)`, po usunięciu brak toastu i brak wymuszonej nawigacji (`LoginDialogOptionalLogin`), `refresh_token total=1, revoked=1`, a w logu `ShoppingListService` pojawiło się `Session closing ... reason: finished`. Screenshoty: `qa_41_delete_logout.png`, `qa_42_delete_nonactive.png`, `qa_43_before_delete.png`, `qa_44_delete_final.png`.

---

## PRIORYTET 3: Testy

### 3.1. Testy Repository

**Plan:**
- `ShoppingServiceRepositoryTest.java` — initializeWebSocket, refreshAndReconnect, CRUD operations
- `TokenAuthenticatorTest.java` — 401/403 handling, token refresh flow

### 3.2. Testy ViewModel

**Plan:**
- `InitializerViewModelTest.java` — login flow, token validation
- `LoginDialogViewModelTest.java` — validation, error handling

### 3.3. Testy Model

**Plan:**
- `UserTest.java` — token management, serialization

### 3.4. Testy poprawek WS i odświeżania tokenu ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc

**Zrealizowane ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**
- `TokenAuthenticatorTest.java` — retry z nowym access tokenem, brak refreshu endpointu `/refresh`, brak retry gdy refresh zwrócił null, limit 2 prób.
- `MessageBrokerTest.java` — dostarczenie na zapisany temat, ignorowanie nieznanego tematu, brak NPE gdy nie ma handlera (również dla `ERROR`).
- `WebSocketTest.java` — buforowanie wiadomości przed nawiązaniem połączenia.
- `./gradlew testDebugUnitTest --offline` (JDK 21) — 9 testów, `BUILD SUCCESSFUL`. Nie dodawano nowych zależności (YAGNI).

---

## PRIORYTET 4: Wydajnosc

### 4.1. Optimistic UI updates

**Problem:** Stan aktualizowany natychmiast bez error handlingu WS send.
**Lokalizacja:** `repository/ShoppingServiceRepository.java`

**Plan:**

Krok 1: Dodac optimistic update z rollback
- Przed wyslaniem WS: dodac item lokalnie
- Po sukcesie: potwierdzic update
- Po bledzie: wycofac zmiany lokalne

### 4.2. Lazy loading danych

**Problem:** Wszystkie dane ladowane na start.
**Lokalizacja:** `InitializerActivity.java`

**Plan:**

Krok 1: Dodac lazy loading dla rzadko uzywanych danych
- Tags, categories, amount types — load on demand
- Preload only essential data (categories, items)

---

## Uwaga środowiskowa — wersja bazy Room ✅ 2026-11-19 — sesja bieżąca

~~**Problem:** `IllegalStateException: A migration from 3 to 2 was required but not found` przy starcie. Telefon miał bazę wersji 3 (build z brancha `feature/security-and-tests`), a build z `main` deklaruje `version = 2` i miał tylko `MIGRATION_1_2`. Room nie pozwala na downgrade bez jawnej migracji.~~

~~**Wstępne obejście:** `MIGRATION_3_2` (`refresh_token` → `password`). Zastąpione przez docelowe scalenie z wersją v3.~~

**Finalne rozwiązanie ✅ 2026-11-19 — sesja bieżąca:**
- Scalono linię `feature/security-and-tests` z poprawkami WS z `main`.
- `ShoppingDatabase.java`: `version = 3` oraz `MIGRATION_2_3` (`USER.password` → `USER.refresh_token`; przebudowa tabeli zamiast `RENAME COLUMN` ze względu na minSdk 26).
- `ShoppingRepository.java`: `addMigrations(MIGRATION_1_2, MIGRATION_2_3)`.
- Usunięto tymczasową `MIGRATION_3_2` — aplikacja docelowo działa na v3, więc migracja w dół nie jest potrzebna.
- Zachowano poprawki WS: `WebSocketSessionStarter`, synchroniczny stan w `WebSocket`, null-guardy w `MessageBroker` i single-flight refresh tokenu.
- Weryfikacja: `.\gradlew.bat testDebugUnitTest --offline` (JDK 21) → `BUILD SUCCESSFUL` ✅ 2026-11-19.

---

## Poprawka — brak zapisanego użytkownika blokował start ✅ 2026-11-19 — sesja bieżąca

**Problem:** po scaleniu aplikacja zatrzymywała się na etykiecie „Inicjalizowanie bazy danych”, gdy w `SharedPreferences` nie było nazwy użytkownika (świeża instalacja / po `sessionExpired()`). `userLiveData` pozostawało `null`, a zmiana w `setUserLiveDataObserver()` (wywołanie obserwatora tylko dla wartości nie-null) sprawiała, że `InitializerActivity` nie dostawało zdarzenia i nie otwierało ekranu logowania.

**Wykonane ✅ 2026-11-19 — sesja bieżąca:**
- `ShoppingRepository.loadUser()`: zamiast `userTest` i `setLoggedUser()` używane jest bezpośrednie `userLiveData.postValue(user)` po zakończeniu zapytania Room — obserwator dostaje również `null`, co oznacza „brak użytkownika, przejdź do logowania”.
- Usunięto pole `userTest` oraz związany z nim warunek.
- `setUserLiveDataObserver()` nadal wywołuje obserwatora tylko raz dla już załadowanego użytkownika, więc nie ma podwójnego startu WS przy odtworzeniu activity.
- Weryfikacja: `testDebugUnitTest --offline` na JDK 21 w kopii projektu poza Nextcloud → `BUILD SUCCESSFUL` ✅ 2026-11-19.

---

## Poprawka — pętla logowanie ↔ inicjalizator ✅ 2026-11-19 — sesja bieżąca

**Problem:** po poprawce z `postValue(null)` każde ponowne wywołanie `ShoppingRepository.loadUser("")` odpalało nowe zapytanie Room i ponownie wysyłało `null`. Stary obserwator `InitializerActivity` był zarejestrowany przez `observeForever()` i nigdy zdejmowany, więc każdy taki `null` otwierał kolejne okno logowania — nieskończona pętla.

**Wykonane ✅ 2026-11-19 — sesja bieżąca:**
- `ShoppingRepository`: dodano `userLoadCompleted`, `userLoadInProgress` i `requestedUserName`; `loadUser()` wykonuje jedno zapytanie na sesję/użytkownika i nie powtarza `postValue(null)`.
- `setLoggedUser()` aktualizuje te pola, żeby login/logout nie cofały stanu loadera.
- `InitializerViewModel.setUserLiveDataObserver()` przyjmuje `LifecycleOwner` i używa `observe(owner, ...)` zamiast `observeForever()` — obserwator znika razem z activity.
- `InitializerActivity` wywołuje `finish()` po przejściu do logowania i do listy zakupów, więc inicjalizator nie zostaje w back stacku.
- Weryfikacja: `testDebugUnitTest --offline` na JDK 21 w kopii projektu poza Nextcloud → `BUILD SUCCESSFUL` ✅ 2026-11-19.

---

## Poprawka — logowanie zapisanym użytkownikiem: „JWT token is missing” ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc

**Problem:** kliknięcie `logUserInButton` w liście zapisanych użytkowników przenosiło do `ShoppingListActivity` bez ważnego `accessToken`. `User.accessToken` ma adnotację `@Ignore`, więc z Room odczytywany jest tylko `refreshToken`; `JwtTokenInterceptor` odrzucał żądania komunikatem „JWT token is missing”, a wskaźnik WS pozostawał czerwony (TC-12 z raportu QA). Dodatkowo ścieżka logowania z dialogu nie zapisywała świeżego refresh tokenu, co powodowało usuwanie konta przy starcie aplikacji (TC-11).

**Zrealizowane ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**

- `LoginDialogViewModel`: dodano `refreshUser()` (single-flight `/user/refresh` z epoch guard) oraz `updateRefreshToken()`.
- `LoginDialogOptionalLogin`: `logUserAction` wskazuje teraz na `logSavedUserIn()` — przed startem sesji odświeża tokeny zapisanego użytkownika; przy 401/403 pokazuje `session_expired_message` i pozostawia użytkownika na ekranie logowania (bez kasowania konta z listy).
- Wspólna metoda `startSessionWithTokens()` ustawia tokeny i tworzy klientów z nowym access tokenem zarówno po logowaniu hasłem, jak i po odświeżeniu zapisanego użytkownika.
- `logUserInAndInitialize()` zapisuje świeży refresh token w Room (`insertUser()` nie aktualizuje istniejącego wiersza) — naprawa utraty konta po restarcie.
- Komunikaty z callbacku refreshu są przechodzone przez `runOnUiThread()`.

**Weryfikacja ✅ 2026-11-19 — sesja ses_e0d52adaeffehzxo4UILCfoIJc:**

- `JAVA_HOME=jdk-21 .\gradlew.bat testDebugUnitTest assembleDebug --offline` → `BUILD SUCCESSFUL` (9 testów bez zmian).
- Instalacja `adb install -r` bez czyszczenia danych, emulator `emulator-5554` (Android 15/API 35).
- Menu → `Logowanie` → `logUserInButton`: przejście do `ShoppingListActivity`, wskaźnik WS zielony `(0,255,0)`, brak toastu „JWT token is missing” (`qa_21`, `qa_22`, `qa_23`).
- `force-stop` → `launch_app`: automatyczne zalogowanie, zielony WS i użytkownik nadal obecny w liście `Użytkownicy` (`qa_24`).

---

## Poprawka — crash w buildzie release/minify: R8 zrywa sygnatury Retrofit i nazwy pól Gson ✅ 2026-11-20

**Problem:** na fizycznym urządzeniu (Redmi Note 8 Pro) wersja release crashowała przy logowaniu:
`IllegalArgumentException: Unable to create call adapter for interface g3.c / Call return type must be parameterized as Call<Foo> or Call<? extends Foo>`.
Build debug działał, bo `minifyEnabled = false`. Dodatkowo po usunięciu crasha WS łączył się, ale pierwsza wiadomość była odrzucana przez backend z `NullPointerException: Message.getCommand() is null` i sesja była zamykana.

**Przyczyna (potwierdzona w DEX z release APK):**
- R8 zrobił z `retrofit2.Call` klasę `g3.c` i usunął parametryzację z sygnatury — Retrofit widział surowy `Call` zamiast `Call<TokenDto>`.
- R8 zmienił nazwy pól `pl.kamjer.shoppinglist.websocketconnect.message.Message`: `command → a`, `headers → b`. Gson serializował `{"a":...}`, więc backend nie widział pola `command`.

**Zrealizowane ✅ 2026-11-20:**
- `app/proguard-rules.pro`:
  - `-keep interface retrofit2.Call { *; }` — zapobiega obfuskacji `Call` i zachowuje pełną sygnaturę `Call<T>` (zweryfikowane w `dexdump -a`: `Lretrofit2/Call<Lpl/kamjer/shoppinglist/model/dto/TokenDto;>;` dla `loginUser`).
  - `-keepattributes Signature, InnerClasses, EnclosingMethod` oraz `-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault`.
  - `-keepclassmembers,allowobfuscation interface * { @retrofit2.http.* <methods>; }`.
  - `-keep class pl.kamjer.shoppinglist.websocketconnect.message.** { *; }` — zachowuje nazwy pól protokołu WS (`command`, `headers`) i nazwy enumów `Command`/`Header`.

**Weryfikacja ✅ 2026-11-20:**
- `assembleRelease --offline` (JDK 21) → `BUILD SUCCESSFUL`; `dexdump -a` potwierdza sygnaturę `Call<TokenDto>` oraz pola `command`/`headers` w oryginalnych nazwach.
- Podpisany build release (`debug.keystore`, bo poprzedni APK był podpisany kluczem debug) zainstalowany `adb install -r` na urządzeniu fizycznym bez czyszczenia danych.
- Logowanie hasłem (użytkownik testowy) → przejście do `ShoppingListActivity`, brak `FATAL EXCEPTION` i brak `Call return type must be parameterized`.
- Logi produkcyjnego `shopping-list.service`: nowa sesja WS, `/synchronizeData connected: User Jerzynki`, brak `Message.getCommand() is null` i brak zamykania sesji.
- SHA-256 finalnego APK: `205BF86921C2815629A3A0455292212D929072AA8F80537783A97D463B05AA01`.
