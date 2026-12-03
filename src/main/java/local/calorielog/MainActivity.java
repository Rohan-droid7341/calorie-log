package local.calorielog;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.List;

public final class MainActivity extends Activity {
    static final String MEALS = "local.calorielog.MEALS";
    static final String NEW_MEAL = "local.calorielog.NEW_MEAL";
    private enum Page { LOG, SETTINGS, MEALS }
    private static final Palette APP = Palette.SAND;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable rollover = this::refresh;
    private LogStore store;
    private LinearLayout root, content;
    private ScrollView scroll;
    private LocalDate selected;
    private Page currentPage = Page.LOG;
    private boolean openMealEditor;
    private int renderVersion;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = LogStore.get(this);
        if (state != null) {
            currentPage = Page.valueOf(state.getString("page", Page.LOG.name()));
            openMealEditor = state.getBoolean("meal_editor");
            String date = state.getString("selected");
            if (date != null) selected = LocalDate.parse(date);
        } else readLaunchAction(getIntent());
        root = column();
        root.setBackgroundColor(APP.surfaceColor);
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        LogStore.IO.execute(() -> Widgets.refresh(getApplicationContext()));
    }

    @Override protected void onPause() {
        handler.removeCallbacks(rollover);
        super.onPause();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        selected = null;
        scroll = null;
        readLaunchAction(intent);
        refresh();
    }

    private void readLaunchAction(Intent intent) {
        openMealEditor = NEW_MEAL.equals(intent.getAction());
        currentPage = openMealEditor || MEALS.equals(intent.getAction()) ? Page.MEALS : Page.LOG;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("page", currentPage.name());
        state.putBoolean("meal_editor", openMealEditor);
        if (selected != null) state.putString("selected", selected.toString());
    }

    private void refresh() {
        handler.removeCallbacks(rollover);
        long now = System.currentTimeMillis();
        LocalDate today = store.today(now);
        long next = DayClock.start(today.plusDays(1), ZoneId.systemDefault(), store.dayStart());
        handler.postDelayed(rollover, Math.max(100, next - now + 50));
        int request = ++renderVersion;
        if (currentPage == Page.SETTINGS) {
            renderSettings();
            return;
        }
        if (currentPage == Page.MEALS) {
            LogStore.IO.execute(() -> {
                List<LogStore.Meal> meals = store.meals(0);
                runOnUiThread(() -> {
                    if (!isDestroyed() && request == renderVersion) renderMeals(meals);
                });
            });
            return;
        }
        LocalDate date = selected;
        LogStore.IO.execute(() -> {
            LogStore.Snapshot snapshot = store.snapshot(date, 0, false);
            runOnUiThread(() -> {
                if (!isDestroyed() && request == renderVersion) renderLog(snapshot, today);
            });
        });
    }

    private int page(String title) {
        int offset = scroll == null ? 0 : scroll.getScrollY();
        root.removeAllViews();
        LinearLayout header = row();
        header.setPadding(dp(20), dp(12), dp(20), dp(10));
        TextView heading = text(title, 27, true, APP.ink);
        header.addView(heading, new LinearLayout.LayoutParams(0, dp(54), 1));
        heading.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(button(currentPage == Page.LOG ? "Settings" : "Log", false,
                () -> show(currentPage == Page.LOG ? Page.SETTINGS : Page.LOG)));
        root.addView(header);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = column();
        content.setPadding(dp(20), dp(4), dp(20), dp(26));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return offset;
    }

    private void show(Page page) {
        currentPage = page;
        scroll = null;
        refresh();
    }

    @Override public void onBackPressed() {
        if (currentPage != Page.LOG) show(Page.LOG);
        else super.onBackPressed();
    }

    private void renderLog(LogStore.Snapshot data, LocalDate today) {
        int offset = page("Calorie Log");
        LinearLayout summary = card();
        summary.addView(text(data.date().equals(today) ? "Today" : dayLabel(data.date()), 15, true, APP.muted));
        summary.addView(text(Widgets.amount(data.total()) + " kcal", 42, true, APP.ink));
        int goal = store.goal();
        if (goal > 0) {
            ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            progress.setMax(goal);
            progress.setProgress((int) Math.min(goal, data.total()));
            summary.addView(progress, new LinearLayout.LayoutParams(-1, dp(12)));
            summary.addView(text(Widgets.goalText(data.total(), goal) + " · " + Widgets.amount(goal) + " kcal goal", 14, false, APP.muted));
        }
        content.addView(summary);

        LinearLayout navigation = row();
        navigation.addView(button("‹", false, () -> chooseDate(data.date().minusDays(1))));
        TextView date = button(dayLabel(data.date()), false, () -> datePicker(data.date(), today));
        LinearLayout.LayoutParams center = new LinearLayout.LayoutParams(0, dp(48), 1);
        center.setMargins(dp(6), 0, dp(6), 0);
        navigation.addView(date, center);
        TextView next = button("›", false, () -> chooseDate(data.date().plusDays(1)));
        next.setEnabled(data.date().isBefore(today));
        next.setAlpha(next.isEnabled() ? 1 : .4f);
        navigation.addView(next);
        navigation.getChildAt(0).setContentDescription("Previous day");
        next.setContentDescription("Next day");
        add(content, navigation, 10);

        if (data.date().equals(today)) {
            LinearLayout presets = row();
            for (int amount : store.presets()) {
                TextView b = button("+" + Widgets.amount(amount), false,
                        () -> mutate(() -> store.add(amount, System.currentTimeMillis(), false, "")));
                LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, dp(48), 1);
                slot.setMargins(dp(2), 0, dp(2), 0);
                presets.addView(b, slot);
            }
            add(content, presets, 12);
            add(content, button("Custom amount", true, () -> startActivity(new Intent(this, EntryActivity.class))), 6);
            add(content, button("Saved meals", false, () -> show(Page.MEALS)), 6);
        }
        add(content, text("Entries", 19, true, APP.ink), 22);
        if (data.entries().isEmpty()) {
            add(content, text("No calories logged for this day.", 15, false, APP.muted), 8);
        }
        for (LogStore.Entry entry : data.entries()) {
            String title = (entry.label().isEmpty() ? "" : entry.label() + " · ") + Widgets.amount(entry.amount()) + " kcal";
            option(title, timeLabel(entry.time()), "Edit", () -> edit(entry));
        }
        restoreOffset(offset);
    }

    private void renderMeals(List<LogStore.Meal> meals) {
        int offset = page("Saved meals");
        add(content, button("+ New meal", true, () -> editMeal(null)), 4);
        if (meals.isEmpty()) {
            add(content, text("Save a name and its calories to log it in one tap.", 15, false, APP.muted), 16);
        }
        for (LogStore.Meal meal : meals) {
            LinearLayout tile = row();
            tile.setPadding(dp(12), dp(8), dp(8), dp(8));
            tile.setBackground(round(0xFFF9F3EA, 14, 0));
            LinearLayout labels = column();
            labels.setPadding(0, 0, dp(8), 0);
            labels.addView(text(meal.name(), 17, true, APP.ink));
            labels.addView(text(Widgets.amount(meal.amount()) + " kcal", 14, false, APP.muted));
            tile.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
            Runnable logMeal = () -> {
                long time = System.currentTimeMillis();
                mutate(() -> {
                    store.logMeal(meal.id(), time);
                    runOnUiThread(() -> Toast.makeText(this, meal.name() + " logged", Toast.LENGTH_SHORT).show());
                });
            };
            labels.setOnClickListener(ignored -> logMeal.run());
            TextView log = button("+" + Widgets.amount(meal.amount()), true, logMeal);
            log.setContentDescription("Log " + meal.name() + ", " + meal.amount() + " calories");
            tile.addView(log);
            TextView edit = button("Edit", false, () -> editMeal(meal));
            LinearLayout.LayoutParams end = new LinearLayout.LayoutParams(-2, -2);
            end.leftMargin = dp(6);
            tile.addView(edit, end);
            add(content, tile, 8);
        }
        restoreOffset(offset);
        if (openMealEditor) {
            openMealEditor = false;
            editMeal(null);
        }
    }

    private void editMeal(LogStore.Meal meal) {
        boolean isNew = meal == null;
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        name.setHint("Meal name");
        if (!isNew) name.setText(meal.name());
        EditText calories = Inputs.number(this, "Calories", isNew ? "" : Integer.toString(meal.amount()));
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(isNew ? "New meal" : "Edit meal")
                .setView(Inputs.wrap(this, name, calories)).setNegativeButton("Cancel", null).setPositiveButton("Save meal", null);
        if (!isNew) builder.setNeutralButton("Delete", (dialog, which) -> new AlertDialog.Builder(this)
                .setTitle("Delete " + meal.name() + "?")
                .setMessage("Previously logged entries will stay in your history.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (confirm, button) -> mutate(() -> store.deleteMeal(meal.id()))).show());
        AlertDialog dialog = builder.create();
        dialog.show();
        Inputs.submit(dialog, calories, () -> {
            String label = name.getText().toString().trim();
            if (label.isEmpty()) {
                name.setError("Enter a meal name");
                name.requestFocus();
                return;
            }
            Integer amount = Inputs.amount(calories, false);
            if (amount == null) return;
            dialog.dismiss();
            mutate(() -> store.saveMeal(isNew ? 0 : meal.id(), label, amount));
        });
        name.requestFocus();
    }

    private void renderSettings() {
        int offset = page("Settings");
        option("Day start", "Entries before this time count toward the previous day.",
                cutoffLabel(), this::chooseCutoff);
        int goal = store.goal();
        option("Daily goal", "Optional. Shown in the app and on total widgets.",
                goal == 0 ? "Set goal" : Widgets.amount(goal), this::chooseGoal);
        int[] presets = store.presets();
        option("Quick-add amounts", "+" + Widgets.amount(presets[0]) + "  ·  +" + Widgets.amount(presets[1])
                + "  ·  +" + Widgets.amount(presets[2]) + " kcal", "Edit", this::choosePresets);

        add(content, text("Widget theme", 21, true, APP.ink), 24);
        add(content, text("Applies to all Calorie Log widgets.", 14, false, APP.muted), 4);
        int current = store.theme();
        for (Palette p : Palette.values()) {
            LinearLayout preview = row();
            preview.setPadding(dp(14), dp(8), dp(14), dp(8));
            preview.setMinimumHeight(dp(67));
            preview.setBackground(round(p.surfaceColor, 16, current == p.ordinal() ? APP.accentColor : APP.buttonColor));
            LinearLayout copy = column();
            copy.addView(text(p.title, 16, true, p.ink));
            copy.addView(text("653 kcal", 14, false, p.muted));
            preview.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
            TextView choose = text(current == p.ordinal() ? "Selected" : "Use theme", 13, true, p.onAccent);
            choose.setBackground(round(p.accentColor, 10, 0));
            choose.setGravity(Gravity.CENTER);
            choose.setPadding(dp(10), 0, dp(10), 0);
            preview.addView(choose, new LinearLayout.LayoutParams(-2, dp(35)));
            preview.setContentDescription(p.title + (current == p.ordinal() ? " selected" : " widget theme"));
            preview.setOnClickListener(ignored -> {
                if (store.theme() != p.ordinal()) mutate(() -> store.setTheme(p.ordinal()));
            });
            add(content, preview, 8);
        }
        add(content, text("Add widgets", 19, true, APP.ink), 24);
        add(content, text("Touch and hold an empty spot on your home screen, open Widgets, then find Calorie Log. Add a Favorite Meal widget to choose its name and calories.", 14, false, APP.muted), 4);
        restoreOffset(offset);
    }

    private void chooseDate(LocalDate date) {
        selected = date.equals(store.today(System.currentTimeMillis())) ? null : date;
        scroll = null;
        refresh();
    }

    private void datePicker(LocalDate date, LocalDate today) {
        DatePickerDialog dialog = new DatePickerDialog(this, (picker, y, m, d) -> chooseDate(LocalDate.of(y, m + 1, d)),
                date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
        dialog.getDatePicker().setMaxDate(today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        dialog.show();
    }

    private void chooseCutoff() {
        int minutes = store.dayStart();
        new TimePickerDialog(this, (picker, hour, minute) -> {
            selected = null;
            mutate(() -> store.setDayStart(hour * 60 + minute));
        }, minutes / 60, minutes % 60, DateFormat.is24HourFormat(this)).show();
    }

    private void chooseGoal() {
        int goal = store.goal();
        EditText field = Inputs.number(this, "Daily calories", goal == 0 ? "" : Integer.toString(goal));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Daily goal")
                .setMessage("Leave blank to turn off the goal.")
                .setView(Inputs.wrap(this, field)).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.show();
        Inputs.submit(dialog, field, () -> {
            Integer amount = Inputs.amount(field, true);
            if (amount == null) return;
            dialog.dismiss();
            mutate(() -> store.setGoal(amount));
        });
    }

    private void choosePresets() {
        int[] values = store.presets();
        EditText[] fields = new EditText[values.length];
        for (int i = 0; i < values.length; i++) {
            fields[i] = Inputs.number(this, "Amount " + (i + 1), Integer.toString(values[i]));
            fields[i].setContentDescription("Preset " + (i + 1));
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Quick-add amounts")
                .setView(Inputs.wrap(this, fields)).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            int[] updated = new int[fields.length];
            for (int i = 0; i < fields.length; i++) {
                Integer amount = Inputs.amount(fields[i], false);
                if (amount == null) return;
                updated[i] = amount;
            }
            dialog.dismiss();
            mutate(() -> store.setPresets(updated));
        });
    }

    private void edit(LogStore.Entry entry) {
        EditText field = Inputs.number(this, "Calories", Integer.toString(entry.amount()));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Edit entry").setView(Inputs.wrap(this, field))
                .setNegativeButton("Cancel", null).setNeutralButton("Delete", (d, which) ->
                    new AlertDialog.Builder(this).setTitle("Delete this entry?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (confirm, button) -> mutate(() -> store.delete(entry.id()))).show())
                .setPositiveButton("Save", null).create();
        dialog.show();
        Inputs.submit(dialog, field, () -> {
            Integer amount = Inputs.amount(field, false);
            if (amount == null) return;
            dialog.dismiss();
            mutate(() -> store.edit(entry.id(), amount));
        });
    }

    private void mutate(Runnable action) {
        LogStore.IO.execute(() -> {
            try {
                action.run();
            } catch (RuntimeException e) {
                Log.e("CalorieLog", "Change could not be saved", e);
                runOnUiThread(() -> Toast.makeText(this, "Could not save. Try again.", Toast.LENGTH_SHORT).show());
                return;
            }
            runOnUiThread(() -> { if (!isDestroyed()) refresh(); });
            Widgets.refresh(getApplicationContext());
        });
    }

    private void restoreOffset(int offset) {
        ScrollView target = scroll;
        target.post(() -> target.scrollTo(0, offset));
    }

    private void option(String title, String supporting, String action, Runnable click) {
        LinearLayout card = row();
        card.setPadding(dp(12), dp(8), dp(8), dp(8));
        card.setBackground(round(0xFFF9F3EA, 14, 0));
        LinearLayout copy = column();
        copy.setPadding(0, 0, dp(8), 0);
        copy.addView(text(title, 16, true, APP.ink));
        copy.addView(text(supporting, 13, false, APP.muted));
        card.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(button(action, false, click));
        add(content, card, 8);
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(13), dp(16), dp(16));
        card.setBackground(round(0xFFF9F3EA, 18, APP.buttonColor));
        return card;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView text(String value, int size, boolean bold, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private TextView button(String label, boolean primary, Runnable action) {
        TextView button = text(label, 14, true, primary ? APP.onAccent : APP.ink);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(48));
        button.setPadding(dp(10), dp(5), dp(10), dp(5));
        button.setBackground(round(primary ? APP.accentColor : APP.buttonColor, 11, 0));
        button.setFocusable(true);
        button.setOnClickListener(ignored -> action.run());
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        return button;
    }

    private void add(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private GradientDrawable round(int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(int value) { return Inputs.dp(this, value); }

    private static String dayLabel(LocalDate date) {
        return date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
    }

    private String cutoffLabel() {
        LocalTime time = LocalTime.of(store.dayStart() / 60, store.dayStart() % 60);
        return time.format(timeFormat());
    }

    private String timeLabel(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timeFormat());
    }

    private DateTimeFormatter timeFormat() {
        return DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.getDefault());
    }
}
