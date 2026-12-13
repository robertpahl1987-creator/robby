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
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Prüft alle 3 Stunden im Hintergrund das Wetter und warnt vor Glätte, Sturm, Gewitter, Schnee, Starkregen und Hitze. */
public class WetterWarnung extends BroadcastReceiver {
    private static final String KANAL = "robby_wetter";
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("wetterwarnung", Context.MODE_PRIVATE); }

    static void einstellen(Context c, boolean an, double lat, double lon, String ort) {
        prefs(c).edit().putBoolean("an", an).putString("lat", String.valueOf(lat)).putString("lon", String.valueOf(lon)).putString("ort", ort).apply();
        planen(c);
    }

    static void planen(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = pending(c);
        am.cancel(p);
        if (prefs(c).getBoolean("an", false))
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000, 3 * AlarmManager.INTERVAL_HOUR, p);
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, WetterWarnung.class);
        i.setAction("de.robby.app.WETTER_PRUEFEN");
        return PendingIntent.getBroadcast(c, 4711, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || "android.intent.action.MY_PACKAGE_REPLACED".equals(a)) { planen(c); return; }
        if (!prefs(c).getBoolean("an", false)) return;
        final PendingResult res = goAsync();
        new Thread(() -> {
            try { pruefen(c); } catch (Exception e) { } finally { res.finish(); }
        }).start();
    }

    static void pruefen(Context c) throws Exception {
        SharedPreferences sp = prefs(c);
        String url = "https://api.open-meteo.com/v1/forecast?latitude=" + sp.getString("lat", "52.52") + "&longitude=" + sp.getString("lon", "13.41")
                + "&hourly=temperature_2m,precipitation,weather_code,wind_gusts_10m,snowfall&forecast_hours=24&timezone=auto";
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15000); con.setReadTimeout(20000);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"))) {
            String z; while ((z = r.readLine()) != null) sb.append(z);
        } finally { con.disconnect(); }
        JSONObject h = new JSONObject(sb.toString()).getJSONObject("hourly");
        JSONArray zeit = h.getJSONArray("time"), temp = h.getJSONArray("temperature_2m"), nied = h.getJSONArray("precipitation"),
                code = h.getJSONArray("weather_code"), boe = h.getJSONArray("wind_gusts_10m"), schnee = h.getJSONArray("snowfall");
        ArrayList<String> meldungen = new ArrayList<>();
        Set<String> gemeldet = new HashSet<>(sp.getStringSet("gemeldet", new HashSet<>()));
        String heute = zeit.getString(0).substring(0, 10);
        double schneeSumme = 0;
        String[] typen = {"glaette", "sturm", "gewitter", "starkregen", "hitze"};
        for (String typ : typen) {
            for (int i = 0; i < Math.min(18, zeit.length()); i++) {
                double t = temp.optDouble(i, 10), p = nied.optDouble(i, 0), g = boe.optDouble(i, 0);
                int wc = code.optInt(i, 0);
                String uhr = zeit.getString(i).substring(11, 16);
                String text = null;
                if (typ.equals("glaette") && ((t <= 1 && p >= 0.1) || wc == 56 || wc == 57 || wc == 66 || wc == 67))
                    text = String.format(Locale.GERMANY, "🧊 Glättegefahr ab %s Uhr (%.0f °C mit Niederschlag) – vorsichtig fahren!", uhr, t);
                else if (typ.equals("sturm") && g >= 65)
                    text = String.format(Locale.GERMANY, "🌬 Sturmböen bis %.0f km/h ab %s Uhr.", g, uhr);
                else if (typ.equals("gewitter") && wc >= 95)
                    text = "⛈ Gewitter ab " + uhr + " Uhr möglich.";
                else if (typ.equals("starkregen") && p >= 8)
                    text = String.format(Locale.GERMANY, "🌧 Starkregen ab %s Uhr (%.0f mm pro Stunde).", uhr, p);
                else if (typ.equals("hitze") && t >= 32)
                    text = String.format(Locale.GERMANY, "🥵 Hitze: bis %.0f °C um %s Uhr – viel trinken!", t, uhr);
                if (text != null) {
                    String key = typ + "|" + zeit.getString(i).substring(0, 10);
                    if (!gemeldet.contains(key)) { meldungen.add(text); gemeldet.add(key); }
                    break;
                }
            }
        }
        for (int i = 0; i < Math.min(18, schnee.length()); i++) schneeSumme += schnee.optDouble(i, 0);
        if (schneeSumme >= 3) {
            String key = "schnee|" + heute;
            if (!gemeldet.contains(key)) { meldungen.add(String.format(Locale.GERMANY, "❄️ Viel Schnee: etwa %.0f cm in den nächsten Stunden.", schneeSumme)); gemeldet.add(key); }
        }
        // alte Einträge aufräumen
        Set<String> neu = new HashSet<>();
        String gestern = java.time.LocalDate.parse(heute).minusDays(1).toString();
        for (String k : gemeldet) if (k.substring(k.indexOf('|') + 1).compareTo(gestern) >= 0) neu.add(k);
        sp.edit().putStringSet("gemeldet", neu).apply();
        if (!meldungen.isEmpty()) zeigen(c, sp.getString("ort", ""), String.join("\n", meldungen));
    }

    static void zeigen(Context c, String ort, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(KANAL) == null) {
            NotificationChannel k = new NotificationChannel(KANAL, "Wetter-Warnungen", NotificationManager.IMPORTANCE_HIGH);
            k.setDescription("Robby warnt vor Glätte, Sturm, Gewitter und mehr");
            nm.createNotificationChannel(k);
        }
        Intent auf = new Intent(c, MainActivity.class);
        auf.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent p = PendingIntent.getActivity(c, 4712, auf, PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, KANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("⚠️ Robby: Wetter-Warnung" + (ort.isEmpty() ? "" : " für " + ort))
                .setContentText(text.split("\n")[0])
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true).setContentIntent(p).build();
        try { nm.notify(4713 + (int) (System.currentTimeMillis() / 1000 % 1000), n); } catch (SecurityException e) { }
    }
}
