package pl.kamjer.shoppinglist.activity.shoppinglistactiviti.shoppingcategoryrecyclerview;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import pl.kamjer.shoppinglist.R;
import pl.kamjer.shoppinglist.model.shopping_list.Category;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItemWithAmountTypeAndCategory;
import pl.kamjer.shoppinglist.util.funcinterface.AddShoppingItemAction;
import pl.kamjer.shoppinglist.util.funcinterface.ModifyShoppingItemAction;
import pl.kamjer.shoppinglist.util.funcinterface.OnOrderChangedListener;
import pl.kamjer.shoppinglist.util.funcinterface.RemoveCategoryAction;
import pl.kamjer.shoppinglist.util.funcinterface.UpdateShoppingItemActonCheckBox;

@Getter
@Setter
public class ShoppingCategoryRecyclerViewAdapter extends RecyclerView.Adapter<CategoryViewHolder>  {

    private List<Category> categoryList;
    private List<ShoppingItemWithAmountTypeAndCategory> shoppingItemWithAmountTypeAndCategories;
    private RemoveCategoryAction removeCategoryAction;
    private RemoveCategoryAction updateCategoryAction;
    private AddShoppingItemAction addShoppingItemAction;
    private UpdateShoppingItemActonCheckBox checkBoxListener;
    private ModifyShoppingItemAction deleteShoppingItemAction;
    private ModifyShoppingItemAction modifyShoppingItemAction;
    private OnOrderChangedListener onOrderChangedListener;

//    visible (non-moved-to-bought) items grouped per category, precomputed once per data update
//    instead of re-filtering the whole list for every row in onBindViewHolder (fix_plan 2.2)
    private Map<Category, List<ShoppingItemWithAmountTypeAndCategory>> shoppingItemWithAmountTypeAndCategoryByCategory;

    public ShoppingCategoryRecyclerViewAdapter(List<Category> categoryList,
                                               List<ShoppingItemWithAmountTypeAndCategory> shoppingItemWithAmountTypeAndCategories,
                                               RemoveCategoryAction removeCategoryAction,
                                               RemoveCategoryAction updateCategoryAction,
                                               AddShoppingItemAction addShoppingItemAction,
                                               UpdateShoppingItemActonCheckBox checkBoxListener,
                                               ModifyShoppingItemAction deleteShoppingItemAction,
                                               ModifyShoppingItemAction modifyShoppingItemAction,
                                               OnOrderChangedListener onOrderChangedListener) {
        this.categoryList = categoryList;
        this.shoppingItemWithAmountTypeAndCategories = shoppingItemWithAmountTypeAndCategories;
        this.removeCategoryAction = removeCategoryAction;
        this.updateCategoryAction = updateCategoryAction;
        this.addShoppingItemAction = addShoppingItemAction;
        this.checkBoxListener = checkBoxListener;
        this.deleteShoppingItemAction = deleteShoppingItemAction;
        this.modifyShoppingItemAction = modifyShoppingItemAction;
        this.onOrderChangedListener = onOrderChangedListener;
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
                if (item.getShoppingItem().isMovedToBought()) {
                    continue;
                }
                grouped.computeIfAbsent(item.getCategory(), category -> new ArrayList<>()).add(item);
            }
        }
        shoppingItemWithAmountTypeAndCategoryByCategory = grouped;
    }

    @NonNull
    @Override
    public CategoryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.shopping_category_view_holder_layout, parent, false);
        return new CategoryViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull CategoryViewHolder holder, int position) {
        Category category = categoryList.get(position);
        List<ShoppingItemWithAmountTypeAndCategory> itemsForCategory = Optional
                .ofNullable(shoppingItemWithAmountTypeAndCategoryByCategory.get(category))
                .orElse(new ArrayList<>());
        holder.bind(category,
                itemsForCategory,
                removeCategoryAction,
                addShoppingItemAction,
                checkBoxListener,
                updateCategoryAction,
                deleteShoppingItemAction,
                modifyShoppingItemAction,
                onOrderChangedListener,
                this);
    }

    @Override
    public int getItemCount() {
        return Optional.ofNullable(categoryList).orElse(new ArrayList<>()).size();
    }
}
