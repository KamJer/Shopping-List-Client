package pl.kamjer.shoppinglist.activity.shoppinglistactiviti.newshoppingitemdialog;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.MotionEvent;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListPopupWindow;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import pl.kamjer.shoppinglist.R;
import pl.kamjer.shoppinglist.activity.GenericActivity;
import pl.kamjer.shoppinglist.model.shopping_list.AmountType;
import pl.kamjer.shoppinglist.model.shopping_list.Category;
import pl.kamjer.shoppinglist.model.shopping_list.ItemSuggestion;
import pl.kamjer.shoppinglist.model.shopping_list.ShoppingItem;
import pl.kamjer.shoppinglist.util.exception.NoUserFoundException;
import pl.kamjer.shoppinglist.util.validation.NewItemDialogDataValidator;
import pl.kamjer.shoppinglist.viewmodel.NewShoppingItemDialogViewModel;

/**
 * Activity for creating new shopping items.
 * This dialog allows users to input item details including name, amount, amount type, and category.
 */
public class NewShoppingItemDialog extends GenericActivity {

    /**
     * Log tag for this activity.
     */
    private static final String TAG = "NewShoppingItemDialog";

    /**
     * Key for passing category data through intent extras.
     */
    public final static String CATEGORY_FIELD_NAME = "categoryFieldName";

    /**
     * EditText for entering the shopping item name.
     */
    protected EditText shoppingItemEditText;

    /**
     * EditText for entering the shopping item amount.
     */
    protected EditText amountEditText;

    /**
     * Spinner for selecting the amount type.
     */
    protected Spinner amountTypeSpinner;

    /**
     * Spinner for selecting the category.
     */
    protected Spinner categorySpinner;

    /**
     * ArrayAdapter for the category spinner.
     */
    protected ArrayAdapter<Category> categorySpinnerAdapter;

    /**
     * ArrayAdapter for the amount type spinner.
     */
    protected ArrayAdapter<AmountType> amountTypeSpinnerAdapter;

    /**
     * ImageButton for creating a new shopping item.
     */
    protected ImageButton createNewShoppingItemImageButton;

    /**
     * ViewModel for managing the new shopping item dialog data.
     */
    protected NewShoppingItemDialogViewModel newShoppingItemDialogViewModel;

    /**
     * Debounce delay between typing and querying the category suggestion.
     */
    private static final long SUGGESTION_DEBOUNCE_MS = 300L;

    /**
     * Handler used to debounce suggestion queries on the main thread.
     */
    private final Handler suggestionHandler = new Handler(Looper.getMainLooper());

    /**
     * Pending (postponed) suggestion query, cancelled whenever the name changes.
     */
    private Runnable pendingSuggestion;

    /**
     * Handler used to debounce the name autocomplete queries on the main thread.
     * Kept separate from {@link #suggestionHandler} so that typing a name never
     * cancels an in-flight category suggestion query and vice versa.
     */
    private final Handler nameSuggestionHandler = new Handler(Looper.getMainLooper());

    /**
     * Pending (postponed) name autocomplete query, cancelled whenever the
     * name changes.
     */
    private Runnable pendingNameSuggestions;

    /**
     * Watcher on the item name field, removed in onDestroy.
     */
    private TextWatcher itemNameWatcher;

    /**
     * Popup listing item name suggestions filtered by the typed prefix;
     * dismissed in onDestroy together with the debounced queries.
     */
    protected ListPopupWindow nameSuggestionsPopup;

    /**
     * Adapter backing the name suggestions popup.
     */
    protected ArrayAdapter<String> nameSuggestionsAdapter;

    /**
     * True once the user interacted with the category spinner; suggestions must
     * then never overwrite the manual selection.
     */
    private boolean userTouchedCategory;

    /**
     * True once the user interacted with the amount type spinner; suggestions
     * must then never overwrite the manual selection.
     */
    private boolean userTouchedUnit;

    /**
     * Whether suggestions from item history should be applied at all.
     * Subclasses in edit mode override this to false.
     */
    protected boolean shouldSuggestFromHistory() {
        return true;
    }

