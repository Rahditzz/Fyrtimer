package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Vejr og vind fra DMI's åbne data - uden nøgle og uden konto.
 *
 * Den aktuelle ude-temperatur og vind hentes fra den nærmeste
 * observationsstation, og DMI's timeprognose for de næste døgn bruges til at
 * regne frem til, hvornår brændefyret er brændt ud. Svaret gemmes i en halv
 * time ad gangen, så appen ikke spørger DMI oftere end nødvendigt.
 *
 * Felterne i det gemte svar:
 *   at     - hvornår vejret blev hentet (ms)
 *   out    - udetemperatur (°C)
 *   wind   - vindhastighed (m/s)
 *   station- den målestation temperaturen kom fra
 *   fc     - prognose som [[tid, °C, m/s], ...] time for time
 */
final class Weather {

    private static final String OBS =
            "https://opendataapi.dmi.dk/v2/metObs/collections/observation/items";
    private static final String FORECAST =
            "https://opendataapi.dmi.dk/v1/forecastedr/collections/harmonie_dini_sf/position";

    /** Vejret hentes højst hvert halve time. */
    private static final long TTL = 30 * 60 * 1000L;

    private Weather() {
    }

    /**
     * Det gemte vejr, eller null hvis positionen mangler. Med allowNetwork
     * hentes friske tal fra DMI, når de gemte er ældre end en halv time.
     */
    static JSONObject get(Context context, boolean allowNetwork) {
        JSONObject cached = cached(context);
        if (cached != null && !stale(cached)) {
            return cached;
        }
        if (!allowNetwork) {
            return cached;
        }
        JSONObject fresh = fetch(context);
        if (fresh != null) {
            TimerStore.setWoodWeather(context, fresh.toString());
            return fresh;
        }
        return cached;
    }

    private static boolean stale(JSONObject weather) {
        return System.currentTimeMillis() - weather.optLong("at", 0L) >= TTL;
    }

