package de.robby.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.content.ContentValues;
import android.os.Build;
import android.os.Parcelable;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONObject;

/** Robby: zeigt die Robby-Seite und verbindet sie mit Gemini, Sprachausgabe, Mikrofon und Updates. */
public class MainActivity extends Activity {
    private static final int SPRACHE = 42;
    private static final int FOTO = 43;
    private static final int KALENDER = 44;
    private static final int MIKRO = 45;
    private ValueCallback<Uri[]> fotoCallback;
    private Uri kameraUri;
    private static final String GEMINI = "https://generativelanguage.googleapis.com/";
    private static final String SUPABASE = "https://qoatkmjobrlnqadsfmhs.supabase.co/rest/v1/robby_";
    private WebView web;
    private TextToSpeech tts;
    private boolean ttsBereit = false;
    private boolean seiteGeladen = false;
    private long letztesUpdateCheck = 0;
    static boolean sichtbar = false;
    private String offeneAktion = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFFFFD23F);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        tts = new TextToSpeech(this, status -> {
            ttsBereit = (status == TextToSpeech.SUCCESS);
            if (ttsBereit) {
                tts.setLanguage(Locale.GERMANY);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) { js("window.ttsFertig && ttsFertig()"); }
                    @Override public void onError(String id) { js("window.ttsFertig && ttsFertig()"); }
                    @Override public void onStop(String id, boolean interrupted) { js("window.ttsFertig && ttsFertig()"); }
                });
            }
        });

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);       // Gedächtnis, Chat und Einstellungen speichern
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                if (!seiteGeladen) { seiteGeladen = true; updatePruefen(false); }
                aktionAusfuehren();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith("http://") || u.startsWith("https://")) { oeffnenExtern(u); return true; }
                return false;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fotoCallback != null) fotoCallback.onReceiveValue(null);
                fotoCallback = cb;
                fotoWaehlen();
                return true;
            }
        });
        web.addJavascriptInterface(new Bruecke(), "AndroidApp");
        setContentView(web);

        offeneAktion = getIntent() != null ? getIntent().getStringExtra("aktion") : null;
        Erinnerungen.allePlanen(this);
        UpdatePlaner.planen(this);
        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl("file:///android_asset/index.html");
    }

    /** Auswahl: Kamera (Foto landet in Bilder/Robby) oder Galerie. */
    private void fotoWaehlen() {
        Intent galerie = new Intent(Intent.ACTION_GET_CONTENT);
        galerie.setType("image/*");
        galerie.addCategory(Intent.CATEGORY_OPENABLE);
        ArrayList<Parcelable> extra = new ArrayList<>();
        kameraUri = null;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, "Robby_" + System.currentTimeMillis() + ".jpg");
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            if (Build.VERSION.SDK_INT >= 29) cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Robby");
            kameraUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (kameraUri != null) {
                Intent kamera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                kamera.putExtra(MediaStore.EXTRA_OUTPUT, kameraUri);
                kamera.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                extra.add(kamera);
            }
        } catch (Exception e) { kameraUri = null; }
        Intent wahl = Intent.createChooser(galerie, "Foto für Robby");
        wahl.putExtra(Intent.EXTRA_INITIAL_INTENTS, extra.toArray(new Parcelable[0]));
        try { startActivityForResult(wahl, FOTO); }
        catch (ActivityNotFoundException e) {
            if (fotoCallback != null) { fotoCallback.onReceiveValue(null); fotoCallback = null; }
            Toast.makeText(this, "Keine Kamera- oder Galerie-App gefunden.", Toast.LENGTH_LONG).show();
        }
    }

    /** Foto (vom Widget) verkleinern und direkt an die Robby-Seite geben. */
    private void fotoAnSeite(Uri u) {
        new Thread(() -> {
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(u)) { android.graphics.BitmapFactory.decodeStream(in, null, o); }
                int s = 1; while (Math.max(o.outWidth, o.outHeight) / s > 3200) s *= 2;
                o = new android.graphics.BitmapFactory.Options(); o.inSampleSize = s;
                android.graphics.Bitmap b;
                try (InputStream in = getContentResolver().openInputStream(u)) { b = android.graphics.BitmapFactory.decodeStream(in, null, o); }
                if (b == null) return;
                float f = Math.min(1f, 1600f / Math.max(b.getWidth(), b.getHeight()));
                if (f < 1f) b = android.graphics.Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * f), Math.round(b.getHeight() * f), true);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, bo);
                String d = "data:image/jpeg;base64," + android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
                js("window.appFoto && appFoto(" + JSONObject.quote(d) + ")");
            } catch (Exception e) { }
        }).start();
    }

    private void kameraAufraeumen() {
        if (kameraUri != null) { try { getContentResolver().delete(kameraUri, null, null); } catch (Exception e) {} kameraUri = null; }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        offeneAktion = intent.getStringExtra("aktion");
        if (seiteGeladen) aktionAusfuehren();
    }

    /** Aktion vom Widget: Mikrofon direkt starten, Foto-Auswahl öffnen oder Eingabefeld fokussieren. */
    private void aktionAusfuehren() {
        String a = offeneAktion;
        offeneAktion = null;
        if (a == null) return;
        if (a.equals("mic")) new Bruecke().zuhoeren();
        else if (a.equals("foto")) { if (fotoCallback != null) { fotoCallback.onReceiveValue(null); fotoCallback = null; } fotoWaehlen(); }
        else js("window.appAktion && appAktion('tippen')");
    }

    private void oeffnenExtern(String u) {
        runOnUiThread(() -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
            catch (ActivityNotFoundException e) { Toast.makeText(this, "Kein Browser gefunden.", Toast.LENGTH_SHORT).show(); }
        });
    }

    /** Brücke zwischen der Robby-Seite und dem Handy. */
    class Bruecke {
        /** Anfrage an Google Gemini (ohne Browser-Einschränkungen). Antwort kommt über httpAntwort(id, status, text). */
        @JavascriptInterface
        public void http(String id, String methode, String url, String schluessel, String body) {
            new Thread(() -> {
                int status = 0; String text = "";
                if (url == null || !url.startsWith(GEMINI)) { antworten(id, 0, ""); return; }
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000); c.setReadTimeout(120000);
                    c.setRequestMethod(methode);
                    c.setRequestProperty("x-goog-api-key", schluessel);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    if (body != null && !body.isEmpty() && "POST".equals(methode)) {
                        c.setDoOutput(true);
                        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
                    }
                    status = c.getResponseCode();
                    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (in != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                        StringBuilder sb = new StringBuilder(); String z;
                        while ((z = r.readLine()) != null) sb.append(z).append('\n');
                        text = sb.toString();
                    }
                } catch (Exception e) { status = 0; }
                finally { if (c != null) c.disconnect(); }
                antworten(id, status, text);
            }).start();
        }

        /** Gemini-Antwort Stück für Stück (Streaming): jedes Stück über streamTeil(id, json), Ende über streamEnde(id, status, fehlertext). */
        @JavascriptInterface
        public void httpStream(String id, String url, String schluessel, String body) {
            new Thread(() -> {
                int status = 0; StringBuilder fehler = new StringBuilder();
                if (url == null || !url.startsWith(GEMINI)) { js("window.streamEnde && streamEnde(" + JSONObject.quote(id) + ",0,'')"); return; }
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000); c.setReadTimeout(120000);
                    c.setRequestMethod("POST"); c.setDoOutput(true);
                    c.setRequestProperty("x-goog-api-key", schluessel);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
                    status = c.getResponseCode();
                    if (status >= 400) {
                        InputStream in = c.getErrorStream();
                        if (in != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) { String z; while ((z = r.readLine()) != null) fehler.append(z).append('\n'); }
                    } else {
                        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                            String z;
                            while ((z = r.readLine()) != null) {
                                z = z.trim();
                                if (z.startsWith("data:")) js("window.streamTeil && streamTeil(" + JSONObject.quote(id) + "," + JSONObject.quote(z.substring(5).trim()) + ")");
                            }
                        }
                    }
                } catch (Exception e) { if (status == 0) status = 0; }
                finally { if (c != null) c.disconnect(); }
                js("window.streamEnde && streamEnde(" + JSONObject.quote(id) + "," + status + "," + JSONObject.quote(fehler.toString()) + ")");
            }).start();
        }

        /** Anfrage an Robbys Gedächtnis-Datenbank (Supabase). Kopfzeilen als JSON. */
        @JavascriptInterface
        public void http2(String id, String methode, String url, String kopf, String body) {
            new Thread(() -> {
                int status = 0; String text = "";
                if (url == null || !url.startsWith(SUPABASE)) { antworten(id, 0, ""); return; }
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000); c.setReadTimeout(60000);
                    c.setRequestMethod(methode);
                    JSONObject h = new JSONObject(kopf == null || kopf.isEmpty() ? "{}" : kopf);
                    java.util.Iterator<String> it = h.keys();
                    while (it.hasNext()) { String k = it.next(); c.setRequestProperty(k, h.getString(k)); }
                    if (body != null && !body.isEmpty() && !"GET".equals(methode)) {
                        c.setDoOutput(true);
                        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
                    }
                    status = c.getResponseCode();
                    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (in != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                        StringBuilder sb = new StringBuilder(); String z;
                        while ((z = r.readLine()) != null) sb.append(z).append('\n');
                        text = sb.toString();
                    }
                } catch (Exception e) { status = 0; }
                finally { if (c != null) c.disconnect(); }
                antworten(id, status, text);
            }).start();
        }

        /** Einfacher Abruf (GET) für Wetterdaten von Open-Meteo. Antwort über httpAntwort(id, status, text). */
        @JavascriptInterface
        public void holen(String id, String url) {
            new Thread(() -> {
                int status = 0; String text = "";
                boolean erlaubt = url != null && (url.startsWith("https://api.open-meteo.com/") || url.startsWith("https://geocoding-api.open-meteo.com/")
                        || url.startsWith("https://v6.bvg.transport.rest/") || url.startsWith("https://v6.vbb.transport.rest/"));
                if (!erlaubt) { antworten(id, 0, ""); return; }
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(10000); c.setReadTimeout(20000);
                    c.setRequestProperty("User-Agent", "Robby-App (github.com/robertpahl1987-creator/robby)");
                    status = c.getResponseCode();
                    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (in != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                        StringBuilder sb = new StringBuilder(); String z;
                        while ((z = r.readLine()) != null) sb.append(z).append('\n');
                        text = sb.toString();
                    }
                } catch (Exception e) { status = 0; }
                finally { if (c != null) c.disconnect(); }
                antworten(id, status, text);
            }).start();
        }

        @JavascriptInterface
        public String sprechen(String text, String lang, float tempo, String id) {
            if (!ttsBereit) return "nicht_bereit";
            tts.setLanguage(Locale.GERMANY);
            tts.setSpeechRate(tempo);
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id);
            return "ok";
        }

        /** Spracherkennung ohne Internet (Vosk). */
        @JavascriptInterface
        public void zuhoerenOffline() { runOnUiThread(MainActivity.this::offlineZuhoeren); }

        @JavascriptInterface
        public boolean offlineSprache() { return OfflineSprache.vorhanden(MainActivity.this); }

        @JavascriptInterface
        public void zuhoerenStopp() { OfflineSprache.stoppen(); runOnUiThread(MainActivity.this::stillStopp); }

        /** Zuhören ohne Google-Fenster (für den Gesprächsmodus). */
        @JavascriptInterface
        public void zuhoerenStill() { runOnUiThread(MainActivity.this::stillZuhoeren); }

        @JavascriptInterface
        public void stopp() { if (tts != null) tts.stop(); }

        @JavascriptInterface
        public void zuhoeren() {
            runOnUiThread(() -> {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE");
                i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Frag Robby etwas …");
                try { startActivityForResult(i, SPRACHE); }
                catch (ActivityNotFoundException e) { offlineZuhoeren(); }
            });
        }

        @JavascriptInterface
        public boolean kopieren(String text) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Robby", text));
                return true;
            } catch (Exception e) { return false; }
        }

        /** Bearbeitetes Bild in Bilder/Robby speichern. */
        @JavascriptInterface
        public boolean bildSpeichern(String base64, String mime) {
            try {
                byte[] daten = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                String endung = mime.contains("png") ? "png" : mime.contains("webp") ? "webp" : "jpg";
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, "Robby_" + System.currentTimeMillis() + "." + endung);
                cv.put(MediaStore.Images.Media.MIME_TYPE, mime);
                if (Build.VERSION.SDK_INT >= 29) cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Robby");
                Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (u == null) return false;
                try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(daten); }
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Bild gespeichert (Galerie › Robby)", Toast.LENGTH_SHORT).show());
                return true;
            } catch (Exception e) { return false; }
        }

        /** Erinnerung planen: zeit in Millisekunden. */
        @JavascriptInterface
        public void erinnerung(String id, String zeit, String text) {
            try {
                Erinnerungen.planen(MainActivity.this, Long.parseLong(id), Long.parseLong(zeit), text);
                runOnUiThread(() -> {
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 9);
                });
            } catch (Exception e) { }
        }

        @JavascriptInterface
        public void wetterWarnung(boolean an, String lat, String lon, String ort) {
            try {
                WetterWarnung.einstellen(MainActivity.this, an, Double.parseDouble(lat), Double.parseDouble(lon), ort);
                if (an) runOnUiThread(() -> {
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 10);
                });
            } catch (Exception e) { }
        }

        @JavascriptInterface
        public void erinnerungLoeschen(String id) {
            try { Erinnerungen.loeschen(MainActivity.this, Long.parseLong(id)); } catch (Exception e) { }
        }

        /** Code-Datei in Downloads/Robby speichern. */
        @JavascriptInterface
        public boolean dateiSpeichern(String name, String text) {
            try {
                String sauber = name.replaceAll("[^A-Za-z0-9._-]", "_");
                byte[] daten = text.getBytes("UTF-8");
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, sauber);
                    cv.put(MediaStore.Downloads.MIME_TYPE, sauber.endsWith(".html") ? "text/html" : "text/plain");
                    cv.put(MediaStore.Downloads.RELATIVE_PATH, "Download/Robby");
                    Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (u == null) return false;
                    try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(daten); }
                } else {
                    java.io.File f = new java.io.File(getExternalFilesDir(null), sauber);
                    try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(daten); }
                }
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Gespeichert: Downloads/Robby/" + sauber, Toast.LENGTH_SHORT).show());
                return true;
            } catch (Exception e) { return false; }
        }

        /** Ist der Kalender-Zugriff erlaubt? */
        @JavascriptInterface
        public boolean kalenderErlaubt() {
            return checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void kalenderAnfragen() {
            runOnUiThread(() -> requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, KALENDER));
        }

        /** Termine der nächsten Tage als JSON: [{t:Titel,a:Beginn,e:Ende,g:ganztägig,o:Ort,k:Kalender}] */
        @JavascriptInterface
        public String termine(int tage) {
            org.json.JSONArray out = new org.json.JSONArray();
            if (!kalenderErlaubt()) return out.toString();
            long jetzt = System.currentTimeMillis();
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0);
            long von = c.getTimeInMillis(), bis = von + Math.max(1, Math.min(tage, 31)) * 86400000L;
            android.net.Uri.Builder b = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(b, von); android.content.ContentUris.appendId(b, bis);
            String[] felder = {android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
                    android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY,
                    android.provider.CalendarContract.Instances.EVENT_LOCATION, android.provider.CalendarContract.Instances.CALENDAR_DISPLAY_NAME};
            try (android.database.Cursor cur = getContentResolver().query(b.build(), felder, null, null,
                    android.provider.CalendarContract.Instances.BEGIN + " ASC")) {
                while (cur != null && cur.moveToNext() && out.length() < 150) {
                    JSONObject o = new JSONObject();
                    o.put("t", cur.getString(0) == null ? "(ohne Titel)" : cur.getString(0));
                    o.put("a", cur.getLong(1)); o.put("e", cur.getLong(2)); o.put("g", cur.getInt(3) == 1);
                    o.put("o", cur.getString(4) == null ? "" : cur.getString(4)); o.put("k", cur.getString(5) == null ? "" : cur.getString(5));
                    out.put(o);
                }
            } catch (Exception e) { }
            return out.toString();
        }

        /** Offline-Datei aus der App lesen (data/…), .gz wird entpackt. Leer, wenn nicht vorhanden. */
        @JavascriptInterface
        public String datei(String pfad) {
            if (pfad == null || !pfad.matches("data/[A-Za-z0-9_.-]+")) return "";
            // Android entpackt .gz-Dateien beim Bauen selbst und entfernt die Endung
            String echt = pfad; boolean gz = pfad.endsWith(".gz");
            try { getAssets().open(pfad).close(); } catch (Exception e) { if (gz) { echt = pfad.substring(0, pfad.length() - 3); gz = false; } }
            try (InputStream roh = getAssets().open(echt);
                 InputStream in = gz ? new java.util.zip.GZIPInputStream(roh, 65536) : roh;
                 java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream()) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return bo.toString("UTF-8");
            } catch (Exception e) { return ""; }
        }

        /* ---- Dauerhafte Sicherung aller Robby-Daten im App-Speicher (übersteht Updates) ---- */
        @JavascriptInterface
        public void speichern(String k, String v) {
            if (k == null || !k.startsWith("robby-")) return;
            getSharedPreferences("robby_daten", MODE_PRIVATE).edit().putString(k, v).apply();
        }

        @JavascriptInterface
        public void loeschen(String k) {
            if (k == null || !k.startsWith("robby-")) return;
            getSharedPreferences("robby_daten", MODE_PRIVATE).edit().remove(k).apply();
        }

        /** Alle gesicherten Daten als JSON-Objekt {schlüssel: wert}. */
        @JavascriptInterface
        public String alleDaten() {
            JSONObject o = new JSONObject();
            try {
                for (java.util.Map.Entry<String, ?> e : getSharedPreferences("robby_daten", MODE_PRIVATE).getAll().entrySet())
                    if (e.getValue() instanceof String) o.put(e.getKey(), e.getValue());
            } catch (Exception e) { }
            return o.toString();
        }

        @JavascriptInterface
        public void oeffnen(String url) { if (url != null && url.startsWith("https://")) oeffnenExtern(url); }

        @JavascriptInterface
        public void updateSuchen() { runOnUiThread(() -> updatePruefen(true)); }

        @JavascriptInterface
        public String version() { return "1.0." + Updater.eigeneNummerSicher(MainActivity.this); }
    }

    private void antworten(String id, int status, String text) {
        js("window.httpAntwort && httpAntwort(" + JSONObject.quote(id) + "," + status + "," + JSONObject.quote(text) + ")");
    }

    private void offlineZuhoeren() {
        if (!OfflineSprache.vorhanden(this)) {
            Toast.makeText(this, "Offline-Spracherkennung ist in dieser Version nicht enthalten.", Toast.LENGTH_LONG).show();
            js("window.spracheErgebnis && spracheErgebnis('')");
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, MIKRO);
            return;
        }
        js("window.voskStatus && voskStatus('lade')");
        OfflineSprache.starten(this, new OfflineSprache.Ziel() {
            @Override public void teil(String text) { js("window.voskTeil && voskTeil(" + JSONObject.quote(text) + ")"); }
            @Override public void fertig(String text) { js("window.spracheErgebnis && spracheErgebnis(" + JSONObject.quote(text) + ")"); }
            @Override public void fehler(String grund) { js("window.voskStatus && voskStatus('fehler')"); js("window.spracheErgebnis && spracheErgebnis('')"); }
        });
    }

    private android.speech.SpeechRecognizer still;
    private boolean stillWartet = false;

    private void stillZuhoeren() {
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) { offlineZuhoeren(); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stillWartet = true;
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, MIKRO);
            return;
        }
        stillStopp();
        still = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        still.setRecognitionListener(new android.speech.RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float v) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onEvent(int t, Bundle b) {}
            @Override public void onError(int fehler) {
                stillStopp();
                js("window.spracheErgebnis && spracheErgebnis('')");
            }
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> l = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (l != null && !l.isEmpty()) js("window.voskTeil && voskTeil(" + JSONObject.quote(l.get(0)) + ")");
            }
            @Override public void onResults(Bundle b) {
                ArrayList<String> l = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                stillStopp();
                js("window.spracheErgebnis && spracheErgebnis(" + JSONObject.quote(l != null && !l.isEmpty() ? l.get(0) : "") + ")");
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
        try { still.startListening(i); } catch (Exception e) { stillStopp(); offlineZuhoeren(); }
    }

    private void stillStopp() {
        if (still != null) { try { still.cancel(); still.destroy(); } catch (Exception e) { } still = null; }
    }

    private void mikroErgebnis(boolean ok) {
        if (ok && stillWartet) { stillWartet = false; stillZuhoeren(); return; }
        stillWartet = false;
        if (ok) offlineZuhoeren();
        else js("window.spracheErgebnis && spracheErgebnis('')");
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == KALENDER) js("window.kalenderStatus && kalenderStatus(" + (res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) + ")");
        if (req == MIKRO) mikroErgebnis(res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == FOTO) {
            Uri[] ergebnis = null;
            if (res == RESULT_OK) {
                if (data != null && data.getData() != null) { ergebnis = new Uri[]{ data.getData() }; if (data.getData().equals(kameraUri)) kameraUri = null; else kameraAufraeumen(); }
                else if (kameraUri != null) { ergebnis = new Uri[]{ kameraUri }; kameraUri = null; }
            } else kameraAufraeumen();
            if (fotoCallback != null) { fotoCallback.onReceiveValue(ergebnis); fotoCallback = null; }
            else if (ergebnis != null) fotoAnSeite(ergebnis[0]);   // Foto kam vom Widget
            return;
        }
        if (req != SPRACHE) return;
        String t = "";
        if (res == RESULT_OK && data != null) {
            ArrayList<String> l = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (l != null && !l.isEmpty()) t = l.get(0);
        }
        js("window.spracheErgebnis && spracheErgebnis(" + JSONObject.quote(t) + ")");
    }

    @Override
    protected void onResume() {
        super.onResume();
        sichtbar = true;
        if (seiteGeladen) js("window.appWieder && appWieder()");
        if (seiteGeladen && System.currentTimeMillis() - letztesUpdateCheck > 10 * 60 * 1000) updatePruefen(false);
    }

    private void updatePruefen(boolean manuell) {
        letztesUpdateCheck = System.currentTimeMillis();
        Updater.pruefen(this, manuell, text -> js("window.updateStatus && updateStatus('" + text + "')"));
    }

    private void js(String code) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    @Override
    protected void onPause() { super.onPause(); sichtbar = false; }

    @Override
    protected void onStop() {
        super.onStop();
        // Wartendes stilles Update jetzt installieren (App ist nicht mehr im Vordergrund)
        if (Updater.wartet) { final android.content.Context c = getApplicationContext(); new Thread(() -> Updater.hintergrund(c, false)).start(); }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.zurueck ? zurueck() : false", v -> {
            if (!"true".equals(v)) MainActivity.super.onBackPressed();
        });
    }

    @Override
    protected void onDestroy() {
        OfflineSprache.stoppen();
        stillStopp();
        if (tts != null) { tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }
}
