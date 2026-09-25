package pl.kamjer.shoppinglist.activity.boughtshoppingitemlist.boughtcategorylistrecyclerviewadapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import lombok.AllArgsConstructor;
import lombok.Setter;
import pl.kamjer.shoppinglist.R;
import pl.kamjer.shoppinglist.model.shopping_list.Category;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItemWithAmountTypeAndCategory;
import pl.kamjer.shoppinglist.util.funcinterface.ModifyShoppingItemAction;
import pl.kamjer.shoppinglist.util.funcinterface.UpdateShoppingItemActonCheckBox;

public class BoughtCategoryListRecyclerViewAdapter extends RecyclerView.Adapter<BoughtCategoryListRecyclerViewHolder>{

    private static final Collator BOUGHT_ITEM_NAME_ORDER = Collator.getInstance(Locale.forLanguageTag("pl-PL"));

    private List<Category> categoryList;
    private List<ShoppingItemWithAmountTypeAndCategory> shoppingItemWithAmountTypeAndCategories;
    private UpdateShoppingItemActonCheckBox checkBoxListener;
    private ModifyShoppingItemAction deleteShoppingItemAction;
    private ModifyShoppingItemAction modifyShoppingItemAction;

//    bought items grouped per category, precomputed once per data update instead of re-filtering
//    the whole list for every row in onBindViewHolder (fix_plan 2.2)
    private Map<Category, List<ShoppingItemWithAmountTypeAndCategory>> shoppingItemWithAmountTypeAndCategoryByCategory = new HashMap<>();

    public BoughtCategoryListRecyclerViewAdapter(List<Category> categoryList,
                                                 List<ShoppingItemWithAmountTypeAndCategory> shoppingItemWithAmountTypeAndCategories,
                                                 UpdateShoppingItemActonCheckBox checkBoxListener,
                                                 ModifyShoppingItemAction deleteShoppingItemAction,
                                                 ModifyShoppingItemAction modifyShoppingItemAction) {
        this.categoryList = categoryList;
        this.shoppingItemWithAmountTypeAndCategories = shoppingItemWithAmountTypeAndCategories;
        this.checkBoxListener = checkBoxListener;
        this.deleteShoppingItemAction = deleteShoppingItemAction;
        this.modifyShoppingItemAction = modifyShoppingItemAction;
        groupItemsByCategory();
    }

    public void setCategoryList(List<Category> categoryList) {
        this.categoryList = categoryList;
        groupItemsByCategory();
    }

    public void setShoppingItemWithAmountTypeAndCategories(List<ShoppingItemWithAmountTypeAndCategory> shoppingItemWithAmountTypeAndCategories) {
        this.shoppingItemWithAmountTypeAndCategories = shoppingItemWithAmountTypeAndCategories;
        groupItemsByCategory();
    }

    private void groupItemsByCategory() {
        Map<Category, List<ShoppingItemWithAmountTypeAndCategory>> grouped = new HashMap<>();
        if (categoryList != null) {
            for (Category category : categoryList) {
                grouped.put(category, new ArrayList<>());
            }
        }
        if (shoppingItemWithAmountTypeAndCategories != null) {
//            bucket in one pass (O(items)), then onBindViewHolder is a single map lookup per row
            for (ShoppingItemWithAmountTypeAndCategory item : shoppingItemWithAmountTypeAndCategories) {
                if (!item.getShoppingItem().isBought()) {
                    continue;
                }
                grouped.computeIfAbsent(item.getCategory(), category -> new ArrayList<>()).add(item);
            }
            for (List<ShoppingItemWithAmountTypeAndCategory> items : grouped.values()) {
                items.sort(Comparator.comparing(
                        s -> s.getShoppingItem().getItemName(),
                        Comparator.nullsLast(BOUGHT_ITEM_NAME_ORDER)));
            }
        }
        shoppingItemWithAmountTypeAndCategoryByCategory = grouped;
    }

    @NonNull
    @Override
    public BoughtCategoryListRecyclerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.bought_category_view_holder_layout, parent, false);
        return new BoughtCategoryListRecyclerViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BoughtCategoryListRecyclerViewHolder holder, int position) {
        Category category = categoryList.get(position);
        List<ShoppingItemWithAmountTypeAndCategory> itemsForCategory = Optional
                .ofNullable(shoppingItemWithAmountTypeAndCategoryByCategory.get(category))
                .orElse(new ArrayList<>());
        holder.bind(category,
                itemsForCategory,
                checkBoxListener,
                deleteShoppingItemAction,
                modifyShoppingItemAction);
    }

    @Override
    public int getItemCount() {
        return Optional.ofNullable(categoryList).orElse(new ArrayList<>()).size();
    }
}
