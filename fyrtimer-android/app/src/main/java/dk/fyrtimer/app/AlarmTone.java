package dk.fyrtimer.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Alarmtonen: den valgte ringetone og afspilningen af den.
 *
 * Lyden ligger her og ikke i beskedkanalen, fordi en besked ikke selv kan
 * gentage sin lyd. Der proeves flere afspillere og til sidst systemets egen
 * alarm, saa en ringetone der ikke kan aabnes af den ene, stadig kan hoeres.
 */
final class AlarmTone {

    /** Hvor laenge en forhaandslytning af tonen spiller. */
    private static final long PREVIEW_MS = 5000L;
    /** Saa lenge maa lyden holde telefonen vaagen, hvis alarmen aldrig svares. */
    private static final long WAKE_MS = 10 * 60 * 1000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Ringtone looping;
    private static MediaPlayer player;
    private static PowerManager.WakeLock wakeLock;

    private static Ringtone preview;
    private static final Runnable STOP_PREVIEW = AlarmTone::stopPreview;

    private AlarmTone() {
    }

    /** Den valgte alarmtone; tom betyder systemets egen alarm. */
    static Uri uri(Context context) {
        String chosen = TimerStore.alarmToneUri(context);
        if (chosen != null && !chosen.isEmpty()) {
            return Uri.parse(chosen);
        }
        return defaultUri();
    }

    /**
     * Navnet paa tonen, saa det kan ses i appen hvilken der er valgt. Navnet
     * gemmes sammen med tonen, saa det kan læses uden at aabne lydfilen.
     */
    static String name(Context context) {
        if (TimerStore.alarmToneUri(context).isEmpty()) {
            return "Systemets alarmtone";
        }
        String saved = TimerStore.alarmToneName(context).trim();
        return saved.isEmpty() ? "Valgt alarmtone" : saved;
    }

    /**
     * Titel paa en ringetone. Kaldes fra UI-traaden, fordi Android-afspilleren
     * bag ringetoner ikke kan oprettes paa en traad uden en Looper.
     */
    static String title(Context context, Uri uri) {
        if (uri == null) {
            return "";
        }
        try {
            Ringtone tone = RingtoneManager.getRingtone(context, uri);
            String text = tone == null ? null : tone.getTitle(context);
            return text == null ? "" : text.trim();
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    /** Spiller tonen igen og igen, til alarmen afvises eller snoozes. */
    static boolean start(Context context) {
        if (looping != null || player != null) {
            // Alarmen ringer allerede - den skal ikke starte forfra.
            holdCpu(context);
            return true;
        }
        stopPreview();
        // Den valgte tone foerst, derefter systemets - saa en slettet eller
        // beskadiget lydfil ikke goer hele alarmen lydloes.
        Uri chosen = uri(context);
        if (chosen != null && play(context, chosen)) {
            holdCpu(context);
            return true;
        }
        Uri fallback = defaultUri();
        if (fallback != null && !fallback.equals(chosen) && play(context, fallback)) {
            holdCpu(context);
            return true;
        }
        return false;
    }

    /**
     * En enkelt gennemspilning, saa tonen kan hoeres og vaelges. Der lyttes i
     * nogle sekunder, ogsaa selv om tonen er laengere.
     */
    static String preview(Context context) {
        stopPreview();
        Uri uri = uri(context);
        if (uri == null) {
            return "Telefonen har ingen alarmtone";
        }
        try {
            Ringtone tone = RingtoneManager.getRingtone(context, uri);
            if (tone == null) {
                return "Kunne ikke aabne alarmtonen";
            }
            tone.setAudioAttributes(attributes());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                tone.setLooping(false);
            }
            tone.play();
            preview = tone;
            MAIN.postDelayed(STOP_PREVIEW, PREVIEW_MS);
            return "Afspiller " + name(context);
        } catch (RuntimeException exc) {
            return "Kunne ikke afspille alarmtonen";
        }
    }

    /** Stopper lyden med det samme. */
    static void stop() {
        stopPreview();
        if (looping != null) {
            try {
                looping.stop();
            } catch (RuntimeException ignored) {
                // Allerede stoppet.
            }
            looping = null;
        }
        if (player != null) {
            try {
                player.stop();
            } catch (RuntimeException ignored) {
                // Allerede stoppet.
            }
            player.release();
            player = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (RuntimeException ignored) {
                // Allerede frigivet.
            }
        }
    }

    /** Sand hvis tonen faktisk blev sat i gang. */
    private static boolean play(Context context, Uri uri) {
        // Android 9 og nyere har en afspiller til ringetoner, som selv klarer
        // alle de lydfiler telefonen kender - ogsaa egne og hentede toner.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                Ringtone tone = RingtoneManager.getRingtone(context, uri);
                if (tone != null) {
                    tone.setAudioAttributes(attributes());
                    tone.setLooping(true);
                    tone.play();
                    looping = tone;
                    return true;
                }
            } catch (RuntimeException ignored) {
                // Proeves med MediaPlayer i stedet.
            }
        }
        try {
            MediaPlayer created = new MediaPlayer();
            created.setAudioAttributes(attributes());
            created.setDataSource(context, uri);
            created.setLooping(true);
            created.prepare();
            created.start();
            player = created;
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Systemets egen alarmtone, eller notifikationstonen hvis den mangler. */
    private static Uri defaultUri() {
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) {
            uri = android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI;
        }
        if (uri == null) {
            uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        }
        return uri;
    }

    private static AudioAttributes attributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
    }

    private static void stopPreview() {
        MAIN.removeCallbacks(STOP_PREVIEW);
        if (preview != null) {
            try {
                preview.stop();
            } catch (RuntimeException ignored) {
                // Allerede stoppet.
            }
            preview = null;
        }
    }

    private static void holdCpu(Context context) {
        try {
            PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (power == null) {
                return;
            }
            if (wakeLock == null) {
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Fyrtimer:alarm");
                wakeLock.setReferenceCounted(false);
            }
            wakeLock.acquire(WAKE_MS);
        } catch (RuntimeException ignored) {
            // Uden vaagelist lyser alarmen stadig, saa laenge telefonen er vaagen.
        }
    }
}
