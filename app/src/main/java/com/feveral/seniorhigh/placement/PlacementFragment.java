package com.feveral.seniorhigh.placement;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.feveral.seniorhigh.BaseFragment;
import com.feveral.seniorhigh.Config;
import com.feveral.seniorhigh.Model.BasicGrade;
import com.feveral.seniorhigh.Model.DesignatedGrade;
import com.feveral.seniorhigh.R;
import com.feveral.seniorhigh.basic.BasicDialog;
import com.feveral.seniorhigh.database.GradeDatabase;
import com.feveral.seniorhigh.database.SearchBasicGrade;
import com.feveral.seniorhigh.database.SearchDesignatedGrade;
import com.feveral.seniorhigh.designated.DesignatedDialog;
import com.feveral.seniorhigh.placement.PlacementCalculator.Row;
import com.feveral.seniorhigh.placement.PlacementCalculator.Subject;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 落點分析（學測 / 分科）. Calculation rules live in {@link PlacementCalculator}. */
public class PlacementFragment extends BaseFragment {

    private static final String PREFS = "placement";
    private static final int MODE_BASIC = 0;
    private static final int MODE_DESIGNATED = 1;

    private PlacementCalculator calculator;
    private final Map<Subject, Integer> scores = new EnumMap<>(Subject.class);
    private final Map<Subject, Integer> basic60 = new EnumMap<>(Subject.class);
    private int mode = MODE_BASIC;
    private boolean showNear = false;
    private String keyword = "";

    private RecyclerView recyclerView;
    private View header;
    private View basicCard;
    private View basic60Card;
    private View designatedCard;
    private TextView summary;
    private MaterialButton passButton;
    private MaterialButton nearButton;
    private EditText searchField;
    private final Map<String, EditText> fields = new HashMap<>();
    private final ResultAdapter resultAdapter = new ResultAdapter();
    private List<Row> passRows = new ArrayList<>();
    private List<Row> nearRows = new ArrayList<>();
    private boolean updatingFields = false;
    private boolean imeVisible = false;
    private int previousSoftInputMode = -1;

    @Override
    public int getTitleColorId() {
        return R.color.primary;
    }

