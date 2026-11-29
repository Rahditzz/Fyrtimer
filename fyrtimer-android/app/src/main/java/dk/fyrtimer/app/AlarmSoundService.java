package dk.fyrtimer.app;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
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
            // Beskeden vises, og lyden spilles her fra i stedet, saa alarmen
            // ikke bliver lydloes.
            Notify.showRinging(context, title, text);
            AlarmTone.start(context);
        }
    }

    /** Stopper lyden med det samme - fx naar alarmen afvises eller snoozes. */
    static void stop(Context context) {
        // Lyden kan vaere startet her fra, hvis servicen ikke maatte starte.
        AlarmTone.stop();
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
        try {
            startForeground(Notify.RING_ID, Notify.ringing(this, title, text));
        } catch (RuntimeException ignored) {
            // Beskeden blev afvist af Android - lyden skal stadig i gang.
            Notify.showRinging(this, title, text);
        }
        startSound();
        // Bliver ikke genstartet af systemet: alarmen skal kun ringe, naar den
        // bliver sat i gang, og ellers kunne den komme igen efter en afvisning.
        return START_NOT_STICKY;
    }

    private void startSound() {
        startVibration();
        // Lyden spilles af AlarmTone, som selv proever flere afspillere.
        AlarmTone.start(this);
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
        AlarmTone.stop();
        stopForeground(true);
        super.onDestroy();
    }
}
