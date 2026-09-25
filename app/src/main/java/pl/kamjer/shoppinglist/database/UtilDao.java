package pl.kamjer.shoppinglist.database;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

import pl.kamjer.shoppinglist.model.shopping_list.AmountType;
import pl.kamjer.shoppinglist.model.shopping_list.Category;
import pl.kamjer.shoppinglist.model.shopping_list.ModifyState;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItem;
import pl.kamjer.shoppinglist.model.user.User;
import pl.kamjer.shoppinglist.util.exception.NoUserFoundException;

@Dao
public interface UtilDao {

    Lock lock = new ReentrantLock();

    @Transaction
    @Query("SELECT * FROM AMOUNT_TYPE")
    List<AmountType> loadAllAmountType();

    @Transaction
    @Query("SELECT * FROM CATEGORY")
    List<Category> loadAllCategories();

    @Transaction
    @Query("SELECT * FROM SHOPPING_ITEM")
    List<ShoppingItem> loadAllShoppingItems();

    @Insert
    Long insertAmountType(AmountType amountType);

    @Insert
    Long insertCategory(Category category);

    @Insert
    Long insertShoppingItem(ShoppingItem shoppingItem);

    @Delete
    void deleteListAmountType(List<AmountType> amountType);

    @Delete
    void deleteListCategory(List<Category> category);

    @Delete
    void deleteListShoppingItem(List<ShoppingItem> shoppingItem);

    @Update
    void updateShoppingItem(ShoppingItem shoppingItems);

    @Update
    void updateAmountType(AmountType amountTypes);

    @Update
    void updateCategory(Category categories);

    @Update
    void updateUser(User user);

    //        fix_plan 2.1: every per-element "does it exist / find by id" lookup here used to scan the whole
//        list for each element (O(n^2) on a full sync). Maps keyed by server id / by equality give O(1).
    static Map<Long, AmountType> toAmountTypeMap(List<AmountType> amountTypes) {
        return amountTypes.stream().collect(Collectors.toMap(AmountType::getAmountTypeId, amountType -> amountType, (a, b) -> a));
    }

    static Map<Long, Category> toCategoryMap(List<Category> categories) {
        return categories.stream().collect(Collectors.toMap(Category::getCategoryId, category -> category, (a, b) -> a));
    }

    static Map<Long, ShoppingItem> toShoppingItemMap(List<ShoppingItem> shoppingItems) {
        return shoppingItems.stream().collect(Collectors.toMap(ShoppingItem::getShoppingItemId, shoppingItem -> shoppingItem, (a, b) -> a));
    }

    static Map<ShoppingItem, ShoppingItem> toShoppingItemEqualsMap(List<ShoppingItem> shoppingItems) {
//        keyed by equals()/hashCode() (localItemAmountTypeId + itemName + bought; stable under the mutations
//        smartInsert does, since shoppingItemId/amount are NOT part of equals)
        return shoppingItems.stream().collect(Collectors.toMap(shoppingItem -> shoppingItem, shoppingItem -> shoppingItem, (a, b) -> a));
    }

    @Transaction
    default void insertAllElements(List<AmountType> amountTypes, List<Category> categories, List<ShoppingItem> shoppingItems) {
        lock.lock();
        try {
            List<AmountType> amountTypesFromDb = loadAllAmountType();
            List<Category> categoriesFromDb = loadAllCategories();
            List<ShoppingItem> shoppingItemsFromDb = loadAllShoppingItems();

            Map<Long, AmountType> amountTypeMapFromDb = toAmountTypeMap(amountTypesFromDb);
            Map<Long, Category> categoryMapFromDb = toCategoryMap(categoriesFromDb);
            Map<Long, ShoppingItem> shoppingItemMapFromDb = toShoppingItemMap(shoppingItemsFromDb);
            Map<ShoppingItem, ShoppingItem> shoppingItemsFromDbByEquals = toShoppingItemEqualsMap(shoppingItemsFromDb);

            amountTypes.forEach(amountType -> {
                if (!amountTypeMapFromDb.containsKey(amountType.getAmountTypeId())) {
                    amountType.setLocalAmountTypeId(insertAmountType(amountType));
                    amountTypeMapFromDb.put(amountType.getAmountTypeId(), amountType);
                }
            });
            categories.forEach(category -> {
                if (!categoryMapFromDb.containsKey(category.getCategoryId())) {
                    category.setLocalCategoryId(insertCategory(category));
                    categoryMapFromDb.put(category.getCategoryId(), category);
                }
            });

            shoppingItems
                    .forEach(shoppingItem -> {
                        shoppingItem.setLocalItemAmountTypeId(getLocalAmountTypeIdForShoppingItem(amountTypeMapFromDb, shoppingItem));
                        shoppingItem.setLocalItemCategoryId(getLocalCategoryIdForShoppingItem(categoryMapFromDb, shoppingItem));
                        if (!shoppingItemMapFromDb.containsKey(shoppingItem.getShoppingItemId())) {
                            smartInsertShoppingItem(shoppingItem, shoppingItemsFromDbByEquals);
                        }
                    });
        } finally {
            lock.unlock();
        }
    }

