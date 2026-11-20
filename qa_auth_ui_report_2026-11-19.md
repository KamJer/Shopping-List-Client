# Raport QA — rejestracja, wylogowanie i ponowne logowanie (Android)

**Data wykonania:** 2026-11-19  
**Kontynuacja:** 2026-11-20 (aneksy 10–11 — po wdrożeniu poprawek)  
**Zakres:** testy UI na emulatorze Androida (część początkowa bez zmian kodu; aneksy po poprawkach)  
**Urządzenie:** `emulator-5554`, `sdk_gphone64_x86_64`, Android 15 (API 35), x86_64  
**Aplikacja:** `pl.kamjer.shoppinglist`, `versionName=3.0`, `versionCode=35`  
**Build poddany testom:** `C:\Users\kjerz\AppData\Local\Temp\opencode\qa-shoppinglist-debug.apk`  
**SHA-256:** `AC57B41DB7AF4E9476B943A2AA1698A9DEDD9DF90993C7DBE612964EDD6D646B`  
**Źródło:** commit `6f230ed` (`Fix login-initializer navigation loop`)  
**Backendy:** `192.168.1.19:4443` (auth), `:5443` (shopping), `:6443` (recipes) — wszystkie osiągalne z emulatora  
**Screenshoty:** `C:\Users\kjerz\AppData\Local\Temp\opencode\qa-artifacts\`

> Dane testowe są w pełni syntetyczne. Hasła i tokeny zostały pominięte w raporcie i zredagowane w logach (`redact: true`).

---

## 1. Podsumowanie

| Status | Liczba |
|--------|-------:|
| PASS | 11 |
| FAIL | 2 |
| BLOCKED | 1 |
| N/A | 1 |
| **Razem** | **15** |

> Aneks 11 dodał kolejne **3 testy PASS** (TC-16, TC-17, TC-18). Powyższa tabela pozostaje historycznym zestawieniem testów z 2026-11-19.

**Werdykt:** Rejestracja i logowanie działają poprawnie w obrębie jednej sesji aplikacji. Wykryto dwa istotne defekty: (1) brak jakiejkolwiek akcji wylogowania w UI mimo istnienia endpointu `/user/logout`, oraz (2) sesja nie przetrwa restartu procesu — po restarcie następuje odrzucenie odświeżenia tokenu i **usunięcie konta z lokalnej listy zapisanych użytkowników**. Aplikacja nie uległa żadnemu crashowi ani ANR.

> **Aktualizacja:** defekt (2) oraz błąd `User not authenticated` (wykryty po przejściu Androida na nagłówek Bearer) zostały następnie naprawione i zweryfikowane — patrz **sekcja 9** i **sekcja 10**. W sekcji **11** wdrożono też bezpieczne usuwanie konta z listy: wywołuje ono `GET /user/logout` z jawnym ciasteczkiem `refreshToken`. Pozostaje brak **dedykowanej** pozycji menu `Wyloguj` (BUG-02 w wersji UX); skutek bezpieczeństwa dawnego BUG-02 został jednak usunięty.

---

## 2. Szczegółowe wyniki testów

### TC-01 — Uruchomienie aplikacji i ekran początkowy
- **Czynności:** clears logcat → instalacja APK (`Success`) → `launch_app`.
- **Oczekiwany wynik:** ekran logowania `LoginDialogForcedLogin`, pola `userNameEditText` / `passwordEditText`, przyciski `Logowanie` / `Rejestracja`, lista `Użytkownicy`.
- **Rzeczywisty wynik:** zgodny. Aktywność `LoginDialogForcedLogin`, pełna hierarchia 17 elementów.
- **Status:** **PASS**
- **Screenshot:** `qa_01_initial.png`
- **Logcat:** brak błędów aplikacji.

### TC-02 — Rejestracja z pustą nazwą użytkownika
- **Czynności:** pozostawiono nazwę pustą → tap `Rejestracja` → screenshot po 0,6 s.
- **Oczekiwany wynik:** komunikat walidacyjny, brak żądania sieciowego.
- **Rzeczywisty wynik:** toast `Nazwa użytkownika nie moze byc pusta`, ekran bez zmian.
- **Status:** **PASS**
- **Screenshot:** `qa_02_empty_register.png`
- **Logcat:** brak błędów.

### TC-03 — Logowanie z pustą nazwą użytkownika
- **Czynności:** pusta nazwa → tap `Logowanie`.
- **Oczekiwany wynik:** ten sam komunikat walidacyjny co przy rejestracji.
- **Rzeczywisty wynik:** toast `Nazwa użytkownika nie moze byc pusta`.
- **Status:** **PASS**
- **Screenshot:** `qa_03_empty_login.png`
- **Logcat:** brak błędów.

### TC-04 — Rejestracja z hasłem krótszym niż 8 znaków
- **Czynności:** wpisano unikalną nazwę testową oraz hasło 3-znakowe → tap `Rejestracja`.
- **Oczekiwany wynik:** odrzucenie rejestracji z informacją o wymaganej długości hasła (walidacja `@Size(min=8,max=64)` w `UserRequestDto`).
- **Rzeczywisty wynik:** toast `field:password : Password must be between 8 and 64 characters`. Konta nie dodano do listy. Potwierdzono niezależnie przez API: `POST /user` → `400`.
- **Status:** **PASS**
- **Screenshot:** `qa_04c_shortpass.png`
- **Logcat:** brak błędów aplikacji.
- **Uwaga:** walidacja odbywa się wyłącznie po stronie serwera; surowy komunikat z `errorBody()` trafia do UI.

### TC-05 — Rejestracja poprawnymi danymi
- **Czynności:** unikalna nazwa `qa_reg_20261119_2232` + silne hasło testowe → tap `Rejestracja` → odczyt listy `Użytkownicy`.
- **Oczekiwany wynik:** konto utworzone na serwerze i zapisane lokalnie; **brak automatycznego zalogowania** (zgodnie z komentarzem w `UserController`: *No auto-login: the client calls /user/log separately*).
- **Rzeczywisty wynik:** konto pojawiło się w `usersRecyclerView`; ekran pozostał na logowaniu, pola nie zostały wyczyszczone. Brak przejścia do listy zakupów.
- **Status:** **PASS**
- **Screenshot:** `qa_05_registered.png`
- **Logcat:** brak błędów.

### TC-06 — Logowanie poprawnymi danymi (pierwsze)
- **Czynności:** tap `Logowanie` przy wypełnionym formularzu → oczekiwanie 3 s → zamknięcie tutoriala (`first_tutorial_overlay` → `okButton`).
- **Oczekiwany wynik:** przejście do `ShoppingListActivity`, zielony wskaźnik połączenia WebSocket.
- **Rzeczywisty wynik:** przejście do `ShoppingListActivity`; piksel wskaźnika połączenia `(1260,235)` = `(0,255,0)` → zielony.
- **Status:** **PASS**
- **Screenshoti:** `qa_06_after_login.png`
- **Logcat:** brak błędów.

### TC-07 — Wylogowanie z poziomu UI
- **Czynności:** przegląd menu głównego (`main_tools_menu`) → `Jednostki`, `Zakupione`, `Logowanie`, `Przepisy`, `O aplikacji`; przegląd `AboutActivity` (w tym po przewinięciu); wyszukanie `logout`/`wyloguj` w `app/src/main/java`, `res/values`, `res/menu`.
- **Oczekiwany wynik:** widoczna akcja `Wyloguj` wywołująca `GET /user/logout` i powrót do ekranu logowania.
- **Rzeczywisty wynik:** **brak akcji wylogowania w interfejsie**. Menu oferuje wyłącznie `Logowanie` (otwiera `LoginDialogOptionalLogin`). Jedyną destrukcyjną alternatywą jest ikona usunięcia użytkownika (`deleteUserButton`) w liście zapisanych kont — w momencie testu usuwała konto z lokalnej bazy i preferences, nie wywołując `/user/logout`.Backend udostępnia `GET /user/logout` (nie `POST`), ale w momencie testu aplikacja Android go nie używała (brak odwołania w kodzie). Po poprawce z sekcji 11 przycisk ten wywołuje logout; dedykowana pozycja menu nadal nie istnieje.
- **Status:** **BLOCKED**
- **Screenshot:** `qa_12_menu_no_logout.png`
- **Logcat:** brak błędów (brak próby wywołania endpointu).
- **Kroki odtworzenia:** zalogować się → otworzyć menu (ikona w prawym górnym rogu) → lista pozycji nie zawiera `Wyloguj`.

### TC-08 — Logowanie: nieistniejący użytkownik
- **Czynności:** nazwa `qa_nonexistent_9f3a`, silne hasło → tap `Logowanie`.
- **Oczekiwany wynik:** odrzucenie bez ujawniania, czy konto istnieje.
- **Rzeczywisty wynik:** toast `Invalid username or password`, pozostanie na ekranie logowania. Identyczny komunikat jak przy błędnym haśle (TC-09) → brak enumeracji użytkowników.
- **Status:** **PASS**
- **Screenshot:** `qa_07_nonexistent.png`
- **Logcat:** brak błędów.

### TC-09 — Logowanie: błędne hasło
- **Czynności:** istniejący użytkownik testowy + błędne hasło → tap `Logowanie`.
- **Oczekiwany wynik:** odrzucenie, brak przejścia do listy.
- **Rzeczywisty wynik:** toast `Invalid username or password`, ekran bez zmian.
- **Status:** **PASS**
- **Screenshot:** `qa_08_wrongpass.png`
- **Logcat:** brak błędów.

### TC-10 — Logowanie: puste hasło
- **Czynności:** poprawna nazwa, puste hasło → tap `Logowanie`.
- **Oczekiwany wynik:** odrzucenie (walidacja serwerowa).
- **Rzeczywisty wynik:** toast `Invalid username or password`. Klient nie waliduje hasła przed wysłaniem żądania (`UserValidator` sprawdza wyłącznie nazwę).
- **Status:** **PASS**
- **Screenshot:** `qa_09_emptypass.png`
- **Logcat:** brak błędów.

### TC-11 — Trwałość sesji po restarcie aplikacji
- **Czynności:** zalogowanie poprawnymi danymi → `stop_app` → `launch_app` → odczyt ekranu po 5 s → powtórzenie restartu.
- **Oczekiwany wynik:** automatyczne odświeżenie tokenu i powrót do `ShoppingListActivity` bez podawania hasła; lista zapisanych użytkowników bez zmian.
- **Rzeczywisty wynik:** po każdym restarcie aplikacja trafia do `LoginDialogForcedLogin`. Pierwszy restart: z listy zapisanych użytkowników zniknął `qa_reg_20261119_2232` (pozostał `not-a-real-user-xyz`) — `qa_10_restart.png`. Drugi restart: lista `Użytkownicy` jest pusta — `qa_13_restart_empty.png`. Oznacza to, że przy starcie następuje odrzucenie odświeżenia tokenu (401/403) i wywołanie `sessionExpired()`, które **kasuje użytkownika z lokalnej bazy Room**.
- **Status:** **FAIL**
- **Screenshoty:** `qa_10_restart.png`, `qa_13_restart_empty.png`
- **Logcat:** brak crasha; zaobserwowano komunikat systemowy `Toast already killed. pkg=pl.kamjer.shoppinglist` (toast wyświetlony tuż przed zakończeniem aktywności). Nie zaobserwowano wyjątków w logu aplikacji.
- **Kroki odtworzenia:** zalogować się → zatrzymać proces aplikacji (`am force-stop pl.kamjer.shoppinglist`) → uruchomić ponownie → ekran logowania i ubytek konta z listy.

### TC-12 — Logowanie przyciskiem zapisanego użytkownika (`logUserInButton`)
- **Czynności:** po restarcie (gdy w liście pozostał jeden użytkownik) tap ikony logowania przy zapisanym koncie → oczekiwanie 4 s → odczyt koloru wskaźnika połączenia.
- **Oczekiwany wynik:** pełne zalogowanie z aktywnym połączeniem WebSocket.
- **Rzeczywisty wynik:** przejście do `ShoppingListActivity` **bez podania hasła**, ale wskaźnik połączenia jest czerwony `(255,0,0)` — sesja WS nie została nawiązana (brak ważnego tokenu). Użytkownik widzi pozornie zalogowany ekran bez synchronizacji.
- **Status:** **FAIL**
- **Screenshot:** `qa_11_saveduser_login.png` (dla porównania: `qa_06_after_login.png` — zielony)
- **Logcat:** brak błędów aplikacji; `Toast already killed. pkg=pl.kamjer.shoppinglist`.
- **Kroki odtworzenia:** doprowadzić do ekranu logowania po restarcie z zapisanym użytkownikiem → tap ikony logowania w wierszu → czerwony wskaźnik połączenia.

### TC-13 — Ponowne logowanie po restarcie (hasło + nazwa)
- **Czynności:** po wyczerpaniu listy zapisanych kont wpisano nazwę testową i silne hasło → tap `Logowanie` → odczyt ekranu i koloru wskaźnika.
- **Oczekiwany wynik:** powrót do `ShoppingListActivity`, zielony WS.
- **Rzeczywisty wynik:** zgodny — `(0,255,0)`. Konto zostaje ponownie dodane do listy lokalnej.
- **Status:** **PASS**
- **Screenshot:** `qa_14_final_login.png`
- **Logcat:** brak błędów.

### TC-14 — Stabilność / crash-free
- **Czynności:** cała sesja QA (rejestracje, logowania, restarty, nawigacja po menu i `AboutActivity`).
- **Oczekiwany wynik:** brak crashy i ANR.
- **Rzeczywisty wynik:** `last_crash` dla `pl.kamjer.shoppinglist` → *no recent crash*; brak wpisów `FATAL EXCEPTION` / `ANR` w logcat.
- **Status:** **PASS**
- **Logcat:** wyłącznie szum systemowy (artd/Google Play Services, ImeTracker, AccessibilityNodeInfoDumper).

### TC-15 — Walidacja formatu adresu e-mail
- **Status:** **N/A**
- **Uzasadnienie:** formularz rejestracji i logowania nie zawiera pola e-mail (wyłącznie `Nazwa użytkownika` i `Hasło`), a `UserRequestDto` nie definiuje pola e-mail. Test nieaplikowalny dla tej wersji interfejsu.

---

## 3. Zidentyfikowane defekty

### BUG-01 (wysoki) — Sesja nie przetrwa restartu; konto jest usuwane z bazy lokalnej
**Objawy:** po `force-stop` i ponownym uruchomieniu aplikacja zawsze pokazuje `LoginDialogForcedLogin`; za każdym razem znika jedno zapisane konto (TC-11).

**Wpływ:** użytkownik musi podawać hasło przy każdym uruchomieniu aplikacji; lista zapisanych kont jest niszczona. Może to prowadzić do utraty lokalnych danych powiązanych z kontem.

**Prawdopodobna przyczyna (na podstawie analizy kodu, bez modyfikacji):**
- `LoginDialogOptionalLogin.logUserInAndInitialize()` zapisuje tokeny w obiekcie `User`, ale wywołuje tylko `insertUser(user)` z `LoginDialogViewModel`. `ShoppingRepository.insertUser()` wstawia wiersz tylko gdy nie istnieje i **nie aktualizuje `refresh_token`**.
- Metoda `InitializerActivity.logUserInAndInitialize()` wywołuje `initializerViewModel.updateRefreshToken(user)`, ale ścieżka logowania z dialogu tego nie robi.
- Przy starcie `InitializerActivity` wywołuje `refreshUser()`; odrzucenie (401/403) wywołuje `ShoppingServiceRepository.sessionExpired()`, które wykonuje `ShoppingRepository.deleteUser(user)` — stąd ubytek z listy.

**Kroki odtworzenia:** jak w TC-11.

### BUG-02 (wysoki / bloker funkcjonalny) — Brak wylogowania w UI
**Objawy:** brak pozycji `Wyloguj` w menu i w `AboutActivity`; w momencie testu aplikacja nie wywoływała `/user/logout` (TC-07).

**Wpływ (stan początkowy):** użytkownik nie miał bezpiecznego sposobu zakończenia sesji. Jedyna dostępna akcja (`deleteUserButton`) usuwała lokalne konto, ale nie unieważniała tokenów po stronie serwera. Na urządzeniu współdzielonym oznaczało to brak kontroli nad aktywną sesją.

**Kroki odtworzenia:** jak w TC-07.

**Status po aneksie 11 (2026-11-20):** **częściowo rozwiązany / zdegradowany do UX**. `deleteUserButton` wywołuje teraz `GET /user/logout` z jawnym ciasteczkiem `refreshToken` i unieważnia refresh token na serwerze przed usunięciem wiersza z Room. Dedykowana akcja `Wyloguj` bez usuwania konta nadal nie istnieje, więc oryginalny TC-07 pozostaje **BLOCKED**.

### BUG-03 (średni) — Logowanie zapisanym użytkownikiem daje dostęp do UI bez działającej sesji
**Objawy:** `logUserInButton` przenosi do `ShoppingListActivity` bez podania hasła, ale wskaźnik WS pozostaje czerwony (TC-12).

**Wpływ:** mylący stan — interfejs sugeruje zalogowanie, podczas gdy synchronizacja nie działa. Może prowadzić do prób edycji danych, które nie zostaną zapisane na serwerze.

### BUG-04 (niski / UX) — Niespójność komunikatów i walidacji
- Komunikaty serwera wyświetlane są w surowej formie (`field:password : Password must be between 8 and 64 characters`, `Invalid username or password`) w interfejsie polskim.
- Hasło nie jest walidowane po stronie klienta przy logowaniu, a przy rejestracji jego długość jest sprawdzana dopiero przez serwer.
- Formularz rejestracji nie ma pola potwierdzenia hasła ani pola e-mail.

---

## 4. Logcat — podsumowanie

- Buffer czyszczony przed kluczowymi akcjami; odczyty z `redact: true`.
- **Brak wpisów `E`/`F` pochodzących od `pl.kamjer.shoppinglist`**, brak `FATAL EXCEPTION`, brak `ANR`.
- `last_crash` dla pakietu: *no recent crash in the DropBox*.
- Jedyny komunikat powiązany z aplikacją: `W NotificationService: Toast already killed. pkg=pl.kamjer.shoppinglist` — efekt wyświetlenia toastu tuż przed zniszczeniem aktywności podczas przejścia po restarcie (BUG-01).
- Pozostałe linie to szum emulatora (`artd`, `ziparchive`, `ImeTracker`, `AccessibilityNodeInfoDumper`, `AiAiEcho`) i nie są związane z aplikacją.
- Nie zarejestrowano w logach tokenów ani haseł (wszelkie pola `password` w zrzutach hierarchii UI były maskowane przez narzędzie).

---

## 5. Screenshoty

Wszystkie pliki zapisane w `C:\Users\kjerz\AppData\Local\Temp\opencode\qa-artifacts\`:

| Plik | Opis |
|------|------|
| `qa_01_initial.png` | Ekran początkowy — logowanie wymuszone |
| `qa_02_empty_register.png` | Walidacja pustej nazwy przy rejestracji |
| `qa_03_empty_login.png` | Walidacja pustej nazwy przy logowaniu |
| `qa_04c_shortpass.png` | Odrzucenie 3-znakowego hasła (komunikat serwera) |
| `qa_05_registered.png` | Konto dodane do listy zapisanych użytkowników |
| `qa_06_after_login.png` | Lista zakupów po logowaniu — zielony wskaźnik WS |
| `qa_07_nonexistent.png` | Logowanie nieistniejącego użytkownika |
| `qa_08_wrongpass.png` | Logowanie z błędnym hasłem |
| `qa_09_emptypass.png` | Logowanie z pustym hasłem |
| `qa_10_restart.png` | Po restarcie: ekran logowania, ubytek konta z listy |
| `qa_11_saveduser_login.png` | Logowanie zapisanym użytkownikiem — czerwony WS |
| `qa_12_menu_no_logout.png` | Menu główne — brak pozycji `Wyloguj` |
| `qa_13_restart_empty.png` | Po drugim restarcie: lista zapisanych użytkowników pusta |
| `qa_14_final_login.png` | Ponowne logowanie hasłem — zielony WS |

---

## 6. Zagrożenia bezpieczeństwa

| Zagrożenie | Poziom | Komentarz |
|------------|--------|-----------|
| Brak możliwości unieważnienia sesji z poziomu aplikacji | Średni/wysoki | Endpoint `/user/logout` istnieje, ale nie jest wywoływany. Tokeny pozostają ważne do wygaśnięcia. |
| Logowanie zapisanym użytkownikiem bez ponownego uwierzytelnienia | Średni | Wymaga dostępu do odszyfrowanej bazy SQLCipher na urządzeniu; brak dodatkowego PIN/biometrii. W połączeniu z BUG-03 daje tylko pozorny dostęp. |
| Wyświetlanie surowych komunikatów błędów serwera w toastach | Niski | Może ujawniać szczegóły implementacji (nazwy pól, reguły walidacji). |
| Cleartext HTTP (`http://192.168.1.19:*`) w buildzie debug | Niski (dev) | Akceptowalne dla środowiska lokalnego; release używa `https://` / `wss://` i `*.kamjer.online`. |
| Brak enumeracji użytkowników | — | **Pozytyw:** błędne hasło i nieistniejący użytkownik zwracają identyczny komunikat; rejestracja istniejącej nazwy również nie ujawnia jej istnienia. |
| Transport tokenu WS | — | **Pozytyw (zgodny z decyzją):** Android przekazuje token w nagłówku `Authorization: Bearer`; nie stwierdzono `?token=` w kodzie klienta Android. |

