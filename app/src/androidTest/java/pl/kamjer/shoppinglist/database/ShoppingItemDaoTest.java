package pl.kamjer.shoppinglist.database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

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
public class ShoppingItemDaoTest {

    private ShoppingDatabase db;
    private UserDao userDao;
    private ShoppingItemDao shoppingItemDao;
    private UtilDao utilDao;

    private String userName = "testUser";
    private long categoryId;
    private long amountTypeId;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, ShoppingDatabase.class)
                .allowMainThreadQueries()
                .build();
        userDao = db.getUserDao();
        shoppingItemDao = db.getShoppingItemDao();
        utilDao = db.getUtilDao();

        User user = User.builder().userName(userName).refreshToken("refresh").build();
        userDao.insertUser(user);

        Category category = Category.builder().categoryName("cat").userName(userName).index(0).build();
        categoryId = utilDao.insertCategory(category);

        AmountType amountType = AmountType.builder().typeName("kg").userName(userName).build();
        amountTypeId = utilDao.insertAmountType(amountType);
    }

    @After
    public void tearDown() {
        db.close();
    }

    private ShoppingItem newItem(String name, double amount) {
        return ShoppingItem.builder()
                .itemName(name)
                .amount(amount)
                .localItemAmountTypeId(amountTypeId)
                .localItemCategoryId(categoryId)
                .bought(false)
                .movedToBought(false)
                .userName(userName)
                .build();
    }

    @Test
    public void deleteShoppingItemsSoftMarksAllItemsDeleted() {
        ShoppingItem first = newItem("mleko", 1.0);
        first.setLocalShoppingItemId(shoppingItemDao.insertShoppingItem(first));
        ShoppingItem second = newItem("chleb", 2.0);
        second.setLocalShoppingItemId(shoppingItemDao.insertShoppingItem(second));

        shoppingItemDao.deleteShoppingItemsSoft(List.of(first, second));

        List<ShoppingItem> all = shoppingItemDao.findAllShoppingItemsForUser(userName);
        assertEquals(2, all.size());
        assertTrue(all.stream().allMatch(ShoppingItem::isDeleted));
    }

    @Test
    public void insertShoppingItemSmartMergesMatchingItemByKey() {
        ShoppingItem existing = newItem("mleko", 1.0);
        existing.setLocalShoppingItemId(shoppingItemDao.insertShoppingItem(existing));

        ShoppingItem incoming = newItem("mleko", 2.0);
        User user = userDao.findUserByUserNameBlock(userName);
        shoppingItemDao.insertShoppingItemSmart(incoming, user);

        List<ShoppingItem> all = shoppingItemDao.findAllShoppingItemsForUser(userName);
        assertEquals("identical item should be merged, not inserted", 1, all.size());
        assertEquals(3.0, all.get(0).getAmount(), 0.0001);
    }

    @Test
    public void insertShoppingItemSmartInsertsNewItemOnMismatch() {
        ShoppingItem existing = newItem("mleko", 1.0);
        existing.setLocalShoppingItemId(shoppingItemDao.insertShoppingItem(existing));

        ShoppingItem other = newItem("chleb", 2.0);
        User user = userDao.findUserByUserNameBlock(userName);
        shoppingItemDao.insertShoppingItemSmart(other, user);

        List<ShoppingItem> all = shoppingItemDao.findAllShoppingItemsForUser(userName);
        assertEquals(2, all.size());
    }

    @Test
    public void insertShoppingItemSmartMergesCaseAndWhitespaceVariants() {
        ShoppingItem existing = newItem("Mleko", 1.0);
        existing.setLocalShoppingItemId(shoppingItemDao.insertShoppingItem(existing));

        ShoppingItem incoming = newItem("  mleko  ", 2.0);
        User user = userDao.findUserByUserNameBlock(userName);
        shoppingItemDao.insertShoppingItemSmart(incoming, user);

        List<ShoppingItem> all = shoppingItemDao.findAllShoppingItemsForUser(userName);
        assertEquals("name variants should merge like the web client (trim + lower case)", 1, all.size());
        assertEquals(3.0, all.get(0).getAmount(), 0.0001);
    }

    @Test
    public void insertShoppingItemSmartMergesIntoBoughtItemIgnoringBoughtFlag() {
        ShoppingItem existing = newItem("mleko", 1.0);
        existing.setBought(true);
        existing.setLocalShoppingItemId(shoppingItemDao.insertShoppingItem(existing));

        ShoppingItem incoming = newItem("mleko", 2.0);
        User user = userDao.findUserByUserNameBlock(userName);
        shoppingItemDao.insertShoppingItemSmart(incoming, user);

        List<ShoppingItem> all = shoppingItemDao.findAllShoppingItemsForUser(userName);
        assertEquals("bought flag should be ignored when merging (web semantics)", 1, all.size());
        assertEquals(3.0, all.get(0).getAmount(), 0.0001);
        assertTrue("merged item should keep its bought status", all.get(0).isBought());
    }

    @Test
    public void insertShoppingItemSmartDoesNotMergeIntoSoftDeletedItem() {
        ShoppingItem existing = newItem("mleko", 1.0);
        existing.setLocalShoppingItemId(shoppingItemDao.insertShoppingItem(existing));
        existing.setDeleted(true);
        shoppingItemDao.updateShoppingItem(existing);

        ShoppingItem incoming = newItem("mleko", 2.0);
        User user = userDao.findUserByUserNameBlock(userName);
        shoppingItemDao.insertShoppingItemSmart(incoming, user);

        List<ShoppingItem> all = shoppingItemDao.findAllShoppingItemsForUser(userName);
        assertEquals("soft-deleted item should not absorb new additions", 2, all.size());
    }

    @Test
    public void updateShoppingItemsAmountTypeAndDeleteAmountTypeMovesItemsAndMarksTypeDeleted() {
        ShoppingItem first = newItem("mleko", 1.0);
        shoppingItemDao.insertShoppingItem(first);

        AmountType oldType = utilDao.loadAllAmountType().get(0);
        AmountType newType = AmountType.builder().typeName("szt").userName(userName).build();
        utilDao.insertAmountType(newType);

        shoppingItemDao.updateShoppingItemsAmountTypeAndDeleteAmountType(oldType, newType);

        List<ShoppingItem> all = shoppingItemDao.findAllShoppingItemsForUser(userName);
        assertEquals(1, all.size());
        assertEquals("items should now point to the surviving amount type",
                newType.getLocalAmountTypeId(), all.get(0).getLocalItemAmountTypeId());
        assertTrue("the replaced amount type should be soft-deleted", oldType.isDeleted());
        assertNotNull("surviving amount type must still exist", findAmountType(newType));
    }

    private AmountType findAmountType(AmountType amountType) {
        return utilDao.loadAllAmountType().stream()
                .filter(candidate -> candidate.getLocalAmountTypeId() == amountType.getLocalAmountTypeId())
                .findFirst()
                .orElse(null);
    }
}