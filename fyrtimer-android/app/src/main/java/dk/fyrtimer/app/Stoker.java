package dk.fyrtimer.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Tynd klient til StokerClouds (uofficielle) web-API.
 *
 * GET  login.php?user=..&password=..   -> {"token": "..."}
 * GET  controllerdata2.php?token=..    -> controllerdata (JSON)
 * POST updatevalue.php?name=misc.start&token=..  (body: value=1)
 * POST updatevalue.php?name=misc.stop&token=..
 */
final class Stoker {

    private static final String BASE = "https://stokercloud.dk/v2/dataout2/";

    /**
     * Hvilke skaermdele controllerdata2.php skal returnere. Uden den kommer
     * kun et lille standardudsnit med, og saa mangler fx roegtemperatur og ilt.
     */
    private static final String SCREEN =
            "b1,3,b2,5,b3,4,b4,6,b5,12,b6,14,b7,15,b8,16,b9,9,b10,0,"
            + "d1,3,d2,4,d3,0,d4,0,d5,0,d6,0,d7,0,d8,0,d9,0,d10,0,"
            + "h1,2,h2,3,h3,4,h4,7,h5,8,h6,0,h7,0,h8,0,h9,0,h10,0,"
            + "w1,2,w2,3,w3,9,w4,7,w5,4";

    private static String token;
    private static String tokenUser;

    static final class StokerException extends Exception {
        StokerException(String message) {
            super(message);
        }
    }

    private Stoker() {
    }

    static String login(String user, String password) throws StokerException {
        String name = user == null ? "" : user.trim();
        if (name.isEmpty()) {
            throw new StokerException("StokerCloud-brugernavn mangler i indstillingerne");
        }
        StringBuilder query = new StringBuilder("user=").append(enc(name));
        if (password != null && !password.isEmpty()) {
            query.append("&password=").append(enc(password));
        }
        JSONObject data = parse(get("login.php", query.toString()));
        String fresh = data == null ? null : data.optString("token", "");
        if (fresh == null || fresh.isEmpty()) {
            String message = data == null ? "" : data.optString("message", "");
            throw new StokerException(message.isEmpty() ? "Login afvist af StokerCloud" : message);
        }
        token = fresh;
        tokenUser = name;
        return fresh;
    }

    static String controllerData(String user, String password) throws StokerException {
        String body = call("controllerdata2.php", user, password);
        JSONObject data = parse(body);
        if (data != null && "error".equals(data.optString("status"))) {
            String message = data.optString("message", "fejl fra StokerCloud");
            if (message.toLowerCase().contains("token")) {
                token = null;
                body = call("controllerdata2.php", user, password);
                data = parse(body);
                if (data != null && "error".equals(data.optString("status"))) {
                    throw new StokerException(data.optString("message", "fejl fra StokerCloud"));
                }
            } else {
                throw new StokerException(message);
            }
        }
        return body;
    }

    static void start(String user, String password) throws StokerException {
        setValue("misc.start", "1", user, password);
    }

    static void stop(String user, String password) throws StokerException {
        setValue("misc.stop", "1", user, password);
    }

    /** Sender en kommando som misc.start / misc.stop. */
    static void setValue(String name, String value, String user, String password) throws StokerException {
        write("name=" + enc(name), name, value, user, password);
    }

    /**
     * Sender en menu-baseret indstilling, fx "boiler.temp". StokerCloud forventer
     * baade menu og name i query'en for de indstillinger der ligger under en menu.
     */
    static void setMenuValue(String menu, String value, String user, String password) throws StokerException {
        setMenuValue(menu, menu, value, user, password);
    }

    /** Som ovenfor, men hvor menu og name ikke er ens. */
    static void setMenuValue(String menu, String name, String value,
                             String user, String password) throws StokerException {
        write("menu=" + enc(menu) + "&name=" + enc(name), menu + "/" + name, value, user, password);
    }

    private static void write(String queryPart, String label, String value,
                              String user, String password) throws StokerException {
        String last = label + " blev afvist af StokerCloud";
        for (int attempt = 0; attempt < 2; attempt++) {
            String current = ensureToken(user, password);
            String body = post("updatevalue.php",
                    queryPart + "&token=" + enc(current),
                    "value=" + enc(value));
            JSONObject data = parse(body);
            if (data != null && "error".equals(data.optString("status"))) {
                String message = data.optString("message", "");
                last = message.isEmpty() ? last : message;
                if (message.toLowerCase().contains("token") && attempt == 0) {
                    token = null;
                    continue;
                }
                throw new StokerException(last);
            }
            return;
        }
        throw new StokerException(last);
    }

    /** Menuerne StokerClouds egen app henter indstillinger fra. */
    private static final String[] SETTING_MENUS = {
            "boiler", "hot_water", "hopper", "pump", "sun", "setup", "advanced", "regulation"
    };

