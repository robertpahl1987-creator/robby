package de.robby.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Schaut alle 6 Stunden im Hintergrund nach Updates (auch wenn Robby geschlossen ist). */
public class UpdatePlaner extends BroadcastReceiver {
    static void planen(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(c, UpdatePlaner.class); i.setAction("de.robby.app.UPDATE_PRUEFEN");
        PendingIntent p = PendingIntent.getBroadcast(c, 4720, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(p);
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 30 * 60_000L, 6 * AlarmManager.INTERVAL_HOUR, p);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || "android.intent.action.MY_PACKAGE_REPLACED".equals(a)) {
            planen(c);
            if ("android.intent.action.MY_PACKAGE_REPLACED".equals(a)) UpdateReceiver.erfolg(c);
            return;
        }
        final PendingResult res = goAsync();
        new Thread(() -> { try { Updater.hintergrund(c); } finally { res.finish(); } }).start();
    }
}
