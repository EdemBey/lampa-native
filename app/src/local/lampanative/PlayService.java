package local.lampanative;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * PlayService: a foreground service that runs only while the external player plays through PlayProxy. Our app is in
 * the background then, and Android's cached-app freezer would freeze the process (proxy and Alloha's reports with it).
 */
public final class PlayService extends Service {
    private static final String CHANNEL = "playing";
    // Set by start, cleared by stop: a start the system delivers with no playback on (process restart) ends itself.
    static volatile boolean on; // Main.endBehindPlayer reads it: the proxy must outlive the page

    static void start(Context c) {
        on = true;
        c.startForegroundService(new Intent(c, PlayService.class));
    }

    static void stop(Context c) {
        on = false;
        c.stopService(new Intent(c, PlayService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        // Low importance: no sound, no vibration, no heads-up.
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Playing", NotificationManager.IMPORTANCE_LOW));
        // Entered startForeground first even when about to stop: startForegroundService requires it.
        // The icon is the manifest's @drawable/icon (there is no R class in this build).
        startForeground(1, new Notification.Builder(this, CHANNEL).setSmallIcon(getApplicationInfo().icon)
            .setContentTitle("LampaX").setContentText("Playing").setOngoing(true).build());
        if (!on) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