    /**
     * Henter fyrets egne menuvaerdier via getmenudata.php, sa UI'et kan vise
     * hvad styringen allerede staar paa. Felterne gemmes baade som "menu.navn"
     * (fx "boiler.diff_under") og som bart navn ("diff_under"), fordi svaret
     * kan vaere baade XML-agtigt (@attributes) og en flad noegle/vaerdi-liste.
     * En enkelt utilgaengelig menu springes over.
     */
    static JSONObject menuValues(String user, String password) throws StokerException {
        JSONObject out = new JSONObject();
        StokerException last = null;
        for (String menu : SETTING_MENUS) {
            try {
                collectFields(parse(request("getmenudata.php", "menu=" + enc(menu), user, password)),
                        menu, out);
            } catch (StokerException exc) {
                last = exc;
            }
        }
        if (out.length() == 0 && last != null) {
            throw last;
        }
        return out;
    }

    /** Raasvar pr. menu, sa en vaerdi der ikke dukker op kan undersoeges. */
    static JSONObject menuDump(String user, String password) {
        JSONObject out = new JSONObject();
        for (String menu : SETTING_MENUS) {
            String text;
            try {
                String body = request("getmenudata.php", "menu=" + enc(menu), user, password);
                text = body.length() > 1500 ? body.substring(0, 1500) + " …" : body;
            } catch (StokerException exc) {
                text = "FEJL: " + exc.getMessage();
            }
            try {
                out.put(menu, text);
            } catch (JSONException ignored) {
                // Kan ikke ske med disse typer.
            }
        }
        return out;
    }

    private static void collectFields(Object node, String menu, JSONObject out) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject attrs = object.optJSONObject("@attributes");
            if (attrs != null) {
                rememberField(out, menu, attrs.optString("name", ""), attrs.opt("value"));
            }
            // Nogle svar lægger name/value direkte paa feltet i stedet for i @attributes.
            rememberField(out, menu, object.optString("name", ""), object.opt("value"));

            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object child = object.opt(key);
                String value = scalar(child);
                if (!value.isEmpty()) {
                    // Fladt svar: {"diff_under":"25"} eller {"boiler.diff_under":"25"}.
                    rememberField(out, menu, key, value);
                } else {
                    collectFields(child, menu, out);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                collectFields(array.opt(i), menu, out);
            }
        }
    }

    private static void rememberField(JSONObject out, String menu, String name, Object rawValue) {
        String key = name == null ? "" : name.trim();
        String value = scalar(rawValue);
        if (key.isEmpty() || value.isEmpty()) {
            return;
        }
        remember(out, menu + "." + key, value);
        remember(out, key, value);
        int dot = key.lastIndexOf('.');
        if (dot > 0 && dot < key.length() - 1) {
            remember(out, key.substring(dot + 1), value);
        }
    }

    private static String scalar(Object raw) {
        if (raw == null || raw == JSONObject.NULL) {
            return "";
        }
        if (raw instanceof String || raw instanceof Number || raw instanceof Boolean) {
            return String.valueOf(raw).trim();
        }
        return "";
    }

    private static void remember(JSONObject out, String key, String value) {
        if (key.isEmpty() || out.has(key)) {
            return;
        }
        try {
            out.put(key, value);
        } catch (JSONException ignored) {
            // Tom noegle - springes over.
        }
    }

    private static String call(String path, String user, String password) throws StokerException {
        return request(path, "screen=" + enc(SCREEN), user, password);
    }

    private static String request(String path, String query, String user, String password) throws StokerException {
        String last = "Kaldet blev afvist af StokerCloud";
        for (int attempt = 0; attempt < 2; attempt++) {
            String current = ensureToken(user, password);
            String body = get(path, query + "&token=" + enc(current));
            JSONObject data = parse(body);
            if (data != null && "error".equals(data.optString("status"))) {
                String message = data.optString("message", "");
                last = message.isEmpty() ? last : message;
                if (message.toLowerCase().contains("token") && attempt == 0) {
                    token = null;
                    continue;
                }
                throw new StokerException(last);
            }
            return body;
        }
        throw new StokerException(last);
    }

    private static String ensureToken(String user, String password) throws StokerException {
        String name = user == null ? "" : user.trim();
        if (token == null || !name.equals(tokenUser)) {
            login(name, password);
        }
        return token;
    }

    private static JSONObject parse(String body) throws StokerException {
        if (body == null || body.isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(body);
        } catch (JSONException exc) {
            throw new StokerException("Uventet svar fra StokerCloud: "
                    + body.substring(0, Math.min(body.length(), 120)));
        }
    }

    private static String get(String path, String query) throws StokerException {
        return exec(path + "?" + query, null);
    }

    private static String post(String path, String query, String form) throws StokerException {
        return exec(path + "?" + query, form);
    }

    private static String exec(String tail, String form) throws StokerException {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(BASE + tail);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent", "Fyrtimer/2.0 (Android)");
            if (form != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                byte[] payload = form.getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(payload);
                }
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String body = stream == null ? "" : readAll(stream);
            if (code >= 400) {
                throw new StokerException("StokerCloud svarede HTTP " + code);
            }
            return body.trim();
        } catch (IOException exc) {
            String detail = exc.getMessage() == null ? exc.getClass().getSimpleName() : exc.getMessage();
            throw new StokerException("Kan ikke nå StokerCloud: " + detail);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readAll(InputStream stream) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        try (InputStream in = stream) {
            while ((read = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
        }
        return buffer.toString("UTF-8");
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (IOException exc) {
            return "";
        }
    }
}
