package dk.fyrtimer.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;

/**
 * Proever den fulde backup som en rundtur: en "gammel telefon" med data,
 * eksport til JSON, og indlaesning paa en "ny telefon", der i forvejen har
 * sine egne vaerdier. Det er den eneste maade at se, om typerne holder: et
 * tal, der kommer tilbage som tekst, giver foerst en crash i en getLong et
 * helt andet sted i appen.
 *
 * Koeres med: bash backup.sh
 */
public final class BackupTest {

    private static int fejl = 0;

    public static void main(String[] args) throws Exception {
        File base = new File("build/tmp/backup-test");
        Context gammel = new Context(new File(base, "gammel"));
        Context ny = new Context(new File(base, "ny"));

        // -- den gamle telefon: en blanding af alle de typer appen bruger
        SharedPreferences.Editor e = gammel.getSharedPreferences("fyrtimer", 0).edit();
        // 5.64: fyringerne ligger som `;`-adskilte poster med kommafelter, ikke
        // som JSON. Testen brugte selv et JSON-array, og derfor slap «0
        // fyringer» igennem i en rigtig backup med 13.
        String kurve = "0.08|0.20|0.35|0.52|0.68|0.80|0.90|0.96|1.00";
        String fyringEt = "650,79.0,29.7,7.2,6.4,-2.1,0,717,1796657180,12.8,"
                + kurve + ",49.3,0,0";
        String fyringTo = "280,67.0,1.0,5.0,2.0,0.0,0,280,1796600000,0.0,"
                + kurve + ",49.0,0,723";
        e.putString("wood_burns", fyringEt + ";" + fyringTo + ";tull,ikke,tal");
        e.putInt("temp_threshold", 60);
        e.putLong("started_at", 1796657180L);
        e.putFloat("wood_swing_wood2", 2.137f);
        e.putBoolean("wood_seeded", true);
        e.putStringSet("wood_fill_days", new HashSet<>(Arrays.asList("2026-12-06", "2026-12-07")));
        // Hemmelighederne skal blive paa den gamle telefon.
        e.putString("user", "thomas");
        e.putString("password", "gcm1:hemmelig");
        e.putString("github_token", "gcm1:token");
        e.commit();

        JSONObject data = TimerStore.exportPrefs(gammel);
        check("hemmeligheder er ikke med", !data.has("user") && !data.has("password")
                && !data.has("github_token"));
        check("seks noegler med", data.length() == 6);
        check("int skrives som i", "i".equals(data.getJSONObject("temp_threshold").optString("t")));
        check("long skrives som l", "l".equals(data.getJSONObject("started_at").optString("t")));
        check("float skrives som f", "f".equals(data.getJSONObject("wood_swing_wood2").optString("t")));
        check("boolean skrives som b", "b".equals(data.getJSONObject("wood_seeded").optString("t")));
        check("saelvstaendig tekst som s", "s".equals(data.getJSONObject("wood_burns").optString("t")));
        check("to fyringer taelles i den eksporterede tekst",
                WoodModel.parse(data.getJSONObject("wood_burns").optString("v", "")).size() == 2);

        // -- den nye telefon: en frisk installation med sin egen tilstand
        SharedPreferences.Editor f = ny.getSharedPreferences("fyrtimer", 0).edit();
        f.putString("started_at", "tull");          // samme noegle, forkert type
        f.putString("gammel_noegle", "skal ryddes");
        f.commit();

        int antal = TimerStore.importPrefs(ny, data);
        SharedPreferences p = ny.getSharedPreferences("fyrtimer", 0);

        check("antal skrevne noegler", antal == 6);
        check("int kommer tilbage som int", p.getInt("temp_threshold", 0) == 60);
        check("long kommer tilbage som long", p.getLong("started_at", 0L) == 1796657180L);
        check("float kommer tilbage som float",
                Math.abs(p.getFloat("wood_swing_wood2", 0f) - 2.137f) < 0.0001f);
        check("boolean kommer tilbage som boolean", p.getBoolean("wood_seeded", false));
        check("tekst kommer tilbage som tekst", p.getString("wood_burns", "").startsWith("650,"));
        check("fyringerne kan taelles efter indlaesning",
                WoodModel.parse(p.getString("wood_burns", "")).size() == 2);
        check("saet af tekst kommer tilbage som saet",
                new HashSet<>(p.getStringSet("wood_fill_days", new HashSet<String>()))
                        .equals(new HashSet<>(Arrays.asList("2026-12-06", "2026-12-07"))));
        check("frisk installationens egen noegle er ryddet", !p.contains("gammel_noegle"));

        // -- en fil maa ikke kunne skrive hemmeligheder ind
        JSONObject snyd = new JSONObject();
        JSONObject hemmelig = new JSONObject();
        hemmelig.put("t", "s");
        hemmelig.put("v", "gcm1:stjaalet");
        snyd.put("password", hemmelig);
        snyd.put("temp_threshold", data.getJSONObject("temp_threshold"));
        TimerStore.importPrefs(ny, snyd);
        check("password kan ikke skrives fra en fil", !p.contains("password"));

        // -- en tom fil maa ikke smadre noget, men rydder de gamle noegler
        TimerStore.importPrefs(ny, new JSONObject());
        check("tom fil rydder de gamle noegler", !p.contains("wood_burns"));
        check("tom fil roerer ikke hemmelighederne", !p.contains("password"));

        // -- kodeordspakning af hemmelighederne
        JSONObject secrets = new JSONObject();
        secrets.put("user", "thomas");
        secrets.put("password", "p&ssword med æøå");
        secrets.put("token", "ghp_xyz");
        String sealed = Sealed.seal("mit kodeord", secrets.toString());
        check("pakket med kodeord", sealed != null && sealed.startsWith("pbe1:"));
        String opened = sealed == null ? "" : Sealed.open("mit kodeord", sealed);
        check("samme indhold efter aabning", opened.equals(secrets.toString()));
        boolean forkert = false;
        try { Sealed.open("forkert kodeord", sealed); } catch (Exception exc) { forkert = true; }
        check("forkert kodeord afvises", forkert);
        boolean tomt = false;
        try { Sealed.open("", sealed); } catch (Exception exc) { tomt = true; }
        check("tomt kodeord afvises", tomt);
        check("uden kodeord pakkes intet", Sealed.seal("", secrets.toString()) == null
                && Sealed.seal(null, secrets.toString()) == null);

        System.out.println(fejl == 0 ? "OK: alle proever bestaaet" : "FEJL: " + fejl + " proever fejlede");
        if (fejl > 0) {
            System.exit(1);
        }
    }

    private static void check(String navn, boolean ok) {
        System.out.println((ok ? "  ok   " : "  FEJL ") + navn);
        if (!ok) {
            fejl++;
        }
    }

    private BackupTest() {
    }
}
