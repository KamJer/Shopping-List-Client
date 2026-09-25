package pl.kamjer.shoppinglist.database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;

import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class ShoppingDatabaseMigrationTest {

    private SupportSQLiteDatabase db;
    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        SupportSQLiteOpenHelper.Factory factory = new FrameworkSQLiteOpenHelperFactory();
        SupportSQLiteOpenHelper.Configuration configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
                .callback(new SupportSQLiteOpenHelper.Callback(1) {
                    @Override
                    public void onCreate(SupportSQLiteDatabase db) {
                    }

                    @Override
                    public void onUpgrade(SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                    }
                })
                .name("shopping_migration_test.db")
                .build();
        db = factory.create(configuration).getWritableDatabase();
    }

    @After
    public void tearDown() throws Exception {
        db.close();
        context.deleteDatabase("shopping_migration_test.db");
    }

    private List<String> columnsOf(String table) {
        List<String> columns = new ArrayList<>();
        Cursor cursor = db.query("PRAGMA table_info(`" + table + "`)");
        while (cursor.moveToNext()) {
            columns.add(cursor.getString(cursor.getColumnIndexOrThrow("name")));
        }
        cursor.close();
        return columns;
    }

    @Test
    public void migration_2_3_renamesPasswordToRefreshTokenAndPreservesData() {
        db.execSQL("CREATE TABLE IF NOT EXISTS `USER` (" +
                "`user_name` TEXT NOT NULL, " +
                "`password` TEXT, " +
                "`saved_time` TEXT, " +
                "PRIMARY KEY(`user_name`))");
        db.execSQL("INSERT INTO `USER` (`user_name`, `password`, `saved_time`) " +
                "VALUES ('testUser', 'refresh_placeholder', '2026-09-25T10:00:00')");

        ShoppingDatabase.MIGRATION_2_3.migrate(db);

        List<String> columns = columnsOf("USER");
        assertTrue("refresh_token column expected", columns.contains("refresh_token"));
        assertFalse("password column should not remain", columns.contains("password"));

        Cursor cursor = db.query("SELECT `user_name`, `refresh_token`, `saved_time` FROM `USER`");
        assertTrue(cursor.moveToFirst());
        assertEquals("testUser", cursor.getString(0));
        assertEquals("refresh_placeholder", cursor.getString(1));
        assertEquals("2026-09-25T10:00:00", cursor.getString(2));
        assertFalse(cursor.moveToNext());
        cursor.close();
    }

    @Test
    public void migration_1_2_addsIndexColumnToCategory() {
        db.execSQL("CREATE TABLE IF NOT EXISTS `Category` (" +
                "`local_category_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`category_id` INTEGER NOT NULL, " +
                "`category_name` TEXT, " +
                "`user_name` TEXT NOT NULL, " +
                "`updated` INTEGER NOT NULL, " +
                "`deleted` INTEGER NOT NULL)");

        ShoppingDatabase.MIGRATION_1_2.migrate(db);

        List<String> columns = columnsOf("Category");
        assertTrue("index column expected after MIGRATION_1_2", columns.contains("index"));
    }
}