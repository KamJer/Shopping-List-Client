package pl.kamjer.shoppinglist.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import pl.kamjer.shoppinglist.model.shopping_list.AmountType;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItem;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItemWithAmountTypeAndCategory;
import pl.kamjer.shoppinglist.model.user.User;

@Dao
public interface ShoppingItemDao {

    @Update
    void updateAmountType(AmountType amountType);

    @Insert
    Long insertShoppingItem(ShoppingItem item);

    @Update
    void updateShoppingItem(ShoppingItem item);

    @Transaction
    default void updateShoppingItemAndSavedTime(ShoppingItem shoppingItem, LocalDateTime savedTime) {
        updateShoppingItem(shoppingItem);
        updateUsersSavedTime(savedTime, shoppingItem.getUserName());
    }

    @Update
    void updateShoppingItems(List<ShoppingItem> shoppingItems);

    @Delete
    void deleteShoppingItem(ShoppingItem shoppingItem);

    @Transaction
    default void deleteShoppingItemAndSavedTime(ShoppingItem shoppingItem, LocalDateTime savedTime) {
        deleteShoppingItem(shoppingItem);
        updateUsersSavedTime(savedTime, shoppingItem.getUserName());
    }

    @Transaction
    default void deleteShoppingItemSoft(ShoppingItem shoppingItem) {
        shoppingItem.setDeleted(true);
        updateShoppingItem(shoppingItem);
    }

    @Transaction
    default void deleteShoppingItemsSoft(List<ShoppingItem> shoppingItems) {
        shoppingItems.forEach(shoppingItem -> shoppingItem.setDeleted(true));
        updateShoppingItems(shoppingItems);
    }

    @Transaction
    default void updateShoppingItemFlag(ShoppingItem shoppingItem) {
        if (shoppingItem.getShoppingItemId() != 0) {
            shoppingItem.setUpdated(true);
        }
        updateShoppingItem(shoppingItem);
    }

    @Transaction
    default void updateShoppingItemsAmountTypeAndDeleteAmountType(AmountType amountTypeToDelete, AmountType amountTypeToChange) {
        List<ShoppingItem> shoppingItems = findAllShoppingItemsForUser(amountTypeToDelete.getLocalAmountTypeId());
        shoppingItems.forEach(shoppingItem -> shoppingItem.setLocalItemAmountTypeId(amountTypeToChange.getLocalAmountTypeId()));
        updateShoppingItems(shoppingItems);
        amountTypeToDelete.setDeleted(true);
        updateAmountType(amountTypeToDelete);
    }

    @Query("SELECT * FROM SHOPPING_ITEM WHERE user_name=:userName AND deleted=0 AND LOWER(TRIM(item_name))=:normalizedItemName AND local_item_amount_type_id=:localItemAmountTypeId LIMIT 1")
    ShoppingItem findShoppingItemByKey(String userName, String normalizedItemName, long localItemAmountTypeId);

    /**
     * Most recently inserted non-deleted item with the same normalized name
     * (trim + lower case), used to suggest category and amount type in the
     * add-item dialog. The entity has no per-item saved time, so ties are
     * broken by local id DESC (most recently inserted first).
     */
    @Query("SELECT * FROM SHOPPING_ITEM WHERE user_name=:userName AND deleted=0 AND LOWER(TRIM(item_name))=:normalizedItemName ORDER BY local_shopping_item_id DESC LIMIT 1")
    ShoppingItem findLatestShoppingItemByName(String userName, String normalizedItemName);

    /**
     * Non-deleted items whose normalized name (trim + lower case) starts with
     * the given prefix, most recently inserted first. Used by the add-item
     * dialog name autocomplete. The prefix must already be trimmed, lower
     * cased and escaped for LIKE (backslash, percent, underscore) by the
     * caller.
     */
    @Query("SELECT * FROM SHOPPING_ITEM WHERE user_name=:userName AND deleted=0 AND LOWER(TRIM(item_name)) LIKE :namePrefix || '%' ESCAPE '\\' ORDER BY local_shopping_item_id DESC LIMIT 20")
    List<ShoppingItem> findShoppingItemsByNamePrefix(String userName, String namePrefix);

    /**
     * Inserts the item, merging it into an existing non-deleted item with the same
     * normalized name (trim + lower case) and amount type, mirroring the web client's
     * mergeOrAddShoppingItem deduplication rule. Returns true when merged into an
     * existing item, false when a new row was inserted.
     */
    @Transaction
    default boolean insertShoppingItemSmart(ShoppingItem shoppingItem, User user) {
        ShoppingItem existing = findShoppingItemByKey(user.getUserName(), shoppingItem.getItemName().trim().toLowerCase(Locale.ROOT), shoppingItem.getLocalItemAmountTypeId());
        if (existing != null) {
            existing.setAmount(existing.getAmount() + shoppingItem.getAmount());
            updateShoppingItemFlag(existing);
            return true;
        }
        shoppingItem.setLocalShoppingItemId(insertShoppingItem(shoppingItem));
        return false;
    }

    @Transaction
    @Query("SELECT * FROM SHOPPING_ITEM WHERE deleted=0 AND user_name=:userName")
    LiveData<List<ShoppingItemWithAmountTypeAndCategory>> findAllShoppingItemsWithAmountTypeAndCategory(String userName);

    @Query("SELECT * FROM SHOPPING_ITEM WHERE user_name=:userName")
    List<ShoppingItem> findAllShoppingItemsForUser(String userName);

    @Query("SELECT * FROM SHOPPING_ITEM WHERE user_name=:userName")
    LiveData<List<ShoppingItem>> findAllShoppingItemsForUserLiveData(String userName);

    @Query("SELECT * FROM SHOPPING_ITEM WHERE user_name=:userName")
    List<ShoppingItem> loadAllShoppingItemsForUser(String userName);

    @Transaction
    @Query("SELECT * FROM SHOPPING_ITEM WHERE deleted=0 AND user_name=:userName AND local_item_amount_type_id=:localAmountTypeId")
    LiveData<List<ShoppingItem>> loadShoppingItemByAmountTypeIdToBeUpdated(String userName, long localAmountTypeId);

    @Query("SELECT * FROM SHOPPING_ITEM WHERE local_item_amount_type_id=:localAmountTypeId")
    List<ShoppingItem> findAllShoppingItemsForUser(Long localAmountTypeId);

    @Query("Update USER SET saved_time = :savedTime WHERE user_name=:userName")
    void updateUsersSavedTime(LocalDateTime savedTime, String userName);

    @Query("SELECT * FROM SHOPPING_ITEM WHERE bought=1 and user_name=:userName")
    LiveData<List<ShoppingItem>> findBoughtShoppingItems(String userName);
}
