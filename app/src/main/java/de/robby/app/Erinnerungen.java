package de.robby.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONObject;
import java.util.Iterator;

/** Robbys Erinnerungen: plant Weckzeiten, zeigt Benachrichtigungen und plant nach einem Neustart neu. */
public class Erinnerungen extends BroadcastReceiver {
    private static final String KANAL = "robby_erinnerungen";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("erinnerungen", Context.MODE_PRIVATE); }

    static void planen(Context c, long id, long zeit, String text) {
        try {
            JSONObject o = new JSONObject();
            o.put("zeit", zeit); o.put("text", text);
            prefs(c).edit().putString(String.valueOf(id), o.toString()).apply();
        } catch (Exception e) { }
        wecker(c, id, zeit, text);
    }

    static void loeschen(Context c, long id) {
        prefs(c).edit().remove(String.valueOf(id)).apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(pending(c, id, ""));
    }

    static void allePlanen(Context c) {
        long jetzt = System.currentTimeMillis();
        Iterator<String> it = prefs(c).getAll().keySet().iterator();
        while (it.hasNext()) {
            String k = it.next();
            try {
                JSONObject o = new JSONObject(prefs(c).getString(k, "{}"));
                long zeit = o.getLong("zeit");
                if (zeit > jetzt - 60000) wecker(c, Long.parseLong(k), Math.max(zeit, jetzt + 5000), o.optString("text"));
                else prefs(c).edit().remove(k).apply();
            } catch (Exception e) { }
        }
    }

    private static PendingIntent pending(Context c, long id, String text) {
        Intent i = new Intent(c, Erinnerungen.class);
        i.setAction("de.robby.app.ERINNERUNG");
        i.putExtra("id", id);
        i.putExtra("text", text);
        return PendingIntent.getBroadcast(c, (int) (id % Integer.MAX_VALUE), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void wecker(Context c, long id, long zeit, String text) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = pending(c, id, text);
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, zeit, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, zeit, p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, zeit, p);
        }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || "android.intent.action.MY_PACKAGE_REPLACED".equals(a)) {
            allePlanen(c);
            return;
        }
        long id = intent.getLongExtra("id", 0);
        String text = intent.getStringExtra("text");
        prefs(c).edit().remove(String.valueOf(id)).apply();
        zeigen(c, id, text == null ? "Erinnerung" : text);
    }

    static void zeigen(Context c, long id, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(KANAL) == null) {
            NotificationChannel k = new NotificationChannel(KANAL, "Robbys Erinnerungen", NotificationManager.IMPORTANCE_HIGH);
            k.setDescription("Erinnerungen, um die du Robby gebeten hast");
            nm.createNotificationChannel(k);
        }
        Intent auf = new Intent(c, MainActivity.class);
        auf.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent p = PendingIntent.getActivity(c, (int) (id % Integer.MAX_VALUE), auf, PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, KANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("🤖 Robby erinnert dich")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(p)
                .build();
        try { nm.notify((int) (id % Integer.MAX_VALUE), n); } catch (SecurityException e) { }
    }
}
