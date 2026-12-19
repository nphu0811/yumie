package com.example.yumie.fragments;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.yumie.R;
import com.example.yumie.adapters.WheelPickerAdapter;
import com.example.yumie.dao.FavoriteDAO;
import com.example.yumie.models.Favorite;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.FavoriteSessionCache;
import com.example.yumie.utils.RecipeWheelHelper;
import com.example.yumie.utils.SessionHelper;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * BottomSheet chọn 2–8 công thức công khai cho chế độ Tùy chỉnh của Vòng quay Yumie.
 * Hỗ trợ tìm kiếm, tab Món yêu thích / Tất cả món ăn, thanh món đã chọn và chống trùng món.
 */
public class WheelCustomPickerBottomSheet extends BottomSheetDialogFragment {

    public static final String TAG = "WheelCustomPickerSheet";
    private static final String ARG_SELECTED_IDS = "selected_ids";
    private static final String STATE_SELECTED_IDS = "state_selected_ids";
    private static final String STATE_SHOW_FAVORITES = "state_show_favorites";
    private static final String REQUEST_TAG = "WheelPickerFavorites";

    public interface WheelPickerHost {
        ArrayList<Recipe> getWheelPublicPool();

        void onCustomWheelSelectionConfirmed(ArrayList<Recipe> selectedRecipes);
    }

    private EditText etSearch;
    private View btnClearSearch;
    private TextView tabAll;
    private TextView tabFavorites;
    private TextView tvSelectedCount;
    private HorizontalScrollView scrollSelected;
    private LinearLayout containerSelected;
    private ListView lvRecipes;
    private LinearLayout layoutEmpty;
    private TextView tvEmpty;
    private ProgressBar pbLoading;

    private WheelPickerHost host;
    private SessionHelper sessionHelper;
    private FavoriteDAO favoriteDAO;
    private WheelPickerAdapter adapter;

    private final ArrayList<Recipe> allPublicPool = new ArrayList<>();
    private final Map<String, Recipe> poolById = new HashMap<>();
    private final LinkedHashMap<String, Recipe> selectedRecipesMap = new LinkedHashMap<>();
    private final Set<String> favoriteIds = new HashSet<>();

    private boolean showFavoritesTab = false;
    private boolean loadingFavorites = false;

    public static WheelCustomPickerBottomSheet newInstance(ArrayList<String> currentSelectedIds) {
        WheelCustomPickerBottomSheet sheet = new WheelCustomPickerBottomSheet();
        Bundle args = new Bundle();
        args.putStringArrayList(
                ARG_SELECTED_IDS,
                currentSelectedIds != null ? new ArrayList<>(currentSelectedIds) : new ArrayList<>()
        );
        sheet.setArguments(args);
        return sheet;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof WheelPickerHost) {
            host = (WheelPickerHost) context;
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            FrameLayout bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.bottom_sheet_wheel_custom_picker, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        sessionHelper = new SessionHelper(requireContext());
        favoriteDAO = new FavoriteDAO(requireContext());

        etSearch = view.findViewById(R.id.etWheelPickerSearch);
        btnClearSearch = view.findViewById(R.id.btnWheelPickerClearSearch);
        tabAll = view.findViewById(R.id.tabWheelPickerAll);
        tabFavorites = view.findViewById(R.id.tabWheelPickerFavorites);
        tvSelectedCount = view.findViewById(R.id.tvWheelPickerSelectedCount);
        scrollSelected = view.findViewById(R.id.scrollWheelPickerSelected);
        containerSelected = view.findViewById(R.id.containerWheelPickerSelected);
        lvRecipes = view.findViewById(R.id.lvWheelPickerRecipes);
        layoutEmpty = view.findViewById(R.id.layoutWheelPickerEmpty);
        tvEmpty = view.findViewById(R.id.tvWheelPickerEmpty);
        pbLoading = view.findViewById(R.id.pbWheelPickerLoading);

        View btnClose = view.findViewById(R.id.btnWheelPickerClose);
        MaterialButton btnCancel = view.findViewById(R.id.btnWheelPickerCancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btnWheelPickerConfirm);

        adapter = new WheelPickerAdapter(requireContext(), this::handleToggleRecipe);
        lvRecipes.setAdapter(adapter);

        loadPoolFromHost();

        ArrayList<String> initialIds = null;
        if (savedInstanceState != null) {
            initialIds = savedInstanceState.getStringArrayList(STATE_SELECTED_IDS);
            showFavoritesTab = savedInstanceState.getBoolean(STATE_SHOW_FAVORITES, false);
        } else if (getArguments() != null) {
            initialIds = getArguments().getStringArrayList(ARG_SELECTED_IDS);
        }
        restoreSelectedIds(initialIds);

        btnClose.setOnClickListener(v -> dismissAllowingStateLoss());
        btnCancel.setOnClickListener(v -> dismissAllowingStateLoss());
        btnConfirm.setOnClickListener(v -> handleConfirm());

        tabAll.setOnClickListener(v -> {
            showFavoritesTab = false;
            updateTabAppearance();
            refreshListDisplay();
        });

        tabFavorites.setOnClickListener(v -> {
            showFavoritesTab = true;
            updateTabAppearance();
            ensureFavoritesLoaded();
            refreshListDisplay();
        });

        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                btnClearSearch.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
                refreshListDisplay();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        seedFavoritesFromCache();
        updateTabAppearance();
        renderSelectedSection();
        refreshListDisplay();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList(STATE_SELECTED_IDS, new ArrayList<>(selectedRecipesMap.keySet()));
        outState.putBoolean(STATE_SHOW_FAVORITES, showFavoritesTab);
    }

