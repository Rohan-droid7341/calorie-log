package local.calorielog;

import android.app.Activity;
import android.app.Instrumentation;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

public final class SmokeChecks extends Instrumentation {
    private Context target;
    private LogStore store;
    private AppWidgetHost host;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        target = getTargetContext();
        store = LogStore.get(target);
        Bundle result = new Bundle();
        try {
            checkDayClock();
            checkDatabaseUpgrade();
            checkWidgetsAndHistory();
            checkMainActivity();
            result.putString("stream", "\nPASS: database upgrade, day boundaries, recent amounts, widget fit, named meal taps, preset and favorite taps, undo, themes, custom entry, and meal creation.\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "\nFAIL: " + android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void checkDatabaseUpgrade() {
        check(!target.getDatabasePath("calories.db").exists(), "Use a fresh emulator install");
        LocalDate oldDay = store.today(System.currentTimeMillis()).minusDays(10);
        long time = DayClock.start(oldDay, ZoneId.systemDefault(), store.dayStart());
        try (SQLiteDatabase old = target.openOrCreateDatabase("calories.db", Context.MODE_PRIVATE, null)) {
            old.execSQL("CREATE TABLE entry (id INTEGER PRIMARY KEY AUTOINCREMENT, kcal INTEGER NOT NULL CHECK(kcal BETWEEN 1 AND 99999), logged_ms INTEGER NOT NULL, reusable INTEGER NOT NULL, label TEXT NOT NULL)");
            old.execSQL("CREATE INDEX entry_time ON entry(logged_ms, id)");
            old.execSQL("CREATE INDEX entry_reusable ON entry(reusable, kcal, id)");
            old.execSQL("INSERT INTO entry(kcal, logged_ms, reusable, label) VALUES(91, ?, 0, 'Existing entry')", new Object[]{time});
            old.setVersion(1);
        }
        check(store.snapshot(oldDay, 0, false).total() == 91, "Migration preserves the existing log");
        check(store.meals(0).isEmpty(), "Migration creates an empty saved meal library");
    }

    private void checkDayClock() {
        ZoneId india = ZoneId.of("Asia/Kolkata");
        LocalDate date = LocalDate.of(2026, 12, 1);
        long cutoff = DayClock.start(date, india, 240);
        check(DayClock.day(cutoff - 1, india, 240).equals(date.minusDays(1)), "Before 4 AM");
        check(DayClock.day(cutoff, india, 240).equals(date), "At 4 AM");
        check(DayClock.day(cutoff, india, 300).equals(date.minusDays(1)), "Change cutoff to 5 AM");
        ZoneId berlin = ZoneId.of("Europe/Berlin");
        LocalDate spring = LocalDate.of(2026, 3, 29);
        long interval = DayClock.start(spring, berlin, 240) - DayClock.start(spring.minusDays(1), berlin, 240);
        check(interval == TimeUnit.HOURS.toMillis(23), "DST day length");
    }

    private void checkWidgetsAndHistory() throws Exception {
        check(current().entries().isEmpty() && current().recent().isEmpty(), "Use a fresh emulator install");
        check(Arrays.equals(store.presets(), new int[]{200, 500, 1000}), "Default presets");
        check(store.dayStart() == 240, "Default 4 AM day start");
        LocalDate today = current().date();
        LocalDate yesterday = today.minusDays(1);
        long boundary = DayClock.start(today, ZoneId.systemDefault(), store.dayStart());
        onWorker(() -> {
            store.add(653, boundary - 1, true, "");
            store.add(320, boundary - 2, true, "");
            store.add(653, boundary - 3, true, "");
            store.add(777, boundary - 4, false, "");
            store.setGoal(2000);
            store.saveMeal(0, "Milk", 250);
            store.saveMeal(0, "Milk + oats", 400);
        });
        check(current().total() == 0, "Prior day excluded from today");
        check(store.snapshot(yesterday, 0, false).total() == 2403, "Prior day retained");
        check(current().recent().equals(Arrays.asList(653, 320)) || current().recent().equals(Arrays.asList(320, 653)),
                "Unique cross-day custom suggestions only");

        host = new AppWidgetHost(target, 1043);
        try {
            runOnMainSync(host::startListening);
            AppWidgetHostView dashboard = widget(Widgets.Dashboard.class);
            AppWidgetHostView quick = widget(Widgets.QuickLog.class);
            AppWidgetHostView total = widget(Widgets.DailyTotal.class);
            AppWidgetHostView favorite = widget(Widgets.FavoriteMeal.class);
            onWorker(() -> {
                store.setFavorite(favorite.getAppWidgetId(), "Dinner", 410);
                Widgets.refresh(target);
            });
            waitFor("Dashboard rendered", () -> text(dashboard, R.id.widget_total).equals("0 kcal"));
            waitFor("Favorite configured", () -> text(favorite, R.id.favorite_label).equals("Dinner"));
            waitFor("Saved meals rendered on Dashboard", () -> text(dashboard, R.id.meal_name_0).equals("Milk")
                    && text(dashboard, R.id.meal_name_1).equals("Milk + oats"));
            String[] suggestions = {text(dashboard, R.id.recent_0), text(dashboard, R.id.recent_1)};
            int recentsId = suggestions[0].equals("+653") ? R.id.recent_0 : R.id.recent_1;

            tap(dashboard, recentsId, 1);
            waitFor("Re-add 653", () -> text(total, R.id.widget_total).equals("653 kcal"));
            long tapStarted = SystemClock.uptimeMillis();
            tap(quick, R.id.preset_1, 3);
            waitFor("Three rapid +500 taps", () -> text(total, R.id.widget_total).equals("2,153 kcal"));
            Bundle timing = new Bundle();
            timing.putString("stream", "\nThree taps saved and reflected in Daily Total in "
                    + (SystemClock.uptimeMillis() - tapStarted) + " ms on this emulator.\n");
            sendStatus(0, timing);
            tap(favorite, R.id.widget_root, 1);
            waitFor("Favorite one-tap add", () -> text(total, R.id.widget_total).equals("2,563 kcal"));
            waitFor("Dashboard shows last entry", () -> text(dashboard, R.id.last_entry).contains("410"));
            tap(dashboard, R.id.widget_undo, 1);
            waitFor("Undo targets last entry", () -> text(total, R.id.widget_total).equals("2,153 kcal"));
            check(current().entries().size() == 4, "Entries match total after undo");

            tap(dashboard, R.id.meal_0, 1);
            waitFor("Milk tap adds 250", () -> text(total, R.id.widget_total).equals("2,403 kcal"));
            check(current().entries().get(0).label().equals("Milk"), "Milk logs its name");
            tap(dashboard, R.id.meal_1, 1);
            waitFor("Milk and oats tap adds 400", () -> text(total, R.id.widget_total).equals("2,803 kcal"));
            waitFor("Last entry shows meal name", () -> text(dashboard, R.id.last_entry).contains("Milk + oats"));
            checkLayout(dashboard, 401, 462, true);
            checkLayout(dashboard, 280, 270, false);
            tap(dashboard, R.id.widget_undo, 1);
            waitFor("Undo removes second meal", () -> text(total, R.id.widget_total).equals("2,403 kcal"));
            waitFor("Last entry is Milk again", () -> text(dashboard, R.id.last_entry).contains("Milk · 250"));
            tap(dashboard, R.id.widget_undo, 1);
            waitFor("Undo removes first meal", () -> text(total, R.id.widget_total).equals("2,153 kcal"));

            onWorker(() -> {
                store.setTheme(Palette.STONE.ordinal());
                Widgets.refresh(target);
            });
            waitFor("Theme rebroadcast to Dashboard", () -> ink(dashboard, R.id.meals_heading) == Palette.STONE.ink);
            waitFor("Theme rebroadcast to Quick Log", () -> ink(quick, R.id.widget_total) == Palette.STONE.ink);
            waitFor("Theme rebroadcast to Daily Total", () -> ink(total, R.id.widget_total) == Palette.STONE.ink);
            waitFor("Theme rebroadcast to Favorite Meal", () -> ink(favorite, R.id.favorite_amount) == Palette.STONE.ink);
        } finally {
            runOnMainSync(() -> {
                host.stopListening();
                host.deleteHost();
            });
        }
    }

    private void checkLayout(AppWidgetHostView dashboard, int width, int height, boolean preview) throws Exception {
        Bundle dimensions = new Bundle();
        dimensions.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height);
        AppWidgetManager.getInstance(target).updateAppWidgetOptions(dashboard.getAppWidgetId(), dimensions);
        onWorker(() -> Widgets.refresh(target));
        int expectedRecents = height >= 310 ? View.VISIBLE : View.GONE;
        waitFor("Dashboard shows the controls for its height", () ->
                dashboard.findViewById(R.id.recent_row).getVisibility() == expectedRecents);
        int pxWidth = Inputs.dp(target, width);
        int pxHeight = Inputs.dp(target, height);
        FutureTask<Bitmap> draw = new FutureTask<>(() -> {
            dashboard.measure(View.MeasureSpec.makeMeasureSpec(pxWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(pxHeight, View.MeasureSpec.EXACTLY));
            dashboard.layout(0, 0, pxWidth, pxHeight);
            View summary = dashboard.findViewById(R.id.widget_header);
            View undo = dashboard.findViewById(R.id.widget_undo);
            Rect bounds = new Rect();
            undo.getDrawingRect(bounds);
            dashboard.offsetDescendantRectToMyCoords(undo, bounds);
            check(summary.getTop() == 0, "Header begins at the top of the widget");
            check(bounds.bottom <= pxHeight && bounds.height() >= Inputs.dp(target, 35),
                    "Undo fits inside the widget at " + height + " dp: " + bounds);
            if (!preview) return null;
            Bitmap bitmap = Bitmap.createBitmap(pxWidth, pxHeight, Bitmap.Config.ARGB_8888);
            dashboard.draw(new Canvas(bitmap));
            return bitmap;
        });
        runOnMainSync(draw);
        Bitmap bitmap = draw.get();
        if (bitmap != null) {
            try (FileOutputStream output = new FileOutputStream(new File(target.getExternalFilesDir(null), "dashboard-tested.png"))) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            }
            bitmap.recycle();
        }
    }

