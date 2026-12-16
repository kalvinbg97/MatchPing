package ec.kalvinbg.matchping;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** MatchPing: se conecta al PC por la wifi local. Diseño: tinta oscura + oro, títulos en Cinzel. */
public class MainActivity extends Activity {

    // ---------- Paleta MatchPing ----------
    private static final int BG = 0xFF11161D;        // tinta
    private static final int BG_ALERT = 0xFF0C1016;
    private static final int CARD = 0xFF1B232D;      // piedra
    private static final int RAISED = 0xFF232C38;
    private static final int BORDER = 0xFF2C3644;
    private static final int BORDER_2 = 0xFF3A4554;
    private static final int INPUT_BG = 0xFF161D26;
    private static final int GOLD = 0xFFF0C46A;
    private static final int GOLD_M = 0xFFD19A3C;
    private static final int GOLD_D = 0xFF8E6324;
    private static final int LABEL = 0xFFC9A867;
    private static final int TEXT = 0xFFEDE6D6;
    private static final int TEXT_2 = 0xFFCFC6B2;
    private static final int MUTED = 0xFFA89F8C;
    private static final int DIM = 0xFF7D8796;
    private static final int GREEN = 0xFF2E9E63;
    private static final int GREEN_D = 0xFF1E6B43;
    private static final int RED = 0xFFB8433A;
    private static final int RED_D = 0xFF7A2A24;
    private static final int OK = 0xFF4FD18B;
    private static final int WARN = 0xFFE8A33D;
    private static final int BAD = 0xFFF08A7E;
    private static final int SLOT_WAIT = 0xFF4A5565;

    private static final String VERSION = "2.20";
    /** Solo por seguridad: normalmente el servicio se rinde antes, tras sus 4 intentos. */
    private static final long CONNECT_TIMEOUT_MS = 45000;

    private Typeface cinzelBlack = Typeface.DEFAULT_BOLD;
    private Typeface cinzelBold = Typeface.DEFAULT_BOLD;
    private Typeface sansMedium = Typeface.DEFAULT;

    // Pantalla de conexión
    private LinearLayout formBox;
    private LinearLayout historyBox;
    private LinearLayout historySection;
    private TextView newTitle;
    private EditText addrInput;
    private EditText codeInput;
    private TextView connectStatus;
    private Button cancelPendingBtn;
    private int historyShown = -1;

    // Pantalla de controles
    private LinearLayout controlBox;
    private TextView pcNameView;
    private TextView pcAddrView;
    private TextView connState;
    private View connDot;
    private TextView connHint;
    private TextView errorBox;
    private LinearLayout cuentaBox;
    private TextView cuentaNum;
    private TextView cuentaTitle;
    private TextView cuentaSub;
    private LinearLayout searchBox;
    private TextView searchTime;
    private TextView searchSub;
    private TextView searchIdle;
    private LinearLayout groupBox;
    private TextView groupLabel;
    private LinearLayout slotsRow;
    private ImageView panelView;
    private TextView status;
    private TextView diagView;
    private TextView logView;

    // Pantalla completa de alerta
    private LinearLayout alertScreen;
    private TextView alertPc;
    private TextView alertTitleView;
    private TextView alertMsg;
    private TextView alertCount;
    private Button alertMain;
    private LinearLayout alertPair;
    private Button alertYes;
    private Button alertNo;
    private int alertShown = 0;

    private ScrollView scrollView;
    private int screen = -1;
    private String pendingAddr;      // conectando: no se pasa a los botones hasta que el PC responda
    private String pendingCode;
    private String pendingLabel;
    private boolean pendingNew;
    private long pendingSince;
    private long notConnectedSince;
    private long errorUntil;
    private long panelShown;
    private String slotsShown = "";
    private float density;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refreshState();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyAlertFlags();
        density = getResources().getDisplayMetrics().density;
        loadFonts();
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildConnectScreen(root);
        buildControlScreen(root);

