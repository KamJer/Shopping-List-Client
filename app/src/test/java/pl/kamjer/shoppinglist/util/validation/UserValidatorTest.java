package pl.kamjer.shoppinglist.util.validation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import pl.kamjer.shoppinglist.model.user.User;

/**
 * Unit tests for {@link UserValidator} - pure validation logic used by the login dialogs.
 * The null guards are defensive: a half-populated {@link User} must not make the login flow crash.
 */
public class UserValidatorTest {

    @Test
    public void validUserNameIsAccepted() {
        User user = User.builder().userName("kamjer").build();
        assertTrue(UserValidator.isUserValid(user));
    }

    @Test
    public void emptyUserNameIsRejected() {
        User user = User.builder().userName("").build();
        assertFalse(UserValidator.isUserValid(user));
    }

    @Test
    public void whitespaceOnlyUserNameIsAccepted() {
//        existing behaviour preserved - only emptiness is validated, not trimming
        User user = User.builder().userName("   ").build();
        assertTrue(UserValidator.isUserValid(user));
    }

    @Test
    public void nullUserIsRejected() {
        assertFalse(UserValidator.isUserValid(null));
    }

    @Test
    public void nullUserNameIsRejected() {
        try {
            User.builder().userName(null).build();
        } catch (NullPointerException ignored) {
//            @AllArgsConstructor enforces @NonNull, the validator can never see a null userName
//            from a normally built User anyway
        }
        User user = new User();
        assertFalse(UserValidator.isUserValid(user));
    }
}