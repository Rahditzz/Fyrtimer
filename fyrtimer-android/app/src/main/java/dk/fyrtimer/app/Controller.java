package dk.fyrtimer.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Udtrækker de felter StokerCloud faktisk leverer i controllerdata2.php.
 *
 * Kilder (samme felter som NBE-integrationerne paa GitHub bruger):
 *   frontdata[id=boilertemp | -wantedboilertemp | dhw | dhwwanted | hoppercontent]
 *   miscdata.running, miscdata.output (kW), miscdata.outputpct (%)
 *   miscdata.state.value  -> "state_2", "state_5", "state_14" ...
 *   boilerdata[id=7] = roegtemperatur, boilerdata[id=12] = ilt
 *   hopperdata[id=3] = forbrug sidste 24 timer
 *   weatherdata[id=7] = udetemperatur
 *   leftoutput.output-2.val = pumpe
 *
 * Felterne kan variere mellem styringer, saa der faldes tilbage til en
 * dybdesoegning, hvis et id mangler.
 */
final class Controller {

    private Controller() {
    }

    static JSONObject parse(String raw) {
        JSONObject out = new JSONObject();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        JSONObject root;
        try {
            root = new JSONObject(raw);
        } catch (JSONException exc) {
            return out;
        }

        JSONObject misc = root.optJSONObject("miscdata");
        Map<String, String> front = byId(root.optJSONArray("frontdata"));
        Map<String, String> boiler = byId(root.optJSONArray("boilerdata"));
        Map<String, String> hopper = byId(root.optJSONArray("hopperdata"));
        Map<String, String> weather = byId(root.optJSONArray("weatherdata"));

        String code = stateCode(misc);
        try {
            out.put("running", bool(misc == null ? null : misc.opt("running")));
            out.put("state_code", code);
            out.put("state", stateLabel(code));
            putNumber(out, "boiler_temp", value(front, "boilertemp", root));
            putNumber(out, "boiler_temp_wanted", value(front, "-wantedboilertemp", root));
            putNumber(out, "dhw_temp", value(front, "dhw", root));
            putNumber(out, "dhw_temp_wanted", value(front, "dhwwanted", root));
            putNumber(out, "hopper", value(front, "hoppercontent", root));
            putNumber(out, "output_kw", number(misc == null ? null : misc.opt("output")));
            putNumber(out, "output_pct", number(misc == null ? null : misc.opt("outputpct")));
            putNumber(out, "flue_temp", number(boiler.get("7")));
            putNumber(out, "oxygen", number(boiler.get("12")));

            Double consumption = number(hopper.get("3"));
            if (consumption == null) {
                consumption = number(valueBySelection(root.optJSONArray("hopperdata"), "hopper2"));
            }
            putNumber(out, "hopper_consumption_24h", consumption);

            putNumber(out, "outdoor_temp", number(weather.get("7")));
            out.put("pump", pump(root));
        } catch (JSONException ignored) {
            // Delvist resultat er stadig brugbart i UI'et.
        }
        return out;
    }

    /** Oversætter de statuskoder appen kender. Ukendte koder vises raat. */
    static String stateLabel(String code) {
        if (code == null || code.isEmpty()) {
            return "";
        }
        switch (code) {
            case "state_2":
                return "Opt\u00e6nding";
            case "state_5":
                return "Drift";
            case "state_14":
                return "Slukket";
            default:
                return code;
        }
    }

    // -- udtraekning -------------------------------------------------------- //

    private static String stateCode(JSONObject misc) {
        if (misc == null) {
            return "";
        }
        JSONObject state = misc.optJSONObject("state");
        return state == null ? "" : state.optString("value", "");
    }

    private static Object pump(JSONObject root) {
        JSONObject left = root.optJSONObject("leftoutput");
        if (left != null) {
            JSONObject output = left.optJSONObject("output-2");
            if (output != null) {
                String value = output.optString("val", "");
                if (!value.isEmpty()) {
                    return value.toUpperCase();
                }
            }
        }
        return JSONObject.NULL;
    }

    private static Map<String, String> byId(JSONArray array) {
        Map<String, String> map = new HashMap<>();
        if (array == null) {
            return map;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String id = item.optString("id", "");
            if (!id.isEmpty()) {
                map.putIfAbsent(id, clean(item.optString("value", "")));
            }
        }
        return map;
    }

    private static String valueBySelection(JSONArray array, String selection) {
        if (array == null) {
            return null;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null && selection.equals(item.optString("selection", ""))) {
                return clean(item.optString("value", ""));
            }
        }
        return null;
    }

    /** Primaert opslag i en liste, ellers dybdesoegning efter samme id. */
    private static Double value(Map<String, String> map, String key, JSONObject root) {
        Double direct = number(map.get(key));
        return direct != null ? direct : number(deepFind(root, key));
    }

    private static Object deepFind(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (object.has(key)) {
                return object.opt(key);
            }
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                Object found = deepFind(object.opt(keys.next()), key);
                if (found != null) {
                    return found;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                Object found = deepFind(array.opt(i), key);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void putNumber(JSONObject target, String key, Double value) throws JSONException {
        target.put(key, value == null ? JSONObject.NULL : value);
    }

    private static String clean(String value) {
        return value
                .replace("&deg;C", "\u00b0C")
                .replace("&deg;", "\u00b0")
                .replace("&nbsp;", " ")
                .trim();
    }

    private static Object bool(Object value) {
        if (value instanceof Boolean) {
            return value;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue() != 0;
        }
        if (value instanceof String) {
            String text = ((String) value).trim().toLowerCase();
            if (text.equals("1") || text.equals("true") || text.equals("on")
                    || text.equals("yes") || text.equals("ja")) {
                return Boolean.TRUE;
            }
            if (text.equals("0") || text.equals("false") || text.equals("off")
                    || text.equals("no") || text.equals("nej")) {
                return Boolean.FALSE;
            }
        }
        return JSONObject.NULL;
    }

    private static Double number(Object value) {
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
