package ec.kalvinbg.matchping;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;

/** Ajustes guardados y envio de ordenes al PC por la red local. */
final class Net {
    static final String PREFS = "mando";

    /** Resultado de una orden: si llego al PC, si el PC la ejecuto bien y el mensaje del PC. */
    static final class Result {
        final boolean sent;
        final boolean ok;
        final String msg;

        Result(boolean sent, boolean ok, String msg) {
            this.sent = sent;
            this.ok = ok;
            this.msg = msg == null ? "" : msg;
        }
    }

    private Net() { }

    static String addr(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("addr", "");
    }

    static String code(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("code", "");
    }

    static boolean want(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("want", false);
    }

    static boolean keepAwake(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("keepAwake", true);
    }

    static void setKeepAwake(Context c, boolean v) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("keepAwake", v).apply();
    }

    static void setWant(Context c, boolean v) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("want", v).apply();
    }

    static void save(Context c, String addr, String code) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("addr", addr).putString("code", code).apply();
    }

    // ---------- Registro de eventos (sobrevive aunque el sistema mate la app) ----------

    private static final int MAX_LOG = 40;

    static synchronized void log(Context c, String msg) {
        String t = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date());
        String old = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("log", "");
        String all = t + " " + msg + (old.length() > 0 ? "\n" + old : "");
        String[] lines = all.split("\n");
        if (lines.length > MAX_LOG) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < MAX_LOG; i++) {
                if (i > 0) {
                    sb.append('\n');
                }
                sb.append(lines[i]);
            }
            all = sb.toString();
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("log", all).commit();
    }

    static String logText(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("log", "");
    }

    static void clearLog(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("log", "").apply();
    }

    // ---------- Historial de PCs conectados ----------

    private static final int MAX_HISTORY = 6;
    static volatile int historyVersion = 0;

    /** Lista de PCs usados antes: [{addr, code, name, last}], el mas reciente primero. */
    static synchronized JSONArray history(Context c) {
        JSONArray arr;
        try {
            arr = new JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("history", "[]"));
        } catch (Exception e) {
            arr = new JSONArray();
        }
        if (arr.length() == 0 && addr(c).length() > 0 && code(c).length() > 0) {
            // Primera vez con historial: se guarda el PC que ya estaba configurado
            try {
                arr.put(new JSONObject().put("addr", addr(c)).put("code", code(c)).put("name", "").put("last", 0L));
                saveHistory(c, arr);
            } catch (Exception ignored) { }
        }
        return arr;
    }

    private static void saveHistory(Context c, JSONArray arr) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("history", arr.toString()).apply();
        historyVersion++;
    }

    /** Guarda (o sube al primer puesto) el PC al que se acaba de conectar. */
    static synchronized void remember(Context c, String addr, String code) {
        JSONArray old = history(c);
        JSONArray out = new JSONArray();
        String name = "";
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && addr.equals(o.optString("addr"))) {
                name = o.optString("name", "");
            }
        }
        try {
            out.put(new JSONObject().put("addr", addr).put("code", code).put("name", name)
                    .put("last", System.currentTimeMillis()));
        } catch (Exception ignored) { }
        for (int i = 0; i < old.length() && out.length() < MAX_HISTORY; i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && !addr.equals(o.optString("addr"))) {
                out.put(o);
            }
        }
        saveHistory(c, out);
    }

    /** El PC dijo su nombre: se guarda, y se borran entradas viejas del mismo PC con otra IP. */
    static synchronized void setName(Context c, String addr, String name) {
        if (name == null || name.length() == 0) {
            return;
        }
        JSONArray old = history(c);
        JSONArray out = new JSONArray();
        boolean changed = false;
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (addr.equals(o.optString("addr"))) {
                if (!name.equals(o.optString("name"))) {
                    try { o.put("name", name); } catch (Exception ignored) { }
                    changed = true;
                }
                out.put(o);
            } else if (name.equals(o.optString("name"))) {
                changed = true;   // mismo PC con IP antigua
            } else {
                out.put(o);
            }
        }
        if (changed) {
            saveHistory(c, out);
        }
    }

    static synchronized void forget(Context c, String addr) {
        JSONArray old = history(c);
        JSONArray out = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && !addr.equals(o.optString("addr"))) {
                out.put(o);
            }
        }
        saveHistory(c, out);
    }

    static String nameFor(Context c, String addr) {
        JSONArray arr = history(c);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && addr.equals(o.optString("addr"))) {
                return o.optString("name", "");
            }
        }
        return "";
    }

    /** "192.168.1.20" -> "192.168.1.20:8765". Devuelve "" si no es valida. */
    static String normalizeAddr(String raw) {
        String a = raw == null ? "" : raw.trim().replace("http://", "");
        while (a.endsWith("/")) {
            a = a.substring(0, a.length() - 1);
        }
        if (a.length() == 0 || !a.matches("[A-Za-z0-9.\\-]+(:[0-9]{2,5})?")) {
            return "";
        }
        return a.contains(":") ? a : a + ":8765";
    }

    private static String read(InputStream is) {
        if (is == null) {
            return "";
        }
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Envia una orden y espera el resultado que devuelve el PC. */
    static Result post(Context c, String cmd) {
        try {
            URL url = new URL("http://" + addr(c) + "/cmd");
            HttpURLConnection h = (HttpURLConnection) url.openConnection();
            h.setConnectTimeout(5000);
            h.setReadTimeout(30000);   // el PC puede tardar unos segundos en pulsar los botones
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("X-Code", code(c));
            h.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            byte[] body = cmd.getBytes("UTF-8");
            h.setFixedLengthStreamingMode(body.length);
            OutputStream os = h.getOutputStream();
            os.write(body);
            os.close();
            int http = h.getResponseCode();
            if (http == 401) {
                h.disconnect();
                return new Result(false, false, "Código incorrecto: revisa el código que muestra el programa del PC.");
            }
            String text = read(http >= 400 ? h.getErrorStream() : h.getInputStream());
            h.disconnect();
            boolean ok = http >= 200 && http < 300;
            String msg = "";
            try {
                JSONObject o = new JSONObject(text);
                ok = ok && o.optBoolean("ok", true);
                msg = o.optString("msg", "");
            } catch (Exception ignored) { }
            return new Result(true, ok, msg);
        } catch (SocketTimeoutException e) {
            return new Result(false, false, "El PC tardó demasiado en responder.");
        } catch (Exception e) {
            return new Result(false, false, "No se pudo conectar con el PC. ¿Está encendido, en la misma wifi y con el programa abierto?");
        }
    }
}
