package pl.kamjer.shoppinglist.database;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import pl.kamjer.shoppinglist.database.converter.LocalDateTimeStringConverter;
import pl.kamjer.shoppinglist.model.shopping_list.AmountType;
import pl.kamjer.shoppinglist.model.shopping_list.Category;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItem;
import pl.kamjer.shoppinglist.model.user.User;

@Database(entities = {ShoppingItem.class, AmountType.class, Category.class, User.class}, version = 3)
@TypeConverters({LocalDateTimeStringConverter.class})
public abstract class ShoppingDatabase extends RoomDatabase {

    public abstract ShoppingItemDao getShoppingItemDao();
    public abstract CategoryDao getCategoryDao();
    public abstract AmountTypeDao getAmountTypeDao();
    public abstract UtilDao getUtilDao();
    public abstract UserDao getUserDao();

    public static final String DATABASE_NAME = "Shopping_database";

    public static final Migration MIGRATION_1_2 =
            new Migration(1, 2) {
                @Override
                public void migrate(@NonNull SupportSQLiteDatabase db) {
                    db.execSQL(
                            "ALTER TABLE Category ADD COLUMN 'index' INTEGER NOT NULL DEFAULT 0"
                    );
                }
            };

//    fix_plan 1.2: rename USER.password -> USER.refresh_token. A full table-rebuild is used instead of
//    ALTER TABLE RENAME COLUMN because that syntax requires SQLite 3.25+ (API 30+); minSdk is 26.
    public static final Migration MIGRATION_2_3 =
            new Migration(2, 3) {
                @Override
                public void migrate(@NonNull SupportSQLiteDatabase db) {
                    db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `USER_new` (" +
                                    "`user_name` TEXT NOT NULL, " +
                                    "`refresh_token` TEXT, " +
                                    "`saved_time` TEXT, " +
                                    "PRIMARY KEY(`user_name`))"
                    );
                    db.execSQL(
                            "INSERT INTO `USER_new` (`user_name`, `refresh_token`, `saved_time`) " +
                                    "SELECT `user_name`, `password`, `saved_time` FROM `USER`"
                    );
                    db.execSQL("DROP TABLE `USER`");
                    db.execSQL("ALTER TABLE `USER_new` RENAME TO `USER`");
                }
            };
}
