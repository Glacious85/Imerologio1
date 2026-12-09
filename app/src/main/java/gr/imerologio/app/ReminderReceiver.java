package gr.imerologio.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("daily", "Καθημερινή υπενθύμιση",
                NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, 1,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, "daily")
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle("Ημερολόγιο σκέψεων")
                .setContentText("Πώς ήταν η μέρα σου; Ας κάνουμε τη σημερινή καταγραφή.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try { nm.notify(1, n); } catch (SecurityException ignored) { }
        Reminder.reschedule(c);   // επόμενη μέρα
    }
}