    @Override
    public int getTitleStringId() {
        return R.string.placement_text;
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        Context context = requireContext();
        calculator = new PlacementCalculator(GradeDatabase.getDatabase(),
                Config.BASIC_FIRST_YEAR, Config.DESIGNATED_FIRST_YEAR);
        loadState();

        header = buildHeader(context);
        recyclerView = new RecyclerView(context);
        recyclerView.setLayoutManager(new LinearLayoutManager(context));
        recyclerView.setClipToPadding(false);
        recyclerView.setPadding(0, 0, 0, dp(16));
        recyclerView.setBackgroundColor(color(R.color.bg_app));
        RecyclerView.Adapter<RecyclerView.ViewHolder> headerAdapter = new HeaderAdapter();
        recyclerView.setAdapter(new ConcatAdapter(
                new ConcatAdapter.Config.Builder().setIsolateViewTypes(true).build(), headerAdapter, resultAdapter));
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard();
            }
        });
        // The main activity is edge-to-edge, so the keyboard does not resize the window:
        // pad the list by the part the keyboard covers and keep the edited field above it.
        ViewCompat.setOnApplyWindowInsetsListener(recyclerView, (v, insets) -> {
            int imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
            int[] location = new int[2];
            v.getLocationOnScreen(location);
            int screenBottom = v.getRootView().getHeight();
            int listBottom = location[1] + v.getHeight();
            int overlap = imeVisible ? Math.max(0, listBottom - (screenBottom - imeBottom)) : 0;
            v.setPadding(0, 0, 0, dp(16) + overlap);
            if (imeVisible) v.post(this::keepFocusVisible);
            return insets;
        });

        applyMode();
        return recyclerView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) useResizeInput(true);
    }

    @Override
    public void onPause() {
        super.onPause();
        useResizeInput(false);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        useResizeInput(!hidden);
        if (hidden) hideKeyboard();
    }

    /** Only this page needs the keyboard insets; restore the activity's mode when leaving. */
    private void useResizeInput(boolean enable) {
        if (getActivity() == null) return;
        android.view.Window window = getActivity().getWindow();
        if (enable) {
            if (previousSoftInputMode < 0) previousSoftInputMode = window.getAttributes().softInputMode;
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } else if (previousSoftInputMode >= 0) {
            window.setSoftInputMode(previousSoftInputMode);
            previousSoftInputMode = -1;
        }
    }

    // ------------------------------------------------------------------ state

    private SharedPreferences prefs() {
        return requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private void loadState() {
        SharedPreferences p = prefs();
        for (Subject s : Subject.values()) {
            if (p.contains("score_" + s.code)) scores.put(s, p.getInt("score_" + s.code, 0));
            if (s.isBasic && p.contains("b60_" + s.code)) basic60.put(s, p.getInt("b60_" + s.code, 0));
        }
        mode = p.getInt("mode", MODE_BASIC);
    }

    private void saveState() {
        SharedPreferences.Editor e = prefs().edit().clear();
        for (Map.Entry<Subject, Integer> entry : scores.entrySet()) e.putInt("score_" + entry.getKey().code, entry.getValue());
        for (Map.Entry<Subject, Integer> entry : basic60.entrySet()) e.putInt("b60_" + entry.getKey().code, entry.getValue());
        e.putInt("mode", mode);
        e.apply();
    }

    private static String key(Subject s, boolean is60) {
        return (is60 ? "b60_" : "score_") + s.code;
    }

    private Integer value(Subject s, boolean is60) {
        return is60 ? basic60.get(s) : scores.get(s);
    }

    private void setValue(Subject s, boolean is60, Integer v) {
        Map<Subject, Integer> map = is60 ? basic60 : scores;
        if (v == null) map.remove(s); else map.put(s, v);
    }

    private static int maxScore(Subject s, boolean is60) {
        return (is60 || !s.isBasic) ? 60 : 15;
    }

    // ------------------------------------------------------------------ compute

    private void recompute() {
        PlacementCalculator.Result result;
        String text;
        if (mode == MODE_BASIC) {
            boolean hasScore = false;
            for (Subject s : Subject.basic()) hasScore |= scores.containsKey(s);
            result = hasScore ? calculator.evaluateBasic(scores) : new PlacementCalculator.Result();
            passButton.setText("可通過 " + result.pass.size());
            text = hasScore
                    ? "依 " + Config.BASIC_FIRST_YEAR + " 學年度第一階段篩選結果推估，僅供參考。需術科 / APCS 或資料不完整的 "
                        + calculator.basicSkipped + " 個校系未列入。"
                    : "輸入你的學測級分（沒考的科目留空），看看去年哪些校系的第一階段篩選你過得了。";
        } else {
            boolean hasScore = !scores.isEmpty() || !basic60.isEmpty();
            result = hasScore ? calculator.evaluateDesignated(scores, basic60) : new PlacementCalculator.Result();
            passButton.setText("可錄取 " + result.pass.size());
            if (hasScore) {
                text = "依 " + Config.DESIGNATED_FIRST_YEAR + " 學年度分發最低錄取分數推估，未計檢定與同分參酌，僅供參考。";
                if (result.usedEstimate) {
                    text += "標「≈」的結果含以學測 15 級分 ×4 估算的科目，請填成績單上的 60 級分會更準。";
                }
                text += "採計科目你沒填的 " + result.missing + " 個、需術科的 " + calculator.designatedSkipped + " 個校系未列入。";
            } else {
                text = "填入分科測驗成績單上的學測 60 級分與分科級分（沒考的科目留空），看看去年分發哪些校系你的加權總分過最低錄取分數。";
            }
        }
        nearButton.setText("差一點 " + result.near.size());
        summary.setText(text);
        passRows = result.pass;
        nearRows = result.near;
        refreshResults();
    }

    private void refreshResults() {
        List<Row> source = showNear ? nearRows : passRows;
        List<Row> visible = new ArrayList<>();
        for (Row row : source) {
            if (keyword.isEmpty() || PlacementCalculator.fuzzyMatches(keyword, row.school, row.department)) visible.add(row);
        }
        resultAdapter.update(visible);
        // Typing changes the result count; keep the field being edited above the keyboard.
        recyclerView.post(this::keepFocusVisible);
    }

    // ------------------------------------------------------------------ keyboard

    private void keepFocusVisible() {
        if (!imeVisible || recyclerView == null || header.getParent() == null) return;
        View focused = header.findFocus();
        if (focused == null) return;
        int[] fieldLoc = new int[2];
        int[] listLoc = new int[2];
        focused.getLocationOnScreen(fieldLoc);
        recyclerView.getLocationOnScreen(listLoc);
        int top = fieldLoc[1] - listLoc[1];
        int bottom = top + focused.getHeight();
        int visibleBottom = recyclerView.getHeight() - recyclerView.getPaddingBottom();
        int dy = 0;
        if (focused == searchField) {
            dy = top - dp(8);                               // pin the search box to the top
        } else if (bottom + dp(16) > visibleBottom) {
            dy = bottom + dp(16) - visibleBottom;
        } else if (top < dp(8)) {
            dy = top - dp(8);
        }
        if (dy != 0) recyclerView.scrollBy(0, dy);
    }

    private void hideKeyboard() {
        if (getActivity() == null || header == null) return;
        View focused = header.findFocus();
        if (focused == null) return;
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        focused.clearFocus();
    }

    // ------------------------------------------------------------------ UI

    private View buildHeader(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(4));
        root.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.setFocusableInTouchMode(true);

        MaterialButtonToggleGroup modeGroup = toggleGroup(context, "學測", "分科");
        modeGroup.check(modeGroup.getChildAt(mode).getId());
        modeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            int newMode = group.indexOfChild(group.findViewById(checkedId));
            if (newMode == mode) return;
            mode = newMode;
            showNear = false;
            ((MaterialButtonToggleGroup) passButton.getParent()).check(passButton.getId());
            applyMode();
            saveState();
        });
        root.addView(modeGroup, matchWrap(0));

        basicCard = card(context, "學測級分（0–15）", null, Subject.basic(), false);
        basic60Card = card(context, "學測 60 級分（分發採計用）",
                "分科測驗成績單上有學測換算後的 60 級分。沒填的科目以學測頁的 15 級分 ×4 估算（灰字）。",
                Subject.basic(), true);
        designatedCard = card(context, "分科測驗級分（0–60）", null, Subject.designated(), false);
        root.addView(basicCard, matchWrap(12));
        root.addView(basic60Card, matchWrap(12));
        root.addView(designatedCard, matchWrap(12));

        summary = new TextView(context);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        summary.setTextColor(color(R.color.ink_secondary));
        root.addView(summary, matchWrap(12));

        MaterialButtonToggleGroup resultGroup = toggleGroup(context, "可通過", "差一點");
        passButton = (MaterialButton) resultGroup.getChildAt(0);
        nearButton = (MaterialButton) resultGroup.getChildAt(1);
        resultGroup.check(passButton.getId());
        resultGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            showNear = checkedId == nearButton.getId();
            refreshResults();
        });
        root.addView(resultGroup, matchWrap(12));

        searchField = new EditText(context);
        searchField.setHint("篩選學校或科系，例如「資工」");
        searchField.setSingleLine(true);
        searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        searchField.setTextColor(color(R.color.ink));
        searchField.setHintTextColor(color(R.color.ink_tertiary));
        searchField.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        searchField.setCompoundDrawablePadding(dp(8));
        searchField.setPadding(dp(14), dp(10), dp(14), dp(10));
        searchField.setBackground(rounded(color(R.color.surface), dp(22), color(R.color.outline)));
        searchField.addTextChangedListener(new SimpleWatcher(text -> {
            keyword = text;
            refreshResults();
        }));
        searchField.setOnEditorActionListener((v, actionId, event) -> {
            hideKeyboard();
            return true;
        });
        root.addView(searchField, matchWrap(10));
        return root;
    }

    private View card(Context context, String title, String note, List<Subject> subjects, boolean is60) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(12), dp(8));
        card.setBackground(rounded(color(R.color.surface), dp(18), color(R.color.outline)));

        TextView heading = new TextView(context);
        heading.setText(title);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setTextColor(color(R.color.ink_secondary));
        card.addView(heading);
        if (note != null) {
            TextView noteView = new TextView(context);
            noteView.setText(note);
            noteView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            noteView.setTextColor(color(R.color.ink_tertiary));
            card.addView(noteView, matchWrap(2));
        }
        for (Subject s : subjects) card.addView(scoreRow(context, s, is60), matchWrap(4));
        return card;
    }

    private View scoreRow(Context context, Subject subject, boolean is60) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(44));

        TextView name = new TextView(context);
        name.setText(subject.displayName);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(color(R.color.ink));
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        EditText field = new EditText(context);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setGravity(Gravity.CENTER);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        field.setTypeface(Typeface.DEFAULT_BOLD);
        field.setTextColor(color(R.color.on_amber_container));
        field.setHintTextColor(color(R.color.ink_tertiary));
        field.setPadding(0, dp(4), 0, dp(4));
        field.setBackground(rounded(color(R.color.surface_variant), dp(10), 0));
        field.setContentDescription(subject.displayName + (is60 ? "60 級分" : "級分"));
        field.addTextChangedListener(new SimpleWatcher(text -> {
            if (updatingFields) return;
            String digits = text.replaceAll("[^0-9]", "");
            Integer v = digits.isEmpty() ? null : Math.min(Integer.parseInt(digits), maxScore(subject, is60));
            setValue(subject, is60, v);
            if (v != null && !String.valueOf(v).equals(text)) setFieldText(field, String.valueOf(v));
            scoresChanged();
        }));
        field.setOnEditorActionListener((v, actionId, event) -> {
            hideKeyboard();
            return true;
        });
        fields.put(key(subject, is60), field);

        row.addView(stepButton(context, "−", subject, is60, -1), new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout.LayoutParams fieldParams = new LinearLayout.LayoutParams(dp(60), dp(40));
        fieldParams.setMargins(dp(8), 0, dp(8), 0);
        row.addView(field, fieldParams);
        row.addView(stepButton(context, "+", subject, is60, 1), new LinearLayout.LayoutParams(dp(36), dp(36)));
        updateField(subject, is60);
        return row;
    }

    private View stepButton(Context context, String label, Subject subject, boolean is60, int delta) {
        TextView button = new TextView(context);
        button.setText(label);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setTextColor(color(R.color.ink));
        button.setBackground(rounded(color(R.color.surface_variant), dp(18), 0));
        button.setContentDescription(subject.displayName + (delta > 0 ? "加一" : "減一"));
        button.setOnClickListener(v -> {
            Integer current = value(subject, is60);
            if (current != null) {
                int next = current + delta;
                setValue(subject, is60, next < 0 ? null : Math.min(next, maxScore(subject, is60)));
            } else if (delta > 0) {
                Integer estimate = is60 && scores.get(subject) != null ? scores.get(subject) * 4 : null;
                setValue(subject, is60, estimate != null ? estimate : (is60 || !subject.isBasic ? 40 : 10));
            }
            updateField(subject, is60);
            scoresChanged();
        });
        return button;
    }

    private void scoresChanged() {
        for (Subject s : Subject.basic()) updateHint(s);
        saveState();
        recompute();
    }

    private void updateField(Subject subject, boolean is60) {
        EditText field = fields.get(key(subject, is60));
        if (field == null) return;
        Integer v = value(subject, is60);
        setFieldText(field, v == null ? "" : String.valueOf(v));
        if (is60) updateHint(subject); else field.setHint("—");
    }

    /** 60-level 學測 fields show the 15-level ×4 estimate as hint text. */
    private void updateHint(Subject subject) {
        EditText field = fields.get(key(subject, true));
        if (field == null) return;
        Integer basic = scores.get(subject);
        field.setHint(basic != null ? String.valueOf(basic * 4) : "—");
    }

    private void setFieldText(EditText field, String text) {
        updatingFields = true;
        field.setText(text);
        field.setSelection(field.getText().length());
        updatingFields = false;
    }

    private void applyMode() {
        basicCard.setVisibility(mode == MODE_BASIC ? View.VISIBLE : View.GONE);
        basic60Card.setVisibility(mode == MODE_DESIGNATED ? View.VISIBLE : View.GONE);
        designatedCard.setVisibility(mode == MODE_DESIGNATED ? View.VISIBLE : View.GONE);
        recompute();
    }

    private MaterialButtonToggleGroup toggleGroup(Context context, String first, String second) {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(context);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        for (String label : new String[]{first, second}) {
            MaterialButton button = new MaterialButton(context, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            button.setId(View.generateViewId());
            button.setText(label);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            button.setCheckable(true);
            group.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return group;
    }

    // ------------------------------------------------------------------ dialogs

    private void openDetail(Row row) {
        Context context = requireContext();
        hideKeyboard();
        if (row.isBasic) {
            SearchBasicGrade search = new SearchBasicGrade();
            BasicGrade first = search.getExactDepartmentGrade(Config.BASIC_FIRST_YEAR, row.school, row.department);
            BasicGrade second = search.getExactDepartmentGrade(Config.BASIC_SECOND_YEAR, row.school, row.department);
            new BasicDialog(context).setFirstGrade(first).setSecondGrade(second).show();
        } else {
            SearchDesignatedGrade search = new SearchDesignatedGrade();
            DesignatedGrade first = search.getExactDepartmentGrade(Config.DESIGNATED_FIRST_YEAR, row.school, row.department);
            DesignatedGrade second = search.getExactDepartmentGrade(Config.DESIGNATED_SECOND_YEAR, row.school, row.department);
            new DesignatedDialog(context).setFirstYearGrade(first).setSecondYearGrade(second).show();
        }
    }

    // ------------------------------------------------------------------ helpers

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int color(int res) {
        return ContextCompat.getColor(requireContext(), res);
    }

    private LinearLayout.LayoutParams matchWrap(int topMarginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(topMarginDp);
        return p;
    }

    private static GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (stroke != 0) d.setStroke(2, stroke);
        return d;
    }

    private interface TextCallback { void onText(String text); }

    private static class SimpleWatcher implements TextWatcher {
        private final TextCallback callback;
        SimpleWatcher(TextCallback callback) { this.callback = callback; }
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override public void afterTextChanged(Editable s) { callback.onText(s.toString()); }
    }

    /** Single, never-recreated header item holding the inputs (so typing never loses focus). */
    private class HeaderAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (header.getParent() != null) ((ViewGroup) header.getParent()).removeView(header);
            RecyclerView.ViewHolder holder = new RecyclerView.ViewHolder(header) {};
            holder.setIsRecyclable(false);
            return holder;
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {}
        @Override public int getItemCount() { return 1; }
    }

    private class ResultAdapter extends RecyclerView.Adapter<ResultAdapter.Holder> {
        private List<Row> rows = new ArrayList<>();

        void update(List<Row> newRows) {
            int oldSize = rows.size();
            int newSize = newRows.size();
            rows = newRows;
            int common = Math.min(oldSize, newSize);
            if (common > 0) notifyItemRangeChanged(0, common);
            if (newSize > oldSize) notifyItemRangeInserted(oldSize, newSize - oldSize);
            else if (oldSize > newSize) notifyItemRangeRemoved(newSize, oldSize - newSize);
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(parent.getContext());
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Row row = rows.get(position);
            holder.school.setText(row.school);
            holder.department.setText(row.department);
            holder.detail.setText(row.detail);
            holder.badge.setText(row.badge);
            int fg = row.badgeKind == 0 ? 0xFF1E8E4E : color(R.color.on_amber_container);
            int bg = row.badgeKind == 0 ? 0xFFE3F5EA : color(R.color.amber_container);
            holder.badge.setTextColor(fg);
            holder.badge.setBackground(rounded(bg, dp(12), 0));
            holder.itemView.setOnClickListener(v -> openDetail(row));
        }

        @Override public int getItemCount() { return rows.size(); }

        class Holder extends RecyclerView.ViewHolder {
            final TextView school;
            final TextView department;
            final TextView detail;
            final TextView badge;

            Holder(Context context) {
                super(new LinearLayout(context));
                LinearLayout card = (LinearLayout) itemView;
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(dp(16), dp(5), dp(16), dp(5));
                card.setLayoutParams(lp);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(dp(16), dp(12), dp(12), dp(12));
                card.setBackground(rounded(color(R.color.surface), dp(16), color(R.color.outline)));

                LinearLayout texts = new LinearLayout(context);
                texts.setOrientation(LinearLayout.VERTICAL);
                school = text(context, 12, R.color.ink_secondary, false);
                department = text(context, 16, R.color.ink, true);
                detail = text(context, 12, R.color.ink_tertiary, false);
                texts.addView(school);
                texts.addView(department);
                texts.addView(detail);
                card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                badge = text(context, 13, R.color.ink, true);
                badge.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bp.setMarginStart(dp(10));
                card.addView(badge, bp);
            }

            private TextView text(Context context, int sp, int colorRes, boolean bold) {
                TextView t = new TextView(context);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
                t.setTextColor(color(colorRes));
                if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
                return t;
            }
        }
    }
}
