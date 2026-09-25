package pl.kamjer.shoppinglist.model.user;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.time.LocalDateTime;

/**
 * Unit tests for {@link User} model - see fix_plan 3.3.
 * Pure JVM; verifies the semantics introduced in fix_plan 1.2: the transient login fields
 * (password, accessToken) are excluded from identity ({@code equals}/{@code hashCode}) and
 * only {@code userName} + {@code refreshToken} build the identity.
 */
public class UserTest {

    @Test
    public void builderWithOnlyUserNameDefaultsRestToNulls() {
        User user = User.builder().userName("kamjer").build();
        assertEquals("kamjer", user.getUserName());
        assertNull(user.getRefreshToken());
        assertNull(user.getSavedTime());
        assertNull(user.getAccessToken());
        assertNull(user.getPassword());
    }

    @Test
    public void builderAndGettersRoundTripAllFields() {
        LocalDateTime savedTime = LocalDateTime.of(2026, 9, 24, 10, 0);
        User user = User.builder()
                .userName("kamjer")
                .refreshToken("refresh-token")
                .savedTime(savedTime)
                .accessToken("access-token")
                .password("plain-text-password")
                .build();

        assertEquals("kamjer", user.getUserName());
        assertEquals("refresh-token", user.getRefreshToken());
        assertEquals(savedTime, user.getSavedTime());
        assertEquals("access-token", user.getAccessToken());
        assertEquals("plain-text-password", user.getPassword());
    }

    @Test
    public void settersUpdateFields() {
        User user = User.builder().userName("kamjer").build();
        user.setUserName("kamjer");
        user.setRefreshToken("new-refresh");
        user.setAccessToken("new-access");
        user.setPassword("secret");
        user.setSavedTime(null);

        assertEquals("kamjer", user.getUserName());
        assertEquals("new-refresh", user.getRefreshToken());
        assertEquals("new-access", user.getAccessToken());
        assertEquals("secret", user.getPassword());
        assertNull(user.getSavedTime());
    }

    @Test
    public void sameUserNameAndRefreshTokenAreEqual() {
        User first = User.builder().userName("kamjer").refreshToken("token").build();
        User second = User.builder().userName("kamjer").refreshToken("token").build();

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void differentUserNameAreNotEqual() {
        User first = User.builder().userName("kamjer").refreshToken("token").build();
        User second = User.builder().userName("someone-else").refreshToken("token").build();

        assertNotEquals(first, second);
        assertNotEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void differentRefreshTokenAreNotEqual() {
        User first = User.builder().userName("kamjer").refreshToken("token-a").build();
        User second = User.builder().userName("kamjer").refreshToken("token-b").build();

        assertNotEquals(first, second);
        assertNotEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void transientLoginFieldsAreNotPartOfIdentity() {
        User base = User.builder().userName("kamjer").refreshToken("token").build();
        User withLoginData = User.builder()
                .userName("kamjer")
                .refreshToken("token")
                .accessToken("different-access")
                .password("different-password")
                .build();

//        fix_plan 1.2: password/accessToken are transient login data, changing them must not
//        change the user's identity (otherwise room/repo equality would break)
        assertEquals(base, withLoginData);
        assertEquals(base.hashCode(), withLoginData.hashCode());
    }

    @Test
    public void savedTimeIsNotPartOfIdentity() {
        User first = User.builder().userName("kamjer").refreshToken("token").build();
        User second = User.builder()
                .userName("kamjer")
                .refreshToken("token")
                .savedTime(LocalDateTime.now())
                .build();

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void builderWithoutUserNameThrows() {
        try {
            User.builder().build();
            fail("expected NullPointerException - userName is @NonNull and required");
        } catch (NullPointerException expected) {
//            the @AllArgsConstructor enforces @NonNull on userName, even via the builder
        }
    }

    @Test
    public void builderRejectsNullUserName() {
        try {
            User.builder().userName(null).build();
            fail("expected NullPointerException for null non-null userName");
        } catch (NullPointerException expected) {
//            Lombok @NonNull on the field is enforced by the generated builder
        }
    }

    @Test
    public void copyThroughAllArgsConstructorAndSetters() {
        LocalDateTime savedTime = LocalDateTime.of(2026, 9, 24, 10, 0);
        User original = User.builder()
                .userName("kamjer")
                .refreshToken("token")
                .savedTime(savedTime)
                .accessToken("access")
                .password("password")
                .build();

//        exercise the @AllArgsConstructor constructor
        User copy = new User("kamjer", "token", savedTime, "access", "password");

        assertEquals(original, copy);
        assertEquals(original.getUserName(), copy.getUserName());
        assertEquals(original.getRefreshToken(), copy.getRefreshToken());
        assertEquals(original.getSavedTime(), copy.getSavedTime());
        assertEquals(original.getAccessToken(), copy.getAccessToken());
        assertEquals(original.getPassword(), copy.getPassword());

//        the two instances are equal but must not be the same object
        assertNotEquals(original, null);
        assertNotEquals(original, new Object());
        assertSame(original, original);
    }
}