package dk.fyrtimer.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Widget på hjemmeskærmen med fyrets aktuelle kedeltemperatur.
 *
 * Temperaturen hentes med de samme loginoplysninger som appen og caches, så
 * widgetten viser den sidst kendte værdi med det samme - også før netværket
 * har svaret, og hvis telefonen er offline. Et tryk på widgetten åbner appen,
 * og opdater-knappen henter en frisk værdi med det samme.
 */
public class TempWidget extends AppWidgetProvider {

    /** Sendes af widgettens opdater-knap. */
    static final String ACTION_REFRESH = "dk.fyrtimer.app.WIDGET_REFRESH";

    private static final String PREFS = "fyrtimer-widget";
    private static final String KEY_TEMP = "temp";
    private static final String KEY_STATE = "state";
    private static final String KEY_AT = "at";
    private static final String KEY_ERROR = "error";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        // Den sidst kendte temperatur vises straks, så widgetten aldrig står tom.
        for (int id : ids) {
            manager.updateAppWidget(id, views(context, false, options(manager, id)));
        }
        fetch(context);
    }

    /**
     * Kaldes naar widgetten aendrer stoerrelse. Saa tegnes den om med det samme,
     * saa skrift, luft og antal linjer passer til den nye plads.
     */
    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int appWidgetId, Bundle newOptions) {
        int width = newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int height = newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        try {
            manager.updateAppWidget(appWidgetId, views(context, false, new int[]{width, height}));
        } catch (RuntimeException ignored) {
            // En fejl her maa ikke efterlade widgetten uden indhold - naeste
            // opdatering tegner den igen.
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            // Opdater-knappen: vis at der hentes, og hent så i baggrunden.
            forEachWidget(context, true);
            fetch(context);
            return;
        }
        super.onReceive(context, intent);
    }

    /** Kaldes når appen selv har hentet frisk status, så widgetten følger med. */
    static void publish(Context context, JSONObject controller) {
        if (context == null || controller == null) {
            return;
        }
        Double temp = number(controller, "boiler_temp");
        SharedPreferences.Editor editor = prefs(context).edit();
        if (temp != null) {
            editor.putString(KEY_TEMP, String.valueOf(temp));
        }
        editor.putString(KEY_STATE, controller.optString("state", ""));
        editor.putLong(KEY_AT, System.currentTimeMillis());
        editor.remove(KEY_ERROR);
        editor.apply();
        forEachWidget(context, false);
    }

    /** Henter temperaturen i baggrunden og gemmer den til widgetten. */
    private static void fetch(final Context context) {
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            JSONObject controller = null;
            String error = null;
            try {
                if (TimerStore.configured(app)) {
                    controller = Controller.parse(Stoker.controllerData(
                            TimerStore.user(app), TimerStore.password(app)));
                } else {
                    error = "Sæt StokerCloud op i appen";
                }
            } catch (Exception exc) {
                error = "Ingen forbindelse";
            }
            if (controller != null) {
                publish(app, controller);
                return;
            }
            // Den gamle værdi bliver stående, men teksten siger hvorfor den ikke er ny.
            prefs(app).edit().putString(KEY_ERROR, error == null ? "" : error).apply();
            forEachWidget(app, false);
        }, "fyrtimer-widget").start();
    }

    private static void forEachWidget(Context context, boolean loading) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, TempWidget.class));
        for (int id : ids) {
            manager.updateAppWidget(id, views(context, loading, options(manager, id)));
        }
    }

    /** Widgettens stoerrelse i dp, som skrivebordet melder den. */
    private static int[] options(AppWidgetManager manager, int appWidgetId) {
        Bundle options = manager.getAppWidgetOptions(appWidgetId);
        if (options == null) {
            return new int[]{0, 0};
        }
        return new int[]{
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)};
    }

    private static RemoteViews views(Context context, boolean loading, int[] size) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_temp);
        SharedPreferences prefs = prefs(context);
        String temp = prefs.getString(KEY_TEMP, "");
        String state = prefs.getString(KEY_STATE, "");
        String error = prefs.getString(KEY_ERROR, "");
        long at = prefs.getLong(KEY_AT, 0L);

        if (!TimerStore.configured(context)) {
            views.setTextViewText(R.id.widget_temp, "–");
            views.setTextViewText(R.id.widget_state, "Sæt StokerCloud op i appen");
            views.setTextViewText(R.id.widget_updated, "");
        } else if (temp.isEmpty()) {
            views.setTextViewText(R.id.widget_temp, "–");
            views.setTextViewText(R.id.widget_state,
                    loading ? "Henter temperaturen …" : "Ingen temperatur endnu");
            views.setTextViewText(R.id.widget_updated, error);
        } else {
            views.setTextViewText(R.id.widget_temp, formatTemp(temp));
            views.setTextViewText(R.id.widget_state,
                    loading ? "Opdaterer …" : (state.isEmpty() ? "Kedeltemperatur" : state));
            String clock = clock(at);
            views.setTextViewText(R.id.widget_updated, error.isEmpty()
                    ? "Opdateret " + clock
                    : error + " · " + clock);
        }

        applySize(views, size[0] > 0 ? size[0] : 180, size[1] > 0 ? size[1] : 110);

        views.setOnClickPendingIntent(R.id.widget_root, openApp(context));
        views.setOnClickPendingIntent(R.id.widget_refresh, refresh(context));
        return views;
    }

    /**
     * Tilpasser widgetten til den plads den har: luft, antal linjer og
     * skriftstoerrelser regnes ud fra bredden og hoejden, saa teksten altid
     * fylder pladsen paent uden at blive klippet - lige fra en enkelt raekke
     * og op til en stor firkant.
     */
    private static void applySize(RemoteViews views, int width, int height) {
        int pad = clamp(Math.round(Math.min(width, height) * 0.10f), 6, 16);
        views.setViewPadding(R.id.widget_root, pad, pad, pad, pad);

        // Linjerne falder vaek i den raekkefoelge der giver temperaturen mest
        // plads: foerst opdateringstiden, saa overskriften, til sidst tilstanden.
        boolean showLabel = height >= 80;
        boolean showState = height >= 58;
        boolean showUpdated = height >= 110;
        views.setViewVisibility(R.id.widget_label, showLabel ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_refresh, showLabel ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_state, showState ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_updated, showUpdated ? View.VISIBLE : View.GONE);

        int rows = (showLabel ? 28 : 0) + (showState ? 15 : 0) + (showUpdated ? 13 : 0);
        // To dp i reserve, saa kommaet under tallet ikke bliver klippet.
        int room = Math.max(16, height - 2 * pad - rows - 2);
        // Tekstens hoejde er cirka 1,22 x skriftstoerrelsen, og "62,4 °C" fylder
        // cirka 3,9 x skriftstoerrelsen i bredden.
        float byHeight = room / 1.22f;
        float byWidth = (width - 2 * pad) / 3.9f;
        float tempSp = clampF(Math.min(byHeight, byWidth), 14f, 60f);

        views.setTextViewTextSize(R.id.widget_temp, TypedValue.COMPLEX_UNIT_SP, tempSp);
        views.setTextViewTextSize(R.id.widget_label, TypedValue.COMPLEX_UNIT_SP,
                clampF(tempSp * 0.32f, 9f, 12f));
        views.setTextViewTextSize(R.id.widget_state, TypedValue.COMPLEX_UNIT_SP,
                clampF(tempSp * 0.34f, 9f, 14f));
        views.setTextViewTextSize(R.id.widget_updated, TypedValue.COMPLEX_UNIT_SP,
                clampF(tempSp * 0.29f, 8f, 12f));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clampF(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Dansk komma og én decimal, så værdien ligner den i appen. */
    private static String formatTemp(String raw) {
        try {
            double value = Double.parseDouble(raw.trim().replace(',', '.'));
            return String.format(Locale.getDefault(), "%.1f", value).replace('.', ',')
                    + "\u00a0°C";
        } catch (NumberFormatException exc) {
            return raw + "\u00a0°C";
        }
    }

    /** Klokkeslæt, og dato med hvis værdien er mere end et døgn gammel. */
    private static String clock(long at) {
        if (at <= 0L) {
            return "";
        }
        boolean today = System.currentTimeMillis() - at < 24L * 60L * 60L * 1000L;
        return new SimpleDateFormat(today ? "HH:mm" : "d/M HH:mm", Locale.getDefault())
                .format(new Date(at));
    }

    private static PendingIntent openApp(Context context) {
        Intent intent = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, 7201, intent,
                flags(PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static PendingIntent refresh(Context context) {
        Intent intent = new Intent(context, TempWidget.class).setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(context, 7202, intent,
                flags(PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static int flags(int base) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? base | PendingIntent.FLAG_IMMUTABLE : base;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
