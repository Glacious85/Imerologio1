package gr.imerologio.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;

/** Καθημερινή υπενθύμιση: αποθηκεύει την ώρα και την προγραμματίζει. */
final class Reminder {
    private Reminder() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("reminder", Context.MODE_PRIVATE); }

    /** Επιστρέφει "ΩΩ:ΛΛ|1" ή "ΩΩ:ΛΛ|0". */
    static String get(Context c) {
        SharedPreferences p = prefs(c);
        return String.format(Locale.US, "%02d:%02d|%d", p.getInt("h", 21), p.getInt("m", 0), p.getBoolean("on", false) ? 1 : 0);
    }

    static void set(Context c, int h, int m, boolean on) {
        prefs(c).edit().putInt("h", h).putInt("m", m).putBoolean("on", on).apply();
        reschedule(c);
    }

    static void reschedule(Context c) {
        SharedPreferences p = prefs(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, ReminderReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (!p.getBoolean("on", false)) return;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, p.getInt("h", 21));
        cal.set(Calendar.MINUTE, p.getInt("m", 0));
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1);
        // Χωρίς ειδική άδεια ακριβούς ξυπνητηριού: μπορεί να καθυστερήσει λίγα λεπτά
        am.setWindow(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), 10 * 60 * 1000L, pi);
    }
}
