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
 * Statuskoderne er de samme som NBE-integrationerne bruger
 * (MichaelOE/homeassistant-stokercloud og KristianOellegaard/stokercloud-client):
 *   state_2  = IGNITION_1     state_4  = IGNITION_2
 *   state_5  = POWER          state_7  = HOT_WATER
 *   state_13 = FAULT_IGNITION state_14 = OFF
 *
 * Øvrige felter:
 *   frontdata[id=boilertemp | -wantedboilertemp | dhw | dhwwanted | hoppercontent]
 *   miscdata.running, miscdata.alarm, miscdata.output (kW), miscdata.outputpct (%)
 *   hopperdata[id=3] = forbrug sidste doegn
 *   leftoutput.output-2.val = pumpe
 */
final class Controller {

    /**
     * StokerClouds tilstand for pillefyret, naar det er slukket (off). Alle
     * andre tilstande betyder, at fyret er taendt og aktivt - ogsaa state_9,
     * hvor det er taendt, men venter, fordi temperaturen er opnaaet.
     */
    private static final String STATE_OFF = "state_14";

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
        Map<String, String> hopper = byId(root.optJSONArray("hopperdata"));

        boolean connected = root.optInt("notconnected", 0) == 0;
        Object running = bool(misc == null ? null : misc.opt("running"));
        Object alarm = bool(misc == null ? null : misc.opt("alarm"));
        boolean isRunning = Boolean.TRUE.equals(running);
        boolean isAlarm = Boolean.TRUE.equals(alarm);
        String code = stateCode(misc);
        // Pillefyret staar altid med stroem. On/off er derfor, om det er
        // aktiveret eller slukket (off). "running" er false i state_9, selv om
        // fyret er taendt, saa knapperne maa ikke bruge det flag alene.
        boolean off = STATE_OFF.equals(code.replace("lng_state_", "state_"));
        boolean active = code.isEmpty() ? isRunning : !off;

        try {
            out.put("connected", connected);
            out.put("running", running);
            out.put("active", active);
            out.put("alarm", alarm);
            out.put("state_code", code);
            out.put("state", stateLabel(code, isAlarm, isRunning));
            putNumber(out, "boiler_temp", value(front, "boilertemp", root));
            putNumber(out, "boiler_temp_wanted", value(front, "-wantedboilertemp", root));
            putNumber(out, "dhw_temp", value(front, "dhw", root));
            putNumber(out, "dhw_temp_wanted", value(front, "dhwwanted", root));
            putNumber(out, "hopper", value(front, "hoppercontent", root));
            putNumber(out, "output_kw", number(misc == null ? null : misc.opt("output")));
            putNumber(out, "output_pct", number(misc == null ? null : misc.opt("outputpct")));
            putNumber(out, "hopper_consumption_24h", number(hopper.get("3")));
            // "Differens under" bruges til at regne ud, hvornaar pillefyret starter.
            Double diff = numberOrValue(deepFind(root, "boiler.diff_under"));
            if (diff == null) {
                diff = numberOrValue(deepFind(root, "diff_under"));
            }
            putNumber(out, "diff_under", diff);
            // "Differens over" er pillefyrets egen stoplinje: setpunkt + denne.
            Double over = numberOrValue(deepFind(root, "boiler.diff_over"));
            if (over == null) {
                over = numberOrValue(deepFind(root, "diff_over"));
            }
            putNumber(out, "diff_over", over);
            out.put("pump", pump(root));
        } catch (JSONException ignored) {
            // Delvist resultat er stadig brugbart i UI'et.
        }
        return out;
    }

    /**
     * Oversætter statuskoden. Koder uden for den kendte liste faar en tekst der
     * bygger paa fyrets egne flag (alarm og running), saa der aldrig vises "ukendt".
     */
    private static String stateLabel(String code, boolean alarm, boolean running) {
        // Styringen sender baade "state_9" (v7) og "lng_state_9" (v16).
        String id = code == null ? "" : code.replace("lng_state_", "state_");
        switch (id) {
            case "state_2":
                return "Opt\u00e6nding 1";
            case "state_4":
                return "Opt\u00e6nding 2";
            case "state_5":
                return "Drift";
            case "state_7":
                return "Drift, varmt vand";
            case "state_9":
                return "Stoppet \u2013 temperaturen er opn\u00e5et";
            case "state_13":
                return "Fejlopt\u00e6nding";
            case "state_14":
                return "Slukket";
            case "state_23":
                return "Stoppet (CA)";
            case "state_24":
                return "Stoppet (EC)";
            case "state_43":
                return "Rensning";
            case "state_46":
                return "Magasin tom";
            default:
                return alarm ? "Alarm" : (running ? "Drift" : "Stoppet");
        }
    }

    // -- udtrækning -------------------------------------------------------- //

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

    /** Et felt kan baade vaere tallet selv og et objekt med "val". */
    private static Double numberOrValue(Object value) {
        if (value instanceof JSONObject) {
            return number(((JSONObject) value).opt("val"));
        }
        return number(value);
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