    private static JSONObject cached(Context context) {
        String raw = TimerStore.woodWeather(context);
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(raw);
        } catch (JSONException exc) {
            return null;
        }
    }

    /**
     * Vejret som kort tekst til minutlinjen i loggen (6.07): udetemperatur,
     * vind, station, hvor mange minutter siden det blev hentet, og hvor mange
     * timer prognosen daekker. Vejret hentes fortsat hoejst hvert halve time;
     * det er det samme svar, der skrives hvert minut.
     */
    static String forLog(Context context) {
        try {
            JSONObject weather = cached(context);
            if (weather == null) {
                return "vejr=-";
            }
            JSONArray forecast = weather.optJSONArray("fc");
            return "ude=" + number(weather.optDouble("out", Double.NaN))
                    + ";vind=" + number(weather.optDouble("wind", Double.NaN))
                    + ";station=" + weather.optString("station", "?")
                    + ";vejr=" + Math.max(0L,
                            (System.currentTimeMillis() - weather.optLong("at", 0L))
                                    / 60000L) + "min"
                    + ";prog=" + (forecast == null ? 0 : forecast.length()) + "t";
        } catch (Exception exc) {
            return "vejr=?";
        }
    }

    /** Et tal med ét ciffer, eller "?" naar det mangler. */
    private static String number(double value) {
        return Double.isNaN(value) ? "?" : String.format(Locale.US, "%.1f", value);
    }

    private static JSONObject fetch(Context context) {
        double latitude = TimerStore.woodLatitude(context);
        double longitude = TimerStore.woodLongitude(context);
        if (Double.isNaN(latitude) || Double.isNaN(longitude)) {
            return null;
        }
        try {
            JSONObject temperature = nearest("temp_dry", latitude, longitude);
            if (temperature == null) {
                return null;
            }
            JSONObject wind = nearest("wind_speed", latitude, longitude);
            JSONObject out = new JSONObject();
            out.put("at", System.currentTimeMillis());
            out.put("out", temperature.optDouble("value", Double.NaN));
            out.put("wind", wind == null ? JSONObject.NULL : wind.optDouble("value", Double.NaN));
            out.put("station", temperature.optString("station", ""));
            JSONArray forecast = forecast(latitude, longitude);
            if (forecast != null && forecast.length() > 0) {
                out.put("fc", forecast);
            }
            return out;
        } catch (Exception exc) {
            // Uden svar fra DMI regnes der videre på den målte hældning alene.
            return null;
        }
    }

    /**
     * Den nærmeste station der lige nu melder den ønskede måling. Stationerne
     * ligger med få kilometers afstand i hele Danmark, så en boks på godt en
     * breddegrad rundt om positionen er nok.
     */
    private static JSONObject nearest(String parameterId, double latitude, double longitude)
            throws IOException, JSONException {
        String url = OBS + "?parameterId=" + parameterId
                + "&period=latest-10-minutes&limit=200&sortorder=observed,DESC"
                + "&bbox=" + bbox(latitude, longitude);
        JSONObject root = new JSONObject(text(url));
        JSONArray features = root.optJSONArray("features");
        if (features == null) {
            return null;
        }
        JSONObject best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < features.length(); i++) {
            JSONObject feature = features.optJSONObject(i);
            if (feature == null) {
                continue;
            }
            JSONObject properties = feature.optJSONObject("properties");
            if (properties == null || properties.isNull("value")) {
                continue;
            }
            double value = properties.optDouble("value", Double.NaN);
            if (Double.isNaN(value)) {
                continue;
            }
            double distance = distance(latitude, longitude, feature);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = new JSONObject();
                best.put("value", value);
                best.put("station", properties.optString("stationId", ""));
                best.put("distance", Math.round(bestDistance * 10.0) / 10.0);
            }
        }
        return best;
    }

    /** Afstand i kilometer, så den station der ligner fyrets vejr bruges. */
    private static double distance(double latitude, double longitude, JSONObject feature) {
        JSONObject geometry = feature.optJSONObject("geometry");
        JSONArray coordinates = geometry == null ? null : geometry.optJSONArray("coordinates");
        if (coordinates == null || coordinates.length() < 2) {
            return Double.MAX_VALUE;
        }
        double lat = coordinates.optDouble(1, Double.NaN);
        double lon = coordinates.optDouble(0, Double.NaN);
        if (Double.isNaN(lat) || Double.isNaN(lon)) {
            return Double.MAX_VALUE;
        }
        double north = (lat - latitude) * 111.0;
        double east = (lon - longitude) * 111.0 * Math.cos(Math.toRadians(latitude));
        return Math.hypot(north, east);
    }

    private static String bbox(double latitude, double longitude) {
        double d = 0.6;
        return String.format(Locale.US, "%.3f,%.3f,%.3f,%.3f",
                longitude - d, Math.max(-90.0, latitude - d),
                longitude + d, Math.min(90.0, latitude + d));
    }

    /** Timeprognose som [[tid, °C, m/s], ...] fra DMI's HARMONIE-model. */
    private static JSONArray forecast(double latitude, double longitude) {
        try {
            String url = FORECAST + "?coords=POINT(" + longitude + "%20" + latitude + ")"
                    + "&parameter-name=temperature-2m,wind-speed-10m&crs=crs84&f=CoverageJSON";
            JSONObject root = new JSONObject(text(url));
            JSONArray times = root.getJSONObject("domain").getJSONObject("axes")
                    .getJSONObject("t").getJSONArray("values");
            JSONObject ranges = root.getJSONObject("ranges");
            JSONArray temperatures = ranges.getJSONObject("temperature-2m").getJSONArray("values");
            JSONArray winds = ranges.getJSONObject("wind-speed-10m").getJSONArray("values");
            JSONArray out = new JSONArray();
            long from = System.currentTimeMillis() - 3600 * 1000L;
            for (int i = 0; i < times.length()
                    && i < temperatures.length() && i < winds.length(); i++) {
                long at = epoch(times.optString(i, ""));
                double kelvin = temperatures.optDouble(i, Double.NaN);
                double wind = winds.optDouble(i, Double.NaN);
                if (at <= 0L || at < from || Double.isNaN(kelvin) || Double.isNaN(wind)) {
                    continue;
                }
                JSONArray point = new JSONArray();
                point.put(at / 1000L);
                // DMI giver temperaturen i Kelvin.
                point.put(kelvin - 273.15);
                point.put(wind);
                out.put(point);
            }
            return out;
        } catch (Exception exc) {
            return null;
        }
    }

    private static long epoch(String text) {
        if (text == null || text.isEmpty()) {
            return 0L;
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        try {
            Date date = format.parse(text);
            return date == null ? 0L : date.getTime();
        } catch (ParseException exc) {
            return 0L;
        }
    }

    private static String text(String address) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("User-Agent",
                    "Fyrtimer/" + BuildConfig.APP_VERSION + " (Android)");
            InputStream stream = connection.getResponseCode() >= 400
                    ? connection.getErrorStream() : connection.getInputStream();
            if (stream == null) {
                throw new IOException("Tomt svar fra DMI");
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            try (InputStream in = stream) {
                while ((read = in.read(chunk)) != -1) {
                    buffer.write(chunk, 0, read);
                }
            }
            return buffer.toString(StandardCharsets.UTF_8.name());
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}
