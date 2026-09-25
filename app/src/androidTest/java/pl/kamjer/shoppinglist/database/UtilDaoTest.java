package pl.kamjer.shoppinglist.database;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

import pl.kamjer.shoppinglist.model.shopping_list.AmountType;
import pl.kamjer.shoppinglist.model.shopping_list.Category;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItem;
import pl.kamjer.shoppinglist.model.user.User;

@RunWith(AndroidJUnit4.class)
public class UtilDaoTest {

    private ShoppingDatabase db;
    private UserDao userDao;
    private UtilDao utilDao;

    private String userName = "testUser";

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, ShoppingDatabase.class)
                .allowMainThreadQueries()
                .build();
        userDao = db.getUserDao();
        utilDao = db.getUtilDao();

        userDao.insertUser(User.builder().userName(userName).refreshToken("refresh").build());
    }

    @After
    public void tearDown() {
        db.close();
    }

    @Test
    public void insertAllElementsIsIdempotentForKnownServerIds() {
        AmountType first = AmountType.builder().amountTypeId(1).typeName("kg").userName(userName).build();
        utilDao.insertAmountType(first);
        Category category = Category.builder()
                .categoryId(1)
                .categoryName("cat")
                .userName(userName)
                .index(0)
                .build();
        utilDao.insertCategory(category);

        AmountType duplicate = AmountType.builder().amountTypeId(1).typeName("kg").userName(userName).build();
        Category duplicateCategory = Category.builder()
                .categoryId(1)
                .categoryName("cat")
                .userName(userName)
                .index(0)
                .build();
        utilDao.insertAllElements(
                List.of(duplicate),
                List.of(duplicateCategory),
                List.of());

        assertEquals("known server ids must not be re-inserted", 1, utilDao.loadAllAmountType().size());
        assertEquals("known server ids must not be re-inserted", 1, utilDao.loadAllCategories().size());
    }

    @Test
    public void smartInsertShoppingItemUpdatesMatchingLocalRow() {
        AmountType amountType = AmountType.builder().amountTypeId(1).typeName("kg").userName(userName).build();
        long localAmountTypeId = utilDao.insertAmountType(amountType);
        Category category = Category.builder()
                .categoryId(1)
                .categoryName("cat")
                .userName(userName)
                .index(0)
                .build();
        long localCategoryId = utilDao.insertCategory(category);

        ShoppingItem local = ShoppingItem.builder()
                .itemName("mleko")
                .amount(1.0)
                .localItemAmountTypeId(localAmountTypeId)
                .localItemCategoryId(localCategoryId)
                .bought(false)
                .movedToBought(false)
                .userName(userName)
                .build();
        utilDao.insertShoppingItem(local);

        ShoppingItem incoming = ShoppingItem.builder()
                .shoppingItemId(7)
                .itemName("mleko")
                .amount(3.0)
                .itemAmountTypeId(1)
                .itemCategoryId(1)
                .bought(false)
                .movedToBought(false)
                .userName(userName)
                .build();
        utilDao.insertAllElements(List.of(), List.of(), List.of(incoming));

        List<ShoppingItem> items = utilDao.loadAllShoppingItems();
        assertEquals("equals-matching item should be merged, not inserted", 1, items.size());
        assertEquals(3.0, items.get(0).getAmount(), 0.0001);
        assertEquals("server id should be adopted on merge", 7, items.get(0).getShoppingItemId());
    }
}