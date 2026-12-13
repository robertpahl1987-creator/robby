package de.robby.app;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;

/** Offline-Spracherkennung mit Vosk und dem eingebauten deutschen Sprachmodell. */
public class OfflineSprache {
    public interface Ziel { void teil(String text); void fertig(String text); void fehler(String grund); }

    private static Model modell;
    private static SpeechService dienst;

    static boolean vorhanden(Context c) {
        try { String[] l = c.getAssets().list("model-de"); return l != null && l.length > 0; } catch (Exception e) { return false; }
    }

    private static void kopieren(AssetManager am, String pfad, File ziel) throws Exception {
        String[] l = am.list(pfad);
        if (l == null || l.length == 0) {
            ziel.getParentFile().mkdirs();
            try (InputStream in = am.open(pfad); OutputStream out = new FileOutputStream(ziel)) {
                byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
        } else {
            ziel.mkdirs();
            for (String k : l) kopieren(am, pfad + "/" + k, new File(ziel, k));
        }
    }

    static synchronized Model laden(Context c) throws Exception {
        if (modell != null) return modell;
        File dir = new File(c.getFilesDir(), "model-de");
        File marke = new File(dir, ".robby-" + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime);
        if (!marke.exists()) {
            deleteRec(dir);
            kopieren(c.getAssets(), "model-de", dir);
            marke.createNewFile();
        }
        modell = new Model(dir.getAbsolutePath());
        return modell;
    }

    private static void deleteRec(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File k : l) deleteRec(k);
        f.delete();
    }

    static void starten(Context c, Ziel ziel) {
        stoppen();
        new Thread(() -> {
            try {
                Model m = laden(c);
                Recognizer rec = new Recognizer(m, 16000.0f);
                SpeechService s = new SpeechService(rec, 16000.0f);
                dienst = s;
                final StringBuilder alles = new StringBuilder();
                s.startListening(new RecognitionListener() {
                    @Override public void onPartialResult(String hyp) {
                        String t = feld(hyp, "partial");
                        if (!t.isEmpty()) ziel.teil((alles + " " + t).trim());
                    }
                    @Override public void onResult(String hyp) {
                        String t = feld(hyp, "text");
                        if (!t.isEmpty()) { alles.append(' ').append(t); ende(ziel, alles.toString().trim()); }
                    }
                    @Override public void onFinalResult(String hyp) {
                        String t = feld(hyp, "text");
                        if (!t.isEmpty()) alles.append(' ').append(t);
                        ende(ziel, alles.toString().trim());
                    }
                    @Override public void onError(Exception e) { stoppen(); ziel.fehler(String.valueOf(e.getMessage())); }
                    @Override public void onTimeout() { ende(ziel, alles.toString().trim()); }
                }, 12000);
            } catch (Throwable e) {
                ziel.fehler(String.valueOf(e.getMessage()));
            }
        }).start();
    }

    private static synchronized void ende(Ziel ziel, String text) {
        if (dienst == null) return;
        stoppen();
        ziel.fertig(text);
    }

    static synchronized void stoppen() {
        if (dienst != null) {
            try { dienst.stop(); dienst.shutdown(); } catch (Exception e) { }
            dienst = null;
        }
    }

    private static String feld(String json, String k) {
        try { return new JSONObject(json).optString(k, "").trim(); } catch (Exception e) { return ""; }
    }
}
