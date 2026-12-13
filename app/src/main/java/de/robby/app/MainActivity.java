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
import android.webkit.JavascriptInterface;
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
    private static final String GEMINI = "https://generativelanguage.googleapis.com/";
    private WebView web;
    private TextToSpeech tts;
    private boolean ttsBereit = false;
    private boolean seiteGeladen = false;
    private long letztesUpdateCheck = 0;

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
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith("http://") || u.startsWith("https://")) { oeffnenExtern(u); return true; }
                return false;
            }
        });
        web.addJavascriptInterface(new Bruecke(), "AndroidApp");
        setContentView(web);

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl("file:///android_asset/index.html");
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

        @JavascriptInterface
        public String sprechen(String text, String lang, float tempo, String id) {
            if (!ttsBereit) return "nicht_bereit";
            tts.setLanguage(Locale.GERMANY);
            tts.setSpeechRate(tempo);
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id);
            return "ok";
        }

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
                catch (ActivityNotFoundException e) {
                    Toast.makeText(MainActivity.this, "Spracheingabe ist auf diesem Handy nicht verfügbar.", Toast.LENGTH_LONG).show();
                    js("window.spracheErgebnis && spracheErgebnis('')");
                }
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

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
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
        if (tts != null) { tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }
}
