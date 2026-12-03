package local.calorielog;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.text.NumberFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public abstract class Widgets extends AppWidgetProvider {
    private static final int[] PRESETS = {R.id.preset_0, R.id.preset_1, R.id.preset_2};
    private static final int[] RECENT = {R.id.recent_0, R.id.recent_1, R.id.recent_2, R.id.recent_3};
    private static final int[] MEAL_TILE = {R.id.meal_0, R.id.meal_1};
    private static final int[] MEAL_NAME = {R.id.meal_name_0, R.id.meal_name_1};
    private static final int[] MEAL_AMOUNT = {R.id.meal_amount_0, R.id.meal_amount_1};
    static final List<Class<? extends Widgets>> TYPES =
            Arrays.asList(Dashboard.class, QuickLog.class, DailyTotal.class, FavoriteMeal.class);

    public static final class Dashboard extends Widgets {}
    public static final class QuickLog extends Widgets {}
    public static final class DailyTotal extends Widgets {}
    public static final class FavoriteMeal extends Widgets {}

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refreshAsync(context);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
            int id, Bundle options) {
        refreshAsync(context);
    }

    @Override public void onDeleted(Context context, int[] ids) {
        if (getClass() == FavoriteMeal.class) {
            LogStore store = LogStore.get(context);
            for (int id : ids) store.removeFavorite(id);
        }
    }

    @Override public void onDisabled(Context context) {
        refreshAsync(context);
    }

    private void refreshAsync(Context context) {
        PendingResult pending = goAsync();
        LogStore.IO.execute(() -> {
            try { refresh(context); }
            finally { pending.finish(); }
        });
    }

    static void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        LogStore store = LogStore.get(context);
        Palette palette = Palette.get(store.theme());
        LogStore.Snapshot snapshot = null;
        List<LogStore.Meal> meals = java.util.Collections.emptyList();
        boolean hasWidgets = false;
        for (Class<? extends Widgets> type : TYPES) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, type));
            if (ids.length == 0) continue;

            hasWidgets = true;
            if (snapshot == null) snapshot = store.snapshot(null, 3, true);
            if (type == Dashboard.class) meals = store.meals(MEAL_TILE.length);
            for (int id : ids) {
                Bundle options = manager.getAppWidgetOptions(id);
                manager.updateAppWidget(id, render(context, type, id, options, snapshot, palette, meals));
            }
        }
        DayRefresh.schedule(context, hasWidgets);
    }

    private static RemoteViews render(Context context, Class<? extends Widgets> type, int id,
            Bundle options, LogStore.Snapshot snapshot, Palette palette, List<LogStore.Meal> meals) {
        LogStore store = LogStore.get(context);
        boolean dashboard = type == Dashboard.class;
        boolean quick = type == QuickLog.class;
        boolean total = type == DailyTotal.class;
        int layout = dashboard ? R.layout.widget_dashboard : quick ? R.layout.widget_quick
                : total ? R.layout.widget_total : R.layout.widget_favorite;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        views.setInt(R.id.widget_root, "setBackgroundResource", palette.surface);

        if (type == FavoriteMeal.class) {
            LogStore.Favorite meal = store.favorite(id);
            text(views, R.id.favorite_label, meal.label(), palette.muted);
            text(views, R.id.favorite_amount, "+" + amount(meal.amount()) + " kcal", palette.ink);
            views.setContentDescription(R.id.widget_root, "Add " + meal.label() + ", " + meal.amount() + " calories");
            views.setOnClickPendingIntent(R.id.widget_root, action(context, id, "favorite", meal.amount(), 0, meal.label()));
            return views;
        }

        String today = amount(snapshot.total()) + " kcal";
        int goal = store.goal();
        int height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        text(views, R.id.widget_total, quick ? "Today · " + today : today, dashboard ? Palette.HEADER_INK : palette.ink);
        views.setOnClickPendingIntent(R.id.widget_total, openApp(context, null));
        if (total || dashboard) {
            String goalText = goal == 0 ? (total ? "Today" : "") : goalText(snapshot.total(), goal);
            text(views, R.id.widget_goal, goalText, dashboard ? Palette.HEADER_INK : palette.muted);
            if (total) views.setOnClickPendingIntent(R.id.widget_root, openApp(context, null));
        }

        if (quick || dashboard) {
            int[] presets = store.presets();
            for (int i = 0; i < presets.length; i++) {
                button(views, PRESETS[i], "+" + amount(presets[i]), palette, false);
                views.setOnClickPendingIntent(PRESETS[i], action(context, id, "preset", presets[i], 0, ""));
                views.setContentDescription(PRESETS[i], "Add " + presets[i] + " calories");
            }
            button(views, R.id.widget_custom, "Custom", palette, true);
            views.setContentDescription(R.id.widget_custom, "Enter custom calories");
            Intent entry = new Intent(context, EntryActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            views.setOnClickPendingIntent(R.id.widget_custom, PendingIntent.getActivity(context, 0, entry, PendingIntent.FLAG_IMMUTABLE));
        }

        if (dashboard) {
            views.setInt(R.id.widget_header, "setBackgroundResource", palette.header);
            text(views, R.id.widget_heading, "Today", Palette.HEADER_INK);
            views.setViewVisibility(R.id.widget_goal, goal > 0 ? View.VISIBLE : View.GONE);
            views.setViewVisibility(R.id.widget_progress, goal > 0 && (height == 0 || height >= 286) ? View.VISIBLE : View.GONE);
            if (goal > 0) views.setProgressBar(R.id.widget_progress, goal, (int) Math.min(snapshot.total(), goal), false);

            renderMeals(context, views, id, palette, meals);
            List<Integer> recent = snapshot.recent();
            views.setViewVisibility(R.id.recent_row,
                    !recent.isEmpty() && (height == 0 || height >= 310) ? View.VISIBLE : View.GONE);
            for (int i = 0; i < RECENT.length; i++) {
                boolean visible = i < recent.size();
                views.setViewVisibility(RECENT[i], visible ? View.VISIBLE : View.GONE);
                if (!visible) continue;
                int kcal = recent.get(i);
                button(views, RECENT[i], "+" + amount(kcal), palette, false);
                views.setContentDescription(RECENT[i], "Add recent amount, " + kcal + " calories");
                views.setOnClickPendingIntent(RECENT[i], action(context, id, "recent", kcal, 0, ""));
            }

            List<LogStore.Entry> entries = snapshot.entries();
            views.setViewVisibility(R.id.last_row, entries.isEmpty() ? View.GONE : View.VISIBLE);
            if (!entries.isEmpty()) {
                LogStore.Entry last = entries.get(0);
                String label = last.label().isEmpty() ? "" : last.label() + " · ";
                text(views, R.id.last_entry, "Last added · " + label + amount(last.amount()) + " kcal", palette.muted);
                text(views, R.id.widget_undo, "Undo", palette.accentColor);
                views.setOnClickPendingIntent(R.id.widget_undo, action(context, id, "undo", 0, last.id(), ""));
            }
        }
        return views;
    }

    private static void renderMeals(Context context, RemoteViews views, int widgetId, Palette palette,
            List<LogStore.Meal> meals) {
        text(views, R.id.meals_heading, "Saved meals", palette.ink);
        text(views, R.id.widget_meals, "All meals ›", palette.accentColor);
        views.setViewVisibility(R.id.widget_meals, meals.isEmpty() ? View.GONE : View.VISIBLE);
        views.setOnClickPendingIntent(R.id.widget_meals, openApp(context, MainActivity.MEALS));
        for (int i = 0; i < MEAL_TILE.length; i++) {
            boolean hasMeal = i < meals.size();
            views.setViewVisibility(MEAL_TILE[i], i <= meals.size() ? View.VISIBLE : View.GONE);
            views.setInt(MEAL_TILE[i], "setBackgroundResource", palette.button);
            if (hasMeal) {
                LogStore.Meal meal = meals.get(i);
                text(views, MEAL_NAME[i], meal.name(), palette.ink);
                text(views, MEAL_AMOUNT[i], "+" + amount(meal.amount()) + " kcal", palette.muted);
                views.setContentDescription(MEAL_TILE[i], "Log " + meal.name() + ", " + meal.amount() + " calories");
                views.setOnClickPendingIntent(MEAL_TILE[i], action(context, widgetId, "meal", 0, meal.id(), ""));
            } else {
                text(views, MEAL_NAME[i], "+ Save a meal", palette.ink);
                text(views, MEAL_AMOUNT[i], "Reuse it with one tap", palette.muted);
                views.setContentDescription(MEAL_TILE[i], "Save a meal");
                views.setOnClickPendingIntent(MEAL_TILE[i], openApp(context, MainActivity.NEW_MEAL));
            }
        }
    }

    static String amount(long value) { return NumberFormat.getIntegerInstance(Locale.getDefault()).format(value); }

    static String goalText(long total, int goal) {
        long difference = goal - total;
        if (difference == 0) return "Goal reached";
        return amount(Math.abs(difference)) + " kcal " + (difference > 0 ? "left" : "over goal");
    }

    private static void text(RemoteViews views, int id, String copy, int color) {
        views.setTextViewText(id, copy);
        views.setTextColor(id, color);
    }

    private static void button(RemoteViews views, int id, String copy, Palette p, boolean primary) {
        text(views, id, copy, primary ? p.onAccent : p.ink);
        views.setInt(id, "setBackgroundResource", primary ? p.accent : p.button);
    }

    private static PendingIntent openApp(Context context, String action) {
        Intent intent = new Intent(context, MainActivity.class).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent action(Context context, int id, String kind, int amount, long row, String label) {
        Intent intent = new Intent(context, WidgetAction.class).setAction(kind)
                .setData(Uri.parse("calorielog://widget/" + id + "/" + kind + "/" + amount + "/" + row))
                .putExtra("kcal", amount).putExtra("row", row).putExtra("label", label);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
