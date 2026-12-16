package ec.kalvinbg.matchping;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Set;

/** Mantiene la conexion con el PC y convierte sus avisos en notificaciones. */
public class ConnectionService extends Service {

    static final String CH_CONEXION = "conexion";
    static final String CH_AVISOS = "alertas";
    static final String CH_INFO = "info";
    static final String CH_PANEL = "panel";
    static final String CH_ERRORES = "errores";

    static volatile String state = "Desconectado";
    static volatile boolean running = false;
    static volatile Bitmap panel;
    static volatile long panelTime;
    static volatile String panelText = "";
    static volatile String[] panelStates = new String[0];
    static volatile String alertMessage = "";
    static volatile long countdownEnd;
    static volatile long hideAt;
    static volatile long hideMs = 8000;
    static volatile String myAnswer = "";
    static volatile ConnectionService instance;
    static volatile boolean uiVisible;
    static volatile String pcName = "";
    static volatile long lastDataTime;
    static volatile int reconnects;
    static volatile long lastDropTime;
    static volatile String lastError = "";
    static volatile int alertNid = 0;
    static volatile String alertTitle = "";
    static volatile String alert1Label = "";
    static volatile String alert1Cmd = "";
    static volatile String alert2Label = "";
    static volatile String alert2Cmd = "";
    private static final long ALARM_MAX_MS = 60000;
    /** Intentos seguidos sin lograr conectar antes de rendirse y volver al menú principal. */
    static final int MAX_TRIES = 4;
    static volatile int attempt;            // intento en curso (1..MAX_TRIES)
    static volatile String gaveUp = "";     // motivo, si se rindió (la pantalla lo muestra y lo borra)
    /** Hora (reloj del móvil) en que empezó la búsqueda de partida actual; 0 si no está buscando. */
    static volatile long searchStart;

    private volatile boolean stop;
    private volatile HttpURLConnection conn;
    private Thread worker;
    private String lastLogged = "";
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private NotificationManager nm;
    private ConnectivityManager cm;
    private ConnectivityManager.NetworkCallback netCb;
    private MediaPlayer player;
    private String playerSound = "";
    private Vibrator vibrator;
    private final Set<Integer> alerts = new HashSet<Integer>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private BroadcastReceiver screenRx;
    private AudioTrack silence;
    private volatile boolean screenOff;
    private volatile long lastAliveLog;
    private final Runnable autoStop = new Runnable() {
        @Override public void run() { stopAllAlarms(); }
    };

    /** Ícono de notificación propio (gema), o el del sistema si no se encuentra. */
    static int notifIcon(Context c) {
        int id = c.getResources().getIdentifier("ic_notif", "drawable", c.getPackageName());
        return id != 0 ? id : android.R.drawable.ic_dialog_info;
    }

    static void ensureChannels(Context c) {
        NotificationManager m = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        m.createNotificationChannel(new NotificationChannel(CH_CONEXION, "Conexión con el PC", NotificationManager.IMPORTANCE_LOW));
        m.deleteNotificationChannel("avisos");   // canal antiguo
        NotificationChannel avisos = new NotificationChannel(CH_AVISOS, "Alertas de partida", NotificationManager.IMPORTANCE_HIGH);
        avisos.enableVibration(true);
        avisos.setVibrationPattern(new long[]{0, 400, 200, 400, 200, 400});
        avisos.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        m.createNotificationChannel(avisos);
        m.createNotificationChannel(new NotificationChannel(CH_INFO, "Resultados", NotificationManager.IMPORTANCE_DEFAULT));
        m.createNotificationChannel(new NotificationChannel(CH_PANEL, "Estado del grupo", NotificationManager.IMPORTANCE_LOW));
        m.createNotificationChannel(new NotificationChannel(CH_ERRORES, "Errores", NotificationManager.IMPORTANCE_HIGH));
    }