    @Override
    public void onDestroyView() {
        if (favoriteDAO != null) {
            favoriteDAO.cancelRequests(REQUEST_TAG);
        }
        super.onDestroyView();
    }

    @Override
    public void onDetach() {
        host = null;
        super.onDetach();
    }

    private void loadPoolFromHost() {
        allPublicPool.clear();
        poolById.clear();
        if (host == null) {
            return;
        }
        ArrayList<Recipe> pool = RecipeWheelHelper.dedupeEligiblePublicRecipes(host.getWheelPublicPool());
        allPublicPool.addAll(pool);
        for (int i = 0; i < pool.size(); i++) {
            Recipe r = pool.get(i);
            if (r.getId() != null) {
                poolById.put(r.getId().trim(), r);
            }
        }
    }

    private void restoreSelectedIds(@Nullable List<String> ids) {
        selectedRecipesMap.clear();
        if (ids == null) {
            return;
        }
        for (int i = 0; i < ids.size(); i++) {
            String rawId = ids.get(i);
            if (rawId == null || rawId.trim().isEmpty()) {
                continue;
            }
            String cleanId = rawId.trim();
            Recipe matched = poolById.get(cleanId);
            if (matched != null && selectedRecipesMap.size() < RecipeWheelHelper.MAX_WHEEL_ITEMS) {
                selectedRecipesMap.put(cleanId, matched);
            }
        }
    }

    private void seedFavoritesFromCache() {
        favoriteIds.clear();
        if (sessionHelper != null && sessionHelper.hasSavedSession()) {
            long gen = sessionHelper.getSessionGeneration();
            if (FavoriteSessionCache.isLoadedForGeneration(gen)) {
                favoriteIds.addAll(FavoriteSessionCache.getSnapshot(gen));
            }
        }
    }

