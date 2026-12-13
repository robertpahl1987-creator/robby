package de.robby.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Antwort des Android-Installers: still fertig, oder (beim ersten Mal) Bestätigung nötig. */
public class UpdateReceiver extends BroadcastReceiver {
    private static final String KANAL = "robby_updates";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent bestaetigen = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (bestaetigen == null) return;
            bestaetigen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (MainActivity.sichtbar) { ctx.startActivity(bestaetigen); return; }
            // Im Hintergrund darf Android kein Fenster öffnen – deshalb eine Benachrichtigung
            PendingIntent p = PendingIntent.getActivity(ctx, 4721, bestaetigen, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            zeigen(ctx, "🤖 Robby-Update bereit", "Einmal tippen und bestätigen – danach aktualisiert sich Robby von selbst.", p);
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            erfolg(ctx);
        } else if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (MainActivity.sichtbar) Toast.makeText(ctx, "Update fehlgeschlagen" + (msg != null ? ": " + msg : ""), Toast.LENGTH_LONG).show();
        }
    }

    static void erfolg(Context ctx) {
        try {
            String v = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
            if (v.equals(ctx.getSharedPreferences("update", 0).getString("gemeldet", ""))) return;
            ctx.getSharedPreferences("update", 0).edit().putString("gemeldet", v).apply();
            Intent auf = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent p = PendingIntent.getActivity(ctx, 4722, auf, PendingIntent.FLAG_IMMUTABLE);
            zeigen(ctx, "✨ Robby wurde aktualisiert", "Neue Version " + v + " ist installiert – ganz automatisch.", p);
        } catch (Exception e) { }
    }

    static void zeigen(Context c, String titel, String text, PendingIntent p) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(KANAL) == null)
            nm.createNotificationChannel(new NotificationChannel(KANAL, "Robby-Updates", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(c, KANAL).setSmallIcon(R.drawable.ic_notif).setContentTitle(titel).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(p).build();
        try { nm.notify(4723, n); } catch (SecurityException e) { }
    }
}
