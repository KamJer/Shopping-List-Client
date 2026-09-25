package pl.kamjer.shoppinglist.util.validation;

import pl.kamjer.shoppinglist.model.user.User;

public class UserValidator {

    public static boolean isUserValid(User user) {
//        defensive: a half-populated User (e.g. fabricated in a test or after a crash) must never NPE here
        return user != null
                && user.getUserName() != null
                && !user.getUserName().isEmpty();
    }
}
