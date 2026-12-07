package com.example.yumie.fragments;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.yumie.R;
import com.example.yumie.activities.RecommendationResultsActivity;
import com.example.yumie.models.RecommendationFilter;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;

/**
 * Bottom Sheet khảo sát "Hôm nay nấu gì?".
 * Thu thập lựa chọn bữa ăn, thời gian, sở thích và nguyên liệu rồi mở màn hình kết quả gợi ý.
 */
public class WhatToCookBottomSheet extends BottomSheetDialogFragment {

    public static final String TAG = "WhatToCookBottomSheet";
    private static final String ARG_EXISTING_FILTER = "arg_existing_filter";

    public interface OnFilterAppliedListener {
        void onFilterApplied(RecommendationFilter filter);
    }

    private OnFilterAppliedListener onFilterAppliedListener;

    private Chip chipMealMorning;
    private Chip chipMealNoon;
    private Chip chipMealEvening;

    private Chip chipTimeUnder15;
    private Chip chipTime15To30;
    private Chip chipTimeOver30;

    private Chip chipPrefSavory;
    private Chip chipPrefBroth;
    private Chip chipPrefVegan;
    private Chip chipPrefAnything;

    private Chip chipIngEgg;
    private Chip chipIngMeat;
    private Chip chipIngFish;
    private Chip chipIngVeggie;
    private Chip chipIngTofu;
    private Chip chipIngTomato;
    private Chip chipIngChicken;
    private Chip chipIngNoodle;

    public static WhatToCookBottomSheet newInstance() {
        return new WhatToCookBottomSheet();
    }

    public static WhatToCookBottomSheet newInstance(@Nullable RecommendationFilter existingFilter) {
        WhatToCookBottomSheet sheet = new WhatToCookBottomSheet();
        if (existingFilter != null) {
            Bundle args = new Bundle();
            args.putSerializable(ARG_EXISTING_FILTER, existingFilter.copy());
            sheet.setArguments(args);
        }
        return sheet;
    }