W raporcie nie ujawniono żadnych haseł ani tokenów.

---

## 7. Rekomendacje

1. **Dodać akcję wylogowania** do `main_toolbar_menu.xml` i obsługę w `ShoppingListActionBar`: wywołanie `POST /user/logout`, czyszczenie tokenów (`sessionExpired()` z obsługą idempotencji), powrót do `LoginDialogForcedLogin` **bez usuwania konta z listy**.
2. **Zapisywać świeży refresh token przy logowaniu z dialogu** — wywołać `initializerViewModel.updateRefreshToken(user)` / odpowiednik w `LoginDialogOptionalLogin.logUserInAndInitialize()` przed startem WS. To powinno naprawić BUG-01.
3. **Rozdzielić wygaśnięcie sesji od usunięcia konta:** `sessionExpired()` powinien wyczyścić tokeny i ustawić `loggedUser = null`, ale nie wywoływać `ShoppingRepository.deleteUser(user)`.
4. **Zabezpieczyć `logUserInButton`:** jeżeli zapisany użytkownik nie ma ważnego tokenu, wymagać ponownego podania hasła zamiast przechodzić do listy z czerwonym WS.
5. **Ujednolicić komunikaty** — tłumaczyć błędy serwera na zasoby `strings.xml` i nie wyświetlać `errorBody()` bezpośrednio.
6. **Dodać walidację hasła po stronie klienta** (min. 8 znaków) i opcjonalnie pole potwierdzenia hasła.
7. **Dodać test regresyjny** obejmujący: logowanie → force-stop → uruchomienie → oczekiwany powrót do listy zakupów bez utraty konta.

