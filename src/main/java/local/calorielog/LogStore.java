package local.calorielog;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class LogStore extends SQLiteOpenHelper {
    static final int MAX_AMOUNT = 99_999;
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static LogStore instance;
    private final SharedPreferences settings;

    record Entry(long id, int amount, long time, String label) {}
    record Favorite(String label, int amount) {}
    record Meal(long id, String name, int amount) {}
    record Snapshot(LocalDate date, long total, List<Entry> entries, List<Integer> recent) {}

    static synchronized LogStore get(Context context) {
        if (instance == null) instance = new LogStore(context.getApplicationContext());
        return instance;
    }

    private LogStore(Context context) {
        super(context, "calories.db", null, 2);
        settings = context.getSharedPreferences("calorie_settings", Context.MODE_PRIVATE);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE entry (id INTEGER PRIMARY KEY AUTOINCREMENT, kcal INTEGER NOT NULL CHECK(kcal BETWEEN 1 AND 99999), logged_ms INTEGER NOT NULL, reusable INTEGER NOT NULL, label TEXT NOT NULL)");
        db.execSQL("CREATE INDEX entry_time ON entry(logged_ms, id)");
        db.execSQL("CREATE INDEX entry_reusable ON entry(reusable, kcal, id)");
        createMeals(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) createMeals(db);
    }

    private static void createMeals(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE meal (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, kcal INTEGER NOT NULL CHECK(kcal BETWEEN 1 AND 99999))");
    }

    List<Meal> meals(int limit) {
        List<Meal> meals = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT id, name, kcal FROM meal ORDER BY id"
                + (limit > 0 ? " LIMIT " + limit : ""), null)) {
            while (cursor.moveToNext()) meals.add(new Meal(cursor.getLong(0), cursor.getString(1), cursor.getInt(2)));
        }
        return meals;
    }

    void saveMeal(long id, String name, int amount) {
        ContentValues fields = new ContentValues();
        fields.put("name", name);
        fields.put("kcal", amount);
        SQLiteDatabase db = getWritableDatabase();
        if (id == 0) db.insertOrThrow("meal", null, fields);
        else db.update("meal", fields, "id = ?", new String[]{Long.toString(id)});
    }

    void deleteMeal(long id) {
        getWritableDatabase().delete("meal", "id = ?", new String[]{Long.toString(id)});
    }

    void logMeal(long id, long time) {
        getWritableDatabase().execSQL("INSERT INTO entry(kcal, logged_ms, reusable, label) "
                + "SELECT kcal, ?, 0, name FROM meal WHERE id = ?", new Object[]{time, id});
    }

    LocalDate today(long now) {
        return DayClock.day(now, ZoneId.systemDefault(), dayStart());
    }

    int dayStart() { return settings.getInt("day_start", 240); }
    int goal() { return settings.getInt("goal", 0); }
    int theme() { return settings.getInt("theme", 0); }
    void setDayStart(int time) { settings.edit().putInt("day_start", time).apply(); }
    void setGoal(int amount) { settings.edit().putInt("goal", amount).apply(); }
    void setTheme(int index) { settings.edit().putInt("theme", index).apply(); }

    int[] presets() {
        return new int[]{settings.getInt("preset_0", 200), settings.getInt("preset_1", 500),
                settings.getInt("preset_2", 1000)};
    }

    void setPresets(int[] values) {
        settings.edit().putInt("preset_0", values[0]).putInt("preset_1", values[1])
                .putInt("preset_2", values[2]).apply();
    }

    Favorite favorite(int id) {
        String prefix = "favorite_" + id;
        return new Favorite(settings.getString(prefix + "_label", "Lunch"),
                settings.getInt(prefix + "_amount", 653));
    }

    void setFavorite(int id, String label, int amount) {
        String prefix = "favorite_" + id;
        settings.edit().putString(prefix + "_label", label).putInt(prefix + "_amount", amount).apply();
    }

    void removeFavorite(int id) {
        String prefix = "favorite_" + id;
        settings.edit().remove(prefix + "_label").remove(prefix + "_amount").apply();
    }

    void add(int amount, long time, boolean reusable, String label) {
        if (amount < 1 || amount > MAX_AMOUNT) throw new IllegalArgumentException("Invalid amount");
        ContentValues row = new ContentValues();
        row.put("kcal", amount);
        row.put("logged_ms", time);
        row.put("reusable", reusable ? 1 : 0);
        row.put("label", label);
        getWritableDatabase().insertOrThrow("entry", null, row);
    }

    void edit(long id, int amount) {
        if (amount < 1 || amount > MAX_AMOUNT) throw new IllegalArgumentException("Invalid amount");
        ContentValues row = new ContentValues();
        row.put("kcal", amount);
        getWritableDatabase().update("entry", row, "id = ?", new String[]{Long.toString(id)});
    }

    void delete(long id) {
        getWritableDatabase().delete("entry", "id = ?", new String[]{Long.toString(id)});
    }

    Snapshot snapshot(LocalDate selected, int limit, boolean includeRecent) {
        ZoneId zone = ZoneId.systemDefault();
        int cutoff = dayStart();
        LocalDate date = selected == null ? DayClock.day(System.currentTimeMillis(), zone, cutoff) : selected;
        String[] bounds = {Long.toString(DayClock.start(date, zone, cutoff)),
                Long.toString(DayClock.start(date.plusDays(1), zone, cutoff))};
        SQLiteDatabase db = getReadableDatabase();
        long total;
        try (Cursor cursor = db.rawQuery("SELECT COALESCE(SUM(kcal), 0) FROM entry WHERE logged_ms >= ? AND logged_ms < ?", bounds)) {
            cursor.moveToFirst();
            total = cursor.getLong(0);
        }

        List<Entry> entries = new ArrayList<>();
        try (Cursor cursor = db.rawQuery("SELECT id, kcal, logged_ms, label FROM entry WHERE logged_ms >= ? AND logged_ms < ? ORDER BY logged_ms DESC, id DESC"
                + (limit > 0 ? " LIMIT " + limit : ""), bounds)) {
            while (cursor.moveToNext()) {
                entries.add(new Entry(cursor.getLong(0), cursor.getInt(1), cursor.getLong(2), cursor.getString(3)));
            }
        }

        List<Integer> recent = new ArrayList<>();
        if (includeRecent) {
            try (Cursor cursor = db.rawQuery("SELECT kcal FROM entry WHERE reusable = 1 GROUP BY kcal ORDER BY MAX(id) DESC LIMIT 4", null)) {
                while (cursor.moveToNext()) recent.add(cursor.getInt(0));
            }
        }
        return new Snapshot(date, total, entries, recent);
    }
}
