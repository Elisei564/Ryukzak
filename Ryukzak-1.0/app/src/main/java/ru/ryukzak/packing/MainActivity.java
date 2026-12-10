package ru.ryukzak.packing;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MainActivity extends Activity {
    private static final int PAPER = 0xfff8f5ed;
    private static final int CARD = 0xfffffdf7;
    private static final int INK = 0xff23332c;
    private static final int MUTED = 0xff566158;
    private static final int LINE = 0xffdadacd;
    private static final int FOREST = 0xff284f40;
    private static final int RUST = 0xffa4422e;
    private static final int WHITE = 0xffffffff;
    private static final int MATCH = -1;
    private static final int WRAP = -2;
    private static final String[] CATEGORIES = {"Одежда", "Техника", "Документы", "Другое"};

    private PackingList packing;
    private ScrollView scroll;
    private LinearLayout itemRows;
    private TextView progressCaption;
    private TextView progressCount;
    private ProgressBar progress;
    private final Map<String, ItemRow> rows = new LinkedHashMap<>();
    private Dialog editor;
    private AlertDialog removeDialog;
    private PackingList.Item removalTarget;
    private EditText nameInput;
    private TextView inputError;
    private String selectedCategory = "Другое";

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        packing = PackingList.load(this);
        Window window = getWindow();
        window.setStatusBarColor(PAPER);
        window.setNavigationBarColor(Build.VERSION.SDK_INT >= 26 ? PAPER : FOREST);
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);

        LinearLayout root = column();
        root.setBackgroundColor(PAPER);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets edges = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return insets;
            });
        }
        setContentView(root);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
        FrameLayout body = new FrameLayout(this);
        scroll.addView(body);
        ContentColumn page = new ContentColumn(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(14), dp(20), dp(18));
        body.addView(page, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        buildHeader(page);
        buildProgressCard(page);

        TextView listHeading = text("Список вещей", 23, INK, true);
        heading(listHeading);
        page.addView(listHeading, withMargins(MATCH, WRAP, 0, 20, 0, 10));
        itemRows = column();
        itemRows.setBackground(shape(CARD, 16, LINE));
        itemRows.setClipToOutline(true);
        itemRows.setPadding(dp(1), dp(1), dp(1), dp(1));
        page.addView(itemRows);

        View footerLine = new View(this);
        footerLine.setBackgroundColor(LINE);
        root.addView(footerLine, MATCH, 1);
        FrameLayout footer = new FrameLayout(this);
        footer.setBackgroundColor(PAPER);
        root.addView(footer, MATCH, WRAP);
        ContentColumn actions = new ContentColumn(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(dp(20), dp(10), dp(20), dp(12));
        footer.addView(actions, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER_HORIZONTAL));
        Button add = button("Добавить вещь", true);
        Drawable plus = getDrawable(R.drawable.add_item).mutate();
        plus.setTint(WHITE);
        plus.setBounds(0, 0, dp(22), dp(22));
        add.setCompoundDrawablesRelative(plus, null, null, null);
        add.setPadding(dp(18), dp(8), dp(40), dp(8));
        add.setOnClickListener(v -> openEditor(null));
        actions.addView(add, MATCH, WRAP);

        refreshItems();
        if (state != null) {
            int scrollY = state.getInt("scrollY");
            scroll.post(() -> scroll.scrollTo(0, scrollY));
            if (state.getBoolean("editing")) openEditor(state);
            for (PackingList.Item item : packing.items()) {
                if (item.id.equals(state.getString("removalId"))) confirmRemoval(item);
            }
        }
    }

    private void buildHeader(LinearLayout page) {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(header, MATCH, WRAP);
        LinearLayout titleGroup = column();
        header.addView(titleGroup, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView title = text("Рюкзак", 41, INK, true);
        title.setTypeface(Typeface.create("serif", Typeface.BOLD));
        heading(title);
        titleGroup.addView(title);
        titleGroup.addView(text("Список для поездки", 16, MUTED, false),
                withMargins(MATCH, WRAP, 0, 2, 0, 0));

        ImageView pack = new ImageView(this);
        pack.setImageResource(R.drawable.pack_illustration);
        pack.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pack.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(pack, dp(103), dp(95));
    }

    private void buildProgressCard(LinearLayout page) {
        LinearLayout card = column();
        card.setBackground(shape(FOREST, 17, 0));
        card.setPadding(dp(18), dp(12), dp(18), dp(16));
        page.addView(card, withMargins(MATCH, WRAP, 0, 12, 0, 0));
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(line, MATCH, WRAP);
        progressCaption = text("", 16, 0xfff4f3e8, false);
        line.addView(progressCaption, new LinearLayout.LayoutParams(0, WRAP, 1));
        progressCount = text("", 23, WHITE, true);
        line.addView(progressCount);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        ClipDrawable filled = new ClipDrawable(shape(0xffdfb48b, 6, 0),
                Gravity.LEFT, ClipDrawable.HORIZONTAL);
        LayerDrawable layers = new LayerDrawable(new Drawable[]{shape(0xff567364, 6, 0), filled});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        progress.setProgressDrawable(layers);
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(progress, withMargins(MATCH, dp(7), 0, 10, 0, 0));
    }

    private void refreshItems() {
        itemRows.removeAllViews();
        rows.clear();
        List<PackingList.Item> items = packing.items();
        for (PackingList.Item item : items) {
            if (!rows.isEmpty()) {
                View separator = new View(this);
                separator.setBackgroundColor(LINE);
                itemRows.addView(separator, withMargins(MATCH, 1, 16, 0, 16, 0));
            }
            ItemRow row = new ItemRow(item);
            rows.put(item.id, row);
            itemRows.addView(row, MATCH, WRAP);
        }
        if (items.isEmpty()) {
            LinearLayout empty = column();
            empty.setPadding(dp(18), dp(20), dp(18), dp(20));
            if (packing.loadError() == null) {
                empty.addView(text("Пока нет вещей", 19, INK, true));
                empty.addView(text("Добавьте первую вещь для поездки.", 15, MUTED, false),
                        withMargins(MATCH, WRAP, 0, 4, 0, 0));
            } else {
                empty.addView(text(packing.loadError(), 17, RUST, true));
                Button retry = button("Повторить", false);
                retry.setOnClickListener(v -> {
                    packing = PackingList.load(this);
                    refreshItems();
                });
                empty.addView(retry, withMargins(WRAP, WRAP, 0, 8, 0, 0));
            }
            itemRows.addView(empty);
        }
        updateProgress(items);
    }

    private void updateProgress(List<PackingList.Item> items) {
        int packed = 0;
        for (PackingList.Item item : items) if (item.packed) packed++;
        progressCaption.setText(!items.isEmpty() && packed == items.size() ? "Всё собрано" : "Собрано");
        progressCount.setText(packed + " из " + items.size());
        progress.setMax(Math.max(1, items.size()));
        progress.setProgress(packed);
    }

    private final class ItemRow extends LinearLayout {
        private final CheckBox check;
        private final TextView label;
        private final String itemName;
        private final String category;
        private boolean packed;

        ItemRow(PackingList.Item item) {
            super(MainActivity.this);
            itemName = item.name;
            category = item.category;
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(14), dp(6), 0, dp(6));
            setMinimumHeight(dp(64));
            setBackground(ripple(shape(Color.TRANSPARENT, 0, 0), false));
            setFocusable(true);
            setClickable(true);
            setContentDescription(itemName);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

            ImageView icon = new ImageView(MainActivity.this);
            int res = R.drawable.category_other;
            int wash = 0xffeeeadc;
            if ("Одежда".equals(category)) { res = R.drawable.category_clothing; wash = 0xffe6ecdf; }
            if ("Техника".equals(category)) { res = R.drawable.category_tech; wash = 0xffe4eaec; }
            if ("Документы".equals(category)) { res = R.drawable.category_documents; wash = 0xfff4e3d8; }
            icon.setBackground(shape(wash, 10, 0));
            icon.setImageResource(res);
            icon.setPadding(dp(8), dp(8), dp(8), dp(8));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(icon, dp(36), dp(36));

            LinearLayout labels = column();
            labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(0, WRAP, 1);
            labelSize.setMargins(dp(12), 0, dp(6), 0);
            addView(labels, labelSize);
            label = text(itemName, 17, INK, true);
            labels.addView(label);
            labels.addView(text(category, 13, MUTED, false));

            check = new CheckBox(MainActivity.this);
            check.setButtonTintList(tint());
            check.setBackground(null);
            check.setMinWidth(0);
            check.setMinimumWidth(0);
            check.setClickable(false);
            check.setFocusable(false);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(check, WRAP, WRAP);
            ImageButton more = new ImageButton(MainActivity.this);
            more.setImageResource(R.drawable.item_actions);
            more.setBackground(ripple(shape(Color.TRANSPARENT, 24, 0), false));
            more.setContentDescription("Действия: " + itemName);
            more.setOnClickListener(v -> {
                PopupMenu menu = new PopupMenu(MainActivity.this, more);
                menu.getMenu().add("Удалить").setOnMenuItemClickListener(action -> {
                    confirmRemoval(item);
                    return true;
                });
                menu.show();
            });
            addView(more, dp(48), dp(48));
            setPacked(item.packed);
            setOnClickListener(v -> {
                String error = packing.toggle(item.id);
                if (error != null) {
                    Toast.makeText(MainActivity.this, error, Toast.LENGTH_LONG).show();
                    return;
                }
                List<PackingList.Item> current = packing.items();
                for (PackingList.Item saved : current) {
                    if (item.id.equals(saved.id)) {
                        setPacked(saved.packed);
                        break;
                    }
                }
                updateProgress(current);
            });
        }

        private void setPacked(boolean value) {
            packed = value;
            check.setChecked(value);
            label.setTextColor(value ? MUTED : INK);
            int flags = label.getPaintFlags();
            label.setPaintFlags(value ? flags | Paint.STRIKE_THRU_TEXT_FLAG : flags & ~Paint.STRIKE_THRU_TEXT_FLAG);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(CheckBox.class.getName());
            info.setCheckable(true);
            info.setChecked(packed);
            info.setText(itemName);
            if (Build.VERSION.SDK_INT >= 26) info.setHintText(category);
        }
    }

    private void confirmRemoval(PackingList.Item item) {
        removalTarget = item;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Удалить вещь?")
                .setMessage("«" + item.name + "» будет удалена из списка.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (ignored, button) -> {
                    String error = packing.remove(item.id);
                    if (error == null) refreshItems();
                    else Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                }).create();
        removeDialog = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (removeDialog == dialog) {
                removeDialog = null;
                removalTarget = null;
            }
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(FOREST);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(RUST);
    }

    private void openEditor(Bundle state) {
        if (editor != null && editor.isShowing()) return;
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle("Новая вещь");
        editor = dialog;
        selectedCategory = state == null ? "Другое" : state.getString("category", "Другое");
        ScrollView formScroll = new ScrollView(this);
        formScroll.setVerticalScrollBarEnabled(false);
        LinearLayout form = column();
        form.setFocusableInTouchMode(true);
        form.setPadding(dp(20), dp(20), dp(20), dp(16));
        formScroll.addView(form);
        TextView dialogHeading = text("Новая вещь", 27, INK, true);
        heading(dialogHeading);
        form.addView(dialogHeading);
        TextView label = text("Название вещи", 15, INK, true);
        form.addView(label, withMargins(MATCH, WRAP, 0, 15, 0, 5));
        nameInput = new EditText(this);
        nameInput.setId(View.generateViewId());
        label.setLabelFor(nameInput.getId());
        nameInput.setSingleLine(true);
        nameInput.setTextSize(17);
        nameInput.setTextColor(INK);
        nameInput.setHintTextColor(MUTED);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        nameInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        nameInput.setHint("Например, дождевик");
        nameInput.setPadding(dp(12), dp(9), dp(12), dp(9));
        nameInput.setMinHeight(dp(48));
        nameInput.setBackground(shape(CARD, 9, MUTED));
        form.addView(nameInput, MATCH, WRAP);
        nameInput.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) submitItem();
                return true;
            }
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            submitItem();
            return true;
        });

        inputError = text("", 14, RUST, false);
        inputError.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        inputError.setVisibility(View.GONE);
        nameInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) {
                if (inputError.getVisibility() == View.VISIBLE) showInputError("");
            }
        });
        form.addView(inputError, withMargins(MATCH, WRAP, 0, 3, 0, 0));
        form.addView(text("Категория", 15, INK, true), withMargins(MATCH, WRAP, 0, 15, 0, 4));
        RadioButton[] choices = new RadioButton[CATEGORIES.length];
        for (int i = 0; i < CATEGORIES.length; i += 2) {
            LinearLayout pair = new LinearLayout(this);
            form.addView(pair, MATCH, WRAP);
            for (int j = i; j < i + 2; j++) {
                String value = CATEGORIES[j];
                RadioButton option = new RadioButton(this);
                option.setText(value);
                option.setTextSize(15);
                option.setTextColor(INK);
                option.setButtonTintList(tint());
                option.setMinHeight(dp(48));
                option.setMinWidth(0);
                option.setChecked(value.equals(selectedCategory));
                choices[j] = option;
                pair.addView(option, new LinearLayout.LayoutParams(0, WRAP, 1));
                option.setOnClickListener(v -> {
                    selectedCategory = value;
                    for (RadioButton choice : choices) choice.setChecked(choice == option);
                });
            }
        }
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        form.addView(buttons, withMargins(MATCH, WRAP, 0, 14, 0, 0));
        Button cancel = button("Отмена", false);
        cancel.setOnClickListener(v -> dialog.dismiss());
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, WRAP, 1));
        Button submit = button("Добавить", true);
        submit.setOnClickListener(v -> submitItem());
        LinearLayout.LayoutParams submitSize = new LinearLayout.LayoutParams(0, WRAP, 1);
        submitSize.setMarginStart(dp(8));
        buttons.addView(submit, submitSize);

        dialog.setContentView(formScroll);
        dialog.setOnDismissListener(ignored -> { if (editor == dialog) editor = null; });
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(shape(PAPER, 20, 0));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        window.setDimAmount(.38f);
        int usableWidth = getResources().getDisplayMetrics().widthPixels;
        if (Build.VERSION.SDK_INT >= 30) usableWidth = getWindowManager().getCurrentWindowMetrics().getBounds().width();
        window.setLayout(Math.min(dp(445), usableWidth - dp(28)), WRAP);
        if (state != null) {
            nameInput.setText(state.getString("name", ""));
            int end = nameInput.length();
            nameInput.setSelection(Math.max(0, Math.min(end, state.getInt("selection", end))));
            showInputError(state.getString("error", ""));
            if (state.getBoolean("inputFocus")) nameInput.requestFocus();
        }
        dialog.show();
    }

    private void submitItem() {
        String error = packing.add(nameInput.getText().toString(), selectedCategory);
        if (error != null) {
            showInputError(error);
            nameInput.requestFocus();
            return;
        }
        List<PackingList.Item> items = packing.items();
        String newId = null;
        for (PackingList.Item item : items) if (!rows.containsKey(item.id)) newId = item.id;
        editor.dismiss();
        refreshItems();
        ItemRow newRow = rows.get(newId);
        if (newRow != null) {
            newRow.post(() -> {
                android.graphics.Rect bounds = new android.graphics.Rect();
                newRow.getDrawingRect(bounds);
                newRow.requestRectangleOnScreen(bounds, true);
                newRow.announceForAccessibility("Добавлено: " + newRow.itemName);
            });
        }
    }

    private void showInputError(String message) {
        boolean visible = message != null && !message.isEmpty();
        inputError.setText(message);
        inputError.setVisibility(visible ? View.VISIBLE : View.GONE);
        nameInput.setBackground(shape(CARD, 9, visible ? RUST : MUTED));
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        packing = PackingList.load(this);
        refreshItems();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("scrollY", scroll.getScrollY());
        if (removalTarget != null) state.putString("removalId", removalTarget.id);
        if (editor != null && editor.isShowing()) {
            state.putBoolean("editing", true);
            state.putString("name", nameInput.getText().toString());
            state.putInt("selection", nameInput.getSelectionEnd());
            state.putString("category", selectedCategory);
            state.putString("error", inputError.getText().toString());
            state.putBoolean("inputFocus", nameInput.hasFocus());
        }
    }

    @Override
    protected void onDestroy() {
        if (editor != null) editor.dismiss();
        if (removeDialog != null) removeDialog.dismiss();
        super.onDestroy();
    }

    private final class ContentColumn extends LinearLayout {
        ContentColumn(Context context) { super(context); }

        @Override
        protected void onMeasure(int width, int height) {
            int maxWidth = Math.min(MeasureSpec.getSize(width), dp(640));
            super.onMeasure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.EXACTLY), height);
        }
    }

    private Button button(String label, boolean primary) {
        Button result = new Button(this);
        result.setAllCaps(false);
        result.setText(label);
        result.setTextSize(17);
        result.setTextColor(primary ? WHITE : FOREST);
        result.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        result.setMinHeight(dp(50));
        result.setMinimumHeight(dp(50));
        result.setMinWidth(0);
        result.setMinimumWidth(0);
        result.setStateListAnimator(null);
        result.setLetterSpacing(0f);
        result.setPadding(dp(8), dp(8), dp(8), dp(8));
        result.setBackground(ripple(shape(primary ? RUST : CARD, 12, primary ? 0 : LINE), primary));
        return result;
    }

    private static ColorStateList tint() {
        return new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{FOREST, MUTED});
    }

    private RippleDrawable ripple(Drawable base, boolean dark) {
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x3affffff : 0x27284f40), base, null);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView result = new TextView(this);
        result.setText(value);
        result.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        result.setTextColor(color);
        result.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return result;
    }

    private void heading(View view) {
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private LinearLayout.LayoutParams withMargins(int width, int height, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
