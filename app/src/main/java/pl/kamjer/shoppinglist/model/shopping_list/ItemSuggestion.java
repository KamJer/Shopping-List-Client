package pl.kamjer.shoppinglist.model.shopping_list;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Local category and amount type ids suggested for a new shopping item,
 * taken from an existing item with the same normalized name.
 */
@AllArgsConstructor
@Getter
public class ItemSuggestion {

    private final long localItemCategoryId;
    private final long localItemAmountTypeId;
}