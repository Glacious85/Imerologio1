package gr.imerologio.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.util.Base64;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final Locale GREEK = new Locale("el", "GR");
    private static final int REQ_MIC = 1, REQ_NOTIF = 2, REQ_FILE = 3;
    private ValueCallback<Uri[]> fileCb;

    private WebView web;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private SpeechRecognizer rec;
    private boolean listening = false;
    private int pendingH = -1, pendingM = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // οι καταγραφές μένουν στη μνήμη του κινητού
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setBlockNetworkLoads(true);           // καμία σύνδεση στο internet
        s.setTextZoom(100);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "application/json", "application/octet-stream"});
                try { startActivityForResult(i, REQ_FILE); } catch (Exception e) { fileCb.onReceiveValue(null); fileCb = null; return false; }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");

        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            int r = tts.setLanguage(GREEK);
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
            if (ttsReady) {
                try {
                    for (Voice v : tts.getVoices()) {
                        if (v.getLocale().getLanguage().equals("el") && !v.isNetworkConnectionRequired()) { tts.setVoice(v); break; }
                    }
                } catch (Exception ignored) { }
                tts.setSpeechRate(0.95f);
            } else {
                js("window.onTtsMissing&&window.onTtsMissing()");
            }
        });
        Reminder.reschedule(this);
    }

    private void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }

    // ---------- αναγνώριση ομιλίας ----------
    private void startRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            js("window.onListenError&&window.onListenError('Δεν βρέθηκε υπηρεσία αναγνώρισης ομιλίας στο κινητό.')");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (tts != null) tts.stop();
        listening = true;
        js("window.onListenState&&window.onListenState(true)");
        listenOnce();
    }

    private void listenOnce() {
        if (rec == null) {
            rec = SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle p) { }
                public void onBeginningOfSpeech() { }
                public void onRmsChanged(float v) { }
                public void onBufferReceived(byte[] buf) { }
                public void onEndOfSpeech() { }
                public void onEvent(int t, Bundle p) { }
                public void onPartialResults(Bundle r) {
                    String t = first(r);
                    if (t != null) js("window.onPartial&&window.onPartial(" + JSONObject.quote(t) + ")");
                }
                public void onResults(Bundle r) {
                    String t = first(r);
                    if (t != null && !t.isEmpty()) js("window.onFinal&&window.onFinal(" + JSONObject.quote(t) + ")");
                    again();
                }
                public void onError(int e) {
                    if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) { again(); return; }
                    if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { stopRecognition(); return; }
                    if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT) {
                        web.postDelayed(MainActivity.this::again, 400); return;
                    }
                    stopRecognition();
                    js("window.onListenError&&window.onListenError('Η αναγνώριση σταμάτησε. Πάτα ξανά το μικρόφωνο.')");
                }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "el-GR");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);   // στη συσκευή, όπου υποστηρίζεται
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L);
        try { rec.startListening(i); } catch (Exception ex) { stopRecognition(); }
    }

    private void again() { if (listening) listenOnce(); }

    private static String first(Bundle r) {
        ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return (l == null || l.isEmpty()) ? null : l.get(0);
    }

    private void stopRecognition() {
        listening = false;
        if (rec != null) { try { rec.stopListening(); rec.cancel(); } catch (Exception ignored) { } }
        js("window.onListenState&&window.onListenState(false)");
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] res) {
        boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        if (code == REQ_MIC) {
            if (ok) startRecognition();
            else js("window.onListenError&&window.onListenError('Χωρίς άδεια μικροφώνου μπορείς να γράφεις ή να χρησιμοποιείς το μικρόφωνο του πληκτρολογίου.')");
        } else if (code == REQ_NOTIF && pendingH >= 0) {
            Reminder.set(this, pendingH, pendingM, ok);
            js("window.onReminder&&window.onReminder(" + JSONObject.quote(Reminder.get(this)) + ")");
            pendingH = -1;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FILE || fileCb == null) return;
        Uri u = (res == RESULT_OK && data != null) ? data.getData() : null;
        fileCb.onReceiveValue(u == null ? null : new Uri[]{u});
        fileCb = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (listening) stopRecognition();
        if (tts != null) tts.stop();
    }

    @Override
    protected void onDestroy() {
        if (rec != null) rec.destroy();
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.goBack?window.goBack():false", v -> {
            if (!"true".equals(v)) finish();
        });
    }

    // ---------- γέφυρα προς τη σελίδα ----------
    class Bridge {
        @JavascriptInterface public void speak(String text) {
            runOnUiThread(() -> {
                if (listening) stopRecognition();
                if (ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "q");
            });
        }
        @JavascriptInterface public void stopSpeak() { runOnUiThread(() -> { if (tts != null) tts.stop(); }); }
        @JavascriptInterface public void startListen() { runOnUiThread(MainActivity.this::startRecognition); }
        @JavascriptInterface public void stopListen() { runOnUiThread(MainActivity.this::stopRecognition); }
        @JavascriptInterface public boolean copy(String text) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Ημερολόγιο", text));
            return true;
        }
        @JavascriptInterface public void share(String text) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(i, "Αποθήκευση αντιγράφου"));
            });
        }
        @JavascriptInterface public void savePdf(String b64, String name, boolean open) {
            try {
                File dir = new File(getCacheDir(), "reports");
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                File f = new File(dir, name.replaceAll("[^A-Za-z0-9._-]", "_"));
                try (FileOutputStream out = new FileOutputStream(f)) { out.write(Base64.decode(b64, Base64.DEFAULT)); }
                Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f);
                runOnUiThread(() -> {
                    try {
                        if (open) {
                            Intent v = new Intent(Intent.ACTION_VIEW);
                            v.setDataAndType(uri, "application/pdf");
                            v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(v);
                            js("window.onPdfSaved&&window.onPdfSaved(true,'Το PDF άνοιξε.')");
                        } else {
                            Intent i = new Intent(Intent.ACTION_SEND);
                            i.setType("application/pdf");
                            i.putExtra(Intent.EXTRA_STREAM, uri);
                            i.putExtra(Intent.EXTRA_SUBJECT, "Ημερολόγιο σκέψεων - αναφορά");
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(i, "Αποστολή αναφοράς"));
                            js("window.onPdfSaved&&window.onPdfSaved(true,'Διάλεξε πώς θα το στείλεις (email, Viber κ.λπ.).')");
                        }
                    } catch (Exception ex) {
                        js("window.onPdfSaved&&window.onPdfSaved(false," + JSONObject.quote(open
                                ? "Δεν βρέθηκε εφαρμογή για προβολή PDF. Χρησιμοποίησε την «Αποστολή»."
                                : "Δεν άνοιξε η αποστολή. Δοκίμασε ξανά.") + ")");
                    }
                });
            } catch (Exception ex) {
                js("window.onPdfSaved&&window.onPdfSaved(false,'')");
            }
        }
        @JavascriptInterface public boolean canAutoBackup() { return Build.VERSION.SDK_INT >= 29; }
        @JavascriptInterface public void autoBackup(String text) {
            new Thread(() -> {
                boolean ok = Backup.write(MainActivity.this, text);
                js("window.onAutoBackup&&window.onAutoBackup(" + ok + ")");
            }).start();
        }
        @JavascriptInterface public String getReminder() { return Reminder.get(MainActivity.this); }
        @JavascriptInterface public void setReminder(int h, int m, boolean on) {
            runOnUiThread(() -> {
                if (on && Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    pendingH = h; pendingM = m;
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                    return;
                }
                Reminder.set(MainActivity.this, h, m, on);
                js("window.onReminder&&window.onReminder(" + JSONObject.quote(Reminder.get(MainActivity.this)) + ")");
            });
        }
        @JavascriptInterface public void openUrl(String url) {
            if (url.startsWith("tel:")) runOnUiThread(() -> {
                try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse(url))); } catch (Exception ignored) { }
            });
        }
    }
}