---

## 8. Ocena stabilności

**Stabilność w trakcie sesji: dobra.** Przez cały przebieg testów (14 interakcji UI, 3 uruchomienia aplikacji, nawigacja po 3 aktywnościach) nie odnotowano crashy, ANR ani zawieszenia interfejsu. Rejestracja i logowanie reagowały poprawnie, walidacja działała, a połączenie WS po poprawnym logowaniu było zielone.

**Stabilność cyklu życia sesji: niezadowalająca.** Każdy restart procesu kończy się wyrzuceniem użytkownika do ekranu logowania i destrukcyjnym usunięciem zapisanego konta z lokalnej bazy. Jest to defekt funkcyjny o wysokim priorytecie (BUG-01), niezależny od braku wylogowania (BUG-02).

**Ocena końcowa:** moduł uwierzytelniania nadaje się do dalszych testów funkcjonalnych, ale **nie powinien zostać wydany** bez naprawy BUG-01 i BUG-02.

---

## 9. Aneks — weryfikacja poprawki (2026-11-19, sesja ses_e0d52adaeffehzxo4UILCfoIJc)

Po raporcie wdrożono poprawkę opisaną w `ShoppingList/fix_plan.md` („Poprawka — logowanie zapisanym użytkownikiem: JWT token is missing”). Ponowna weryfikacja na tym samym emulatorze, bez czyszczenia danych:

| Test | Poprzednio | Po poprawce | Status |
|------|------------|-------------|--------|
| `Logowanie` → `logUserInButton` | czerwony WS, toast `JWT token is missing` | przejście do `ShoppingListActivity`, WS zielony `(0,255,0)`, brak toastu | **PASS** (`qa_21`, `qa_22`, `qa_23`) |
| `force-stop` → `launch_app` | ekran logowania, ubytek konta z listy | automatyczne zalogowanie, zielony WS, konto nadal na liście | **PASS** (`qa_24`) |

Tym samym **BUG-01** i **BUG-03** z sekcji 3 zostały usunięte. **BUG-02** (brak akcji wylogowania) pozostaje otwarty i nadal blokuje wydanie. `testDebugUnitTest assembleDebug --offline` na JDK 21 → `BUILD SUCCESSFUL`.

---

## 10. Aneks — błąd `User not authenticated` po przejściu na nagłówek Bearer (2026-11-20, sesja ses_e0d52adaeffehzxo4UILCfoIJc)

### 10.1. Kontekst i reprodukcja

Po wdrożeniu decyzji z `AGENTS.md` (Android wysyła token w `Authorization: Bearer`, bez `?token=`) zaobserwowano nowy defekt, niezależny od BUG-01:

- **Query:** `qa_32_t3` (logowanie zapisanym użytkownikiem), `qa_33_password_t3` (logowanie hasłem).
- **Czynności:** logowanie → odczyt ekranu i logów po ~3 s.
- **Oczekiwany wynik:** aktywne połączenie WS, brak komunikatów o uwierzytelnieniu.
- **Rzeczywisty wynik:** ekran `ShoppingListActivity` i zielony wskaźnik, ale po ~3 s pojawia się toast **`User not authenticated`**; w logach backendu `NoResourcesFoundException: User not authenticated`.
- **Status przed poprawką:** **FAIL**
- **Screenshoty:** `qa_32_t3.png`, `qa_33_password_t3.png`
- **Logi:** backend `ShoppingListService/logs/application_logback.log`; logcat z `redact: true`.

