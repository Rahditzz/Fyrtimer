package dk.fyrtimer.app;

import android.content.Context;
import android.os.Build;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Lægger de sidste 24 timer af loggen i GitHub-repoet, så den kan læses der
 * uden at skulle kopieres ind i en besked.
 *
 * Der sendes kun, når man selv trykker på knappen i Log-kortet - intet går af
 * sig selv. Tokenet ligger krypteret på telefonen (Secret) og står hverken i
 * koden eller i repoet, som er offentligt.
 */
final class GitHubLog {

    private static final String OWNER = "Rahditzz";
    private static final String REPO = "Fyrtimer";
    private static final String BRANCH = "main";
    /** Filen i repoet. Den overskrives, så der altid ligger én frisk log. */
    private static final String PATH = "logs/fyrtimer-log.txt";
    /**
     * 6.09: 2 MB i stedet for 900 kB. Filen sendes som base64 i JSON, og
     * GitHub tager imod langt større filer; 2 MB dækker et helt døgn med ét
     * tjek pr. minut. Over 1 MB viser GitHubs API ikke indholdet i JSON, men
     * raw-linket og git virker, og sha'en kan stadig læses.
     */
    private static final int MAX_BYTES = 2000 * 1024;
    private static final int HOURS = 24;

    private GitHubLog() {
    }

    static final class Response {
        final int code;
        final String body;

        Response(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    /**
     * Sender loggen og returnerer, hvad der blev sendt. Kaster en IOException
     * med en dansk forklaring, hvis GitHub afviser eller nettet svigter.
     */
    static JSONObject send(Context context, String token, String version) throws Exception {
        if (token == null || token.trim().isEmpty()) {
            throw new IOException("S\u00e6t et GitHub-token op f\u00f8rst");
        }
        String text = Diag.readLast(context, HOURS);
        if (text.trim().isEmpty()) {
            throw new IOException("Loggen er tom endnu");
        }
        text = trim(text);
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int lines = countLines(text);
        String base64 = Base64.encodeToString(data, Base64.NO_WRAP);

        String address = "https://api.github.com/repos/" + OWNER + "/" + REPO
                + "/contents/" + PATH;

        // Filen findes måske ikke endnu - så oprettes den uden sha.
        String sha = existingSha(address, token);

        // 6.20: telefonens maerke og model foelger med i commit-beskeden og
        // i loglinjen, saa en afsendelse kan ses at komme fra en bestemt
        // telefon, naar to telefoner skriver til samme fil.
        String device = device();
        JSONObject body = new JSONObject();
        body.put("message", "Log fra telefonen"
                + (version == null || version.isEmpty() ? "" : " (" + version + ")")
                + " - " + lines + " linjer - " + device);
        body.put("content", base64);
        body.put("branch", BRANCH);
        if (sha != null) {
            body.put("sha", sha);
        }

        Response response = request("PUT", address, token, body.toString());
        // Filen kan være ændret, siden sha blev hentet; så hentes den én gang til.
        if (response.code == 409) {
            sha = existingSha(address, token);
            body.remove("sha");
            if (sha != null) {
                body.put("sha", sha);
            }
            response = request("PUT", address, token, body.toString());
        }
        if (response.code != 200 && response.code != 201) {
            throw new IOException(explain(response.code, response.body));
        }

        Diag.log(context, "log;github;sendt;linjer=" + lines + ";kB="
                + Math.max(1, Math.round(data.length / 1024f)) + ";sti=" + PATH
                + ";enhed=" + device);

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("at", System.currentTimeMillis());
        out.put("lines", lines);
        out.put("bytes", data.length);
        out.put("path", PATH);
        return out;
    }

    /** Filens sha i repoet, eller null hvis den ikke findes endnu. */
    private static String existingSha(String address, String token) throws IOException {
        Response response = request("GET", address + "?ref=" + BRANCH, token, null);
        if (response.code == 404) {
            return null;
        }
        if (response.code != 200) {
            throw new IOException(explain(response.code, response.body));
        }
        try {
            String sha = new JSONObject(response.body).optString("sha", "");
            return sha.isEmpty() ? null : sha;
        } catch (Exception exc) {
            return null;
        }
    }

    /**
     * 6.20: telefonens maerke og model, fx "samsung SM-S942B", saa en
     * afsendelse kan ses at komme fra en bestemt telefon, naar to telefoner
     * skriver til samme fil. Semikolon og linjeskift erstattes, saa vaerdien
     * ikke kan dele loglinjens felter.
     */
    private static String device() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        String name = (maker + " " + model).trim();
        if (name.isEmpty()) {
            return "ukendt";
        }
        return name.replace(';', ',').replace('\n', ' ').replace('\r', ' ');
    }

    /**
     * Holder filen under loftet ved at beholde de nyeste linjer - en afkortet
     * log skal sige det selv, så den ikke ligner hele forløbet.
     */
    private static String trim(String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES) {
            return text;
        }
        String[] lines = text.split("\n", -1);
        int start = lines.length;
        int size = 0;
        for (int i = lines.length - 1; i >= 0; i--) {
            int length = lines[i].getBytes(StandardCharsets.UTF_8).length + 1;
            if (size + length > MAX_BYTES - 256) {
                break;
            }
            size += length;
            start = i;
        }
        StringBuilder kept = new StringBuilder();
        kept.append(stamp()).append(";log;beskaaret=ja;udeladt=").append(start)
                .append(";grund=").append(MAX_BYTES / 1024).append("kB\n");
        for (int i = start; i < lines.length; i++) {
            if (!lines[i].isEmpty()) {
                kept.append(lines[i]).append('\n');
            }
        }
        return kept.toString();
    }

    private static int countLines(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
    }

    private static Response request(String method, String address, String token,
                                    String payload) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(45000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            connection.setRequestProperty("User-Agent", "Fyrtimer-Android");
            if (payload != null) {
                byte[] data = payload.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(data.length);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(data);
                }
            }
            int code = connection.getResponseCode();
            InputStream in = code >= 400
                    ? connection.getErrorStream() : connection.getInputStream();
            return new Response(code, readAll(in));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toString("UTF-8");
        }
    }

    /** GitHubs svar oversat til noget, der kan stå i appen. */
    private static String explain(int code, String body) {
        String detail = "";
        try {
            String message = new JSONObject(body).optString("message", "");
            if (!message.isEmpty()) {
                detail = " - " + message;
            }
        } catch (Exception ignored) {
            // Uden svar bliver forklaringen bare kortere.
        }
        switch (code) {
            case 401:
                return "GitHub afviste tokenet (401). Lav et nyt token og gem det igen" + detail;
            case 403:
                return "GitHub n\u00e6gtede skrivning (403). Tokenet skal have "
                        + "Contents: read and write p\u00e5 " + OWNER + "/" + REPO + detail;
            case 404:
                return "GitHub fandt ikke repoet eller grenen (404)" + detail;
            case 409:
                return "Filen blev \u00e6ndret samtidig (409). Pr\u00f8v igen" + detail;
            case 413:
                return "Loggen er for stor til GitHub (413)";
            case 422:
                return "GitHub kunne ikke bruge filen (422)" + detail;
            default:
                return "GitHub svarede HTTP " + code + detail;
        }
    }
}
