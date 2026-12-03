package local.calorielog;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.time.LocalDate;
import java.time.ZoneId;

public final class DayRefresh extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        PendingResult pending = goAsync();
        LogStore.IO.execute(() -> {
            try { Widgets.refresh(context); }
            finally { pending.finish(); }
        });
    }

    static void schedule(Context context, boolean hasWidgets) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        Intent intent = new Intent(context, DayRefresh.class).setAction("local.calorielog.DAY_REFRESH");
        PendingIntent alarm = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        if (!hasWidgets) {
            manager.cancel(alarm);
            return;
        }
        int cutoff = LogStore.get(context).dayStart();
        ZoneId zone = ZoneId.systemDefault();
        LocalDate current = DayClock.day(System.currentTimeMillis(), zone, cutoff);
        manager.set(AlarmManager.RTC, DayClock.start(current.plusDays(1), zone, cutoff), alarm);
    }
}