    default void smartInsertShoppingItem(ShoppingItem shoppingItem, Map<ShoppingItem, ShoppingItem> shoppingItemsFromDbByEquals) {
//        O(1) equals-lookup instead of a linear scan per item (fix_plan 2.1)
        ShoppingItem existingItem = shoppingItemsFromDbByEquals.get(shoppingItem);
        if (existingItem != null) {
            existingItem.setShoppingItemId(shoppingItem.getShoppingItemId());
            existingItem.setAmount(shoppingItem.getAmount());
            updateShoppingItem(existingItem);
        } else {
            shoppingItem.setLocalShoppingItemId(insertShoppingItem(shoppingItem));
        }
    }

    @Transaction
    default void deleteAllElements(List<AmountType> amountTypes, List<Category> categories, List<ShoppingItem> shoppingItems) {
        lock.lock();
        try {
            List<AmountType> amountTypesFromDb = loadAllAmountType();
            List<Category> categoriesFromDb = loadAllCategories();
            List<ShoppingItem> shoppingItemsFromDb = loadAllShoppingItems();

            Map<Long, AmountType> amountTypeMapFromDb = toAmountTypeMap(amountTypesFromDb);
            Map<Long, Category> categoryMapFromDb = toCategoryMap(categoriesFromDb);
            Map<Long, ShoppingItem> shoppingItemMapFromDb = toShoppingItemMap(shoppingItemsFromDb);

            shoppingItems.forEach(shoppingItem -> {
                shoppingItem.setLocalItemAmountTypeId(getLocalAmountTypeIdForShoppingItem(amountTypeMapFromDb, shoppingItem));
                shoppingItem.setLocalItemCategoryId(getLocalCategoryIdForShoppingItem(categoryMapFromDb, shoppingItem));
                shoppingItem.setLocalShoppingItemId(getLocalShoppingItemIdForShoppingItem(shoppingItemMapFromDb, shoppingItem));
            });
            deleteListShoppingItem(shoppingItems);
            amountTypes.forEach(amountType ->
                    amountType.setLocalAmountTypeId(getLocalAmountTypeId(amountTypeMapFromDb, amountType)));
            deleteListAmountType(amountTypes);
            categories.forEach(category ->
                    category.setLocalCategoryId(getLocalCategoryId(categoryMapFromDb, category)));
            deleteListCategory(categories);
        } finally {
            lock.unlock();
        }
    }

    @Transaction
    default void deleteAll(User user) {
        deleteAmountTypeByUserName(user.getUserName());
        deleteCategoryByUserName(user.getUserName());
        deleteShoppingItemByUserName(user.getUserName());
    }

    @Transaction
    @Query("DELETE FROM AMOUNT_TYPE WHERE user_name = :userName")
    void deleteAmountTypeByUserName(String userName);

    @Transaction
    @Query("DELETE FROM CATEGORY WHERE user_name = :userName")
    void deleteCategoryByUserName(String userName);

    @Transaction
    @Query("DELETE FROM SHOPPING_ITEM WHERE user_name = :userName")
    void deleteShoppingItemByUserName(String userName);