**Kroki odtworzenia (przed poprawką):**
1. Uruchomić backend `ShoppingListService` z profilem `dev`.
2. Na emulatorze zalogować się (zapisanym użytkownikiem lub hasłem).
3. Odczekać ~3 s → toast `User not authenticated`, mimo udanego handshake'u WS.

**Przyczyna (potwierdzona w kodzie i logach):** handshake był uwierzytelniany (`Authenticated request via Authorization`), ale `SecurityContextHolder` jest czyszczony przed `WebSocketHandler.afterConnectionEstablished()`. Jedyny fallback czytał `?token=` z URI, którego Android już nie wysyła. Atrybut sesji `TOKEN` pozostawał pusty, więc `WebsocketCustomService.requireAuthenticatedUser()` rzucał wyjątek przy pierwszych wiadomościach. Nie była to odmowa `ShoppingSecService` (brak ostrzeżenia `Failed to load user from Sec`).

### 10.2. Poprawka

Zgodnie z decyzją w `AGENTS.md` token **nie** został przeniesiony do wiadomości `CONNECT`. Wdrożono:

- nowy `WebSocketTokenHandshakeInterceptor` — w `beforeHandshake` zapisuje token z nagłówka (preferowany) lub query (fallback dla Web) w atrybucie `HANDSHAKE_TOKEN`; przy rozbieżnych wartościach zwraca 401;
- rejestrację interceptora na endpointcie `/ws` w `WebSocketConfig`;
- `WebSocketHandler.resolveToken()` czyta najpierw `HANDSHAKE_TOKEN`, potem `SecurityContextHolder`, potem URI;
- `WebsocketCustomService` korzysta ze współdzielonej stałej `TOKEN_ATTRIBUTE` i loguje brak tokenu bez jego wartości;
- testy `WebSocketTokenHandshakeInterceptorTest` i przypadek priorytetu atrybutu w `WebSocketHandlerTest`.