    private void ensureFavoritesLoaded() {
        if (sessionHelper == null || !sessionHelper.hasSavedSession()) {
            favoriteIds.clear();
            loadingFavorites = false;
            return;
        }
        long gen = sessionHelper.getSessionGeneration();
        if (FavoriteSessionCache.isLoadedForGeneration(gen)) {
            favoriteIds.clear();
            favoriteIds.addAll(FavoriteSessionCache.getSnapshot(gen));
            loadingFavorites = false;
            return;
        }
        if (loadingFavorites) {
            return;
        }
        loadingFavorites = true;
        favoriteDAO.loadMyFavorites(sessionHelper, REQUEST_TAG, new FavoriteDAO.FavoritesListCallback() {
            @Override
            public void onSuccess(FavoriteDAO.FavoritesFetchResult result) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                loadingFavorites = false;
                favoriteIds.clear();
                if (result != null && result.availableFavorites != null) {
                    for (int i = 0; i < result.availableFavorites.size(); i++) {
                        Favorite fav = result.availableFavorites.get(i);
                        if (fav != null && fav.getRecipeId() != null) {
                            favoriteIds.add(fav.getRecipeId().trim());
                        }
                    }
                }
                refreshListDisplay();
            }

            @Override
            public void onSessionExpired(String errorMessage) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                loadingFavorites = false;
                favoriteIds.clear();
                refreshListDisplay();
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded() || getView() == null) {
                    return;
                }
                loadingFavorites = false;
                refreshListDisplay();
            }
        });
    }

    private void handleToggleRecipe(Recipe recipe) {
        if (recipe == null || recipe.getId() == null) {
            return;
        }
        String id = recipe.getId().trim();
        if (selectedRecipesMap.containsKey(id)) {
            selectedRecipesMap.remove(id);
        } else {
            if (selectedRecipesMap.size() >= RecipeWheelHelper.MAX_WHEEL_ITEMS) {
                Toast.makeText(requireContext(), R.string.wheel_picker_max_toast, Toast.LENGTH_SHORT).show();
                return;
            }
            selectedRecipesMap.put(id, recipe);
        }
        adapter.updateSelectedIds(selectedRecipesMap.keySet());
        renderSelectedSection();
    }

    private void handleConfirm() {
        if (selectedRecipesMap.size() < RecipeWheelHelper.MIN_WHEEL_ITEMS) {
            Toast.makeText(requireContext(), R.string.wheel_picker_min_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        if (host != null) {
            host.onCustomWheelSelectionConfirmed(new ArrayList<>(selectedRecipesMap.values()));
        }
        dismissAllowingStateLoss();
    }

    private void renderSelectedSection() {
        tvSelectedCount.setText(getString(R.string.wheel_picker_selected_count, selectedRecipesMap.size()));
        containerSelected.removeAllViews();
        if (selectedRecipesMap.isEmpty()) {
            scrollSelected.setVisibility(View.GONE);
            return;
        }
        scrollSelected.setVisibility(View.VISIBLE);

        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(10f * density);
        int padV = Math.round(6f * density);
        int marginEnd = Math.round(8f * density);

        for (final Map.Entry<String, Recipe> entry : selectedRecipesMap.entrySet()) {
            final Recipe recipe = entry.getValue();
            TextView chip = new TextView(requireContext());
            chip.setText((recipe.getTitle() != null ? recipe.getTitle().trim() : "") + "  ✕");
            chip.setBackgroundResource(R.drawable.bg_badge_peach);
            chip.setTextColor(ContextCompat.getColor(requireContext(), R.color.yumie_primary_text_accent));
            chip.setTextSize(12f);
            chip.setPadding(padH, padV, padH, padV);
            chip.setMaxLines(1);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.setMarginEnd(marginEnd);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                selectedRecipesMap.remove(entry.getKey());
                adapter.updateSelectedIds(selectedRecipesMap.keySet());
                renderSelectedSection();
            });
            containerSelected.addView(chip);
        }
    }

    private void updateTabAppearance() {
        if (showFavoritesTab) {
            tabAll.setBackgroundResource(R.drawable.bg_category_inactive);
            tabAll.setTextColor(ContextCompat.getColor(requireContext(), R.color.yumie_text_primary));
            tabFavorites.setBackgroundResource(R.drawable.bg_category_active);
            tabFavorites.setTextColor(ContextCompat.getColor(requireContext(), R.color.yumie_text_on_primary));
        } else {
            tabAll.setBackgroundResource(R.drawable.bg_category_active);
            tabAll.setTextColor(ContextCompat.getColor(requireContext(), R.color.yumie_text_on_primary));
            tabFavorites.setBackgroundResource(R.drawable.bg_category_inactive);
            tabFavorites.setTextColor(ContextCompat.getColor(requireContext(), R.color.yumie_text_primary));
        }
    }

    private void refreshListDisplay() {
        if (showFavoritesTab && loadingFavorites) {
            pbLoading.setVisibility(View.VISIBLE);
            lvRecipes.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.GONE);
            return;
        }
        pbLoading.setVisibility(View.GONE);

        String query = etSearch.getText() != null
                ? etSearch.getText().toString().trim().toLowerCase(Locale.ROOT)
                : "";

        ArrayList<Recipe> filtered = new ArrayList<>();
        for (int i = 0; i < allPublicPool.size(); i++) {
            Recipe r = allPublicPool.get(i);
            if (showFavoritesTab && (r.getId() == null || !favoriteIds.contains(r.getId().trim()))) {
                continue;
            }
            if (!query.isEmpty()) {
                String title = r.getTitle() != null ? r.getTitle().toLowerCase(Locale.ROOT) : "";
                String desc = r.getDescription() != null ? r.getDescription().toLowerCase(Locale.ROOT) : "";
                String category = r.getCategory() != null ? r.getCategory().toLowerCase(Locale.ROOT) : "";
                if (!title.contains(query) && !desc.contains(query) && !category.contains(query)) {
                    continue;
                }
            }
            filtered.add(r);
        }

        adapter.setData(filtered, selectedRecipesMap.keySet());
        if (filtered.isEmpty()) {
            lvRecipes.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.VISIBLE);
            tvEmpty.setText(showFavoritesTab && query.isEmpty()
                    ? R.string.wheel_picker_empty_favorites
                    : R.string.wheel_picker_empty_all);
        } else {
            lvRecipes.setVisibility(View.VISIBLE);
            layoutEmpty.setVisibility(View.GONE);
        }
    }
}
