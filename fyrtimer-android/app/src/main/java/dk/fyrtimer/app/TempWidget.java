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
        int width = size[0] > 0 ? size[0] : 110;
        int height = size[1] > 0 ? size[1] : 110;
        boolean wide = width >= 150;

        String stateText;
        String timeText = "";
        if (!TimerStore.configured(context)) {
            stateText = "Sæt login op";
            views.setTextViewText(R.id.widget_temp, "–");
        } else if (temp.isEmpty()) {
            stateText = loading ? "Henter …" : "Ingen måling";
            timeText = shortError(error);
            views.setTextViewText(R.id.widget_temp, "–");
        } else {
            stateText = loading ? "Opdaterer …"
                    : (state.isEmpty() ? "Ingen tilstand" : shortState(state));
            views.setTextViewText(R.id.widget_temp, formatTemp(temp));
            String clock = clock(at);
            // Den korte form bruges naar der ikke er plads til hele saetningen.
            timeText = error.isEmpty()
                    ? (wide ? "Opdateret " + clock : clock)
                    : (wide ? shortError(error) + " · " + clock
                            : shortError(error) + " " + clock);
        }
        views.setTextViewText(R.id.widget_state, stateText);
        views.setTextViewText(R.id.widget_updated, timeText);

        applySize(views, width, height, stateText.length());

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
    private static void applySize(RemoteViews views, int width, int height, int stateChars) {
        int pad = clamp(Math.round(Math.min(width, height) * 0.10f), 6, 16);
        views.setViewPadding(R.id.widget_root, pad, pad, pad, pad);

        boolean showLabel = height >= 76;
        boolean showState = height >= 76;
        // Tidslinjen har opdater-knappen, saa den vises sammen med den.
        boolean showBottom = height >= 100;
        views.setViewVisibility(R.id.widget_label, showLabel ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_state, showState ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_updated, showBottom ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_refresh, showBottom ? View.VISIBLE : View.GONE);

        int rows = (showLabel ? 18 : 0) + (showState ? 16 : 0) + (showBottom ? 22 : 0);
        // To dp i reserve, saa kommaet under tallet ikke bliver klippet.
        int room = Math.max(16, height - 2 * pad - rows - 2);
        float content = width - 2 * pad - 2;
        // Tekstens hoejde er cirka 1,22 x skriftstoerrelsen, og "62,4 °C" fylder
        // cirka 3,9 x skriftstoerrelsen i bredden.
        float tempSp = clampF(Math.min(room / 1.22f, content / 3.9f), 20f, 60f);
        // "Kedeltemperatur" er 14 tegn og fylder cirka 7,7 x skriftstoerrelsen.
        float labelSp = clampF(Math.min(tempSp * 0.42f, content / 7.7f), 11f, 14f);
        // Tilstanden maa ikke klippes: skriften skaleres efter teksten laengde,
        // og kan derfor blive mindre end de andre linjer, men aldrig under 10 sp.
        float stateFit = content / (Math.max(1, stateChars) * 0.55f);
        float stateSp = clampF(Math.min(tempSp * 0.36f, stateFit), 10f, 13f);
        float updatedSp = clampF(tempSp * 0.32f, 10f, 12f);

        views.setTextViewTextSize(R.id.widget_temp, TypedValue.COMPLEX_UNIT_SP, tempSp);
        views.setTextViewTextSize(R.id.widget_label, TypedValue.COMPLEX_UNIT_SP, labelSp);
        views.setTextViewTextSize(R.id.widget_state, TypedValue.COMPLEX_UNIT_SP, stateSp);
        views.setTextViewTextSize(R.id.widget_updated, TypedValue.COMPLEX_UNIT_SP, updatedSp);
    }

    /**
     * Fyrets tilstandstekster kan vaere lange (fx "Stoppet - temperaturen er
     * opnaaet"). Widgetten har kun én linje, saa den korte form bruges.
     */
    private static String shortState(String state) {
        if (state == null) {
            return "";
        }
        if (state.startsWith("Drift, varmt vand")) {
            return "Varmt vand";
        }
        int dash = state.indexOf(" – ");
        return dash > 0 ? state.substring(0, dash) : state;
    }

    private static String shortError(String error) {
        if (error == null || error.isEmpty()) {
            return "";
        }
        if (error.startsWith("Ingen forbindelse")) {
            return "Offline";
        }
        if (error.startsWith("Sæt StokerCloud")) {
            return "Sæt login op";
        }
        return error;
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
