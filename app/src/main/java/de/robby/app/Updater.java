package de.robby.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Automatisches Update: fragt beim Öffnen bei GitHub nach der neuesten Version.
 * Ist eine neuere da, wird die APK im Hintergrund geladen und installiert.
 * Ab Android 12 geht das ohne Nachfrage, sobald Robby sich einmal selbst aktualisiert hat
 * (dann ist Robby der "Installer" seiner selbst). Beim allerersten Mal fragt Android noch einmal.
 */
public class Updater {
    static final String API = "https://api.github.com/repos/robertpahl1987-creator/robby/releases/latest";
    private static boolean laeuft = false;

    public interface Status { void melde(String text); }

    public static void pruefen(Activity a, boolean manuell, Status status) {
        if (laeuft) return;
        laeuft = true;
        new Thread(() -> {
            try {
                int eigene = eigeneNummer(a);
                JSONObject rel = new JSONObject(laden(API));
                int neueste = nummerAus(rel.optString("tag_name", ""));
                String apkUrl = null;
                JSONArray assets = rel.optJSONArray("assets");
                if (assets != null) for (int i = 0; i < assets.length(); i++) {
                    JSONObject o = assets.getJSONObject(i);
                    if (o.optString("name").endsWith(".apk")) { apkUrl = o.getString("browser_download_url"); break; }
                }
                if (neueste <= eigene || apkUrl == null) {
                    status.melde("aktuell:" + versionText(eigene));
                    if (manuell) toast(a, "Du hast schon die neueste Version (1.0." + eigene + ").");
                    return;
                }
                // Erlaubnis "Unbekannte Apps installieren" für diese App nötig
                if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
                    status.melde("erlaubnis:1.0." + neueste);
                    toast(a, "Update 1.0." + neueste + " verfügbar. Bitte einmal „Aus dieser Quelle zulassen“ aktivieren und zurückkehren.");
                    a.runOnUiThread(() -> a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + a.getPackageName()))));
                    return;
                }
                if (stillMoeglich(a)) {
                    // still installieren, sobald die App verlassen wird – nicht mitten in der Benutzung
                    wartet = true;
                    status.melde("still:1.0." + neueste);
                    if (manuell) toast(a, "Update 1.0." + neueste + " wird installiert, sobald du Robby verlässt.");
                    return;
                }
                status.melde("lade:1.0." + neueste);
                toast(a, "Neue Version 1.0." + neueste + " wird geladen …");
                installieren(a, apkUrl);
                status.melde("bereit:1.0." + neueste);
            } catch (Exception e) {
                status.melde("offline:" + versionText(eigeneNummerSicher(a)));
                if (manuell) toast(a, "Update-Prüfung nicht möglich – kein Internet?");
            } finally {
                laeuft = false;
            }
        }).start();
    }

    static void installieren(android.content.Context a, String url) throws Exception {
        PackageInstaller pi = a.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(a.getPackageName());
        // Ohne Nachfrage aktualisieren (Android 12+), Robby wird "Update-Besitzer" seiner selbst (Android 14+)
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        if (Build.VERSION.SDK_INT >= 34) p.setRequestUpdateOwnership(true);
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            HttpURLConnection c = verbindung(url);
            try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("update.apk", 0, -1)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            } finally { c.disconnect(); }
            Intent i = new Intent(a, UpdateReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getBroadcast(a, id, i, flags);
            s.commit(pend.getIntentSender());
        }
    }

    /** Prüfung im Hintergrund (ohne geöffnete App). Lädt große Updates nur im WLAN. */
    static volatile boolean wartet = false;

    /** Kann Robby sich ohne Nachfrage aktualisieren? (Android 12+ und Robby hat sich selbst installiert) */
    static boolean stillMoeglich(android.content.Context c) {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            android.content.pm.InstallSourceInfo s = c.getPackageManager().getInstallSourceInfo(c.getPackageName());
            String inst = s.getInstallingPackageName();
            if (Build.VERSION.SDK_INT >= 34 && s.getUpdateOwnerPackageName() != null) inst = s.getUpdateOwnerPackageName();
            return c.getPackageName().equals(inst);
        } catch (Exception e) { return false; }
    }

    static void hintergrund(android.content.Context c) { hintergrund(c, true); }

    static void hintergrund(android.content.Context c, boolean nurWlan) {
        if (laeuft) return;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm == null || cm.getActiveNetwork() == null || (nurWlan && cm.isActiveNetworkMetered())) return;   // im Hintergrund nur WLAN
            if (Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls()) return;
            laeuft = true;
            int eigene = nummerAus(c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName);
            JSONObject rel = new JSONObject(laden(API));
            int neueste = nummerAus(rel.optString("tag_name", ""));
            String apkUrl = null;
            JSONArray assets = rel.optJSONArray("assets");
            if (assets != null) for (int i = 0; i < assets.length(); i++) {
                JSONObject o = assets.getJSONObject(i);
                if (o.optString("name").endsWith(".apk")) { apkUrl = o.getString("browser_download_url"); break; }
            }
            if (neueste > eigene && apkUrl != null) {
                c.getSharedPreferences("update", 0).edit().putInt("ziel", neueste).apply();
                installieren(c, apkUrl);
                wartet = false;
            }
        } catch (Exception e) { }
        finally { laeuft = false; }
    }

    static int eigeneNummer(Activity a) throws Exception {
        return nummerAus(a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName);
    }
    static int eigeneNummerSicher(Activity a) { try { return eigeneNummer(a); } catch (Exception e) { return 0; } }
    static String versionText(int n) { return "1.0." + n; }

    /** "v1.0.7" oder "1.0.7" → 7 */
    static int nummerAus(String v) {
        try { String[] t = v.replace("v", "").trim().split("\\."); return Integer.parseInt(t[t.length - 1]); }
        catch (Exception e) { return 0; }
    }

    private static HttpURLConnection verbindung(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000); c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "Robby-App");
        c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream");
        return c;
    }

    private static String laden(String url) throws Exception {
        HttpURLConnection c = verbindung(url);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder(); String z;
            while ((z = r.readLine()) != null) sb.append(z);
            return sb.toString();
        } finally { c.disconnect(); }
    }

    private static void toast(Activity a, String t) {
        a.runOnUiThread(() -> Toast.makeText(a, t, Toast.LENGTH_LONG).show());
    }
}