    public void setOnFilterAppliedListener(@Nullable OnFilterAppliedListener listener) {
        this.onFilterAppliedListener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.bottom_sheet_what_to_cook, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        bindChips(view);

        Bundle args = getArguments();
        if (args != null && args.getSerializable(ARG_EXISTING_FILTER) instanceof RecommendationFilter) {
            applyExistingFilter((RecommendationFilter) args.getSerializable(ARG_EXISTING_FILTER));
        }

        View btnClose = view.findViewById(R.id.btnCloseSurvey);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dismiss());
        }

        MaterialButton btnReset = view.findViewById(R.id.btnSurveyReset);
        if (btnReset != null) {
            btnReset.setOnClickListener(v -> resetAllSelections());
        }

        MaterialButton btnFind = view.findViewById(R.id.btnSurveyFind);
        if (btnFind != null) {
            btnFind.setOnClickListener(v -> submitSurvey());
        }
    }

    private void bindChips(@NonNull View view) {
        chipMealMorning = view.findViewById(R.id.chipMealMorning);
        chipMealNoon = view.findViewById(R.id.chipMealNoon);
        chipMealEvening = view.findViewById(R.id.chipMealEvening);

        chipTimeUnder15 = view.findViewById(R.id.chipTimeUnder15);
        chipTime15To30 = view.findViewById(R.id.chipTime15To30);
        chipTimeOver30 = view.findViewById(R.id.chipTimeOver30);

        chipPrefSavory = view.findViewById(R.id.chipPrefSavory);
        chipPrefBroth = view.findViewById(R.id.chipPrefBroth);
        chipPrefVegan = view.findViewById(R.id.chipPrefVegan);
        chipPrefAnything = view.findViewById(R.id.chipPrefAnything);

        chipIngEgg = view.findViewById(R.id.chipIngEgg);
        chipIngMeat = view.findViewById(R.id.chipIngMeat);
        chipIngFish = view.findViewById(R.id.chipIngFish);
        chipIngVeggie = view.findViewById(R.id.chipIngVeggie);
        chipIngTofu = view.findViewById(R.id.chipIngTofu);
        chipIngTomato = view.findViewById(R.id.chipIngTomato);
        chipIngChicken = view.findViewById(R.id.chipIngChicken);
        chipIngNoodle = view.findViewById(R.id.chipIngNoodle);
    }

    private void applyExistingFilter(@Nullable RecommendationFilter filter) {
        resetAllSelections();
        if (filter == null) {
            return;
        }
        String meal = filter.getMealCode();
        chipMealMorning.setChecked("sang".equals(meal));
        chipMealNoon.setChecked("trua".equals(meal));
        chipMealEvening.setChecked("toi".equals(meal));

        String time = filter.getTimeBand();
        chipTimeUnder15.setChecked(RecommendationFilter.TIME_UNDER_15.equals(time));
        chipTime15To30.setChecked(RecommendationFilter.TIME_15_TO_30.equals(time));
        chipTimeOver30.setChecked(RecommendationFilter.TIME_OVER_30.equals(time));

        String pref = filter.getPreference();
        chipPrefSavory.setChecked(RecommendationFilter.PREF_SAVORY.equals(pref));
        chipPrefBroth.setChecked(RecommendationFilter.PREF_BROTH.equals(pref));
        chipPrefVegan.setChecked(RecommendationFilter.PREF_VEGAN.equals(pref));
        chipPrefAnything.setChecked(RecommendationFilter.PREF_ANY.equals(pref));

        ArrayList<String> groups = filter.getIngredientGroups();
        if (groups != null) {
            chipIngEgg.setChecked(groups.contains("trung"));
            chipIngMeat.setChecked(groups.contains("thit"));
            chipIngFish.setChecked(groups.contains("ca"));
            chipIngVeggie.setChecked(groups.contains("rau"));
            chipIngTofu.setChecked(groups.contains("dau_hu"));
            chipIngTomato.setChecked(groups.contains("ca_chua"));
            chipIngChicken.setChecked(groups.contains("ga"));
            chipIngNoodle.setChecked(groups.contains("mi_bun"));
        }
    }

    private void resetAllSelections() {
        chipMealMorning.setChecked(false);
        chipMealNoon.setChecked(false);
        chipMealEvening.setChecked(false);

        chipTimeUnder15.setChecked(false);
        chipTime15To30.setChecked(false);
        chipTimeOver30.setChecked(false);

        chipPrefSavory.setChecked(false);
        chipPrefBroth.setChecked(false);
        chipPrefVegan.setChecked(false);
        chipPrefAnything.setChecked(true);

        chipIngEgg.setChecked(false);
        chipIngMeat.setChecked(false);
        chipIngFish.setChecked(false);
        chipIngVeggie.setChecked(false);
        chipIngTofu.setChecked(false);
        chipIngTomato.setChecked(false);
        chipIngChicken.setChecked(false);
        chipIngNoodle.setChecked(false);
    }

    private void submitSurvey() {
        RecommendationFilter filter = buildFilterFromUi();
        if (onFilterAppliedListener != null) {
            onFilterAppliedListener.onFilterApplied(filter);
            dismiss();
            return;
        }
        if (!isAdded()) {
            return;
        }
        Intent intent = new Intent(requireContext(), RecommendationResultsActivity.class);
        intent.putExtra(RecommendationResultsActivity.EXTRA_RECOMMENDATION_FILTER, filter);
        startActivity(intent);
        dismiss();
    }

    private RecommendationFilter buildFilterFromUi() {
        RecommendationFilter filter = new RecommendationFilter();

        if (chipMealMorning.isChecked()) {
            filter.setMealCode("sang");
        } else if (chipMealNoon.isChecked()) {
            filter.setMealCode("trua");
        } else if (chipMealEvening.isChecked()) {
            filter.setMealCode("toi");
        }

        if (chipTimeUnder15.isChecked()) {
            filter.setTimeBand(RecommendationFilter.TIME_UNDER_15);
        } else if (chipTime15To30.isChecked()) {
            filter.setTimeBand(RecommendationFilter.TIME_15_TO_30);
        } else if (chipTimeOver30.isChecked()) {
            filter.setTimeBand(RecommendationFilter.TIME_OVER_30);
        } else {
            filter.setTimeBand(RecommendationFilter.TIME_ANY);
        }

        if (chipPrefSavory.isChecked()) {
            filter.setPreference(RecommendationFilter.PREF_SAVORY);
        } else if (chipPrefBroth.isChecked()) {
            filter.setPreference(RecommendationFilter.PREF_BROTH);
        } else if (chipPrefVegan.isChecked()) {
            filter.setPreference(RecommendationFilter.PREF_VEGAN);
        } else {
            filter.setPreference(RecommendationFilter.PREF_ANY);
        }

        ArrayList<String> groups = new ArrayList<>();
        if (chipIngEgg.isChecked()) {
            groups.add("trung");
        }
        if (chipIngMeat.isChecked()) {
            groups.add("thit");
        }
        if (chipIngFish.isChecked()) {
            groups.add("ca");
        }
        if (chipIngVeggie.isChecked()) {
            groups.add("rau");
        }
        if (chipIngTofu.isChecked()) {
            groups.add("dau_hu");
        }
        if (chipIngTomato.isChecked()) {
            groups.add("ca_chua");
        }
        if (chipIngChicken.isChecked()) {
            groups.add("ga");
        }
        if (chipIngNoodle.isChecked()) {
            groups.add("mi_bun");
        }
        filter.setIngredientGroups(groups);
        return filter;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog instanceof BottomSheetDialog) {
            BottomSheetDialog bottomSheetDialog = (BottomSheetDialog) dialog;
            FrameLayout bottomSheet = bottomSheetDialog.findViewById(
                    com.google.android.material.R.id.design_bottom_sheet
            );
            if (bottomSheet != null) {
                bottomSheet.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        }
    }
}
