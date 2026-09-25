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

import pl.kamjer.shoppinglist.model.shopping_list.AmountType;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItem;

@Dao
public interface AmountTypeDao {

    @Insert
    Long insertAmountType(AmountType amountType);

    @Update
    void updateShoppingItem(ShoppingItem shoppingItems);

    @Update
    void updateShoppingItems(List<ShoppingItem> shoppingItems);

    @Update
    void updateAmountType(AmountType amountType);

    @Transaction
    default void updateAmountTypeAndSavedTime(AmountType amountType, LocalDateTime savedTime) {
        updateAmountType(amountType);
        updateUsersSavedTime(savedTime, amountType.getUserName());
    }

    @Delete
    void deleteAmountType(AmountType amountType);

    @Transaction
    default void deleteAmountTypeAndSavedTime(AmountType amountType, LocalDateTime savedTime) {
        deleteAmountType(amountType);
        updateUsersSavedTime(savedTime, amountType.getUserName());
    }

    @Query("SELECT * FROM SHOPPING_ITEM WHERE local_item_amount_type_id=:localAmountTypeId")
    List<ShoppingItem> findAllShoppingItemsForAmountType(Long localAmountTypeId);

    @Transaction
    default void deleteAmountTypeSoft(AmountType amountType) {
        List<ShoppingItem> shoppingItems = findAllShoppingItemsForAmountType(amountType.getLocalAmountTypeId());
        shoppingItems.forEach(shoppingItem -> shoppingItem.setDeleted(true));
        updateShoppingItems(shoppingItems);
//        if amount type is not on a server database (amount type id is 0) delete it hard
        if (amountType.getAmountTypeId() != 0) {
            amountType.setDeleted(true);
            updateAmountType(amountType);
        } else {
            deleteAmountType(amountType);
        }
    }

    @Transaction
    default void updateAmountTypeFlag(AmountType amountType) {
        if (amountType.getAmountTypeId() != 0) {
            amountType.setUpdated(true);
        }
        updateAmountType(amountType);
    }

    @Transaction
    @Query("SELECT * FROM AMOUNT_TYPE WHERE deleted=0 AND user_name=:userName")
    LiveData<List<AmountType>> findAllAmountType(String userName);

    @Transaction
    @Query("SELECT * FROM AMOUNT_TYPE WHERE user_name=:userName")
    List<AmountType> findAllAmountTypeForUserToBeUpdated(String userName);

    @Query("Update USER SET saved_time = :savedTime WHERE user_name=:userName")
    void updateUsersSavedTime(LocalDateTime savedTime, String userName);
}
