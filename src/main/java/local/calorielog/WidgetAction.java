package local.calorielog;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

public final class WidgetAction extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String kind = intent.getAction();
        if (kind == null) return;
        long time = System.currentTimeMillis();
        PendingResult pending = goAsync();
        LogStore.IO.execute(() -> {
            try {
                LogStore store = LogStore.get(context);
                switch (kind) {
                    case "undo" -> store.delete(intent.getLongExtra("row", -1));
                    case "meal" -> store.logMeal(intent.getLongExtra("row", -1), time);
                    case "preset", "favorite", "recent" -> store.add(intent.getIntExtra("kcal", 0), time,
                            kind.equals("recent"), intent.getStringExtra("label"));
                    default -> { return; }
                }
                Widgets.refresh(context);
            } catch (RuntimeException e) {
                Log.e("CalorieLog", "Widget action failed", e);
                new Handler(Looper.getMainLooper()).post(() ->
                        Toast.makeText(context, "Could not complete the widget action", Toast.LENGTH_SHORT).show());
            } finally {
                pending.finish();
            }
        });
    }
}