    /**
     * Processes the created shopping item data.
     * This method can be overridden by subclasses to customize behavior.
     *
     * @param shoppingItem The shopping item to process
     */
    protected void actOnData(ShoppingItem shoppingItem) {
        newShoppingItemDialogViewModel.insertShoppingItem(shoppingItem);
    }

    /**
     * Called when the activity is created.
     * Initializes UI components, sets up data observers, and configures the activity.
     *
     * @param savedInstanceState If the activity is being re-initialized after previously being shut down
     */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.new_shopping_item_dialog_layout);

        initViewModel();

        setTitle(R.string.new_item_dialog_title);

        amountTypeSpinner = findViewById(R.id.amountTypeSpinner);

        @SuppressWarnings("deprecation")
        Category category = (Category) getIntent().getSerializableExtra(CATEGORY_FIELD_NAME);

        shoppingItemEditText = findViewById(R.id.shoppingItemEditText);
        amountEditText = findViewById(R.id.amountEditText);

        createNewShoppingItemImageButton = findViewById(R.id.acceptNewShoppingItemImageButton);
        createNewShoppingItemImageButton.setOnClickListener(v -> {
            setOnclickListener();
        });

        categorySpinner = findViewById(R.id.categorySpinner);


        amountTypeSpinnerAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, new ArrayList<>());
        amountTypeSpinner.setAdapter(amountTypeSpinnerAdapter);
        newShoppingItemDialogViewModel.setAmountTypesListLiveDataObserver(this, this::setupAmountTypeSpinnerAction);

        categorySpinnerAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, new ArrayList<>());
        categorySpinner.setAdapter(categorySpinnerAdapter);

        newShoppingItemDialogViewModel.setCategoryListLiveDataObserver(this, categories -> {
            categorySpinnerAdapter.clear();
            categorySpinnerAdapter.addAll(categories);
            categorySpinnerAdapter.notifyDataSetChanged();
            categorySpinner.setSelection(Optional.of(categories.indexOf(category)).filter(integer -> integer != -1).orElse(0));
        });

        itemNameWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // not needed
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                // not needed
            }

            @Override
            public void afterTextChanged(Editable s) {
                scheduleItemSuggestion(s.toString());
                scheduleNameSuggestions(s.toString());
            }
        };
        shoppingItemEditText.addTextChangedListener(itemNameWatcher);

        nameSuggestionsAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        nameSuggestionsPopup = new ListPopupWindow(this);
        nameSuggestionsPopup.setAdapter(nameSuggestionsAdapter);
        nameSuggestionsPopup.setAnchorView(shoppingItemEditText);
        nameSuggestionsPopup.setModal(true);
        nameSuggestionsPopup.setOnItemClickListener((parent, view, position, id) -> {
            String selectedName = (String) parent.getItemAtPosition(position);
            shoppingItemEditText.setText(selectedName);
            shoppingItemEditText.setSelection(selectedName.length());
            nameSuggestionsPopup.dismiss();
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (nameSuggestionsPopup != null && nameSuggestionsPopup.isShowing()) {
                    nameSuggestionsPopup.dismiss();
                } else {
                    finish();
                }
            }
        });

        categorySpinner.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                userTouchedCategory = true;
            }
            return false;
        });
        amountTypeSpinner.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                userTouchedUnit = true;
            }
            return false;
        });
    }

    /**
     * Sets up the amount type spinner with the provided list of amount types.
     *
     * @param amountTypes List of amount types to display in the spinner
     */
    protected void setupAmountTypeSpinnerAction(List<AmountType> amountTypes) {
        amountTypeSpinnerAdapter.clear();
        amountTypeSpinnerAdapter.addAll(amountTypes);
    }

    /**
     * Postpones the category suggestion query by {@link #SUGGESTION_DEBOUNCE_MS},
     * cancelling any earlier postponed query made for a previous keystroke.
     *
     * @param itemName Current value of the item name field
     */
    private void scheduleItemSuggestion(String itemName) {
        suggestionHandler.removeCallbacksAndMessages(null);
        pendingSuggestion = () -> requestItemSuggestion(itemName);
        suggestionHandler.postDelayed(pendingSuggestion, SUGGESTION_DEBOUNCE_MS);
    }

    /**
     * Postpones the name autocomplete query by {@link #SUGGESTION_DEBOUNCE_MS},
     * cancelling any earlier postponed query made for a previous keystroke.
     *
     * @param itemName Current value of the item name field
     */
    private void scheduleNameSuggestions(String itemName) {
        nameSuggestionHandler.removeCallbacksAndMessages(null);
        pendingNameSuggestions = () -> requestNameSuggestions(itemName);
        nameSuggestionHandler.postDelayed(pendingNameSuggestions, SUGGESTION_DEBOUNCE_MS);
    }

    /**
     * Asks the view model for name suggestions matching the typed prefix.
     * The result is applied on the main thread and only while the name field
     * still holds the same text.
     *
     * @param prefix Raw prefix typed by the user
     */
    private void requestNameSuggestions(String prefix) {
        pendingNameSuggestions = null;
        if (!shouldSuggestFromHistory()) {
            return;
        }
        try {
            newShoppingItemDialogViewModel.loadNameSuggestions(prefix,
                    suggestions -> nameSuggestionHandler.post(() -> {
                        if (prefix.equals(shoppingItemEditText.getText().toString())) {
                            showNameSuggestions(suggestions);
                        }
                    }));
        } catch (NoUserFoundException e) {
            Log.w(TAG, "No user logged in, skipping name suggestions", e);
        }
    }

    /**
     * Shows the name suggestions popup when there is at least one match and
     * hides it otherwise. Selecting an entry fills the name field and closes
     * the popup.
     *
     * @param suggestions Matching item names, may be empty
     */
    private void showNameSuggestions(List<String> suggestions) {
        nameSuggestionsAdapter.clear();
        nameSuggestionsAdapter.addAll(suggestions);
        nameSuggestionsAdapter.notifyDataSetChanged();
        if (suggestions.isEmpty()) {
            if (nameSuggestionsPopup.isShowing()) {
                nameSuggestionsPopup.dismiss();
            }
        } else {
            nameSuggestionsPopup.show();
        }
    }

    /**
     * Asks the view model for a category/amount type suggestion matching the name.
     * The result is applied on the main thread and only while the name still matches.
     *
     * @param itemName Current value of the item name field
     */
    private void requestItemSuggestion(String itemName) {
        pendingSuggestion = null;
        if (!shouldSuggestFromHistory()) {
            return;
        }
        try {
            newShoppingItemDialogViewModel.loadItemSuggestion(itemName,
                    suggestion -> suggestionHandler.post(() -> {
                        if (itemName.equals(shoppingItemEditText.getText().toString())) {
                            applyItemSuggestion(suggestion);
                        }
                    }));
        } catch (NoUserFoundException e) {
            Log.w(TAG, "No user logged in, skipping item suggestion", e);
        }
    }

    /**
     * Applies the suggestion to both spinners unless the user already picked a
     * category or an amount type manually.
     *
     * @param suggestion Suggestion with local category and amount type ids, may be null
     */
    private void applyItemSuggestion(ItemSuggestion suggestion) {
        if (suggestion == null || !shouldSuggestFromHistory() || userTouchedCategory || userTouchedUnit) {
            return;
        }
        int categoryIndex = findCategoryIndex(suggestion.getLocalItemCategoryId());
        if (categoryIndex >= 0) {
            categorySpinner.setSelection(categoryIndex);
        }
        int unitIndex = findAmountTypeIndex(suggestion.getLocalItemAmountTypeId());
        if (unitIndex >= 0) {
            amountTypeSpinner.setSelection(unitIndex);
        }
    }

    /**
     * Finds the spinner position of the category with the given local id.
     *
     * @param localCategoryId Local category id to look for
     * @return Index in the category spinner or -1 when not present
     */
    private int findCategoryIndex(long localCategoryId) {
        for (int i = 0; i < categorySpinnerAdapter.getCount(); i++) {
            if (categorySpinnerAdapter.getItem(i).getLocalCategoryId() == localCategoryId) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Finds the spinner position of the amount type with the given local id.
     *
     * @param localAmountTypeId Local amount type id to look for
     * @return Index in the amount type spinner or -1 when not present
     */
    private int findAmountTypeIndex(long localAmountTypeId) {
        for (int i = 0; i < amountTypeSpinnerAdapter.getCount(); i++) {
            if (amountTypeSpinnerAdapter.getItem(i).getLocalAmountTypeId() == localAmountTypeId) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Handles the click listener for creating a new shopping item.
     * Validates input data and creates a new shopping item if validation passes.
     */
    protected void setOnclickListener() {
        ShoppingItem.ShoppingItemBuilder shoppingItemToInsert = ShoppingItem.builder();

        // Validating if passed data is correct
        if (NewItemDialogDataValidator.isShoppingItemNameValid(shoppingItemEditText.getText().toString())) {
            shoppingItemToInsert.itemName(shoppingItemEditText.getText().toString());
        } else {
            Toast.makeText(this, R.string.shopping_item_name_error_massage, Toast.LENGTH_SHORT).show();
            return;
        }

        if (NewItemDialogDataValidator.isShoppingItemAmountValid(amountEditText.getText().toString())) {
            shoppingItemToInsert.amount(Double.parseDouble(amountEditText.getText().toString()));
        } else {
            shoppingItemToInsert.amount(0D);
        }

        AmountType amountTypeSelected = (AmountType) amountTypeSpinner.getSelectedItem();
        if (NewItemDialogDataValidator.isShoppingItemAmountTypeValid(amountTypeSelected)) {
            shoppingItemToInsert.localItemAmountTypeId(amountTypeSelected.getLocalAmountTypeId());
            shoppingItemToInsert.itemAmountTypeId(amountTypeSelected.getAmountTypeId());
        } else {
            Toast.makeText(this, R.string.shopping_item_amount_type_error_massage, Toast.LENGTH_SHORT).show();
            return;
        }

        Category categorySelected = (Category) categorySpinner.getSelectedItem();
        if (NewItemDialogDataValidator.isShoppingItemCategoryValid(categorySelected)) {
            shoppingItemToInsert.localItemCategoryId(categorySelected.getLocalCategoryId());
            shoppingItemToInsert.itemCategoryId(categorySelected.getCategoryId());
        } else {
            Toast.makeText(this, R.string.shopping_item_category_error_massage, Toast.LENGTH_SHORT).show();
            return;
        }

        actOnData(shoppingItemToInsert.build());
        this.finish();
    }

    /**
     * Initializes the ViewModel for the new shopping item dialog.
     * Loads user data, amount types, and categories.
     */
    protected void initViewModel() {
        newShoppingItemDialogViewModel = new ViewModelProvider(
                this,
                ViewModelProvider.Factory.from(NewShoppingItemDialogViewModel.initializer)
        ).get(NewShoppingItemDialogViewModel.class);

        newShoppingItemDialogViewModel.loadUser();
        newShoppingItemDialogViewModel.loadAllAmountTypes();
        newShoppingItemDialogViewModel.loadAllCategory();
    }

    /**
     * Cleans up the suggestion debounce handlers, the name suggestions popup
     * and the name field watcher.
     */
    @Override
    protected void onDestroy() {
        suggestionHandler.removeCallbacksAndMessages(null);
        pendingSuggestion = null;
        nameSuggestionHandler.removeCallbacksAndMessages(null);
        pendingNameSuggestions = null;
        if (nameSuggestionsPopup != null && nameSuggestionsPopup.isShowing()) {
            nameSuggestionsPopup.dismiss();
        }
        if (itemNameWatcher != null) {
            shoppingItemEditText.removeTextChangedListener(itemNameWatcher);
            itemNameWatcher = null;
        }
        super.onDestroy();
    }
}