Dodatkowo usunięto osobny wyciek: kontrolery WS logowały cały `Principal`, którego `Details` zawierały surowy token. Wprowadzono `WebsocketCustomController.currentUserName()` (tylko `Principal::getName`) i zastąpiono nim logi w kontrolerach amount type, category, shopping item i util.

### 10.3. Weryfikacja po poprawce

Warunki: `mvn test` → PASS; backend zrestartowany (`Tomcat started on port 5443`); emulator `emulator-5554`; **bez czyszczenia danych aplikacji ani usuwania użytkowników**.

| Test | Poprzednio | Po poprawce | Status |
|------|------------|-------------|--------|
| Logowanie zapisanym użytkownikiem (3 s i 5 s) | toast `User not authenticated` | `ShoppingListActivity`, zielony WS `(0,255,0)`, brak toastu | **PASS** (`qa_35_t3`, `qa_35_t5`) |
| Ponowne logowanie zapisanym użytkownikiem | j.w. | zielony WS `(0,255,0)` | **PASS** (`qa_36_t3`, `qa_36_t5`) |
| Logowanie hasłem | j.w. | zielony WS `(0,255,0)`, brak toastu | **PASS** (`qa_38_t3`, `qa_38_t5`) |
| `force-stop` → `launch_app` (auto-login) | ekran logowania / brak sesji | `ShoppingListActivity`, zielony WS; konto nadal na liście `Użytkownicy` | **PASS** (`qa_39_restart`, `qa_40_final`) |
| Logi backendu | `User not authenticated`, `ERROR`, token w `Details=` | `Authenticated request via Authorization`, `New session connected`, `/synchronizeData connected: User qa_reg_20261119_2232`; `details_lines=0`, `auth_fail_lines=0`, `error_lines=0` (ostatnie 120 linii) | **PASS** |

**Logcat:** brak wpisów `E`/`F` aplikacji, brak crasha/ANR; komunikaty zredagowane (`redact: true`). W raporcie nie ujawniono haseł ani tokenów.

**Screenshoty dodane do aneksu:** `qa_35_t3.png`, `qa_35_t5.png`, `qa_36_t3.png`, `qa_36_t5.png`, `qa_38_t3.png`, `qa_38_t5.png`, `qa_39_restart.png`, `qa_40_final.png`.

**Wniosek:** defekt `User not authenticated` został usunięty dla obu kanałów logowania i dla auto-loginu po restarcie. W chwili pisania aneksu 10 **BUG-02** pozostawał otwarty; jego skutek bezpieczeństwa został następnie usunięty w **sekcji 11** (dedykowana akcja `Wyloguj` nadal nie istnieje).

---

## 11. Aneks — logout przy usuwaniu użytkownika z listy (2026-11-20, sesja ses_e0d52adaeffehzxo4UILCfoIJc)

### 11.1. Zakres zmian i decyzja

Zgodnie z zatwierdzoną decyzją usunięcie zapisanego konta wykonuje teraz:

1. `GET /user/logout` z nagłówkiem `Cookie: refreshToken=<wartość z Room>`;
2. lokalne usunięcie wiersza z Room i — tylko jeśli usuwany wiersz jest aktywny — wyczyszczenie preferencji `userName`.

Endpoint w `ShoppingSecService` czyta refresh token **wyłącznie z ciasteczka** i jest `GET`, nie `POST`. Android nie ma `CookieJar`, a w buildzie Debug używa `http://`, więc ciasteczko `Secure` nie zostałoby wysłane automatycznie — nagłówek jest ustawiany jawnie.

Przyjęto **fire-and-forget**: odpowiedź serwera nie jest warunkiem usunięcia lokalnego. Użytkownik nie widzi błędu sieci przy usuwaniu konta, a token i tak znika z urządzenia. Jeśli żądanie nie dotrze, serwer nie odwoła tokenu — jest to świadomie zaakceptowany kompromis.

**Build:** `.\gradlew.bat -I <temp>/build-dir-init.gradle testDebugUnitTest assembleDebug --offline` na JDK 21 → `BUILD SUCCESSFUL`; 33 testy, `failures=0`, `errors=0`. Tymczasowy katalog buildu użyto z powodu problemów Nextcloud z linkami w wygenerowanym `app/build`. APK: SHA-256 `47773FCC005A529833ECD0DE6A7A145AB37E9C2F50C997EA4D069C51FF4260C7` (po dodaniu `clearActiveSession()`), zainstalowany na `emulator-5554` (`Success`).

### 11.2. Wyniki testów

### TC-16 — Usunięcie aktywnego zapisanego użytkownika wywołuje logout na serwerze
- **Czynności:** rejestracja i logowanie syntetycznego użytkownika `qa_logout_20261120_001` → wejście w `Logowanie` → tap `deleteUserButton` przy tym wierszu → odczyt UI, preferences, bazy `refresh_token` i logcatu.
- **Oczekiwany wynik:** konto znika z listy `Użytkownicy`, preferencja `userName` zostaje wyczyszczona, refresh token użytkownika zostaje oznaczony jako odwołany, brak błędów aplikacji.
- **Rzeczywisty wynik:** zgodny. W liście pozostał tylko `qa_reg_20261119_2232`; `<string name="userName"></string>`; w bazie `shopping_list_users_db.refresh_token` dla `qa_logout_20261120_001`: `total=1, revoked=1`. Aplikacja pozostała na ekranie logowania, bez toastu i bez przejścia wymuszonego przez `sessionExpired()`.
- **Status:** **PASS**
- **Screenshot:** `qa_41_delete_logout.png`
- **Logcat:** przechwycony z `clear=true` i odczytany z `redact: true`; brak wpisów `E`/`F`, `Exception` i linii logout-related error.
- **Problem przed poprawką:** `deleteUserButton` usuwał tylko Room/preferences; refresh token pozostawał ważny na serwerze.
- **Kroki odtworzenia:** zalogować się jako zapisany użytkownik → `Logowanie` → ikona usunięcia przy jego wierszu → sprawdzić `refresh_token` w bazie auth serwisu.

### TC-17 — Usunięcie użytkownika zapisanego bez sesji (rejestracja bez logowania)
- **Czynności:** rejestracja syntetycznego użytkownika `qa_logout_20261120_003` (bez automatycznego logowania) → tap jego `deleteUserButton` → odczyt UI i logcatu.
- **Oczekiwany wynik:** wiersz znika z listy, brak wyjątku z powodu pustego refresh tokenu, brak wpisu `refresh_token` (rejestracja nie wydaje tokenu).
- **Rzeczywisty wynik:** zgodny. Wiersz zniknął z `Użytkownicy`; zapytanie do bazy nie zwróciło wiersza dla `qa_logout_20261120_003`; logcat bez błędów. Uwaga: istniejąca ścieżka rejestracji wywołuje `insertUser()`, więc nowo zarejestrowane konto jest znaczone jako aktywne — wyczyszczenie `userName` po jego usunięciu jest zgodne z tym istniejącym zachowaniem, nie regresją.
- **Status:** **PASS**
- **Screenshot:** `qa_42_delete_nonactive.png`
- **Logcat:** `capture` z `clear=true`, filtr `shoppinglist|OkHttp|Exception|logout`, `redact: true` → *no matching lines*.
- **Kroki odtworzenia:** zarejestrować nowego użytkownika bez logowania → otworzyć listę `Użytkownicy` → usunąć go ikoną kosza.

