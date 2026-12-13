package de.robby.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Startbildschirm-Widget: „Frag Robby“, Mikrofon und Foto. */
public class RobbyWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
            v.setOnClickPendingIntent(R.id.w_root, oeffnen(c, "tippen", 1));
            v.setOnClickPendingIntent(R.id.w_mic, oeffnen(c, "mic", 2));
            v.setOnClickPendingIntent(R.id.w_foto, oeffnen(c, "foto", 3));
            m.updateAppWidget(id, v);
        }
    }

    private static PendingIntent oeffnen(Context c, String aktion, int nr) {
        Intent i = new Intent(c, MainActivity.class);
        i.setAction("de.robby.app.WIDGET_" + aktion);
        i.putExtra("aktion", aktion);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, nr, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