    @Transaction
    default void updateAllElements(List<AmountType> amountTypes, List<Category> categories, List<ShoppingItem> shoppingItems) {
        lock.lock();
        try {
            List<AmountType> amountTypesFromDb = loadAllAmountType();
            List<Category> categoriesFromDb = loadAllCategories();
            List<ShoppingItem> shoppingItemsFromDb = loadAllShoppingItems();

            Map<Long, AmountType> amountTypeMapFromDb = toAmountTypeMap(amountTypesFromDb);
            Map<Long, Category> categoryMapFromDb = toCategoryMap(categoriesFromDb);
            Map<Long, ShoppingItem> shoppingItemMapFromDb = toShoppingItemMap(shoppingItemsFromDb);

            amountTypes.forEach(amountType -> {
                if (amountType.getLocalAmountTypeId() == 0L) {
                    amountType.setLocalAmountTypeId(getLocalAmountTypeId(amountTypeMapFromDb, amountType));
                }
                amountType.setUpdated(false);
                updateAmountType(amountType);
            });
            categories.forEach(category -> {
                if (category.getLocalCategoryId() == 0L) {
                    category.setLocalCategoryId(getLocalCategoryId(categoryMapFromDb, category));
                }
                category.setUpdated(false);
                updateCategory(category);
            });

            shoppingItems.forEach(shoppingItem -> {
//            this item necessary has this amountTypes in a database if it does not it need to throw exception
                shoppingItem.setLocalItemAmountTypeId(getLocalAmountTypeIdForShoppingItem(amountTypeMapFromDb, shoppingItem));
                shoppingItem.setLocalItemCategoryId(getLocalCategoryIdForShoppingItem(categoryMapFromDb, shoppingItem));
                if (shoppingItem.getLocalShoppingItemId() == 0L) {
                    shoppingItem.setLocalShoppingItemId(getLocalShoppingItemIdForShoppingItem(shoppingItemMapFromDb, shoppingItem));
                }
                shoppingItem.setUpdated(false);
                updateShoppingItem(shoppingItem);
            });
        } finally {
            lock.unlock();
        }
    }

    @Transaction
    default void synchronizeData(Map<ModifyState, List<AmountType>> amountTypes,
                                 Map<ModifyState, List<Category>> categories,
                                 Map<ModifyState, List<ShoppingItem>> shoppingItems,
                                 User user,
                                 LocalDateTime savedTime,
                                 boolean dirty) {
        if (dirty) {
            deleteAll(user);
        }
        insertAllElements(
                Optional.ofNullable(amountTypes.get(ModifyState.INSERT)).orElseGet(ArrayList::new),
                Optional.ofNullable(categories.get(ModifyState.INSERT)).orElseGet(ArrayList::new),
                Optional.ofNullable(shoppingItems.get(ModifyState.INSERT)).orElseGet(ArrayList::new));
        updateAllElements(
                Optional.ofNullable(amountTypes.get(ModifyState.UPDATE)).orElseGet(ArrayList::new),
                Optional.ofNullable(categories.get(ModifyState.UPDATE)).orElseGet(ArrayList::new),
                Optional.ofNullable(shoppingItems.get(ModifyState.UPDATE)).orElseGet(ArrayList::new));
        deleteAllElements(
                Optional.ofNullable(amountTypes.get(ModifyState.DELETE)).orElseGet(ArrayList::new),
                Optional.ofNullable(categories.get(ModifyState.DELETE)).orElseGet(ArrayList::new),
                Optional.ofNullable(shoppingItems.get(ModifyState.DELETE)).orElseGet(ArrayList::new));
        user.setSavedTime(savedTime);
        updateUser(user);
    }

    default Long getLocalAmountTypeIdForShoppingItem(Map<Long, AmountType> amountTypes, ShoppingItem shoppingItem) {
        return Optional.ofNullable(amountTypes.get(shoppingItem.getItemAmountTypeId()))
                .map(AmountType::getLocalAmountTypeId)
                .orElseThrow(() -> new NoUserFoundException("No AmountType found for that id: " + shoppingItem.getItemAmountTypeId()));
    }

    default Long getLocalCategoryIdForShoppingItem(Map<Long, Category> category, ShoppingItem shoppingItem) {
        return Optional.ofNullable(category.get(shoppingItem.getItemCategoryId()))
                .map(Category::getLocalCategoryId)
                .orElseThrow(() -> new NoUserFoundException("No Category found for that id: " + shoppingItem.getItemCategoryId()));
    }

    default Long getLocalShoppingItemIdForShoppingItem(Map<Long, ShoppingItem> shoppingItems, ShoppingItem shoppingItem) {
        return Optional.ofNullable(shoppingItems.get(shoppingItem.getShoppingItemId()))
                .map(ShoppingItem::getLocalShoppingItemId)
                .orElseThrow(() -> new NoUserFoundException("No ShoppingItem found for that id: " + shoppingItem.getShoppingItemId()));
    }

    default Long getLocalAmountTypeId(Map<Long, AmountType> amountTypes, AmountType amountType) {
        return Optional.ofNullable(amountTypes.get(amountType.getAmountTypeId()))
                .map(AmountType::getLocalAmountTypeId)
//                if element does not exist in database it will insert it to it androidx return it local id
                .orElseGet(() -> insertAmountType(amountType));
    }

    default Long getLocalCategoryId(Map<Long, Category> categories, Category category) {
        return Optional.ofNullable(categories.get(category.getCategoryId()))
                .map(Category::getLocalCategoryId)
                .orElse(0L);
    }
}
