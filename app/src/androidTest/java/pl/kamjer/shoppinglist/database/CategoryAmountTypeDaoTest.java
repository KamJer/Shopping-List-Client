package pl.kamjer.shoppinglist.database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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

import java.time.LocalDateTime;
import java.util.List;

import pl.kamjer.shoppinglist.model.shopping_list.AmountType;
import pl.kamjer.shoppinglist.model.shopping_list.Category;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItem;
import pl.kamjer.shoppinglist.model.user.User;

@RunWith(AndroidJUnit4.class)
public class CategoryAmountTypeDaoTest {

    private ShoppingDatabase db;
    private UserDao userDao;
    private CategoryDao categoryDao;
    private AmountTypeDao amountTypeDao;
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
        categoryDao = db.getCategoryDao();
        amountTypeDao = db.getAmountTypeDao();
        utilDao = db.getUtilDao();

        userDao.insertUser(User.builder().userName(userName).refreshToken("refresh").build());

        Category category = Category.builder().categoryName("cat").userName(userName).index(0).build();
        categoryId = utilDao.insertCategory(category);

        AmountType amountType = AmountType.builder().typeName("kg").userName(userName).build();
        amountTypeId = utilDao.insertAmountType(amountType);
    }

    @After
    public void tearDown() {
        db.close();
    }

    private ShoppingItem newItem(String name) {
        return ShoppingItem.builder()
                .itemName(name)
                .amount(1.0)
                .localItemAmountTypeId(amountTypeId)
                .localItemCategoryId(categoryId)
                .bought(false)
                .movedToBought(false)
                .userName(userName)
                .build();
    }

    @Test
    public void deleteCategorySoftMarksItemsAndCategoryDeleted() {
        ShoppingItem first = newItem("mleko");
        utilDao.insertShoppingItem(first);
        ShoppingItem second = newItem("chleb");
        utilDao.insertShoppingItem(second);

        Category category = categoryDao.findAllCategoryForUserToBeUpdated(userName).get(0);
        category.setCategoryId(1);
        categoryDao.deleteCategorySoft(category);

        List<ShoppingItem> items = categoryDao.findAllShoppingItemsForCategory(categoryId);
        assertEquals(2, items.size());
        assertTrue(items.stream().allMatch(ShoppingItem::isDeleted));
        assertTrue(category.isDeleted());
    }

    @Test
    public void deleteAmountTypeSoftMarksItemsAndTypeDeleted() {
        ShoppingItem first = newItem("mleko");
        utilDao.insertShoppingItem(first);

        AmountType amountType = amountTypeDao.findAllAmountTypeForUserToBeUpdated(userName).get(0);
        amountType.setAmountTypeId(1);
        amountTypeDao.deleteAmountTypeSoft(amountType);

        List<ShoppingItem> items = amountTypeDao.findAllShoppingItemsForAmountType(amountTypeId);
        assertEquals(1, items.size());
        assertTrue(items.get(0).isDeleted());
        assertTrue(amountType.isDeleted());
    }

    @Test
    public void deleteAmountTypeAndSavedTimeDeletesTypeAndUpdatesSavedTime() {
        AmountType amountType = amountTypeDao.findAllAmountTypeForUserToBeUpdated(userName).get(0);
        LocalDateTime savedTime = LocalDateTime.of(2026, 9, 25, 10, 0);

        amountTypeDao.deleteAmountTypeAndSavedTime(amountType, savedTime);

        assertTrue("amount type should be hard-deleted",
                amountTypeDao.findAllAmountTypeForUserToBeUpdated(userName).isEmpty());
        User user = userDao.findUserByUserNameBlock(userName);
        assertEquals(savedTime, user.getSavedTime());
    }

    @Test
    public void updateCategoryFlagSetsUpdatedOnlyForServerRows() {
        Category localOnly = Category.builder().categoryName("local").userName(userName).index(1).build();
        utilDao.insertCategory(localOnly);
        assertFalse("local-only category should not be flagged as updated", localOnly.isUpdated());

        Category serverRow = categoryDao.findAllCategoryForUserToBeUpdated(userName).get(0);
        serverRow.setCategoryId(5);
        categoryDao.updateCategoryFlag(serverRow);
        assertTrue("server-backed category should be flagged as updated", serverRow.isUpdated());
    }
}