    private void checkMainActivity() {
        Intent launch = new Intent(target, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity screen = startActivitySync(launch);
        try {
            waitFor("Main log loaded", () -> contains(screen.getWindow().getDecorView(), "2,153 kcal"));
            runOnMainSync(() -> find(screen.getWindow().getDecorView(), "Settings").performClick());
            waitFor("Theme picker loaded", () -> contains(screen.getWindow().getDecorView(), "Widget theme"));
            runOnMainSync(() -> find(screen.getWindow().getDecorView(), "Log").performClick());
            waitFor("Back to log", () -> contains(screen.getWindow().getDecorView(), "Custom amount"));
            runOnMainSync(() -> find(screen.getWindow().getDecorView(), "Custom amount").performClick());
            AccessibilityNodeInfo field = dialogNode("android.widget.EditText", null);
            Bundle entry = new Bundle();
            entry.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "725");
            check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, entry), "Enter custom calories");
            check(dialogNode("android.widget.Button", "Add").performAction(AccessibilityNodeInfo.ACTION_CLICK),
                    "Submit custom calories");
            waitFor("Custom amount displayed in app", () -> contains(screen.getWindow().getDecorView(), "2,878 kcal"));
            check(current().recent().get(0) == 725, "New custom amount moves to first suggestion");
            runOnMainSync(() -> find(screen.getWindow().getDecorView(), "Saved meals").performClick());
            waitFor("Saved Meals screen opened", () -> contains(screen.getWindow().getDecorView(), "+ New meal"));
            runOnMainSync(() -> find(screen.getWindow().getDecorView(), "+ New meal").performClick());
            enterText(dialogNode("android.widget.EditText", "Meal name"), "Oats");
            enterText(dialogNode("android.widget.EditText", "Calories"), "300");
            check(dialogNode("android.widget.Button", "Save meal").performAction(AccessibilityNodeInfo.ACTION_CLICK),
                    "Save Oats");
            waitFor("Oats added to the meal library", () -> contains(screen.getWindow().getDecorView(), "Oats"));
            runOnMainSync(() -> find(screen.getWindow().getDecorView(), "+300").performClick());
            runOnMainSync(() -> find(screen.getWindow().getDecorView(), "Log").performClick());
            waitFor("Saved meal logged from app", () -> contains(screen.getWindow().getDecorView(), "3,178 kcal"));
        } finally {
            runOnMainSync(screen::finish);
        }
    }

    private static void enterText(AccessibilityNodeInfo field, String text) {
        Bundle value = new Bundle();
        value.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value), "Enter " + text);
    }

    private AccessibilityNodeInfo dialogNode(String role, String text) {
        long deadline = SystemClock.uptimeMillis() + 8000;
        while (SystemClock.uptimeMillis() < deadline) {
            AccessibilityNodeInfo node = findNode(getUiAutomation().getRootInActiveWindow(), role, text);
            if (node != null) return node;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Could not find dialog control: " + role + " " + text);
    }

    private static AccessibilityNodeInfo findNode(AccessibilityNodeInfo node, String role, String text) {
        if (node == null) return null;
        if (role.contentEquals(node.getClassName())
                && (text == null || text.equalsIgnoreCase(String.valueOf(node.getText())))) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = findNode(node.getChild(i), role, text);
            if (child != null) return child;
        }
        return null;
    }

    private AppWidgetHostView widget(Class<? extends Widgets> provider) throws Exception {
        FutureTask<AppWidgetHostView> create = new FutureTask<>(() -> {
            int id = host.allocateAppWidgetId();
            AppWidgetManager manager = AppWidgetManager.getInstance(target);
            check(manager.bindAppWidgetIdIfAllowed(id, new ComponentName(target, provider)), "Widget binding " + provider);
            return host.createView(target, id, manager.getAppWidgetInfo(id));
        });
        runOnMainSync(create);
        return create.get();
    }

    private void tap(AppWidgetHostView widget, int id, int count) {
        runOnMainSync(() -> {
            View button = widget.findViewById(id);
            check(button != null, "Missing widget button " + id);
            for (int i = 0; i < count; i++) check(button.performClick(), "Widget click failed " + id);
        });
    }

    private static String text(View root, int id) {
        View view = root.findViewById(id);
        return view instanceof TextView ? ((TextView) view).getText().toString() : "";
    }

    private static int ink(View root, int id) {
        View view = root.findViewById(id);
        return view instanceof TextView ? ((TextView) view).getCurrentTextColor() : 0;
    }

    private static boolean contains(View view, String text) { return find(view, text) != null; }

    private static View find(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = find(group.getChildAt(i), text);
                if (child != null) return child;
            }
        }
        return null;
    }

    private void waitFor(String name, BooleanSupplier condition) {
        long deadline = SystemClock.uptimeMillis() + 7000;
        while (SystemClock.uptimeMillis() < deadline) {
            boolean[] done = {false};
            runOnMainSync(() -> done[0] = condition.getAsBoolean());
            if (done[0]) return;
            SystemClock.sleep(40);
        }
        throw new AssertionError(name + " timed out");
    }

    private LogStore.Snapshot current() { return store.snapshot(null, 0, true); }

    private static void onWorker(Runnable action) throws Exception {
        LogStore.IO.submit(action).get(10, TimeUnit.SECONDS);
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
