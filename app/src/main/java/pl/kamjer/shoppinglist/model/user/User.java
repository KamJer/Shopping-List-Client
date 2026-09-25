package pl.kamjer.shoppinglist.model.user;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@AllArgsConstructor
@NoArgsConstructor
@Builder
@Setter
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Entity(tableName = "USER")
public class User {

    @ColumnInfo(name = "user_name")
    @PrimaryKey
    @NonNull
    @EqualsAndHashCode.Include
    private String userName;
    @ColumnInfo(name = "refresh_token")
    @EqualsAndHashCode.Include
    private String refreshToken;
    @ColumnInfo(name = "saved_time")
    private LocalDateTime savedTime;

    @Ignore
    private String accessToken;

    /**
     * Plain-text password, used ONLY while logging in / registering on the server
     * (see {@link pl.kamjer.shoppinglist.util.ServiceUtil#userToUserDto}).
     * Never persisted - after a successful login the refresh token goes into
     * {@link #refreshToken}, not here (fix_plan 1.2).
     */
    @Ignore
    private String password;
}