    /** Notificacion de error (por ejemplo, el PC no vio un boton). Aparece como aviso emergente. */
    static void error(Context c, String title, String msg) {
        ensureChannels(c);
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH_ERRORES)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("⚠️ " + title).setContentText(msg)
                .setStyle(new Notification.BigTextStyle().bigText(msg))
                .setAutoCancel(true).setTimeoutAfter(20000).setContentIntent(open).build();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(8, n);
    }

    /** Notificacion sencilla de resultado, que se quita sola. */
    static void simple(Context c, String title, String msg) {
        ensureChannels(c);
        Notification n = new Notification.Builder(c, CH_INFO)
                .setSmallIcon(notifIcon(c))
                .setContentTitle(title).setContentText(msg)
                .setAutoCancel(true).setTimeoutAfter(8000).build();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(4, n);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        ensureChannels(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, foregroundNotification("Conectando…"),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(1, foregroundNotification("Conectando…"));
        }
        if (!running && !Net.want(this)) {
            // Reiniciado por el sistema después de rendirse o de Desconectar: no volver a conectar
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!running) {
            Net.log(this, intent == null ? "⚠️ Servicio REINICIADO por el sistema (la app había sido cerrada)"
                    : "Servicio iniciado");
            registerScreenEvents();
            PowerManager pmi = (PowerManager) getSystemService(POWER_SERVICE);
            screenOff = pmi != null && !pmi.isInteractive();
            lastAliveLog = System.currentTimeMillis();
            startSilence();
            running = true;
            stop = false;
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mando:conexion");
            wake.acquire();
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            wifi = wm.createWifiLock(Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "mando:wifi");
            wifi.acquire();
            // Las conexiones al PC siempre por la wifi, y reintento inmediato si la wifi vuelve
            cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            netCb = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) {
                    cm.bindProcessToNetwork(n);
                    Net.log(ConnectionService.this, "Wifi disponible");
                    Thread w = worker;
                    if (w != null && !"Conectado".equals(state)) {
                        w.interrupt();
                    }
                }
                @Override public void onLost(Network n) {
                    cm.bindProcessToNetwork(null);
                    Net.log(ConnectionService.this, "⚠️ Wifi PERDIDA");
                    setState("Sin wifi");
                    final HttpURLConnection c = conn;
                    if (c != null) {
                        new Thread(new Runnable() {
                            @Override public void run() { c.disconnect(); }
                        }).start();
                    }
                }
            };
            try {
                cm.registerNetworkCallback(new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), netCb);
            } catch (Exception ignored) { }
            worker = new Thread(new Runnable() {
                @Override public void run() { loop(); }
            });
            worker.start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        instance = null;
        Net.log(this, Net.want(this) ? "⚠️ Servicio detenido sin pulsar Desconectar" : "Servicio detenido (Desconectar)");
        stopSilence();
        if (screenRx != null) {
            try { unregisterReceiver(screenRx); } catch (Exception ignored) { }
            screenRx = null;
        }
        if (cm != null && netCb != null) {
            try { cm.unregisterNetworkCallback(netCb); } catch (Exception ignored) { }
            cm.bindProcessToNetwork(null);
        }
        stopAllAlarms();
        stop = true;
        running = false;
        state = "Desconectado";
        final HttpURLConnection c = conn;
        if (c != null) {
            new Thread(new Runnable() {
                @Override public void run() { c.disconnect(); }
            }).start();
        }
        if (wake != null && wake.isHeld()) { wake.release(); }
        if (wifi != null && wifi.isHeld()) { wifi.release(); }
        super.onDestroy();
    }

    /**
     * Con la pantalla apagada reproduce silencio (ceros) en bucle: XOS y otras capas congelan
     * las apps en reposo, pero no las que están reproduciendo audio. No pide el foco de audio,
     * así que no corta la música ni se oye nada.
     */
    private synchronized void startSilence() {
        if (silence != null || !Net.keepAwake(this)) {
            return;
        }
        try {
            int rate = 8000;
            int frames = rate;   // 1 s
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(frames * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            t.write(new short[frames], 0, frames);
            t.setLoopPoints(0, frames, -1);
            t.play();
            silence = t;
            Net.log(this, "Modo anti-congelamiento activo");
        } catch (Exception e) {
            silence = null;
            Net.log(this, "No se pudo activar el anti-congelamiento: " + e.getClass().getSimpleName());
        }
    }

    /** La casilla de anti-congelamiento cambió: aplicarlo ya. */
    static void applyKeepAwake() {
        ConnectionService s = instance;
        if (s != null) {
            if (Net.keepAwake(s)) {
                s.startSilence();
            } else {
                s.stopSilence();
            }
        }
    }

    private synchronized void stopSilence() {
        if (silence != null) {
            try { silence.stop(); } catch (Exception ignored) { }
            silence.release();
            silence = null;
        }
    }

    /** Anota cuando se apaga/enciende la pantalla y cuando Android entra en reposo profundo (Doze). */
    private void registerScreenEvents() {
        screenRx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    Net.log(c, "Pantalla apagada");
                    screenOff = true;
                    lastAliveLog = System.currentTimeMillis();
                    startSilence();
                } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                    Net.log(c, "Pantalla encendida (estado: " + state + ")");
                    screenOff = false;
                } else if (PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED.equals(a)) {
                    PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                    Net.log(c, pm != null && pm.isDeviceIdleMode() ? "Reposo profundo (Doze) ACTIVADO" : "Reposo profundo terminado");
                } else if (PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(a)) {
                    PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                    Net.log(c, pm != null && pm.isPowerSaveMode() ? "Ahorro de batería ACTIVADO" : "Ahorro de batería desactivado");
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        registerReceiver(screenRx, f);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void setState(String s) {
        state = s;
        nm.notify(1, foregroundNotification(s.equals("Conectado") ? "Conectado a tu PC" : s));
    }

    private Notification foregroundNotification(String text) {
        Notification.Builder b = new Notification.Builder(this, CH_CONEXION)
                .setSmallIcon(notifIcon(this))
                .setContentTitle("MatchPing").setContentText(text)
                .setOngoing(true).setContentIntent(openApp());
        long since = searchStart;
        if (since > 0 && "Conectado".equals(state)) {
            // Cronómetro del sistema: el tiempo de búsqueda avanza solo, también con la pantalla bloqueada
            b.setContentTitle("MatchPing · Buscando partida")
                    .setContentText("Tiempo de búsqueda")
                    .setShowWhen(true).setUsesChronometer(true).setWhen(since);
        }
        return b.build();
    }

    /** La búsqueda empezó o terminó: actualiza la notificación fija. */
    private void refreshForeground() {
        nm.notify(1, foregroundNotification("Conectado".equals(state) ? "Conectado a tu PC" : state));
    }

    /** No se pudo conectar tras MAX_TRIES intentos seguidos: se detiene y la app vuelve al menú principal. */
    private void giveUp(String reason) {
        stop = true;
        searchStart = 0;
        gaveUp = reason;
        Net.setWant(this, false);
        Net.log(this, "❌ Sin conexión tras " + MAX_TRIES + " intentos: vuelve al menú principal");
        if (!uiVisible) {
            String pc = Net.nameFor(this, Net.addr(this));
            error(this, "Sin conexión con " + (pc.length() > 0 ? pc : "tu PC"),
                    reason + " Abre MatchPing para volver a conectar.");
        }
        main.post(new Runnable() {
            @Override public void run() { stopSelf(); }
        });
    }

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void pause(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    private void loop() {
        int fails = 0;              // intentos seguidos sin conectar
        boolean badCode = false;
        attempt = 0;
        gaveUp = "";
        while (!stop) {
            HttpURLConnection c = null;
            attempt = fails + 1;
            badCode = false;
            try {
                setState(fails == 0 ? "Conectando…" : "Reconectando… (intento " + attempt + " de " + MAX_TRIES + ")");
                URL url = new URL("http://" + Net.addr(this) + "/events?code=" + URLEncoder.encode(Net.code(this), "UTF-8"));
                c = (HttpURLConnection) url.openConnection();
                conn = c;
                c.setConnectTimeout(4000);
                c.setReadTimeout(25000);   // el PC envia un latido cada 10 s
                int http = c.getResponseCode();
                if (http == 401) {
                    badCode = true;
                    throw new Exception("código incorrecto");
                }
                if (http != 200) {
                    throw new Exception("http " + http);
                }
                fails = 0;
                attempt = 0;
                setState("Conectado");
                Net.log(this, "Conectado al PC");
                lastDataTime = System.currentTimeMillis();
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                String line;
                while (!stop && (line = r.readLine()) != null) {
                    lastDataTime = System.currentTimeMillis();
                    if ((screenOff || !uiVisible) && lastDataTime - lastAliveLog > 120000) {
                        lastAliveLog = lastDataTime;
                        Net.log(this, screenOff ? "✓ Sigue conectado con la pantalla apagada"
                                : "✓ Sigue conectado en segundo plano");
                    }
                    if (line.startsWith("data:")) {
                        handle(line.substring(5).trim());
                    }
                }
                if (!stop) {
                    lastError = "El PC cerró la conexión";
                }
            } catch (Exception e) {
                lastError = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
            } finally {
                if (c != null) { c.disconnect(); }
                conn = null;
            }
            if (!stop) {
                boolean wasConnected = "Conectado".equals(state);
                if (wasConnected || reconnects == 0 || !lastError.equals(lastLogged)) {
                    Net.log(this, "❌ Caída: " + lastError);
                    lastLogged = lastError;
                }
                if (searchStart != 0) {
                    searchStart = 0;   // el PC vuelve a enviar el estado al reconectar
                }
                reconnects++;
                lastDropTime = System.currentTimeMillis();
                fails++;
                if (badCode) {
                    setState("Código incorrecto");
                }
                if (fails >= MAX_TRIES) {
                    giveUp(badCode ? "El código no coincide con el que muestra MatchPing en el PC."
                            : "El PC no respondió en " + MAX_TRIES + " intentos.");
                    break;
                }
                if (!badCode) {
                    setState("Reconectando… (intento " + (fails + 1) + " de " + MAX_TRIES + ")");
                }
                pause(badCode ? 3000 : 2000);
            }
        }
    }

    private int idFor(String name) {
        if ("partida".equals(name)) { return 2; }
        if ("preparados".equals(name)) { return 3; }
        return 5;
    }

    private void handle(String json) {
        try {
            JSONObject o = new JSONObject(json);
            String type = o.optString("type");
            if ("hola".equals(type)) {
                pcName = o.optString("name", "");
                Net.setName(this, Net.addr(this), pcName);
            } else if ("busqueda".equals(type)) {
                // El PC manda los segundos que lleva (no la hora: los relojes pueden no coincidir)
                searchStart = o.optBoolean("activa", false)
                        ? System.currentTimeMillis() - o.optLong("segundos", 0) * 1000L : 0;
                refreshForeground();
            } else if ("aviso".equals(type)) {
                showAviso(o);
            } else if ("info".equals(type)) {
                if (o.optBoolean("ok", true)) {
                    simple(this, o.optString("title"), o.optString("message"));
                } else {
                    error(this, o.optString("title"), o.optString("message"));
                }
            } else if ("fin".equals(type)) {
                int fid = idFor(o.optString("id"));
                nm.cancel(fid);
                stopAlarm(fid);
            } else if ("panel".equals(type)) {
                showPanel(o);
            } else if ("cuenta".equals(type)) {
                startCount(o);
            } else if ("cancelar_cuenta".equals(type)) {
                cancelCount();
            }
        } catch (Exception ignored) { }
    }

    private void showAviso(JSONObject o) throws Exception {
        int nid = idFor(o.optString("id"));
        Notification.Builder b = new Notification.Builder(this, CH_AVISOS)
                .setSmallIcon(notifIcon(this))
                .setContentTitle(o.optString("title"))
                .setContentText(o.optString("message"))
                .setAutoCancel(false)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openApp());
        Intent full = new Intent(this, MainActivity.class).putExtra("alerta", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        b.setFullScreenIntent(PendingIntent.getActivity(this, 100 + nid, full,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT), true);
        int seg = o.optInt("segundos", 0);
        if (seg > 0) {
            b.setUsesChronometer(true).setChronometerCountDown(true)
                    .setWhen(System.currentTimeMillis() + seg * 1000L)
                    .setTimeoutAfter(seg * 1000L);
        }
        JSONArray btns = o.optJSONArray("buttons");
        if (btns == null || btns.length() == 0) {
            // Aviso sin botones (por ejemplo la prueba): notificacion normal, sin alarma insistente
            b.setOngoing(false).setAutoCancel(true).setTimeoutAfter(8000);
            nm.notify(nid, b.build());
            return;
        }
        if (btns != null) {
            for (int i = 0; i < btns.length(); i++) {
                JSONObject bt = btns.getJSONObject(i);
                Intent in = new Intent(this, ActionReceiver.class)
                        .putExtra("cmd", bt.optString("cmd")).putExtra("nid", nid);
                PendingIntent pi = PendingIntent.getBroadcast(this, nid * 10 + i, in,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                b.addAction(0, bt.optString("label"), pi);
            }
        }
        // Datos para el aviso dentro de la app
        alertTitle = o.optString("title");
        alertMessage = o.optString("message");
        alert1Label = "";
        alert1Cmd = "";
        alert2Label = "";
        alert2Cmd = "";
        if (btns != null && btns.length() > 0) {
            alert1Label = btns.getJSONObject(0).optString("label");
            alert1Cmd = btns.getJSONObject(0).optString("cmd");
        }
        if (btns != null && btns.length() > 1) {
            alert2Label = btns.getJSONObject(1).optString("label");
            alert2Cmd = btns.getJSONObject(1).optString("cmd");
        }
        alertNid = nid;
        nm.notify(nid, b.build());
        startAlarm(nid);
        if (seg > 0) {
            final int id = nid;
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    nm.cancel(id);
                    stopAlarm(id);
                }
            }, seg * 1000L);
        }
    }

    /** Suena y vibra sin parar hasta que se responda, termine la ventana o pasen 60 s. */
    private synchronized void startAlarm(int nid) {
        alerts.add(nid);
        // Sonido propio de la app (res/raw): partida.ogg o preparados.ogg. La partida tiene prioridad.
        String sound = nid == 2 ? "partida" : "preparados";
        if (player != null && nid == 2 && !"partida".equals(playerSound)) {
            try { player.stop(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
        if (player == null) {
            player = makePlayer(Uri.parse("android.resource://" + getPackageName() + "/raw/" + sound));
            playerSound = sound;
            if (player == null) {   // si falla, el tono de alarma del sistema
                Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                if (uri == null) {
                    uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                }
                player = makePlayer(uri);
                playerSound = "sistema";
            }
        }
        if (vibrator == null) {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 700, 300, 700, 300}, 0));
            }
        }
        main.removeCallbacks(autoStop);
        main.postDelayed(autoStop, ALARM_MAX_MS);
    }

    private MediaPlayer makePlayer(Uri uri) {
        try {
            MediaPlayer p = new MediaPlayer();
            p.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            p.setDataSource(this, uri);
            p.setLooping(true);
            p.prepare();
            p.start();
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    private synchronized void stopAlarm(int nid) {
        alerts.remove(nid);
        if (alertNid == nid) {
            alertNid = 0;
            alertTitle = "";
        }
        if (!alerts.isEmpty()) {
            return;
        }
        main.removeCallbacks(autoStop);
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
    }

    private synchronized void stopAllAlarms() {
        for (Integer id : new HashSet<Integer>(alerts)) {
            nm.cancel(id);
            stopAlarm(id);
        }
    }

    /** Silencia la alerta de ese aviso (se llama al responder desde la app o la notificacion). */
    static void silence(int nid) {
        ConnectionService s = instance;
        if (s != null) {
            s.stopAlarm(nid);
        }
    }

    /** Muestra la foto del estado del grupo (quien esta listo y quien no). */
    private void showPanel(JSONObject o) {
        byte[] raw = Base64.decode(o.optString("jpg"), Base64.DEFAULT);
        Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
        if (bmp == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        JSONArray st = o.optJSONArray("estado");
        String[] states = new String[st != null ? st.length() : 0];
        for (int i = 0; i < states.length; i++) {
            states[i] = st.optString(i);
        }
        panelStates = states;
        if (st != null) {
            for (int i = 0; i < st.length(); i++) {
                String v = st.optString(i);
                if (sb.length() > 0) {
                    sb.append("   ");
                }
                sb.append("J").append(i + 1).append(" ")
                        .append("listo".equals(v) ? "✅" : ("no listo".equals(v) ? "❌" : "⏳"));
            }
        }
        panelText = sb.toString();
        panel = bmp;
        panelTime = System.currentTimeMillis();
        Notification n = new Notification.Builder(this, CH_PANEL)
                .setSmallIcon(notifIcon(this))
                .setContentTitle("Estado del grupo")
                .setContentText(panelText.length() > 0 ? panelText : "Toca para abrir la app")
                .setStyle(new Notification.BigPictureStyle().bigPicture(bmp))
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(Math.max(hideAt, System.currentTimeMillis() + hideMs) - System.currentTimeMillis())
                .setContentIntent(openApp())
                .build();
        nm.notify(6, n);
    }

    /** Se encontro partida: la cuenta de preparados ya no importa, se cancela todo lo suyo. */
    private void cancelCount() {
        countdownEnd = 0;
        hideAt = 0;
        myAnswer = "";
        panel = null;
        panelText = "";
        nm.cancel(7);
        nm.cancel(6);
        nm.cancel(3);
        stopAlarm(3);
    }

    /** Empieza la cuenta de la senal de preparados y limpia la foto anterior. */
    private void startCount(JSONObject o) {
        int seg = o.optInt("segundos", 30);
        hideMs = o.optInt("ocultar", 8) * 1000L;
        countdownEnd = System.currentTimeMillis() + seg * 1000L;
        hideAt = countdownEnd + hideMs;
        myAnswer = "";
        panel = null;
        panelText = "";
        nm.cancel(6);
        if ("propia".equals(o.optString("origen"))) {
            Notification n = new Notification.Builder(this, CH_PANEL)
                    .setSmallIcon(notifIcon(this))
                    .setContentTitle("Señal de preparados enviada")
                    .setContentText("Tiempo restante")
                    .setUsesChronometer(true).setChronometerCountDown(true)
                    .setWhen(countdownEnd)
                    .setOnlyAlertOnce(true)
                    .setTimeoutAfter(seg * 1000L)
                    .setContentIntent(openApp()).build();
            nm.notify(7, n);
        }
    }
}