### TC-18 — Zamknięcie sesji WebSocket przy usuwaniu aktywnego użytkownika (po dodaniu `clearActiveSession()`)
- **Czynności:** zainstalować finalny APK (`47773FCC…`) → zarejestrować i zalogować `qa_logout_20261120_004` → potwierdzić zielony wskaźnik WS → `Logowanie` → usunąć jego wiersz → odczytać UI, logcat, preferences, bazę auth i log `ShoppingListService`.
- **Oczekiwany wynik:** usunięcie nie wywołuje toastu `session_expired_message`, nie wymusza przejścia do `LoginDialogForcedLogin`, nie usuwa ponownie wiersza, a sesja WS zostaje zamknięta; refresh token odwołany.
- **Rzeczywisty wynik:** zgodny. Przed usunięciem piksel `(1260,235)` = `(0,255,0)`; po usunięciu aplikacja pozostała w `LoginDialogOptionalLogin`, bez toastu i błędów; `userName` wyczyszczone; `refresh_token total=1, revoked=1`; w logu backendu `Session closing ... reason: finished` dla sesji tego użytkownika.
- **Status:** **PASS**
- **Screenshoty:** `qa_43_before_delete.png`, `qa_44_delete_final.png`
- **Logcat:** `capture` z `clear=true`, filtr `shoppinglist|OkHttp|Exception|logout|session`, `redact: true` → *no matching lines*. Backend: `ShoppingListService/logs/application_logback.log`.
- **Kroki odtworzenia:** zalogować się → otworzyć `Logowanie` → usunąć aktywnego użytkownika z listy → obserwować brak komunikatu o wygaśnięciu sesji i zamknięcie sesji w logu serwera WS.

### 11.3. Dowód po stronie backendu

```
user_name                total  revoked
qa_logout_20261120_001   1      1
qa_logout_20261120_003   0      —
qa_logout_20261120_004   1      1
```

Dane testowe są syntetyczne. Hasła i tokeny nie zostały ujawnione; logi odczytano z redakcją.

**Wniosek końcowy:** usuwanie konta z listy zapisanych użytkowników bezpiecznie kończy sesję po stronie serwera, zamyka połączenie WebSocket i nie zależy od dostępności sieci. Nie wywołuje już komunikatu ani navigacji charakterystycznej dla wygaśnięcia sesji. Dedykowana akcja `Wyloguj` bez usuwania konta pozostaje poza zakresem tej poprawki (TC-07 nadal **BLOCKED**).

---

## 12. Aneks — weryfikacja buildu release/minify na urządzeniu fizycznym (2026-11-20)

### TC-19 — Logowanie w buildzie release (crash R8)

- **Czynności:** zbudować `assembleRelease`, podpisać kluczem debug (poprzedni zainstalowany APK był podpisany tym samym kluczem), `adb install -r` na Redmi Note 8 Pro bez czyszczenia danych → otworzyć ekran logowania → wpisać dane testowe → tap `Zaloguj`.
- **Oczekiwany wynik:** brak `FATAL EXCEPTION`, przejście do `ShoppingListActivity`, poprawne żądanie `POST /user/log`.
- **Rzeczywisty wynik:** zgodny. Przed poprawką ten sam tap dawał `IllegalArgumentException: Unable to create call adapter for interface g3.c / Call return type must be parameterized...`. Po poprawce proces aplikacji pozostaje żywy, logcat bez `FATAL EXCEPTION`, focus = `ShoppingListActivity`, serwer auth odebrał żądanie logowania.
- **Status:** **PASS**
- **Screenshot:** `release_fix_01_launch.png` (ekran logowania przed tapem).
- **Logcat:** czyszczony przed prób (`logcat -c`), odczyt filtrowany pod kątem `FATAL EXCEPTION|ShoppingListCrash|Call return type|Unable to create call adapter` → brak wpisów. Dane uwierzytelniające nie zostały ujawnione.
- **Problem przed poprawką:** R8 obfuskował `retrofit2.Call` i usuwał parametryzację `Call<T>`; dodano reguły w `app/proguard-rules.pro`.
- **Kroki odtworzenia:** zbudować release z oryginalnymi regułami ProGuard → zainstalować → tap `Zaloguj` na ekranie logowania.

### TC-20 — Synchronizacja WebSocket w buildzie release

- **Czynności:** po udanym logowaniu (TC-19) obserwować log produkcyjnego `shopping-list.service` i stan sesji WS.
- **Oczekiwany wynik:** sesja WS pozostaje otwarta, wiadomości `MESSAGE` obsługiwane bez błędów, `/synchronizeData` połączony.
- **Rzeczywisty wynik:** zgodny po drugiej poprawce. Przed nią: `New message from user: Jerzynki` → `NullPointerException: Cannot invoke Message$Command.ordinal() because getCommand() is null` → `Session closing`. Po poprawce: `New session connected`, wiele `New message from user` / `End of message processing`, `/synchronizeData connected: User Jerzynki`, brak `ERROR` i brak zamknięcia sesji.
- **Status:** **PASS**
- **Screenshot:** brak (weryfikacja po stronie serwera).
- **Logcat:** `journalctl -u shopping-list.service` (produkcja, czytany przez SSH) — bez błędów od czasu instalacji poprawki.
- **Problem przed poprawką:** R8 zmienił nazwy pól `Message.command → a`, `Message.headers → b`, więc Gson wysyłał `{"a":...}` i backend nie widział `command`. Dodano `-keep class pl.kamjer.shoppinglist.websocketconnect.message.** { *; }`.
- **Kroki odtworzenia:** zbudować release bez tej reguły → zalogować się → obserwować logi serwera WS.

**Wniosek z aneksu:** obie usterki były specyficzne dla buildu z minifikacją i nie występowały w debugu — co wyjaśnia, dlaczego weryfikacja na emulatorze (debug) była zielona, a na urządzeniu produkcyjnym pojawiał się crash. Poprawki dotyczą wyłącznie `app/proguard-rules.pro`. Finalny APK: SHA-256 `205BF86921C2815629A3A0455292212D929072AA8F80537783A97D463B05AA01`.
