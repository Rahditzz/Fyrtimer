package dk.fyrtimer.app;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Spiller alarmlyden igen og igen, indtil alarmen bliver afvist eller snoozet.
 *
 * En besked i notifikationslisten kan ikke selv gentage sin lyd, saa lyden
 * ligger her. Servicen er en foreground-service, fordi Android ellers standser
 * den, naar appen ikke er aaben - og netop her er det hele pointen, at den
 * bliver ved, til man svarer.
 */
public class AlarmSoundService extends Service {

    private static final String EXTRA_TITLE = "title";
    private static final String EXTRA_TEXT = "text";

    /** Vibration: vent, vibrer, pause - og forfra. */
    private static final long[] VIBRATION = {0L, 800L, 500L};

    private MediaPlayer player;
    private Vibrator vibrator;

    /** Starter alarmen; kaldes fra TempAlarm, ogsaa naar appen er lukket. */
    static void start(Context context, String title, String text) {
        Intent intent = new Intent(context, AlarmSoundService.class)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (RuntimeException exc) {
            // Android afviste starten (fx naar appen staar i baggrunden).
            // Beskeden vises saa i det mindste, saa alarmen kan ses og afvises.
            Notify.showRinging(context, title, text);
        }
    }

    /** Stopper lyden med det samme - fx naar alarmen afvises eller snoozes. */
    static void stop(Context context) {
        try {
            context.stopService(new Intent(context, AlarmSoundService.class));
        } catch (RuntimeException ignored) {
            // Servicen koerer ikke.
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String title = intent == null ? null : intent.getStringExtra(EXTRA_TITLE);
        String text = intent == null ? null : intent.getStringExtra(EXTRA_TEXT);
        if (title == null || title.isEmpty()) {
            title = "Lav fyr-temperature";
        }
        if (text == null || text.isEmpty()) {
            text = "Kedeltemperaturen er under din grænse.";
        }
        startForeground(Notify.RING_ID, Notify.ringing(this, title, text));
        startSound();
        // Bliver ikke genstartet af systemet: alarmen skal kun ringe, naar den
        // bliver sat i gang, og ellers kunne den komme igen efter en afvisning.
        return START_NOT_STICKY;
    }

    private void startSound() {
        startVibration();
        if (player != null) {
            // Servicen blev startet igen, mens den ringede - lyden koerer allerede.
            return;
        }
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) {
            uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        }
        if (uri == null) {
            return;
        }
        try {
            MediaPlayer created = new MediaPlayer();
            created.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            created.setDataSource(this, uri);
            created.setLooping(true);
            created.prepare();
            created.start();
            player = created;
        } catch (Exception ignored) {
            // Uden lyd virker beskeden og vibrationen stadig.
        }
    }

    @SuppressWarnings("deprecation")
    private void startVibration() {
        try {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION, 1));
            } else {
                vibrator.vibrate(VIBRATION, 1);
            }
        } catch (RuntimeException ignored) {
            // Vibration er en hjaelp, ikke et krav.
        }
    }

    @Override
    public void onDestroy() {
        try {
            if (vibrator != null) {
                vibrator.cancel();
            }
        } catch (RuntimeException ignored) {
            // Intet at stoppe.
        }
        vibrator = null;
        if (player != null) {
            try {
                player.stop();
            } catch (RuntimeException ignored) {
                // Spilleren var allerede stoppet.
            }
            player.release();
            player = null;
        }
        stopForeground(true);
        super.onDestroy();
    }
}
