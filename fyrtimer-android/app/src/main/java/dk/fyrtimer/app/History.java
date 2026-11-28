package dk.fyrtimer.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Gemmer et maalepunkt hvert baggrundstjek, saa forbruget kan vises som graf. */
final class History {

    private static final String DB = "fyrtimer-history.db";
    private static final String TABLE = "samples";
    private static final long KEEP_MILLIS = 14L * 24 * 60 * 60 * 1000L;

    private History() {
    }

    private static SQLiteDatabase open(Context context) {
        SQLiteDatabase db = context.openOrCreateDatabase(DB, Context.MODE_PRIVATE, null);
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE
                + " (ts INTEGER PRIMARY KEY, temp REAL, wanted REAL, running INTEGER, state TEXT)");
        return db;
    }

    static void add(Context context, JSONObject controller) {
        if (controller == null) {
            return;
        }
        try (SQLiteDatabase db = open(context)) {
            ContentValues values = new ContentValues();
            values.put("ts", System.currentTimeMillis());
            Double temp = number(controller, "boiler_temp");
            if (temp == null) {
                values.putNull("temp");
            } else {
                values.put("temp", temp);
            }
            Double wanted = number(controller, "boiler_temp_wanted");
            if (wanted == null) {
                values.putNull("wanted");
            } else {
                values.put("wanted", wanted);
            }
            values.put("running", controller.optBoolean("running", false) ? 1 : 0);
            values.put("state", controller.optString("state", ""));
            db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE);
            long cutoff = System.currentTimeMillis() - KEEP_MILLIS;
            db.delete(TABLE, "ts < ?", new String[]{String.valueOf(cutoff)});
        } catch (Exception ignored) {
            // Historikken er kosmetisk og maa ikke blokere overvaagningen.
        }
    }

    /** Maalepunkter og noegletal for de sidste timer, klar til grafen i UI'et. */
    static JSONObject series(Context context, int hours) {
        long from = System.currentTimeMillis() - hours * 3600_000L;
        JSONArray samples = new JSONArray();
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        double sum = 0;
        int count = 0;
        int running = 0;
        try (SQLiteDatabase db = open(context);
             Cursor cursor = db.query(TABLE, new String[]{"ts", "temp", "running"},
                     "ts >= ?", new String[]{String.valueOf(from)},
                     null, null, "ts ASC")) {
            while (cursor.moveToNext()) {
                long ts = cursor.getLong(0);
                boolean hasTemp = !cursor.isNull(1);
                boolean isRunning = cursor.getInt(2) == 1;
                JSONArray row = new JSONArray();
                row.put(ts / 1000L);
                row.put(hasTemp ? (Object) cursor.getDouble(1) : JSONObject.NULL);
                samples.put(row);
                if (hasTemp) {
                    double temp = cursor.getDouble(1);
                    min = Math.min(min, temp);
                    max = Math.max(max, temp);
                    sum += temp;
                    count++;
                }
                if (isRunning) {
                    running++;
                }
            }
        } catch (Exception ignored) {
            // Tom liste er et gyldigt svar.
        }

        JSONObject out = new JSONObject();
        JSONObject stats = new JSONObject();
        try {
            out.put("ok", true);
            out.put("samples", samples);
            stats.put("count", count);
            stats.put("min", count > 0 ? min : JSONObject.NULL);
            stats.put("max", count > 0 ? max : JSONObject.NULL);
            stats.put("avg", count > 0 ? sum / count : JSONObject.NULL);
            stats.put("running_pct", samples.length() > 0
                    ? Math.round(100f * running / samples.length()) : 0);
            out.put("stats", stats);
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        return out;
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