        TextView foot = label("App no oficial. No afiliada a Valve, Dota 2 ni Steam. Uso bajo tu responsabilidad.", 11, 0xFF5E6672, false);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(foot, margins(0, 18, 0, 0));
        TextView legalLink = label("Términos · Privacidad · Aviso legal", 12, LABEL, false);
        legalLink.setGravity(Gravity.CENTER_HORIZONTAL);
        legalLink.setMinHeight(dp(40));
        legalLink.setGravity(Gravity.CENTER);
        legalLink.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLegal(); }
        });
        root.addView(legalLink, margins(0, 2, 0, 0));

        buildAlertScreen(frame);
        buildAcceptScreen(frame);
        buildLegalScreen(frame);

        scrollView = scroll;
        setContentView(frame);
        refreshConnection();

        if (Net.history(this).length() == 0) {
            addrInput.setText(Net.addr(this));
            codeInput.setText(Net.code(this));
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    // ================= PANTALLA 1: CONEXIÓN =================

    private void buildConnectScreen(LinearLayout root) {
        formBox = vbox();
        root.addView(formBox);

        LinearLayout head = vbox();
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView gem = gemView(64);
        head.addView(gem);
        TextView word = label("MATCHPING", 30, GOLD, false);
        word.setTypeface(cinzelBlack);
        word.setLetterSpacing(0.05f);
        word.setGravity(Gravity.CENTER_HORIZONTAL);
        head.addView(word, wrap(0, 10, 0, 4));
        TextView sub = label("Conéctate a tu PC (misma wifi)", 14, MUTED, false);
        head.addView(sub, wrap(0, 0, 0, 0));
        formBox.addView(head, margins(0, 8, 0, 26));

        historySection = vbox();
        historySection.addView(sectionLabel("PCS ANTERIORES"), margins(0, 0, 0, 10));
        historyBox = vbox();
        historySection.addView(historyBox);
        formBox.addView(historySection, margins(0, 0, 0, 14));

        newTitle = sectionLabelText("OTRO PC");
        formBox.addView((View) newTitle.getParent(), margins(0, 0, 0, 10));
        formBox.addView(label("Dirección del PC", 12, MUTED, false), margins(0, 0, 0, 6));
        addrInput = input("192.168.1.20:8765", InputType.TYPE_CLASS_TEXT);
        formBox.addView(addrInput, margins(0, 0, 0, 12));
        formBox.addView(label("Código de 6 dígitos", 12, MUTED, false), margins(0, 0, 0, 6));
        codeInput = input("000000", InputType.TYPE_CLASS_NUMBER);
        codeInput.setLetterSpacing(0.2f);
        formBox.addView(codeInput, margins(0, 0, 0, 20));

        Button connect = bevelButton("CONECTAR", GOLD, GOLD_D, BG, true, 18);
        connect.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                connect();
            }
        });
        formBox.addView(connect, sized(56, 0, 0, 0, 10));
        connectStatus = label("", 14, MUTED, false);
        connectStatus.setGravity(Gravity.CENTER_HORIZONTAL);
        formBox.addView(connectStatus, margins(0, 4, 0, 8));
        cancelPendingBtn = outlineButton("Cancelar", BORDER_2, TEXT_2, false);
        cancelPendingBtn.setVisibility(View.GONE);
        cancelPendingBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { abortPending("Conexión cancelada.", MUTED); }
        });
        formBox.addView(cancelPendingBtn, sized(48, 0, 0, 0, 12));
        TextView help = label("La dirección y el código aparecen en la ventana de MatchPing en tu PC.", 12, DIM, false);
        help.setGravity(Gravity.CENTER_HORIZONTAL);
        formBox.addView(help, margins(0, 0, 0, 0));
    }

    // ================= PANTALLA 2: CONTROLES =================

    private void buildControlScreen(LinearLayout root) {
        controlBox = vbox();
        root.addView(controlBox);

        // Barra del PC
        LinearLayout bar = vbox();
        bar.setPadding(dp(12), dp(12), dp(10), dp(12));
        bar.setBackground(roundRect(CARD, 14, BORDER));
        LinearLayout row = hbox();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(gemView(40), new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout texts = vbox();
        pcNameView = label("", 16, TEXT, true);
        texts.addView(pcNameView);
        LinearLayout stRow = hbox();
        stRow.setGravity(Gravity.CENTER_VERTICAL);
        connDot = new View(this);
        stRow.addView(connDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        connState = label("", 13, OK, false);
        connState.setTypeface(sansMedium);
        stRow.addView(connState, wrap(6, 0, 0, 0));
        texts.addView(stRow, wrap(0, 4, 0, 0));
        pcAddrView = label("", 12, DIM, false);
        texts.addView(pcAddrView, wrap(0, 2, 0, 0));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.setMargins(dp(12), 0, dp(8), 0);
        row.addView(texts, tl);
        Button disconnect = outlineButton("Desconectar", BORDER_2, TEXT_2, false);
        disconnect.setTextSize(13);
        disconnect.setPadding(dp(14), 0, dp(14), 0);
        disconnect.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Net.setWant(MainActivity.this, false);
                stopService(new Intent(MainActivity.this, ConnectionService.class));
                setStatus("Desconectado del PC.", MUTED);
            }
        });
        row.addView(disconnect, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        bar.addView(row);
        connHint = label("", 12, WARN, false);
        connHint.setVisibility(View.GONE);
        bar.addView(connHint, margins(0, 8, 0, 0));
        controlBox.addView(bar, margins(0, 0, 0, 16));

        // Error del PC
        errorBox = label("", 15, 0xFFF2B8B0, false);
        errorBox.setPadding(dp(14), dp(12), dp(14), dp(12));
        errorBox.setBackground(roundRect(0xFF2B1715, 12, RED_D));
        errorBox.setVisibility(View.GONE);
        errorBox.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                errorUntil = 0;
                v.setVisibility(View.GONE);
            }
        });
        controlBox.addView(errorBox, margins(0, 0, 0, 16));

        // Partida
        controlBox.addView(sectionLabel("PARTIDA ENCONTRADA"), margins(0, 0, 0, 10));
        Button accept = bevelButton("ACEPTAR PARTIDA", GOLD, GOLD_D, BG, true, 22);
        bindCommand(accept, "aceptar", "Aceptar");
        controlBox.addView(accept, sized(72, 0, 0, 0, 22));

        // Señal de preparados
        controlBox.addView(sectionLabel("SEÑAL DE PREPARADOS"), margins(0, 0, 0, 10));
        cuentaBox = hbox();
        cuentaBox.setGravity(Gravity.CENTER_VERTICAL);
        cuentaBox.setPadding(dp(14), dp(10), dp(14), dp(10));
        cuentaBox.setBackground(roundRect(0xFF2A2416, 12, 0xFF6B5220));
        cuentaNum = label("", 28, GOLD, false);
        cuentaNum.setTypeface(cinzelBlack);
        cuentaNum.setMinWidth(dp(44));
        cuentaBox.addView(cuentaNum);
        LinearLayout cuentaTexts = vbox();
        cuentaTitle = label("", 14, GOLD, true);
        cuentaTexts.addView(cuentaTitle);
        cuentaSub = label("", 12, TEXT_2, false);
        cuentaTexts.addView(cuentaSub, wrap(0, 2, 0, 0));
        cuentaBox.addView(cuentaTexts, wrap(12, 0, 0, 0));
        cuentaBox.setVisibility(View.GONE);
        controlBox.addView(cuentaBox, margins(0, 0, 0, 10));
        LinearLayout pair = hbox();
        Button listo = bevelButton("Listo", GREEN, GREEN_D, Color.WHITE, false, 17);
        bindCommand(listo, "listo", "Listo");
        Button noListo = bevelButton("No listo", RED, RED_D, Color.WHITE, false, 17);
        bindCommand(noListo, "nolisto", "No listo");
        pair.addView(listo, half(true, 56));
        pair.addView(noListo, half(false, 56));
        controlBox.addView(pair, margins(0, 0, 0, 10));
        Button ask = outlineButton("Enviar señal de preparados", GOLD_D, GOLD, false);
        bindCommand(ask, "pedir_listo", "Señal de preparados");
        controlBox.addView(ask, sized(52, 0, 0, 0, 10));
        Button see = outlineButton("Ver estado del grupo", BORDER, TEXT, false);
        bindCommand(see, "ver_grupo", "Ver estado del grupo");
        controlBox.addView(see, sized(52, 0, 0, 0, 10));

        groupBox = vbox();
        groupBox.setPadding(dp(12), dp(12), dp(12), dp(12));
        groupBox.setBackground(roundRect(INPUT_BG, 12, BORDER));
        groupLabel = label("", 12, MUTED, false);
        groupBox.addView(groupLabel, margins(0, 0, 0, 10));
        slotsRow = hbox();
        groupBox.addView(slotsRow, margins(0, 0, 0, 0));
        panelView = new ImageView(this);
        panelView.setAdjustViewBounds(true);
        groupBox.addView(panelView, margins(0, 10, 0, 0));
        groupBox.setVisibility(View.GONE);
        controlBox.addView(groupBox, margins(0, 0, 0, 10));

        // Búsqueda
        controlBox.addView(sectionLabel("BÚSQUEDA"), margins(0, 12, 0, 10));
        // Tiempo de búsqueda (lo cuenta el PC desde que ve el botón «Cancelar búsqueda» en Dota)
        searchBox = hbox();
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(14), dp(10), dp(14), dp(10));
        searchBox.setBackground(roundRect(0xFF2A2416, 12, 0xFF6B5220));
        View pulse = new View(this);
        pulse.setBackgroundColor(GOLD);
        pulse.setRotation(45);
        searchBox.addView(pulse, new LinearLayout.LayoutParams(dp(10), dp(10)));
        LinearLayout searchTexts = vbox();
        TextView searchTitle = label("Buscando partida", 14, GOLD, true);
        searchTexts.addView(searchTitle);
        searchSub = label("", 12, TEXT_2, false);
        searchTexts.addView(searchSub, wrap(0, 2, 0, 0));
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        stl.setMargins(dp(14), 0, dp(8), 0);
        searchBox.addView(searchTexts, stl);
        searchTime = label("00:00", 28, GOLD, false);
        searchTime.setTypeface(cinzelBlack);
        searchBox.addView(searchTime);
        searchBox.setVisibility(View.GONE);
        controlBox.addView(searchBox, margins(0, 0, 0, 10));
        searchIdle = label("Sin búsqueda en curso.", 12, DIM, false);
        controlBox.addView(searchIdle, margins(0, 0, 0, 10));
        LinearLayout searchRow = hbox();
        Button search = outlineButton("Buscar partida", GOLD_D, GOLD, true);
        bindCommand(search, "turbo", "Buscar partida");
        Button cancel = outlineButton("Cancelar", BORDER, TEXT, false);
        bindCommand(cancel, "cancelar", "Cancelar");
        searchRow.addView(search, half(true, 52));
        searchRow.addView(cancel, half(false, 52));
        controlBox.addView(searchRow, margins(0, 0, 0, 8));
        controlBox.addView(label("Busca con el último modo que elegiste en Dota.", 12, DIM, false), margins(0, 0, 0, 18));

        status = label("", 13, MUTED, false);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        controlBox.addView(status, margins(0, 0, 0, 16));

        buildSettings();
    }

    private void buildSettings() {
        final Button toggle = outlineButton("Ajustes y diagnóstico   ▾", BORDER, MUTED, false);
        toggle.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        toggle.setPadding(dp(14), 0, dp(14), 0);
        toggle.setTextSize(14);
        controlBox.addView(toggle, sized(48, 0, 0, 0, 10));
        final LinearLayout box = vbox();
        box.setVisibility(View.GONE);
        controlBox.addView(box);
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean show = box.getVisibility() != View.VISIBLE;
                box.setVisibility(show ? View.VISIBLE : View.GONE);
                toggle.setText(show ? "Ajustes y diagnóstico   ▴" : "Ajustes y diagnóstico   ▾");
            }
        });

        final android.widget.CheckBox awake = new android.widget.CheckBox(this);
        awake.setText("Anti-congelamiento en segundo plano (recomendado en Infinix/XOS)");
        awake.setTextColor(TEXT_2);
        awake.setTextSize(13);
        awake.setButtonTintList(ColorStateList.valueOf(GOLD));
        awake.setChecked(Net.keepAwake(this));
        awake.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                Net.setKeepAwake(MainActivity.this, on);
                Net.log(MainActivity.this, on ? "Anti-congelamiento: activado" : "Anti-congelamiento: desactivado");
                ConnectionService.applyKeepAwake();
            }
        });
        box.addView(awake, margins(0, 4, 0, 10));

        Button battery = outlineButton("Permitir en segundo plano", BORDER, TEXT, false);
        battery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }
        });
        box.addView(battery, sized(48, 0, 0, 0, 8));
        Button appInfo = outlineButton("Abrir ajustes de la app", BORDER, TEXT, false);
        appInfo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            }
        });
        box.addView(appInfo, sized(48, 0, 0, 0, 8));
        if (Build.VERSION.SDK_INT >= 34) {
            Button fs = outlineButton("Permitir avisos a pantalla completa", BORDER, TEXT, false);
            fs.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT",
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                    }
                }
            });
            box.addView(fs, sized(48, 0, 0, 0, 8));
        }

        box.addView(sectionLabel("SONIDOS DE ALERTA"), margins(0, 14, 0, 10));
        LinearLayout soundRow = hbox();
        Button sp = outlineButton("▶  Partida", BORDER, TEXT, false);
        sp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playTest("partida"); }
        });
        Button sr = outlineButton("▶  Preparados", BORDER, TEXT, false);
        sr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playTest("preparados"); }
        });
        soundRow.addView(sp, half(true, 48));
        soundRow.addView(sr, half(false, 48));
        box.addView(soundRow, margins(0, 0, 0, 8));
        box.addView(label("Suenan por el canal de alarma: se oyen aunque el móvil esté en silencio.", 12, DIM, false),
                margins(0, 0, 0, 6));

        box.addView(sectionLabel("DIAGNÓSTICO"), margins(0, 14, 0, 8));
        diagView = label("", 12, TEXT_2, false);
        box.addView(diagView, margins(0, 0, 0, 12));
        box.addView(label("Registro de eventos (lo más reciente arriba)", 12, MUTED, false), margins(0, 0, 0, 6));
        logView = label("", 11, TEXT_2, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(dp(10), dp(8), dp(10), dp(8));
        logView.setBackground(roundRect(INPUT_BG, 10, BORDER));
        box.addView(logView, margins(0, 0, 0, 10));
        LinearLayout logRow = hbox();
        Button copy = outlineButton("Copiar diagnóstico", GOLD_D, GOLD, false);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String txt = "MatchPing " + VERSION + " · " + Build.MANUFACTURER + " " + Build.MODEL + " · Android "
                        + Build.VERSION.RELEASE + "\n" + diagView.getText() + "\n--- Registro ---\n" + Net.logText(MainActivity.this);
                ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cb != null) {
                    cb.setPrimaryClip(ClipData.newPlainText("diagnostico", txt));
                    setStatus("Diagnóstico copiado: pégalo en el chat.", OK);
                }
            }
        });
        Button clear = outlineButton("Borrar registro", BORDER, TEXT, false);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Net.clearLog(MainActivity.this);
                ConnectionService.reconnects = 0;
                ConnectionService.lastDropTime = 0;
            }
        });
        logRow.addView(copy, half(true, 48));
        logRow.addView(clear, half(false, 48));
        box.addView(logRow, margins(0, 0, 0, 6));
        Button legal = outlineButton("Términos y avisos legales", BORDER, TEXT, false);
        legal.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLegal(); }
        });
        box.addView(legal, sized(48, 0, 10, 0, 6));
    }

    // ================= TÉRMINOS Y AVISOS LEGALES =================

    private static final String LEGAL_VERSION = "2026-11-05";   // subirla si cambian los textos: se vuelve a pedir aceptación
    private LinearLayout legalScreen;
    private ScrollView legalScroll;
    private final java.util.List<View> legalSections = new java.util.ArrayList<View>();
    private LinearLayout acceptScreen;

    private String readAsset(String name) {
        try {
            java.io.InputStream in = getAssets().open(name);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            in.close();
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "## Términos y avisos legales\nNo se encontró el texto legal. Reinstala MatchPing.";
        }
    }

    /** Convierte **negrita** del texto legal en formato de Android. */
    private CharSequence rich(String line) {
        String h = line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        StringBuilder sb = new StringBuilder();
        String[] parts = h.split("\\*\\*", -1);
        for (int i = 0; i < parts.length; i++) {
            sb.append(i % 2 == 1 ? "<b>" + parts[i] + "</b>" : parts[i]);
        }
        return android.text.Html.fromHtml(sb.toString(), android.text.Html.FROM_HTML_MODE_LEGACY);
    }

    private void buildLegalScreen(FrameLayout frame) {
        legalScreen = vbox();
        legalScreen.setBackgroundColor(BG);
        legalScreen.setClickable(true);
        legalScreen.setVisibility(View.GONE);
        legalScreen.setPadding(dp(20), dp(20), dp(20), dp(12));

        LinearLayout head = hbox();
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleRow = sectionLabel("TÉRMINOS Y AVISOS LEGALES");
        head.addView(titleRow, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button close = outlineButton("Cerrar", BORDER_2, TEXT_2, false);
        close.setTextSize(13);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { legalScreen.setVisibility(View.GONE); }
        });
        head.addView(close, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        legalScreen.addView(head, margins(0, 0, 0, 10));
        legalScreen.addView(label("MatchPing es una app no oficial, sin relación con Valve, Dota 2 ni Steam. Úsala bajo tu responsabilidad.",
                12, MUTED, false), margins(0, 0, 0, 12));

        LinearLayout tabs = hbox();
        String[] names = {"Términos", "Privacidad", "Aviso legal"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            Button t = outlineButton(names[i], i == 0 ? GOLD_D : BORDER, i == 0 ? GOLD : TEXT, false);
            t.setTextSize(13);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (idx < legalSections.size()) {
                        legalScroll.smoothScrollTo(0, legalSections.get(idx).getTop());
                    }
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            lp.setMargins(i == 0 ? 0 : dp(4), 0, i == names.length - 1 ? 0 : dp(4), 0);
            tabs.addView(t, lp);
        }
        legalScreen.addView(tabs, margins(0, 0, 0, 12));

        legalScroll = new ScrollView(this);
        legalScroll.setBackground(roundRect(BG_ALERT, 12, BORDER));
        LinearLayout content = vbox();
        content.setPadding(dp(16), dp(6), dp(16), dp(16));
        for (String line : readAsset("legal.txt").split("\n")) {
            if (line.trim().length() == 0) {
                continue;
            }
            if (line.startsWith("## ")) {
                TextView h = label(line.substring(3), 16, GOLD, false);
                h.setTypeface(cinzelBold);
                content.addView(h, margins(0, 16, 0, 6));
                legalSections.add(h);
            } else if (line.startsWith("### ")) {
                content.addView(label(line.substring(4), 14, TEXT, true), margins(0, 10, 0, 2));
            } else if (line.startsWith("- ")) {
                TextView li = label("", 13, TEXT_2, false);
                li.setText(rich("•  " + line.substring(2)));
                content.addView(li, margins(10, 2, 0, 2));
            } else {
                TextView p = label("", 13, TEXT_2, false);
                p.setText(rich(line));
                content.addView(p, margins(0, 2, 0, 4));
            }
        }
        legalScroll.addView(content);
        legalScreen.addView(legalScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView contact = label("MatchPing " + VERSION + " · Contacto: knstoreec@gmail.com", 11, DIM, false);
        legalScreen.addView(contact, margins(0, 10, 0, 0));

        frame.addView(legalScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showLegal() {
        legalScreen.setVisibility(View.VISIBLE);
        legalScroll.scrollTo(0, 0);
    }

    /** Aviso que hay que aceptar la primera vez (y cuando cambian los textos legales). */
    private void buildAcceptScreen(FrameLayout frame) {
        acceptScreen = vbox();
        acceptScreen.setBackgroundColor(BG);
        acceptScreen.setClickable(true);
        acceptScreen.setGravity(Gravity.CENTER_HORIZONTAL);
        acceptScreen.setPadding(dp(24), dp(40), dp(24), dp(28));

        acceptScreen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        acceptScreen.addView(gemView(72));
        TextView word = label("MATCHPING", 26, GOLD, false);
        word.setTypeface(cinzelBlack);
        word.setLetterSpacing(0.05f);
        acceptScreen.addView(word, wrap(0, 10, 0, 22));
        TextView title = label("Antes de empezar", 20, TEXT, true);
        acceptScreen.addView(title, wrap(0, 0, 0, 12));
        TextView msg = label("", 15, TEXT_2, false);
        msg.setText(rich("MatchPing actúa sobre Dota 2 **solo cuando tú lo pides**. Aun así, Steam prohíbe las macros y "
                + "**Valve podría sancionar tu cuenta**: lo usas bajo tu propia responsabilidad.\n\n"
                + "Tus datos no salen de tu móvil y tu PC.\n\n"
                + "Al continuar aceptas los Términos y condiciones, la Política de privacidad y el Aviso legal."));
        msg.setGravity(Gravity.CENTER_HORIZONTAL);
        acceptScreen.addView(msg, margins(0, 0, 0, 0));
        acceptScreen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        Button read = outlineButton("Leer términos", GOLD_D, GOLD, false);
        read.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLegal(); }
        });
        acceptScreen.addView(read, sized(50, 0, 0, 0, 10));
        Button ok = bevelButton("ACEPTAR Y CONTINUAR", GOLD, GOLD_D, BG, true, 17);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                getSharedPreferences(Net.PREFS, MODE_PRIVATE).edit().putString("legal_ok", LEGAL_VERSION).apply();
                acceptScreen.setVisibility(View.GONE);
            }
        });
        acceptScreen.addView(ok, sized(58, 0, 0, 0, 6));
        TextView exit = label("Salir", 14, MUTED, false);
        exit.setGravity(Gravity.CENTER);
        exit.setMinHeight(dp(44));
        exit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        acceptScreen.addView(exit, margins(0, 0, 0, 0));

        boolean accepted = LEGAL_VERSION.equals(getSharedPreferences(Net.PREFS, MODE_PRIVATE).getString("legal_ok", ""));
        acceptScreen.setVisibility(accepted ? View.GONE : View.VISIBLE);
        frame.addView(acceptScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    public void onBackPressed() {
        if (legalScreen != null && legalScreen.getVisibility() == View.VISIBLE) {
            legalScreen.setVisibility(View.GONE);
            return;
        }
        super.onBackPressed();
    }

    // ================= PANTALLA COMPLETA DE ALERTA =================

    private void buildAlertScreen(FrameLayout frame) {
        alertScreen = vbox();
        alertScreen.setBackgroundColor(BG_ALERT);
        alertScreen.setPadding(dp(24), dp(48), dp(24), dp(32));
        alertScreen.setGravity(Gravity.CENTER_HORIZONTAL);
        alertScreen.setClickable(true);   // no deja tocar lo que hay debajo
        alertScreen.setVisibility(View.GONE);

        alertPc = label("", 13, MUTED, false);
        alertPc.setTypeface(cinzelBold);
        alertPc.setLetterSpacing(0.18f);
        alertScreen.addView(alertPc, wrap(0, 0, 0, 0));

        alertScreen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        FrameLayout rings = new FrameLayout(this);
        View r1 = new View(this);
        r1.setBackground(ring(0xFF3A3220));
        rings.addView(r1, new FrameLayout.LayoutParams(dp(220), dp(220), Gravity.CENTER));
        View r2 = new View(this);
        r2.setBackground(ring(0xFF6B5220));
        rings.addView(r2, new FrameLayout.LayoutParams(dp(180), dp(180), Gravity.CENTER));
        ImageView gem = gemView(130);
        rings.addView(gem, new FrameLayout.LayoutParams(dp(130), dp(130), Gravity.CENTER));
        alertScreen.addView(rings, new LinearLayout.LayoutParams(dp(220), dp(220)));

        alertTitleView = label("", 32, GOLD, false);
        alertTitleView.setTypeface(cinzelBlack);
        alertTitleView.setLetterSpacing(0.04f);
        alertTitleView.setGravity(Gravity.CENTER_HORIZONTAL);
        alertTitleView.setLineSpacing(0, 1.05f);
        alertScreen.addView(alertTitleView, wrap(0, 28, 0, 10));
        alertMsg = label("", 15, TEXT_2, false);
        alertMsg.setGravity(Gravity.CENTER_HORIZONTAL);
        alertScreen.addView(alertMsg, wrap(0, 0, 0, 0));
        alertCount = label("", 20, GOLD, false);
        alertCount.setTypeface(cinzelBlack);
        alertCount.setGravity(Gravity.CENTER_HORIZONTAL);
        alertScreen.addView(alertCount, wrap(0, 14, 0, 0));

        alertScreen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        alertMain = bevelButton("ACEPTAR", GOLD, GOLD_D, BG, true, 24);
        alertMain.setLetterSpacing(0.1f);
        alertScreen.addView(alertMain, sized(76, 0, 0, 0, 14));
        alertPair = hbox();
        alertYes = bevelButton("Listo", GREEN, GREEN_D, Color.WHITE, false, 20);
        alertNo = bevelButton("No listo", RED, RED_D, Color.WHITE, false, 20);
        alertPair.addView(alertYes, half(true, 72));
        alertPair.addView(alertNo, half(false, 72));
        alertScreen.addView(alertPair, margins(0, 0, 0, 14));
        View.OnClickListener answer = new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                Object[] t = (Object[]) v.getTag();
                if (t != null) {
                    send((String) t[0], (String) t[1]);
                }
            }
        };
        alertMain.setOnClickListener(answer);
        alertYes.setOnClickListener(answer);
        alertNo.setOnClickListener(answer);

        TextView mute = label("Silenciar y cerrar", 14, MUTED, false);
        mute.setGravity(Gravity.CENTER);
        mute.setMinHeight(dp(44));
        mute.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ConnectionService.silence(ConnectionService.alertNid);
            }
        });
        alertScreen.addView(mute, margins(0, 0, 0, 0));
        TextView note = label("La alarma suena hasta que respondas", 12, DIM, false);
        note.setGravity(Gravity.CENTER_HORIZONTAL);
        alertScreen.addView(note, margins(0, 2, 0, 0));

        frame.addView(alertScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void refreshAlert() {
        int nid = ConnectionService.alertNid;
        if (nid == 0) {
            if (alertScreen.getVisibility() == View.VISIBLE) {
                alertScreen.setVisibility(View.GONE);
                getWindow().setStatusBarColor(BG);
                getWindow().setNavigationBarColor(BG);
            }
            alertShown = 0;
            return;
        }
        if (alertShown != nid) {
            alertShown = nid;
            String title = ConnectionService.alertTitle == null ? "" : ConnectionService.alertTitle.toUpperCase(Locale.getDefault());
            int cut = title.lastIndexOf(' ');
            alertTitleView.setText(cut > 0 ? title.substring(0, cut) + "\n" + title.substring(cut + 1) : title);
            alertMsg.setText(ConnectionService.alertMessage);
            String name = Net.nameFor(this, Net.addr(this));
            alertPc.setText("◆  " + (name.length() > 0 ? name : "TU PC").toUpperCase(Locale.getDefault()) + "  ◆");
            boolean two = ConnectionService.alert2Label != null && ConnectionService.alert2Label.length() > 0;
            alertMain.setVisibility(two ? View.GONE : View.VISIBLE);
            alertPair.setVisibility(two ? View.VISIBLE : View.GONE);
            alertMain.setText(ConnectionService.alert1Label.toUpperCase(Locale.getDefault()));
            alertMain.setTag(new Object[]{ConnectionService.alert1Cmd, ConnectionService.alert1Label});
            alertYes.setText(ConnectionService.alert1Label);
            alertYes.setTag(new Object[]{ConnectionService.alert1Cmd, ConnectionService.alert1Label});
            alertNo.setText(ConnectionService.alert2Label);
            alertNo.setTag(new Object[]{ConnectionService.alert2Cmd, ConnectionService.alert2Label});
            alertScreen.setVisibility(View.VISIBLE);
            getWindow().setStatusBarColor(BG_ALERT);
            getWindow().setNavigationBarColor(BG_ALERT);
        }
        long left = ConnectionService.countdownEnd - System.currentTimeMillis();
        if (nid == 3 && left > 0) {
            alertCount.setText(((left + 999) / 1000) + " s");
            alertCount.setVisibility(View.VISIBLE);
        } else {
            alertCount.setVisibility(View.GONE);
        }
    }

    // ---------- Ciclo de vida ----------

    @Override
    protected void onResume() {
        super.onResume();
        ConnectionService.uiVisible = true;
        if (ConnectionService.running) {
            Net.log(this, "App en primer plano");
        }
        if (Net.want(this) && Net.addr(this).length() > 0 && !ConnectionService.running) {
            startForegroundService(new Intent(this, ConnectionService.class));
        }
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        ConnectionService.uiVisible = false;
        if (ConnectionService.running) {
            Net.log(this, "App en segundo plano");
        }
        handler.removeCallbacks(tick);
        super.onPause();
    }

    // ---------- Lógica ----------

    private void refreshState() {
        if (errorBox.getVisibility() == View.VISIBLE && System.currentTimeMillis() > errorUntil) {
            errorBox.setVisibility(View.GONE);
        }
        updateDiag();
        refreshConnection();
        refreshAlert();
        long now = System.currentTimeMillis();
        long end = ConnectionService.countdownEnd;
        long hideAt = ConnectionService.hideAt;
        if (now < hideAt) {
            String ans = ConnectionService.myAnswer;
            if (now < end) {
                cuentaNum.setText(String.valueOf((end - now + 999) / 1000));
                cuentaTitle.setText("segundos para responder");
            } else {
                cuentaNum.setText("0");
                cuentaTitle.setText("Tiempo agotado");
            }
            if ("listo".equals(ans)) {
                cuentaSub.setText("Tu respuesta: listo");
            } else if ("nolisto".equals(ans)) {
                cuentaSub.setText("Tu respuesta: no listo");
            } else {
                cuentaSub.setText(now < end ? "Sin respuesta cuenta como no listo" : "Sin respuesta: cuenta como no listo");
            }
            cuentaBox.setVisibility(View.VISIBLE);
        } else {
            cuentaBox.setVisibility(View.GONE);
        }
        long since = ConnectionService.searchStart;
        boolean searching = since > 0 && ConnectionService.running && "Conectado".equals(ConnectionService.state);
        if (searching) {
            searchTime.setText(clock(Math.max(0, now - since) / 1000));
            searchSub.setText("Desde las " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(since)));
        }
        searchBox.setVisibility(searching ? View.VISIBLE : View.GONE);
        searchIdle.setVisibility(searching ? View.GONE : View.VISIBLE);
        long until = Math.max(hideAt, ConnectionService.panelTime + ConnectionService.hideMs);
        if (ConnectionService.panel != null && now < until) {
            if (ConnectionService.panelTime != panelShown) {
                panelShown = ConnectionService.panelTime;
                panelView.setImageBitmap(ConnectionService.panel);
                String when = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(panelShown));
                groupLabel.setText("Estado del grupo · " + when);
                buildSlots(ConnectionService.panelStates);
            }
            groupBox.setVisibility(View.VISIBLE);
        } else {
            groupBox.setVisibility(View.GONE);
            panelShown = 0;
        }
    }

    /** 125 → «02:05»; 3725 → «1:02:05». */
    private static String clock(long s) {
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.US, "%02d:%02d", m, sec);
    }

    /** Un rombo por jugador: verde listo, rojo no listo, gris esperando. */
    private void buildSlots(String[] states) {
        StringBuilder key = new StringBuilder();
        for (String s : states) {
            key.append(s).append('|');
        }
        if (key.toString().equals(slotsShown)) {
            return;
        }
        slotsShown = key.toString();
        slotsRow.removeAllViews();
        slotsRow.setVisibility(states.length > 0 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < states.length; i++) {
            LinearLayout cell = vbox();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, dp(8), 0, dp(8));
            cell.setBackground(roundRect(CARD, 8, 0));
            int c = "listo".equals(states[i]) ? GREEN : ("no listo".equals(states[i]) ? RED : SLOT_WAIT);
            View d = new View(this);
            d.setBackgroundColor(c);
            d.setRotation(45);
            cell.addView(d, new LinearLayout.LayoutParams(dp(14), dp(14)));
            TextView t = label("J" + (i + 1), 12, TEXT_2, false);
            cell.addView(t, wrap(0, 8, 0, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(i == 0 ? 0 : dp(3), 0, i == states.length - 1 ? 0 : dp(3), 0);
            slotsRow.addView(cell, lp);
        }
    }

    /** Conectado: pantalla de controles. Desconectado o conectando: pantalla de conexión. */
    private void refreshConnection() {
        if (pendingAddr != null) {
            checkPending();
        }
        boolean want = Net.want(this) && Net.addr(this).length() > 0 && pendingAddr == null;
        cancelPendingBtn.setVisibility(pendingAddr != null ? View.VISIBLE : View.GONE);
        int wanted = want ? 2 : 1;
        String gave = ConnectionService.gaveUp;
        if (!want && pendingAddr == null && gave.length() > 0) {
            // Estaba conectado y no logró reconectar en 4 intentos: vuelve al menú principal con el motivo
            ConnectionService.gaveUp = "";
            String addr = Net.addr(this);
            String name = Net.nameFor(this, addr);
            setStatus("Se perdió la conexión con " + (name.length() > 0 ? name : addr) + ". " + gave
                    + " Toca el PC en la lista para volver a conectar.", BAD);
        }
        if (screen != wanted) {
            screen = wanted;
            controlBox.setVisibility(want ? View.VISIBLE : View.GONE);
            formBox.setVisibility(want ? View.GONE : View.VISIBLE);
            scrollView.scrollTo(0, 0);
        }
        if (want) {
            String addr = Net.addr(this);
            String name = Net.nameFor(this, addr);
            pcNameView.setText(name.length() > 0 ? name : "Tu PC");
            pcAddrView.setText(addr);
            String s = ConnectionService.running ? ConnectionService.state : "Conectando…";
            boolean ok = "Conectado".equals(s);
            connState.setText(ok ? "Conectado" : s);
            connState.setTextColor(ok ? OK : WARN);
            connDot.setBackground(oval(ok ? OK : WARN));
            long now = System.currentTimeMillis();
            if (ok) {
                notConnectedSince = 0;
            } else if (notConnectedSince == 0) {
                notConnectedSince = now;
            }
            String hint = "";
            if ("Código incorrecto".equals(s)) {
                hint = "El código del PC cambió. Pulsa Desconectar y conéctate con el código nuevo.";
            } else if (!ok && notConnectedSince > 0 && now - notConnectedSince > 20000) {
                hint = "No responde. ¿Está abierto MatchPing en el PC y en la misma wifi? Si la IP cambió, "
                        + "pulsa Desconectar y escribe la nueva.";
            }
            connHint.setText(hint);
            connHint.setVisibility(hint.length() > 0 ? View.VISIBLE : View.GONE);
        } else {
            notConnectedSince = 0;
            if (pendingAddr != null) {
                int n = ConnectionService.running ? Math.max(1, ConnectionService.attempt) : 1;
                connectStatus.setText("Conectando con " + pendingLabel + "…  intento " + n + " de "
                        + ConnectionService.MAX_TRIES);
                connectStatus.setTextColor(MUTED);
            }
            if (historyShown != Net.historyVersion || historyBox.getChildCount() == 0 && Net.history(this).length() > 0) {
                buildHistory();
            }
        }
    }

    private void buildHistory() {
        historyShown = Net.historyVersion;
        historyBox.removeAllViews();
        JSONArray arr = Net.history(this);
        historySection.setVisibility(arr.length() > 0 ? View.VISIBLE : View.GONE);
        newTitle.setText(arr.length() > 0 ? "OTRO PC" : "NUEVO PC");
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            final String addr = o.optString("addr");
            final String code = o.optString("code");
            String name = o.optString("name", "");
            long last = o.optLong("last", 0);

            LinearLayout row = hbox();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(4), dp(12));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22F0C46A),
                    roundRect(CARD, 12, BORDER), roundRect(Color.WHITE, 12, 0)));

            FrameLayout iconBox = new FrameLayout(this);
            iconBox.setBackground(roundRect(RAISED, 10, 0));
            ImageView pc = new ImageView(this);
            int pcRes = getResources().getIdentifier("ic_pc", "drawable", getPackageName());
            if (pcRes != 0) {
                pc.setImageResource(pcRes);
            }
            iconBox.addView(pc, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            row.addView(iconBox, new LinearLayout.LayoutParams(dp(40), dp(40)));

            LinearLayout texts = vbox();
            texts.addView(label(name.length() > 0 ? name : addr, 16, TEXT, true));
            String sub = name.length() > 0 ? addr : "";
            if (last > 0) {
                sub += (sub.length() > 0 ? " · " : "") + when(last);
            }
            if (sub.length() > 0) {
                texts.addView(label(sub, 12, MUTED, false), wrap(0, 3, 0, 0));
            }
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tl.setMargins(dp(12), 0, 0, 0);
            row.addView(texts, tl);

            TextView x = label("✕", 17, DIM, false);
            x.setGravity(Gravity.CENTER);
            x.setContentDescription("Quitar del historial");
            x.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Net.forget(MainActivity.this, addr);
                    buildHistory();
                }
            });
            row.addView(x, new LinearLayout.LayoutParams(dp(44), dp(44)));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    connectWith(addr, code, false);
                }
            });
            historyBox.addView(row, margins(0, 0, 0, 10));
        }
    }

    private String when(long t) {
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
        Date d = new Date(t);
        if (day.format(d).equals(day.format(new Date()))) {
            return "hoy " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(d);
        }
        return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(d);
    }

    private void connect() {
        String addr = Net.normalizeAddr(addrInput.getText().toString());
        String code = codeInput.getText().toString().trim();
        if (addr.length() == 0) {
            setStatus("Escribe la dirección que muestra MatchPing en el PC.", WARN);
            return;
        }
        if (code.length() == 0) {
            setStatus("Escribe el código que muestra MatchPing en el PC.", WARN);
            return;
        }
        connectWith(addr, code, true);
    }

    /** Mientras conecta se queda en la pantalla de conexión; checkPending decide si avanza o falla. */
    private void connectWith(String addr, String code, boolean isNew) {
        String name = Net.nameFor(this, addr);
        pendingAddr = addr;
        pendingCode = code;
        pendingNew = isNew;
        pendingLabel = name.length() > 0 ? name : addr;
        pendingSince = System.currentTimeMillis();
        ConnectionService.pcName = "";
        ConnectionService.state = "Conectando…";   // no confundir con el estado de una conexión anterior
        ConnectionService.gaveUp = "";
        ConnectionService.attempt = 1;
        ConnectionService.searchStart = 0;
        Net.save(this, addr, code);
        Net.setWant(this, true);
        notConnectedSince = 0;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(addrInput.getWindowToken(), 0);
        }
        Intent svc = new Intent(this, ConnectionService.class);
        stopService(svc);               // reinicia con los datos nuevos
        startForegroundService(svc);
        PowerManager pmx = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pmx != null && !pmx.isIgnoringBatteryOptimizations(getPackageName())) {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) { }
        }
        setStatus("Conectando con " + pendingLabel + "…", MUTED);
    }

    private void checkPending() {
        String s = ConnectionService.running ? ConnectionService.state : "";
        long now = System.currentTimeMillis();
        if ("Conectado".equals(s)) {
            Net.remember(this, pendingAddr, pendingCode);
            Net.setName(this, pendingAddr, ConnectionService.pcName);
            if (pendingNew) {
                addrInput.setText("");
                codeInput.setText("");
            }
            pendingAddr = null;
            setStatus("Conectado", OK);
        } else if ("Código incorrecto".equals(s)) {
            ConnectionService.gaveUp = "";
            abortPending("Código incorrecto para " + pendingLabel
                    + ". Escribe el código que muestra ahora MatchPing en el PC.", BAD);
        } else if (ConnectionService.gaveUp.length() > 0 || now - pendingSince > CONNECT_TIMEOUT_MS) {
            ConnectionService.gaveUp = "";
            abortPending("No se pudo conectar con " + pendingLabel + " tras " + ConnectionService.MAX_TRIES
                    + " intentos. ¿Está abierto MatchPing en el PC y en la misma wifi? Si la IP cambió, escríbela de nuevo.", BAD);
        }
    }

    private void abortPending(String msg, int color) {
        String addr = pendingAddr;
        String code = pendingCode;
        boolean wasNew = pendingNew;
        pendingAddr = null;
        Net.setWant(this, false);
        stopService(new Intent(this, ConnectionService.class));
        if (!wasNew && addr != null && addrInput.getText().length() == 0) {
            // facilita corregir: deja los datos del PC del historial en el formulario
            addrInput.setText(addr);
            codeInput.setText(code);
        }
        setStatus(msg, color);
    }

    private void bindCommand(Button b, final String cmd, final String label) {
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                send(cmd, label);
            }
        });
    }

    private void send(final String cmd, final String label) {
        if (Net.addr(this).length() == 0) {
            setStatus("Primero conecta con tu PC.", WARN);
            return;
        }
        long left = ConnectionService.countdownEnd - System.currentTimeMillis();
        if ("pedir_listo".equals(cmd) && left > 0) {
            String msg = "Ya hay una señal de preparados en curso (quedan " + ((left + 999) / 1000) + " s). Espera a que termine.";
            setStatus(msg, WARN);
            showError(msg);
            return;
        }
        setStatus("Enviando " + label + "…", MUTED);
        new Thread(new Runnable() {
            @Override public void run() {
                final Net.Result res = Net.post(MainActivity.this, cmd);
                if (res.ok) {
                    if ("listo".equals(cmd) || "nolisto".equals(cmd)) {
                        ConnectionService.myAnswer = cmd;
                        ConnectionService.silence(3);
                    }
                    if ("aceptar".equals(cmd)) {
                        ConnectionService.silence(2);
                    }
                }
                final String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (res.ok) {
                            String msg = res.msg.length() > 0 ? res.msg : "hecho";
                            setStatus(label + ": " + msg + " · " + time, OK);
                        } else {
                            String msg = res.msg.length() > 0 ? res.msg : "No se pudo completar la orden.";
                            setStatus(label + ": " + msg + " · " + time, WARN);
                            showError(msg);
                        }
                    }
                });
            }
        }).start();
    }

    private void showError(String msg) {
        errorBox.setText(msg + "\n(toca para cerrar)");
        errorBox.setVisibility(View.VISIBLE);
        errorUntil = System.currentTimeMillis() + 15000;
        errorBox.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        scrollView.smoothScrollTo(0, 0);
    }

    private void applyAlertFlags() {
        if (getIntent() != null && getIntent().getBooleanExtra("alerta", false) && Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyAlertFlags();
    }

    /** Muestra por que podria cortarse la conexion en segundo plano y cuando fue la ultima caida. */
    private void updateDiag() {
        StringBuilder sb = new StringBuilder();
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean sinRestriccion = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        sb.append(sinRestriccion ? "✅ Batería: sin restricciones\n"
                : "⚠️ Batería: optimizada (puede cortar la conexión en segundo plano)\n");
        if (Build.VERSION.SDK_INT >= 28) {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            sb.append(am != null && am.isBackgroundRestricted()
                    ? "⚠️ Restricción de segundo plano ACTIVA para esta app\n"
                    : "✅ Sin restricción de segundo plano\n");
        }
        NotificationManager nmg = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        sb.append(nmg != null && nmg.areNotificationsEnabled() ? "✅ Avisos activados\n" : "⚠️ Avisos DESACTIVADOS para esta app\n");
        if (ConnectionService.running && ConnectionService.lastDataTime > 0) {
            long ago = (System.currentTimeMillis() - ConnectionService.lastDataTime) / 1000;
            sb.append("Último dato del PC: hace ").append(ago).append(" s\n");
        }
        sb.append("Reconexiones: ").append(ConnectionService.reconnects);
        if (ConnectionService.lastDropTime > 0) {
            sb.append("  ·  última caída ")
                    .append(new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(ConnectionService.lastDropTime)))
                    .append("\nMotivo: ").append(ConnectionService.lastError);
        }
        diagView.setText(sb.toString());
        String lg = Net.logText(this);
        logView.setText(lg.length() > 0 ? lg : "(vacío)");
    }

    private android.media.MediaPlayer testPlayer;

    /** Reproduce una vez el sonido de alerta incluido en la app. */
    private void playTest(String name) {
        if (testPlayer != null) {
            try { testPlayer.stop(); } catch (Exception ignored) { }
            testPlayer.release();
            testPlayer = null;
        }
        try {
            android.media.MediaPlayer p = new android.media.MediaPlayer();
            p.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            p.setDataSource(this, Uri.parse("android.resource://" + getPackageName() + "/raw/" + name));
            p.prepare();
            p.start();
            testPlayer = p;
        } catch (Exception e) {
            setStatus("No se pudo reproducir el sonido.", WARN);
        }
    }

    private void setStatus(String text, int color) {
        status.setText(text);
        status.setTextColor(color);
        connectStatus.setText(text);
        connectStatus.setTextColor(color);
    }

    // ---------- Ayudas de interfaz ----------

    private void loadFonts() {
        try {
            cinzelBlack = Typeface.createFromAsset(getAssets(), "fonts/cinzel_black.ttf");
            cinzelBold = Typeface.createFromAsset(getAssets(), "fonts/cinzel_bold.ttf");
        } catch (Exception ignored) { }
        sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    private int dp(int v) {
        return (int) (v * density + 0.5f);
    }

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout hbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout.LayoutParams half(boolean left, int heightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(heightDp), 1f);
        lp.setMargins(left ? 0 : dp(5), 0, left ? dp(5) : 0, 0);
        return lp;
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    private LinearLayout.LayoutParams sized(int heightDp, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp));
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    private LinearLayout.LayoutParams wrap(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setLineSpacing(0, 1.15f);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return tv;
    }

    /** Rótulo de sección: rombo dorado + texto en Cinzel con espaciado. */
    private LinearLayout sectionLabel(String text) {
        return (LinearLayout) sectionLabelText(text).getParent();
    }

    private TextView sectionLabelText(String text) {
        LinearLayout row = hbox();
        row.setGravity(Gravity.CENTER_VERTICAL);
        View d = new View(this);
        d.setBackgroundColor(GOLD_M);
        d.setRotation(45);
        row.addView(d, new LinearLayout.LayoutParams(dp(6), dp(6)));
        TextView t = label(text, 12, LABEL, false);
        t.setTypeface(cinzelBold);
        t.setLetterSpacing(0.14f);
        row.addView(t, wrap(9, 0, 0, 0));
        return t;
    }

    private ImageView gemView(int sizeDp) {
        ImageView iv = new ImageView(this);
        int res = getResources().getIdentifier("gema", "drawable", getPackageName());
        if (res != 0) {
            iv.setImageResource(res);
        }
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0xFF5E6672);
        e.setTextColor(TEXT);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setInputType(type | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setPadding(dp(14), 0, dp(14), 0);
        e.setMinHeight(dp(50));
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{android.R.attr.state_focused}, roundRect(INPUT_BG, 10, GOLD_M));
        st.addState(new int[]{}, roundRect(INPUT_BG, 10, BORDER));
        e.setBackground(st);
        return e;
    }

    private GradientDrawable roundRect(int fill, int radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) {
            g.setStroke(dp(1), stroke);
        }
        return g;
    }

    private GradientDrawable oval(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        return g;
    }

    private GradientDrawable ring(int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.TRANSPARENT);
        g.setStroke(dp(1), stroke);
        return g;
    }

    /** Botón con relieve: color principal sobre un borde inferior más oscuro (efecto metal). */
    private Button bevelButton(String text, int fill, int edge, int textColor, boolean cinzel, int sp) {
        Button b = baseButton(text, textColor, sp);
        if (cinzel) {
            b.setTypeface(cinzelBlack);
            b.setLetterSpacing(0.08f);
        } else {
            b.setTypeface(Typeface.DEFAULT_BOLD);
        }
        LayerDrawable layers = new LayerDrawable(new Drawable[]{roundRect(edge, 12, 0), roundRect(fill, 12, 0)});
        layers.setLayerInset(1, 0, 0, 0, dp(4));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), layers, roundRect(Color.WHITE, 12, 0)));
        b.setPadding(dp(12), 0, dp(12), dp(4));
        return b;
    }

    /** Botón secundario: fondo piedra con borde fino. */
    private Button outlineButton(String text, int stroke, int textColor, boolean bold) {
        Button b = baseButton(text, textColor, 15);
        b.setTypeface(bold ? Typeface.DEFAULT_BOLD : sansMedium);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22F0C46A),
                roundRect(CARD, 12, stroke), roundRect(Color.WHITE, 12, 0)));
        return b;
    }

    private Button baseButton(String text, int textColor, int sp) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(sp);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        b.setPadding(dp(12), 0, dp(12), 0);
        return b;
    }
}
