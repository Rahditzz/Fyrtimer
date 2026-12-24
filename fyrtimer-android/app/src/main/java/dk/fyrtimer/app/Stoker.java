package dk.fyrtimer.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static long tokenAt;

    /** Tokens genbruges i et stykke tid, saa der ikke logges ind ved hvert kald. */
    private static final long TOKEN_TTL = 20 * 60 * 1000L;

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
        tokenAt = System.currentTimeMillis();
        return fresh;
    }

    /** Glemmer det gemte token, fx naar loginoplysningerne er aendret. */
    static synchronized void forgetToken() {
        token = null;
        tokenUser = null;
        tokenAt = 0L;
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

    /**
     * Tvangskører den eksterne snegl i et antal sekunder, eller stopper den med
     * 0. Det er NBE's "Tvangskør Ekstern Snegl" (auger.forced_run under menuen
     * hopper), som fylder sneglen efter tom kørsel - det samme kald, som
     * StokerClouds egen "kør snegl"-knap bruger. Den interne doseringssnegl er
     * et andet felt. Kalderne klipper ved 900 sekunder (15 minutter).
     */
    static void forceAuger(String user, String password, int seconds) throws StokerException {
        setMenuValue("hopper", "auger.forced_run", String.valueOf(seconds), user, password);
    }

    /**
     * Finder feltet med sneglens ydelse pr. 6 minutter. Returnerer
     * {menu, navn, vaerdi} eller null, hvis fyret ikke melder feltet.
     */
    static String[] augerCapacity(String user, String password) throws StokerException {
        for (String menu : new String[]{"auger", "hopper"}) {
            JSONObject found = new JSONObject();
            StringBuilder debug = new StringBuilder();
            fetchInto("getmenudata.php", menu, user, password, found, debug);
            String key = "auger.auger_capacity";
            if (found.has(key)) {
                return new String[]{menu, key, found.optString(key, "")};
            }
            String local = menu + ".auger_capacity";
            if (found.has(local)) {
                return new String[]{menu, local, found.optString(local, "")};
            }
        }
        return null;
    }

    /** Skriver sneglens ydelse. Returnerer false, hvis fyret ikke har feltet. */
    static boolean setAugerCapacity(String user, String password, String grams)
            throws StokerException {
        String[] found = augerCapacity(user, password);
        if (found == null) {
            return false;
        }
        setMenuValue(found[0], found[1], grams, user, password);
        return true;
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
            "boiler", "hot_water", "hopper", "pump", "sun", "setup", "advanced", "regulation",
            "blower", "air"
    };

    /**
     * Henter alle menuer samtidig og leverer baade vaerdierne, feltlisten og et
     * uddrag af de svar der ikke gav noget, saa en manglende vaerdi kan
     * forklares i UI'et. Felterne gemmes baade som "menu.navn" (fx
     * "boiler.diff_under") og som bart navn ("diff_under"), fordi svaret kan
     * vaere baade XML-agtigt (@attributes) og en flad noegle/vaerdi-liste.
     */
    static JSONObject menuReport(String user, String password) {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        Map<String, Future<JSONObject>> jobs = new LinkedHashMap<>();
        try {
            for (final String menu : SETTING_MENUS) {
                jobs.put(menu, pool.submit(() -> {
                    JSONObject found = new JSONObject();
                    StringBuilder debug = new StringBuilder();
                    // To uafhaengige kilder: vaerdilisten og selve menu-definitionen.
                    fetchInto("getmenudata.php", menu, user, password, found, debug);
                    if (found.length() == 0) {
                        fetchInto("getusermenu.php", menu, user, password, found, debug);
                    }
                    if (found.length() == 0) {
                        found.put("__debug",
                                debug.length() == 0 ? "tomt svar" : debug.toString());
                    }
                    return found;
                }));
            }

            JSONObject values = new JSONObject();
            JSONObject debug = new JSONObject();
            // Feltlisten bygges af fyrets egne svar, saa UI'et ogsaa kan vise
            // indstillinger appen ikke kender paa forhaand.
            JSONArray fields = new JSONArray();
            java.util.Set<String> fieldKeys = new java.util.HashSet<>();
            for (Map.Entry<String, Future<JSONObject>> entry : jobs.entrySet()) {
                JSONObject found;
                try {
                    found = entry.getValue().get(20, TimeUnit.SECONDS);
                } catch (Exception exc) {
                    debug.put(entry.getKey(), "INTET SVAR: " + exc.getClass().getSimpleName());
                    continue;
                }
                if (found.has("__debug")) {
                    debug.put(entry.getKey(), found.optString("__debug", ""));
                }
                java.util.Iterator<String> keys = found.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if ("__debug".equals(key)) {
                        continue;
                    }
                    if (key.startsWith(entry.getKey() + ".") && fieldKeys.add(key)) {
                        JSONObject field = new JSONObject();
                        field.put("menu", entry.getKey());
                        field.put("key", key);
                        fields.put(field);
                    }
                    if (!values.has(key)) {
                        values.put(key, found.opt(key));
                    }
                }
            }

            JSONObject out = new JSONObject();
            out.put("values", values);
            out.put("debug", debug);
            out.put("fields", fields);
            return out;
        } catch (JSONException ignored) {
            return new JSONObject();
        } finally {
            pool.shutdownNow();
        }
    }

    private static void fetchInto(String path, String menu, String user, String password,
                                  JSONObject out, StringBuilder debug) {
        try {
            String body = request(path, "menu=" + enc(menu), user, password);
            int before = out.length();
            parseInto(body, menu, out);
            if (out.length() == before) {
                if (debug.length() > 0) {
                    debug.append(" | ");
                }
                debug.append(path).append(": ").append(snippet(body));
            }
        } catch (StokerException exc) {
            if (debug.length() > 0) {
                debug.append(" | ");
            }
            debug.append(path).append(": FEJL ").append(exc.getMessage());
        }
    }

    /**
     * Saetter differens under tilbage til den oprindelige vaerdi og bekraefter
     * ved at laese den igen, saa tving-tilstanden ikke kan efterlade en forkert
     * indstilling paa fyret.
     */
    static boolean restoreDiffUnder(String user, String password, String original)
            throws StokerException {
        if (original == null || original.isEmpty()) {
            return false;
        }
        // Skrivningen er det vigtige; hvis den afvises, maa den proeves igen senere.
        setMenuValue("boiler.diff_under", original, user, password);
        // Bekraeftelsen er ekstra kontrol og maa ikke blokere afslutningen.
        for (int read = 0; read < 3; read++) {
            String after = settingValue("boiler", "boiler.diff_under", user, password);
            if (sameValue(after, original)) {
                return true;
            }
            sleep(400);
        }
        return false;
    }

    private static boolean sameValue(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        try {
            double a = Double.parseDouble(left.trim().replace(',', '.'));
            double b = Double.parseDouble(right.trim().replace(',', '.'));
            return Math.abs(a - b) < 0.001;
        } catch (NumberFormatException exc) {
            return left.trim().equalsIgnoreCase(right.trim());
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exc) {
            Thread.currentThread().interrupt();
        }
    }

    /** Laeser en enkelt indstilling fra fyrets menu, fx "boiler.diff_under". */
    static String settingValue(String menu, String name, String user, String password)
            throws StokerException {
        JSONObject out = new JSONObject();
        parseInto(request("getmenudata.php", "menu=" + enc(menu), user, password), menu, out);
        if (!out.has(name)) {
            parseInto(request("getusermenu.php", "menu=" + enc(menu), user, password), menu, out);
        }
        String value = out.optString(name, "");
        if (value.isEmpty()) {
            int dot = name.lastIndexOf('.');
            if (dot > 0 && dot < name.length() - 1) {
                value = out.optString(name.substring(dot + 1), "");
            }
        }
        return value;
    }

    /**
     * Controllerdata indeholder ogsaa indstillinger, bl.a. i miscdata under
     * deres fulde navn (fx "hopper.distance_max"). De bruges som fallback,
     * fordi de altid kommer med sammen med driftsdataene.
     */
    static void addControllerSettings(JSONObject data, JSONObject out) {
        if (data == null) {
            return;
        }
        collectDottedKeys(data, out);
        collectFrontValues(data, out);
    }

    private static void collectDottedKeys(Object node, JSONObject out) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object child = object.opt(key);
                if (key.indexOf('.') > 0 && !(child instanceof JSONObject) && !(child instanceof JSONArray)) {
                    String value = scalar(child);
                    if (!value.isEmpty()) {
                        remember(out, key, value);
                        int dot = key.indexOf('.');
                        if (dot < key.length() - 1) {
                            remember(out, key.substring(dot + 1), value);
                        }
                    }
                } else {
                    collectDottedKeys(child, out);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                collectDottedKeys(array.opt(i), out);
            }
        }
    }

    private static void collectFrontValues(JSONObject data, JSONObject out) {
        JSONArray front = data.optJSONArray("frontdata");
        if (front == null) {
            return;
        }
        for (int i = 0; i < front.length(); i++) {
            JSONObject item = front.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String id = item.optString("id", "");
            String value = scalar(item.opt("value"));
            if (value.isEmpty()) {
                continue;
            }
            if ("-wantedboilertemp".equals(id)) {
                remember(out, "boiler.temp", value);
            } else if ("dhwwanted".equals(id)) {
                remember(out, "hot_water.temp", value);
            } else if ("hoppercontent".equals(id)) {
                remember(out, "hopper.content", value);
            }
        }
    }

    private static String snippet(String body) {
        String text = body == null ? "" : body.trim().replaceAll("\\s+", " ");
        return text.length() > 220 ? text.substring(0, 220) + " …" : text;
    }

    /** Svarede StokerCloud XML hjaelper denne, ellers gaar den gennem JSON. */
    private static void parseInto(String body, String menu, JSONObject out) {
        String text = body == null ? "" : body.trim();
        if (text.isEmpty()) {
            return;
        }
        if (text.startsWith("<")) {
            parseXmlFields(text, menu, out);
            return;
        }
        try {
            collectFields(new JSONObject(text), menu, out);
        } catch (JSONException ignored) {
            parseXmlFields(text, menu, out);
        }
    }

    private static void parseXmlFields(String text, String menu, JSONObject out) {
        Matcher tag = Pattern.compile("<[A-Za-z][^>]*>").matcher(text);
        while (tag.find()) {
            String element = tag.group();
            String name = attribute(element, "name");
            String value = attribute(element, "value");
            if (name != null && value != null) {
                rememberField(out, menu, name, value);
            }
        }
    }

    private static String attribute(String element, String key) {
        Matcher matcher = Pattern.compile("\\b" + key + "\\s*=\\s*\"([^\"]*)\"").matcher(element);
        return matcher.find() ? matcher.group(1).trim() : null;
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
                    // StokerClouds eget svar har et objekt pr. felt:
                    // {"boiler.diff_under": {"val": "25", "min": "0", "max": "40"}}
                    // og laeses i deres kode som boilerValue["boiler.diff_under"].val.
                    if (child instanceof JSONObject) {
                        JSONObject nested = (JSONObject) child;
                        String inner = scalar(nested.opt("val"));
                        if (inner.isEmpty()) {
                            inner = scalar(nested.opt("value"));
                        }
                        if (!inner.isEmpty()) {
                            rememberField(out, menu, key, inner);
                        }
                    }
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

    /**
     * StokerClouds egne grafdata, samme kald som deres web-app bruger.
     * Svaret er en liste af serier:
     * [{"chartidx":0,"label":"...","srt":1,"data":[[tid,vaerdi],...]}, ...]
     * hvor tiden er i millisekunder.
     */
    static JSONObject chartSeries(String user, String password, int hours) throws StokerException {
        String body = requestText("getchartv2.php", "hours=" + enc(String.valueOf(hours)),
                user, password);
        JSONObject out = new JSONObject();
        JSONArray series = new JSONArray();
        try {
            JSONArray rows = new JSONArray(body);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                JSONArray points = row.optJSONArray("data");
                if (points == null || points.length() == 0) {
                    continue;
                }
                JSONArray scaled = new JSONArray();
                for (int p = 0; p < points.length(); p++) {
                    JSONArray point = points.optJSONArray(p);
                    if (point == null || point.length() < 2) {
                        continue;
                    }
                    double x = point.optDouble(0, Double.NaN);
                    double y = point.optDouble(1, Double.NaN);
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }
                    JSONArray pair = new JSONArray();
                    // Tiden kan komme i millisekunder - UI'et regner i sekunder.
                    pair.put(Math.round(x > 1.0e10 ? x / 1000.0 : x));
                    pair.put(y);
                    scaled.put(pair);
                }
                if (scaled.length() == 0) {
                    continue;
                }
                String label = row.optString("label", "");
                JSONObject item = new JSONObject();
                item.put("label", label.isEmpty()
                        ? "Kurve " + (row.optInt("chartidx", 0) + 1) : label);
                item.put("sort", row.optInt("srt", i));
                item.put("points", scaled);
                series.put(item);
            }
        } catch (JSONException ignored) {
            // Uventet svar giver bare en tom liste.
        }
        try {
            out.put("ok", true);
            out.put("series", series);
            out.put("raw", body.length() > 2000 ? body.substring(0, 2000) + " …" : body);
        } catch (JSONException ignored) {
            // Selve serierne er allerede lagt ind.
        }
        return out;
    }

    /** Som request(), men svaret maa vaere en liste og ikke kun et JSON-objekt. */
    private static String requestText(String path, String query, String user, String password)
            throws StokerException {
        String last = "Kaldet blev afvist af StokerCloud";
        for (int attempt = 0; attempt < 2; attempt++) {
            String current = ensureToken(user, password);
            String body = get(path, query + "&token=" + enc(current));
            String text = body == null ? "" : body.trim();
            if (text.startsWith("{") && text.contains("\"status\"") && text.contains("error")) {
                String message = "";
                try {
                    message = new JSONObject(text).optString("message", "");
                } catch (JSONException ignored) {
                    // Uden svar-objekt bruges standardteksten.
                }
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

    /** Som requestText(), men svaret skal vaere et JSON-objekt og ikke en liste. */
    private static String request(String path, String query, String user, String password) throws StokerException {
        String body = requestText(path, query, user, password);
        parse(body);
        return body;
    }

    private static synchronized String ensureToken(String user, String password) throws StokerException {
        String name = user == null ? "" : user.trim();
        boolean expired = System.currentTimeMillis() - tokenAt > TOKEN_TTL;
        if (token == null || !name.equals(tokenUser) || expired) {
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
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(10000);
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
