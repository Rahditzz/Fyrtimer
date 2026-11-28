package dk.fyrtimer.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Trækker de felter ud af StokerClouds controllerdata som appen viser.
 * Felterne kan variere lidt mellem styringer, så der søges bredt og forsigtigt.
 */
final class Controller {

    private Controller() {
    }

    static JSONObject parse(String raw) {
        JSONObject out = new JSONObject();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        Object root;
        try {
            root = new JSONObject(raw);
        } catch (JSONException exc) {
            return out;
        }
        Map<String, String> byId = new HashMap<>();
        collect(root, byId);
        try {
            Boolean running = toBool(findKey(root, "running"));
            out.put("running", running == null ? JSONObject.NULL : running);
            out.put("state", stateText(root));
            putNumber(out, "boiler_temp", toNumber(byId.get("boilertemp")));
            Double wanted = toNumber(byId.get("-wantedboilertemp"));
            if (wanted == null) {
                wanted = toNumber(byId.get("wantedboilertemp"));
            }
            putNumber(out, "boiler_temp_wanted", wanted);
            putNumber(out, "dhw_temp", toNumber(byId.get("dhw")));
            putNumber(out, "dhw_temp_wanted", toNumber(byId.get("dhwwanted")));
            putNumber(out, "hopper", toNumber(byId.get("hoppercontent")));
            putNumber(out, "output_pct", toNumber(findKey(root, "outputpct")));
            putNumber(out, "output_kw", toNumber(findKey(root, "output")));
        } catch (JSONException ignored) {
            // Delvist resultat er stadig brugbart i UI'et.
        }
        return out;
    }

    private static void putNumber(JSONObject target, String key, Double value) throws JSONException {
        target.put(key, value == null ? JSONObject.NULL : value);
    }

    private static void collect(Object node, Map<String, String> byId) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            Object id = object.opt("id");
            if (id instanceof String && object.has("value")) {
                byId.putIfAbsent((String) id, clean(String.valueOf(object.opt("value"))));
            }
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                collect(object.opt(keys.next()), byId);
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                collect(array.opt(i), byId);
            }
        }
    }

    private static Object findKey(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (object.has(key)) {
                return object.opt(key);
            }
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                Object found = findKey(object.opt(keys.next()), key);
                if (found != null) {
                    return found;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                Object found = findKey(array.opt(i), key);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String stateText(Object root) {
        Object state = findKey(root, "state");
        if (state instanceof JSONObject) {
            JSONObject object = (JSONObject) state;
            Object value = object.opt("value");
            if (value == null) {
                value = object.opt("text");
            }
            state = value;
        }
        if (state == null || state == JSONObject.NULL) {
            return "";
        }
        return clean(String.valueOf(state)).replace("state_", "tilstand ").trim();
    }

    private static String clean(String value) {
        return value
                .replace("&deg;C", "\u00b0C")
                .replace("&deg;", "\u00b0")
                .replace("&nbsp;", " ")
                .trim();
    }

    private static Boolean toBool(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue() != 0;
        }
        if (value instanceof String) {
            String text = ((String) value).trim().toLowerCase();
            if (text.equals("1") || text.equals("true") || text.equals("on")
                    || text.equals("ja") || text.equals("running") || text.equals("drift")) {
                return Boolean.TRUE;
            }
            if (text.equals("0") || text.equals("false") || text.equals("off")
                    || text.equals("nej") || text.equals("stopped") || text.equals("stop")) {
                return Boolean.FALSE;
            }
        }
        return null;
    }

    private static Double toNumber(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value instanceof String) {
            String text = ((String) value)
                    .replace("\u00b0C", "")
                    .replace("%", "")
                    .replace(",", ".")
                    .replace("&deg;C", "")
                    .trim();
            int space = text.indexOf(' ');
            if (space > 0) {
                text = text.substring(0, space);
            }
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException exc) {
                return null;
            }
        }
        return null;
    }
}
