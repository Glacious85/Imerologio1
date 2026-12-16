package gr.imerologio.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Αυτόματο αντίγραφο ασφαλείας στον φάκελο Λήψεις/Imerologio του κινητού.
 * Μένει στο κινητό ακόμα κι αν απεγκατασταθεί η εφαρμογή.
 */
final class Backup {
    static final String NAME = "imerologio-antigrafo-asfaleias.txt";
    private Backup() { }

    /** Επιστρέφει true αν γράφτηκε. Χρειάζεται Android 10 ή νεότερο. */
    static synchronized boolean write(Context c, String text) {
        if (Build.VERSION.SDK_INT < 29) return false;
        SharedPreferences p = c.getSharedPreferences("backup", Context.MODE_PRIVATE);
        ContentResolver cr = c.getContentResolver();
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        String saved = p.getString("uri", null);
        if (saved != null) {
            try (OutputStream out = cr.openOutputStream(Uri.parse(saved), "wt")) {
                if (out != null) { out.write(data); return true; }
            } catch (Exception ignored) { /* σβήστηκε ή δεν ανήκει πια στην εφαρμογή: φτιάχνουμε νέο */ }
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, NAME);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Imerologio");
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return false;
            try (OutputStream out = cr.openOutputStream(uri, "wt")) {
                if (out == null) return false;
                out.write(data);
            }
            p.edit().putString("uri", uri.toString()).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
