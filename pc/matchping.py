"""
MatchPing - app de PC (Windows).

Vigila la pantalla de Dota 2 buscando botones por imagen, avisa al movil por la red wifi
local y hace clic cuando el movil lo ordena. No usa internet ni ntfy.

Datos del usuario (config.json y recortes de los botones):
  - instalado (.exe): %LOCALAPPDATA%\\MatchPing
  - desde el código (iniciar.bat): junto a este archivo
"""

VERSION = "1.2.0"

import base64
import ctypes
import json
import os
import queue
import secrets
import sys
import threading
import time
import tkinter as tk
from tkinter import font as tkfont
from tkinter import messagebox

import cv2
import mss
import numpy as np
import pyautogui

from matchping_core import Hub, local_ip

try:
    ctypes.windll.user32.SetProcessDPIAware()   # capturas y clics en los mismos pixeles
except Exception:
    pass
pyautogui.FAILSAFE = False
MSS = getattr(mss, "MSS", None) or mss.mss

FROZEN = getattr(sys, "frozen", False)


def data_dir() -> str:
    """Carpeta de datos del usuario. Instalado: %LOCALAPPDATA%\\MatchPing (se conserva al actualizar)."""
    if not FROZEN:
        return os.path.dirname(os.path.abspath(__file__))
    root = os.environ.get("LOCALAPPDATA") or os.path.join(os.path.expanduser("~"), ".local", "share")
    path = os.path.join(root, "MatchPing")
    os.makedirs(path, exist_ok=True)
    return path


BASE = data_dir()
CONFIG = os.path.join(BASE, "config.json")

if FROZEN:
    # Sin consola: los errores inesperados quedan en un archivo para poder revisarlos
    try:
        sys.stderr = open(os.path.join(BASE, "errores.log"), "a", encoding="utf-8", buffering=1)
        sys.stdout = sys.stderr
    except Exception:
        pass

FILES = {
    "aceptar": "accept.png", "listo": "ready.png", "nolisto": "notready.png",
    "jugar": "jugar.png", "buscar": "buscar.png", "cancelar": "cancelar.png",
    "pedir_listo": "pedir_listo.png",
}
CLICK_COMMANDS = {"aceptar": "Aceptada", "listo": "Marcado como listo", "nolisto": "Marcado como no listo",
                  "pedir_listo": "Señal de preparados enviada"}
NAMES = {
    "aceptar": "Aceptar partida", "listo": "Listo", "nolisto": "No listo", "jugar": "Jugar a Dota",
    "buscar": "Buscar partida", "cancelar": "Cancelar búsqueda", "pedir_listo": "Enviar señal de preparados",
}
SEQUENCES = {
    "turbo": {"label": "Buscar partida", "steps": ["jugar", "buscar"], "done": "Buscando partida (último modo elegido en Dota)."},
    "cancelar": {"label": "Cancelar", "steps": ["cancelar"], "done": "Búsqueda cancelada."},
}
EVENTS = [
    {"name": "partida", "triggers": ["aceptar"], "buttons": [("Aceptar", "aceptar")],
     "title": "Partida encontrada", "message": "Toca Aceptar antes de que se acabe el tiempo."},
    {"name": "preparados", "triggers": ["listo", "nolisto"], "buttons": [("Listo", "listo"), ("No listo", "nolisto")],
     "title": "Señal de preparados", "message": "Te piden confirmar. ¿Estás listo?"},
]


def load_config() -> dict:
    cfg = {}
    if os.path.exists(CONFIG):
        try:
            with open(CONFIG, "r", encoding="utf-8") as f:
                cfg = json.load(f)
        except Exception:
            cfg = {}
    changed = False
    for key, default in (("code", "".join(secrets.choice("0123456789") for _ in range(6))),
                         ("port", 8765), ("threshold", 0.80), ("monitor", 1),
                         ("check_every", 0.7), ("capture_delay", 5), ("panel", None), ("panel_auto", True), ("panel_seconds", 30), ("panel_pixels", 12), ("panel_slots", 5), ("ready_seconds", 30), ("panel_hide_seconds", 8), ("panel_color_min", 0.08), ("panel_min_gap", 3), ("step_timeout", 6), ("step_delay", 0.6)):
        if key not in cfg:
            cfg[key] = default
            changed = True
    if changed:
        with open(CONFIG, "w", encoding="utf-8") as f:
            json.dump(cfg, f, indent=2)
    return cfg


CFG = load_config()


def save_config() -> None:
    with open(CONFIG, "w", encoding="utf-8") as f:
        json.dump(CFG, f, indent=2)


log_q = queue.Queue()
hub = None
action_lock = threading.Lock()


ERR_WORDS = ("No pude", "Error", "Falló", "desconectado", "No disponible", "Falta", "muy pequeña",
             "Ya hay una", "No veo", "Sin zona", "se ignora")
OK_WORDS = ("Hecho", "Móvil conectado", "Guardado", "Zona del estado del grupo guardada", "Listo en",
            "Aviso de prueba enviado")
GOLD_WORDS = ("avisando al móvil", "Cuenta de preparados", "Estado del grupo")


def log_level(msg: str) -> str:
    if any(w in msg for w in ERR_WORDS):
        return "err"
    if any(msg.startswith(w) for w in OK_WORDS):
        return "ok"
    if any(w in msg for w in GOLD_WORDS):
        return "gold"
    return "normal"


def log(msg: str, level: str = "") -> None:
    """Mensaje para el registro de la ventana. level: ok / err / gold / normal (si falta, se deduce)."""
    log_q.put((time.strftime("%H:%M:%S"), msg, level or log_level(msg)))


def read_image(path: str):
    """Lee una imagen en gris (funciona aunque la ruta tenga tildes)."""
    try:
        return cv2.imdecode(np.fromfile(path, dtype=np.uint8), cv2.IMREAD_GRAYSCALE)
    except Exception:
        return None


TEMPLATES, ACTIVE_EVENTS, ACTIVE_SEQUENCES = {}, [], {}


def refresh_templates() -> None:
    """Vuelve a leer las imagenes de los botones y recalcula que funciones estan activas."""
    global TEMPLATES, ACTIVE_EVENTS, ACTIVE_SEQUENCES
    new = {}
    for key, fname in FILES.items():
        path = os.path.join(BASE, fname)
        if not os.path.exists(path):
            continue
        img = read_image(path)
        if img is None:
            log(f"No pude leer {fname}: se ignora.")
            continue
        new[key] = img
    TEMPLATES = new
    ACTIVE_EVENTS = [e for e in EVENTS if all(k in new for k in e["triggers"]) and all(c in new for _, c in e["buttons"])]
    ACTIVE_SEQUENCES = {n: q for n, q in SEQUENCES.items() if all(k in new for k in q["steps"])}


refresh_templates()


def aviso(ident, title, message, buttons=None, segundos=0):
    hub.broadcast({"type": "aviso", "id": ident, "title": title, "message": message, "segundos": segundos,
                   "buttons": [{"label": l, "cmd": c} for l, c in (buttons or [])]})


last_result = {"ok": True, "msg": ""}


def info(title, message, ok=True):
    """Registra el resultado de una orden y lo avisa al movil."""
    last_result.update(ok=ok, msg=message)
    log(f"{title}: {message}", "ok" if ok else "err")
    hub.broadcast({"type": "info", "title": title, "message": message, "ok": ok})


def grab(sct):
    mon = sct.monitors[CFG["monitor"]]
    shot = np.array(sct.grab(mon))
    return mon, cv2.cvtColor(shot, cv2.COLOR_BGRA2GRAY)


def locate(gray, mon, key):
    tpl = TEMPLATES.get(key)
    if tpl is None:
        return None
    try:
        res = cv2.matchTemplate(gray, tpl, cv2.TM_CCOEFF_NORMED)
    except cv2.error:
        return None
    _, max_val, _, max_loc = cv2.minMaxLoc(res)
    if max_val < CFG["threshold"]:
        return None
    h, w = tpl.shape
    return mon["left"] + max_loc[0] + w // 2, mon["top"] + max_loc[1] + h // 2


RIVALS = ("aceptar", "listo", "nolisto")   # botones parecidos que no deben confundirse


def match_scores(gray, mon) -> dict:
    """Puntuacion (0 a 1) y posicion de Aceptar, Listo y No listo en la pantalla."""
    scores = {}
    for key in RIVALS:
        tpl = TEMPLATES.get(key)
        if tpl is None:
            continue
        try:
            res = cv2.matchTemplate(gray, tpl, cv2.TM_CCOEFF_NORMED)
        except cv2.error:
            continue
        _, max_val, _, max_loc = cv2.minMaxLoc(res)
        h, w = tpl.shape
        scores[key] = (float(max_val), (mon["left"] + max_loc[0] + w // 2, mon["top"] + max_loc[1] + h // 2))
    return scores


def visible_keys(scores: dict) -> set:
    """Un boton cuenta como visible solo si supera el umbral Y es el que mejor encaja
    entre los parecidos (asi 'Listo' no se confunde con 'Aceptar' ni al reves)."""
    thr = CFG["threshold"]
    sa = scores.get("aceptar", (0.0, None))[0]
    sb = max(scores.get("listo", (0.0, None))[0], scores.get("nolisto", (0.0, None))[0])
    vis = set()
    if sa >= thr and sa > sb:
        vis.add("aceptar")
    if sb >= thr and sb >= sa:
        for k in ("listo", "nolisto"):
            if scores.get(k, (0.0, None))[0] >= thr:
                vis.add(k)
    return vis


def is_visible(key: str) -> bool:
    with MSS() as sct:
        mon, gray = grab(sct)
        return locate(gray, mon, key) is not None


def click_image(key: str, timeout: float) -> bool:
    end = time.time() + timeout
    with MSS() as sct:
        while True:
            mon, gray = grab(sct)
            pos = locate(gray, mon, key)
            if pos is not None:
                pyautogui.moveTo(pos[0], pos[1], duration=0.15)
                pyautogui.click()
                return True
            if time.time() >= end:
                return False
            time.sleep(0.4)


def run_sequence(cmd: str) -> None:
    seq = SEQUENCES[cmd]
    if cmd not in ACTIVE_SEQUENCES:
        faltan = ", ".join(f"«{NAMES[k]}»" for k in seq["steps"] if k not in TEMPLATES)
        info("No disponible", f"Falta registrar en la app de PC: {faltan}.", ok=False)
        return
    steps = seq["steps"]
    for i, step in enumerate(steps):
        if not click_image(step, 2 if i == 0 else CFG["step_timeout"]):
            if i + 1 < len(steps) and is_visible(steps[i + 1]):
                continue
            info("No pude hacerlo",
                 f"No veo el botón «{NAMES[step]}» en la pantalla del PC. ¿Dota está en el menú principal?", ok=False)
            return
        time.sleep(CFG["step_delay"])
    info("Hecho", seq["done"])


def run_click(cmd: str) -> bool:
    if cmd not in TEMPLATES:
        info("No disponible", f"Falta registrar el botón «{NAMES[cmd]}» en la app de PC.", ok=False)
        return False
    with MSS() as sct:
        mon, gray = grab(sct)
        if cmd in RIVALS:
            scores = match_scores(gray, mon)
            pos = scores[cmd][1] if cmd in visible_keys(scores) else None
        else:
            pos = locate(gray, mon, cmd)
    if pos is None:
        info("No pude hacerlo", f"No veo el botón «{NAMES[cmd]}» en la pantalla del PC.", ok=False)
        return False
    pyautogui.click(pos[0], pos[1])
    info("Hecho", CLICK_COMMANDS[cmd])
    return True


def slot_states(bgr) -> list:
    """Para cada miniatura, en orden (izquierda a derecha o arriba a abajo): listo / no listo / esperando."""
    n = int(CFG["panel_slots"])
    hsv = cv2.cvtColor(bgr, cv2.COLOR_BGR2HSV)
    green = cv2.inRange(hsv, (40, 90, 80), (85, 255, 255))
    red = cv2.inRange(hsv, (0, 120, 90), (6, 255, 255)) | cv2.inRange(hsv, (174, 120, 90), (179, 255, 255))
    h, w = green.shape
    states = []
    for i in range(n):
        if w >= h:
            sl = (slice(None), slice(i * w // n, (i + 1) * w // n))
        else:
            sl = (slice(i * h // n, (i + 1) * h // n), slice(None))
        g = np.count_nonzero(green[sl]) / max(1, green[sl].size)
        r = np.count_nonzero(red[sl]) / max(1, red[sl].size)
        if g >= CFG["panel_color_min"] and g >= r:
            states.append("listo")
        elif r >= CFG["panel_color_min"]:
            states.append("no listo")
        else:
            states.append("esperando")
    return states


def grab_panel():
    """Foto de la zona del estado del grupo, en JPEG (base64), o None si no hay zona marcada."""
    box = CFG.get("panel")
    if not box:
        return None
    x0, y0, x1, y1 = box
    with MSS() as sct:
        mon = sct.monitors[CFG["monitor"]]
        shot = np.array(sct.grab({"left": mon["left"] + x0, "top": mon["top"] + y0,
                                  "width": x1 - x0, "height": y1 - y0}))
    bgr = cv2.cvtColor(shot, cv2.COLOR_BGRA2BGR)
    h, w = bgr.shape[:2]
    if w > 640:
        bgr = cv2.resize(bgr, (640, max(1, int(h * 640 / w))), interpolation=cv2.INTER_AREA)
    ok, enc = cv2.imencode(".jpg", bgr, [cv2.IMWRITE_JPEG_QUALITY, 70])
    small = cv2.resize(cv2.cvtColor(bgr, cv2.COLOR_BGR2GRAY), (48, 32), interpolation=cv2.INTER_AREA)
    states = slot_states(bgr) if int(CFG.get("panel_slots") or 0) > 0 else None
    return base64.b64encode(enc.tobytes()).decode("ascii"), small, states


def send_panel_once() -> None:
    """Envia al movil UNA foto del estado del grupo (solo cuando el movil la pide)."""
    got = grab_panel()
    if got is None:
        info("Sin zona", "Marca primero la «Zona estado del grupo» en la app de PC.", ok=False)
        return
    img, small, states = got
    hub.broadcast({"type": "panel", "jpg": img, "estado": states or []})
    if states:
        log("Estado del grupo: " + ", ".join(f"J{i + 1} {st}" for i, st in enumerate(states)))


READY = {"until": 0.0}   # hasta cuando dura la senal de preparados en curso (propia o de otro)


def ready_left() -> int:
    """Segundos que le quedan a la senal de preparados en curso (0 si no hay ninguna)."""
    return max(0, int(READY["until"] - time.time() + 0.999))


def start_countdown(origen: str) -> None:
    """Avisa al movil de que empieza la cuenta de la senal de preparados."""
    READY["until"] = time.time() + float(CFG["ready_seconds"])
    hub.broadcast({"type": "cuenta", "origen": origen, "segundos": CFG["ready_seconds"],
                   "ocultar": CFG["panel_hide_seconds"]})
    log(f"Cuenta de preparados iniciada ({CFG['ready_seconds']} s)")


def process(cmd: str) -> None:
    if cmd in SEQUENCES:
        if cmd == "turbo":
            search_reset()   # buscar desde el móvil: el tiempo empieza de cero
        run_sequence(cmd)
        if cmd == "cancelar" and last_result["ok"]:
            search_reset(end=True)   # cancelada desde el móvil: el tiempo se corta ya
    elif cmd == "ver_grupo":
        send_panel_once()
    elif cmd == "pedir_listo" and ready_left() > 0:
        # Dota ignora el clic si ya hay una senal en curso: no se hace clic ni se reinicia la cuenta
        info("Ya hay una en curso",
             f"Ya hay una señal de preparados en curso (quedan {ready_left()} s). Espera a que termine.", ok=False)
    elif cmd in CLICK_COMMANDS:
        if run_click(cmd) and cmd == "pedir_listo":
            start_countdown("propia")


# Nombre que se muestra en el registro para cada orden del móvil
CMD_NAMES = {
    "aceptar": "Aceptar partida", "listo": "Listo", "nolisto": "No listo",
    "turbo": "Buscar partida", "cancelar": "Cancelar búsqueda",
    "pedir_listo": "Enviar señal de preparados", "ver_grupo": "Ver estado del grupo",
}


def on_command(cmd: str) -> dict:
    """Ejecuta la orden y devuelve el resultado al movil (ok + mensaje)."""
    if cmd not in SEQUENCES and cmd not in CLICK_COMMANDS and cmd != "ver_grupo":
        return {"ok": False, "msg": "Orden desconocida."}
    log(f"Orden recibida: {CMD_NAMES.get(cmd, cmd)}")
    with action_lock:
        last_result.update(ok=True, msg="")
        try:
            process(cmd)
        except Exception as ex:
            info("Error", f"Falló la orden: {ex}", ok=False)
        return dict(last_result)


# ---------- Tiempo de búsqueda ----------
# Mientras Dota busca partida se ve el botón «Cancelar búsqueda»: así se sabe cuándo empezó.
SEARCH = {"active": False, "start": 0.0, "last_seen": 0.0, "missing": 0, "fresh": False, "idle": 0, "ignore_until": 0.0}
SEARCH_LOCK = threading.Lock()
SEARCH_RESUME_S = 120   # si el botón vuelve antes de esto (alt-tab, ventana de aceptar), es la misma búsqueda
SEARCH_MISSING = 4      # comprobaciones seguidas sin ver el botón para dar la búsqueda por terminada


def fmt_secs(s: float) -> str:
    s = int(s)
    h, m, sec = s // 3600, (s % 3600) // 60, s % 60
    return f"{h}:{m:02d}:{sec:02d}" if h else f"{m:02d}:{sec:02d}"


def search_event() -> dict:
    """Estado de la búsqueda para el móvil (segundos transcurridos, no la hora: los relojes pueden diferir)."""
    with SEARCH_LOCK:
        if SEARCH["active"]:
            return {"type": "busqueda", "activa": True, "segundos": int(time.time() - SEARCH["start"])}
        return {"type": "busqueda", "activa": False}


def search_reset(end: bool = False) -> None:
    """La próxima vez que aparezca el botón será una búsqueda nueva. Con end=True (cancelar desde el móvil)
    la búsqueda actual termina ya, sin esperar a dejar de ver el botón."""
    ended = False
    with SEARCH_LOCK:
        SEARCH["fresh"] = True
        if end and SEARCH["active"]:
            # Unos segundos sin hacer caso al botón mientras Dota lo quita de la pantalla
            SEARCH.update(active=False, missing=0, ignore_until=time.time() + 3)
            ended = True
    if ended:
        log("Búsqueda cancelada desde el móvil")
        hub.broadcast(search_event())


def update_search(seen: bool, idle: bool = False, hidden: bool = False) -> None:
    """seen: se ve «Cancelar búsqueda». idle: se ve «Buscar partida» o «Jugar a Dota» (no está buscando).
    hidden: Dota está minimizado o detrás de otra ventana: no se puede saber, así que todo sigue igual."""
    now = time.time()
    changed = None
    with SEARCH_LOCK:
        if hidden:
            if SEARCH["active"]:
                SEARCH["missing"] = 0
                SEARCH["last_seen"] = now   # al volver a Dota, se toma como la misma búsqueda
            return
        if now < SEARCH["ignore_until"]:
            seen = False
        idle_now = idle and not seen
        SEARCH["idle"] = SEARCH["idle"] + 1 if idle_now else 0
        if seen:
            SEARCH["missing"] = 0
            if not SEARCH["active"]:
                resume = (SEARCH["last_seen"] and now - SEARCH["last_seen"] < SEARCH_RESUME_S
                          and not SEARCH["fresh"])
                if not resume:
                    SEARCH["start"] = now
                SEARCH.update(active=True, fresh=False)
                changed = "sigue" if resume else "nueva"
            SEARCH["last_seen"] = now
        elif SEARCH["idle"] >= 2:
            # Dota vuelve a mostrar el botón de buscar: la búsqueda terminó de verdad (cancelada).
            # La siguiente empieza de cero aunque llegue antes de SEARCH_RESUME_S.
            SEARCH["fresh"] = True
            if SEARCH["active"]:
                SEARCH.update(active=False, missing=0)
                changed = "fin"
        elif SEARCH["active"]:
            SEARCH["missing"] += 1
            if SEARCH["missing"] >= SEARCH_MISSING:
                SEARCH["active"] = False
                changed = "fin"
        elapsed = SEARCH["last_seen"] - SEARCH["start"]
    if changed == "nueva":
        log("Buscando partida: contando el tiempo de búsqueda")
    elif changed == "fin":
        log(f"Búsqueda terminada ({fmt_secs(elapsed)})")
    if changed:
        hub.broadcast(search_event())


def search_found() -> None:
    """Salió la ventana de aceptar: la búsqueda termina. Si alguien no acepta y Dota vuelve a buscar,
    esa es una búsqueda nueva y cuenta desde cero."""
    with SEARCH_LOCK:
        SEARCH.update(fresh=True, missing=0, idle=0)
        if not SEARCH["active"]:
            return
        SEARCH["active"] = False
        elapsed = time.time() - SEARCH["start"]
    log(f"Partida encontrada tras {fmt_secs(elapsed)} de búsqueda")
    hub.broadcast({"type": "busqueda", "activa": False, "encontrada": True, "segundos": int(elapsed)})


def dota_window():
    """'visible', 'oculto' (minimizado o detrás de otra ventana) o None si no se sabe (no se encontró la ventana)."""
    try:
        user32 = ctypes.windll.user32
        hwnd = user32.FindWindowW(None, "Dota 2")
        if not hwnd:
            return None
        if user32.IsIconic(hwnd) or user32.GetForegroundWindow() != hwnd:
            return "oculto"
        return "visible"
    except Exception:
        return None


def search_idle(gray, mon) -> bool:
    """¿Se ve «Buscar partida» o «Jugar a Dota»? Solo se mira si sirve de algo (búsqueda en curso o reciente)."""
    with SEARCH_LOCK:
        needed = SEARCH["active"] or not SEARCH["fresh"]
    if not needed:
        return False
    return any(k in TEMPLATES and locate(gray, mon, k) is not None for k in ("buscar", "jugar"))


def watch_screen() -> None:
    state = {}
    with MSS() as sct:
        while True:
            watch_search = "cancelar" in TEMPLATES
            if not ACTIVE_EVENTS and not watch_search:
                time.sleep(1)
                continue
            try:
                mon, gray = grab(sct)
                vis = visible_keys(match_scores(gray, mon))
                if watch_search:
                    if "aceptar" in vis:
                        search_found()   # salió la partida: el contador se detiene aquí
                    elif dota_window() == "oculto":
                        update_search(False, hidden=True)
                    else:
                        seen = locate(gray, mon, "cancelar") is not None
                        update_search(seen, idle=(not seen) and search_idle(gray, mon))
                for e in ACTIVE_EVENTS:
                    st = state.setdefault(e["name"], {"visible": False, "missing": 0})
                    if any(k in vis for k in e["triggers"]):
                        st["missing"] = 0
                        if not st["visible"]:
                            st["visible"] = True
                            log(f"{e['title']}: avisando al móvil")
                            es_prep = e["name"] == "preparados"
                            if e["name"] == "partida":
                                # Si hay partida, la señal de preparados ya no importa: se cancela su cuenta
                                hub.broadcast({"type": "cancelar_cuenta"})
                                READY["until"] = 0.0
                                hub.broadcast({"type": "fin", "id": "preparados"})
                                state.setdefault("preparados", {}).update(visible=False, missing=0)
                            aviso(e["name"], e["title"], e["message"], e["buttons"], CFG["ready_seconds"] if es_prep else 0)
                            if es_prep:
                                start_countdown("otro")
                    else:
                        st["missing"] += 1
                        if st["missing"] >= 4 and st["visible"]:
                            st["visible"] = False
                            hub.broadcast({"type": "fin", "id": e["name"]})
            except Exception as ex:
                log(f"Error al vigilar la pantalla: {ex}")
                time.sleep(2)
            time.sleep(CFG["check_every"])


BUTTONS_UI = [
    ("aceptar", "Aceptar partida", "Pon a buscar partida y espera a que salga la ventana de aceptar."),
    ("listo", "Listo", "Haz que aparezca la señal de preparados (por ejemplo, que tu grupo la envíe)."),
    ("nolisto", "No listo", "Con la señal de preparados a la vista, usa el botón «No listo»."),
    ("jugar", "Jugar a Dota", "Deja Dota en el menú principal, con el botón «Jugar a Dota» a la vista."),
    ("buscar", "Buscar partida", "Pulsa «Jugar a Dota» y deja a la vista el botón «Buscar partida» (con el modo que quieras ya elegido)."),
    ("cancelar", "Cancelar búsqueda", "Empieza a buscar partida y deja a la vista el botón de cancelar."),
    ("pedir_listo", "Enviar señal de preparados", "Con tu grupo a la vista, deja visible el botón que envía la señal de preparados."),
    ("__panel__", "Zona estado del grupo", "Haz que se vea la lista del grupo con su estado (listo / no listo). Después marcarás esa zona."),
]


def place_exactly(win, x: int, y: int, w: int, h: int) -> None:
    """Coloca la ventana justo encima del monitor (Windows a veces la pone desplazada)."""
    try:
        win.geometry(f"{w}x{h}+{x}+{y}")
        win.update_idletasks()
        hwnd = ctypes.windll.user32.GetParent(win.winfo_id()) or win.winfo_id()
        # HWND_TOPMOST = -1, SWP_SHOWWINDOW = 0x40
        ctypes.windll.user32.SetWindowPos(hwnd, -1, int(x), int(y), int(w), int(h), 0x40)
    except Exception:
        pass
    try:
        win.lift()
        if (win.winfo_rootx(), win.winfo_rooty()) != (x, y):
            log(f"La ventana de captura quedó en {win.winfo_rootx()},{win.winfo_rooty()} (debería estar en {x},{y}).", "err")
    except Exception:
        pass


def capture_region(root: tk.Tk, key: str, label: str, region: bool = False) -> None:
    """Congela la pantalla y deja marcar el boton con el mouse; guarda el recorte."""
    with MSS() as sct:
        mon = sct.monitors[CFG["monitor"]]
        shot = np.array(sct.grab(mon))
    bgr = cv2.cvtColor(shot, cv2.COLOR_BGRA2BGR)
    h, w = bgr.shape[:2]
    ok, png = cv2.imencode(".png", bgr)
    photo = tk.PhotoImage(data=base64.b64encode(png.tobytes()))

    top = tk.Toplevel(root)
    top.withdraw()                      # se muestra ya colocada, no en la posición «en cascada» de Windows
    set_icon(top)
    top.overrideredirect(True)
    top.geometry(f"{w}x{h}+{mon['left']}+{mon['top']}")
    top.attributes("-topmost", True)
    canvas = tk.Canvas(top, width=w, height=h, highlightthickness=0, cursor="crosshair")
    canvas.pack()
    canvas.create_image(0, 0, anchor="nw", image=photo)
    canvas.image = photo
    canvas.create_rectangle(0, 0, w, 46, fill="#11161D", outline="")
    canvas.create_text(w // 2, 23, fill="#F0C46A", font=("Segoe UI", 14, "bold"),
                       text=f"Marca con el mouse {'la zona' if region else 'el botón'} «{label}».   Clic derecho o Esc para cancelar.")
    sel = {"x": 0, "y": 0, "id": None}

    def close(event=None):
        top.destroy()
        root.deiconify()
        APP["capturing"] = False

    def press(e):
        if sel["id"] is not None:
            canvas.delete(sel["id"])
        sel["x"], sel["y"] = e.x, e.y
        sel["id"] = canvas.create_rectangle(e.x, e.y, e.x, e.y, outline="#F0C46A", width=2)

    def drag(e):
        if sel["id"] is not None:
            canvas.coords(sel["id"], sel["x"], sel["y"], e.x, e.y)

    def release(e):
        if sel["id"] is None:
            return
        x0, x1 = sorted((sel["x"], e.x))
        y0, y1 = sorted((sel["y"], e.y))
        x0, y0, x1, y1 = max(0, x0), max(0, y0), min(w, x1), min(h, y1)
        if x1 - x0 < 8 or y1 - y0 < 8:
            log("La marca es muy pequeña; intenta de nuevo.")
            canvas.delete(sel["id"])
            sel["id"] = None
            return
        if region:
            CFG["panel"] = [x0, y0, x1, y1]
            save_config()
            log(f"Zona del estado del grupo guardada ({x1 - x0}x{y1 - y0} px)")
            close()
            return
        ok2, enc = cv2.imencode(".png", bgr[y0:y1, x0:x1])
        with open(os.path.join(BASE, FILES[key]), "wb") as f:
            f.write(enc.tobytes())
        log(f"Guardado {FILES[key]} ({x1 - x0}x{y1 - y0} px)")
        close()
        refresh_templates()

    canvas.bind("<ButtonPress-1>", press)
    canvas.bind("<B1-Motion>", drag)
    canvas.bind("<ButtonRelease-1>", release)
    canvas.bind("<Button-3>", close)
    top.bind("<Escape>", close)
    top.update_idletasks()
    top.deiconify()
    place_exactly(top, mon["left"], mon["top"], w, h)
    top.after(80, lambda: place_exactly(top, mon["left"], mon["top"], w, h))
    top.after(150, top.focus_force)


def start_capture(root: tk.Tk, key: str, label: str, tip: str, region: bool = False) -> None:
    delay = CFG["capture_delay"]
    what = "la zona" if region else "el botón"
    messagebox.showinfo("Registrar " + ("zona" if region else "botón"),
                        f"{tip}\n\nAl pulsar Aceptar tendrás {delay} segundos para dejar {what} a la vista en Dota. "
                        f"Después se congela la pantalla y marcas {what} con el mouse.")
    APP["capturing"] = True
    root.iconify()

    def go():
        try:
            capture_region(root, key, label, region)
        except Exception as ex:
            log(f"No pude capturar la pantalla: {ex}")
            root.deiconify()
            APP["capturing"] = False

    root.after(int(delay * 1000), go)


def resource(name: str) -> str:
    """Ruta de un archivo incluido con el programa (también dentro del .exe de PyInstaller)."""
    base = getattr(sys, "_MEIPASS", None) or os.path.dirname(os.path.abspath(__file__))
    return os.path.join(base, name)


def set_icon(win) -> None:
    try:
        win.iconbitmap(resource("icono.ico"))
    except Exception:
        pass   # sin ícono si no se encuentra (no es grave)


# ======================= INTERFAZ (diseño MatchPing) =======================

UI = {
    "bg": "#11161D", "side": "#161D26", "card": "#1B232D", "raised": "#232C38", "border": "#2C3644",
    "border2": "#3A4554", "logbg": "#0C1016", "gold": "#F0C46A", "goldm": "#D19A3C", "goldd": "#8E6324",
    "label": "#C9A867", "text": "#EDE6D6", "text2": "#CFC6B2", "muted": "#A89F8C", "dim": "#7D8796",
    "ok": "#4FD18B", "bad": "#F08A7E", "badbg": "#2B1715", "badborder": "#7A2A24", "hover": "#222B36",
}
FONT_BLACK, FONT_BOLD = "MatchPing Cinzel Black", "MatchPing Cinzel Bold"


def load_fonts() -> None:
    """Carga Cinzel solo para este programa (no se instala en Windows)."""
    try:
        for fn in ("cinzel_black.ttf", "cinzel_bold.ttf"):
            ctypes.windll.gdi32.AddFontResourceExW(resource(os.path.join("recursos", fn)), 0x10, 0)
    except Exception:
        pass


def dark_title_bar(win) -> None:
    """Barra de título oscura en Windows 10/11."""
    try:
        win.update_idletasks()
        hwnd = ctypes.windll.user32.GetParent(win.winfo_id())
        val = ctypes.c_int(1)
        for attr in (20, 19):
            if ctypes.windll.dwmapi.DwmSetWindowAttribute(hwnd, attr, ctypes.byref(val), ctypes.sizeof(val)) == 0:
                break
    except Exception:
        pass


class Look:
    """Medidas que se adaptan al escalado de Windows (100 %, 125 %, 150 %...)."""

    def __init__(self, root):
        try:
            self.k = max(1.0, root.winfo_fpixels("1i") / 96.0)
        except Exception:
            self.k = 1.0
        self.root = root
        self.families = set(tkfont.families(root))

    def px(self, v) -> int:
        return int(round(v * self.k))

    def font(self, kind: str, size: int):
        if kind == "black":
            fam = FONT_BLACK if FONT_BLACK in self.families else "Georgia"
            return (fam, size, "bold" if fam == "Georgia" else "normal")
        if kind == "cinzel":
            fam = FONT_BOLD if FONT_BOLD in self.families else "Georgia"
            return (fam, size, "bold" if fam == "Georgia" else "normal")
        if kind == "mono":
            return ("Consolas", size)
        if kind == "semibold":
            return ("Segoe UI Semibold", size)
        return ("Segoe UI", size)


def icon_image(look, name: str, size: int = 20):
    best = min((16, 20, 24), key=lambda n: abs(n - look.px(size)))
    try:
        return tk.PhotoImage(file=resource(os.path.join("recursos", f"{name}-{best}.png")))
    except Exception:
        return None


class IconButton(tk.Frame):
    """Botón cuadrado pequeño con un ícono (borde fino, efecto al pasar el ratón)."""

    def __init__(self, parent, look, icon, command, tooltip_text=""):
        super().__init__(parent, bg=UI["border2"], padx=1, pady=1, cursor="hand2")
        side = look.px(30)
        self.inner = tk.Frame(self, bg=UI["card"], width=side, height=side, cursor="hand2")
        self.inner.pack()
        self.inner.pack_propagate(False)
        self.lbl = tk.Label(self.inner, image=icon, bg=UI["card"], cursor="hand2")
        self.lbl.image = icon
        self.lbl.pack(expand=True)
        for w in (self, self.inner, self.lbl):
            w.bind("<Button-1>", lambda e: command())
            w.bind("<Enter>", lambda e: self._paint(UI["hover"]))
            w.bind("<Leave>", lambda e: self._paint(UI["card"]))

    def _paint(self, bg):
        self.inner.config(bg=bg)
        self.lbl.config(bg=bg)

    def set_icon(self, icon):
        self.lbl.config(image=icon)
        self.lbl.image = icon


def gem_image(look, bgkey: str, size: int):
    best = min((44, 66, 88), key=lambda n: abs(n - look.px(size)))
    try:
        return tk.PhotoImage(file=resource(os.path.join("recursos", f"gema-{bgkey}-{best}.png")))
    except Exception:
        return None


def diamond(parent, look, bg, fill, outline, size=8):
    c = tk.Canvas(parent, width=look.px(size + 4), height=look.px(size + 4), bg=bg, highlightthickness=0, bd=0)
    s, m = look.px(size), look.px(2)
    pts = (m + s / 2, m, m + s, m + s / 2, m + s / 2, m + s, m, m + s / 2)
    c.create_polygon(pts, fill=fill, outline=outline, width=max(1, look.px(1.6)) if outline else 0)
    c.pts = pts
    return c


def section(parent, look, text, bg):
    f = tk.Frame(parent, bg=bg)
    diamond(f, look, bg, UI["goldm"], "", 6).pack(side="left")
    tk.Label(f, text="  ".join(text.split(" ")), bg=bg, fg=UI["label"], font=look.font("cinzel", 9)).pack(side="left", padx=(look.px(6), 0))
    return f


class FlatButton(tk.Frame):
    """Botón plano con borde fino y efecto al pasar el ratón."""

    def __init__(self, parent, look, text, command, fg, border, bg=None, height=40, bold=False):
        super().__init__(parent, bg=border, padx=1, pady=1, cursor="hand2")
        self.bgc = bg or UI["card"]
        self.lbl = tk.Label(self, text=text, bg=self.bgc, fg=fg, cursor="hand2",
                            font=look.font("semibold" if bold else "ui", 10))
        self.lbl.pack(fill="both", expand=True, ipady=look.px((height - 22) / 2), ipadx=look.px(10))
        for w in (self, self.lbl):
            w.bind("<Button-1>", lambda e: command())
            w.bind("<Enter>", lambda e: self.lbl.config(bg=UI["hover"]))
            w.bind("<Leave>", lambda e: self.lbl.config(bg=self.bgc))


class Tile(tk.Frame):
    """Casilla de un botón de Dota: rombo (registrado / falta), nombre y acción."""

    def __init__(self, parent, look, name, command):
        super().__init__(parent, bg=UI["border"], padx=1, pady=1, cursor="hand2")
        self.look = look
        self.inner = tk.Frame(self, bg=UI["card"], cursor="hand2")
        self.inner.pack(fill="both", expand=True)
        self.dia = diamond(self.inner, look, UI["card"], UI["gold"], UI["gold"], 9)
        self.dia.pack(side="left", padx=(look.px(12), look.px(10)), pady=look.px(13))
        self.act = tk.Label(self.inner, text="", bg=UI["card"], fg=UI["dim"], font=look.font("ui", 9), cursor="hand2")
        self.act.pack(side="right", padx=(look.px(6), look.px(12)))
        self.name = tk.Label(self.inner, text=name, bg=UI["card"], fg=UI["text"], font=look.font("semibold", 10), anchor="w", cursor="hand2")
        self.name.pack(side="left", fill="x", expand=True)
        self.state = None
        for w in (self, self.inner, self.dia, self.name, self.act):
            w.bind("<Button-1>", lambda e: command())
            w.bind("<Enter>", lambda e: self._paint(UI["hover"]))
            w.bind("<Leave>", lambda e: self._paint(UI["card"]))

    def _paint(self, bg):
        for w in (self.inner, self.dia, self.name, self.act):
            w.config(bg=bg)

    def set_ready(self, ready: bool) -> None:
        if ready == self.state:
            return
        self.state = ready
        self.dia.delete("all")
        if ready:
            self.dia.create_polygon(self.dia.pts, fill=UI["gold"], outline=UI["gold"])
            self.config(bg=UI["border"])
            self.act.config(text="Cambiar", fg=UI["dim"])
        else:
            self.dia.create_polygon(self.dia.pts, fill="", outline=UI["bad"], width=max(1, self.look.px(1.6)))
            self.config(bg=UI["badborder"])
            self.act.config(text="Registrar", fg=UI["bad"])


LEGAL_WIN = {"w": None}


def legal_text() -> str:
    try:
        with open(resource(os.path.join("recursos", "legal.txt")), encoding="utf-8") as f:
            return f.read()
    except Exception:
        return "## Términos y avisos legales\nNo se encontró el texto legal. Reinstala MatchPing."


def open_legal(root, look) -> None:
    """Ventana con los Términos y condiciones, la Política de privacidad y el Aviso legal."""
    w = LEGAL_WIN["w"]
    if w is not None and w.winfo_exists():
        w.deiconify()
        w.lift()
        w.focus_force()
        return
    px = look.px
    w = tk.Toplevel(root)
    LEGAL_WIN["w"] = w
    w.withdraw()
    w.title("MatchPing · Términos y avisos legales")
    set_icon(w)
    w.configure(bg=UI["bg"])
    w.geometry(f"{px(780)}x{px(640)}")
    w.minsize(px(560), px(420))

    top = tk.Frame(w, bg=UI["bg"])
    top.pack(fill="x", padx=px(24), pady=(px(20), px(10)))
    section(top, look, "TÉRMINOS Y AVISOS LEGALES", UI["bg"]).pack(anchor="w")
    tk.Label(top, text="MatchPing es una app no oficial, sin relación con Valve, Dota 2 ni Steam. Úsala bajo tu responsabilidad.",
             bg=UI["bg"], fg=UI["muted"], font=look.font("ui", 9), wraplength=px(720), justify="left").pack(anchor="w", pady=(px(6), 0))

    tabs = tk.Frame(w, bg=UI["bg"])
    tabs.pack(fill="x", padx=px(24), pady=(0, px(10)))

    bottom = tk.Frame(w, bg=UI["bg"])
    bottom.pack(side="bottom", fill="x", padx=px(24), pady=px(14))
    tk.Label(bottom, text=f"MatchPing {VERSION} · Contacto: knstoreec@gmail.com", bg=UI["bg"], fg=UI["dim"],
             font=look.font("ui", 9)).pack(side="left")
    FlatButton(bottom, look, "Cerrar", w.destroy, UI["text"], UI["border"], height=34).pack(side="right")

    body = tk.Frame(w, bg=UI["border"], padx=1, pady=1)
    body.pack(fill="both", expand=True, padx=px(24))
    txt = tk.Text(body, bg=UI["logbg"], fg=UI["text2"], relief="flat", bd=0, highlightthickness=0, wrap="word",
                  padx=px(18), pady=px(14), cursor="arrow", font=look.font("ui", 10), spacing1=px(2), spacing3=px(3))
    sb = tk.Scrollbar(body, command=txt.yview, bg=UI["card"], troughcolor=UI["logbg"], relief="flat", bd=0)
    txt.config(yscrollcommand=sb.set)
    sb.pack(side="right", fill="y")
    txt.pack(side="left", fill="both", expand=True)
    txt.tag_config("h1", font=look.font("cinzel", 13), foreground=UI["gold"], spacing1=px(16), spacing3=px(8))
    txt.tag_config("h2", font=look.font("semibold", 10), foreground=UI["text"], spacing1=px(10), spacing3=px(2))
    txt.tag_config("p", foreground=UI["text2"])
    txt.tag_config("li", foreground=UI["text2"], lmargin1=px(14), lmargin2=px(28))
    txt.tag_config("b", font=look.font("semibold", 10), foreground=UI["text"])

    def add_inline(line, base):
        for i, part in enumerate(line.split("**")):
            if part:
                txt.insert("end", part, (base, "b") if i % 2 else (base,))

    sec = 0
    for line in legal_text().splitlines():
        if not line.strip():
            continue
        if line.startswith("## "):
            sec += 1
            txt.mark_set(f"sec{sec}", "end-1c")
            txt.mark_gravity(f"sec{sec}", "left")
            txt.insert("end", line[3:] + "\n", ("h1",))
        elif line.startswith("### "):
            txt.insert("end", line[4:] + "\n", ("h2",))
        elif line.startswith("- "):
            txt.insert("end", "•  ", ("li",))
            add_inline(line[2:], "li")
            txt.insert("end", "\n", ("li",))
        else:
            add_inline(line, "p")
            txt.insert("end", "\n", ("p",))
    txt.config(state="disabled")

    for i, name in enumerate(("Términos", "Privacidad", "Aviso legal"), start=1):
        FlatButton(tabs, look, name, lambda m=f"sec{i}": txt.yview(m), UI["gold"] if i == 1 else UI["text"],
                   UI["goldd"] if i == 1 else UI["border"], height=32).pack(side="left", padx=(0, px(8)))

    w.deiconify()
    dark_title_bar(w)


class LinkLabel(tk.Label):
    """Texto que funciona como enlace (cambia a dorado al pasar el ratón)."""

    def __init__(self, parent, look, text, command, bg):
        super().__init__(parent, text=text, bg=bg, fg=UI["muted"], cursor="hand2", font=look.font("ui", 9, ))
        self.bind("<Button-1>", lambda e: command())
        self.bind("<Enter>", lambda e: self.config(fg=UI["gold"]))
        self.bind("<Leave>", lambda e: self.config(fg=UI["muted"]))


# ======================= BANDEJA, MINIMIZAR E INICIO CON WINDOWS =======================

APP = {"root": None, "look": None, "capturing": False, "options": None}
TRAY = {"icon": None, "q": queue.Queue(), "notified": False}
RUN_KEY = r"Software\Microsoft\Windows\CurrentVersion\Run"


def tray_start() -> bool:
    """Icono de MatchPing en la bandeja (junto al reloj), con menú Abrir / Opciones / Salir."""
    try:
        import pystray
        from PIL import Image
        img = Image.open(resource("icono.ico"))
        put = lambda what: (lambda icon, item: TRAY["q"].put(what))
        menu = pystray.Menu(
            pystray.MenuItem("Abrir MatchPing", put("show"), default=True),
            pystray.MenuItem("Opciones", put("options")),
            pystray.Menu.SEPARATOR,
            pystray.MenuItem("Salir de MatchPing", put("quit")),
        )
        icon = pystray.Icon("MatchPing", img, "MatchPing", menu)
        threading.Thread(target=icon.run, daemon=True).start()
        TRAY["icon"] = icon
        return True
    except Exception as ex:
        if FROZEN:
            log(f"No pude crear el icono de la bandeja: {ex}", "err")
        return False


def show_window() -> None:
    root = APP["root"]
    root.deiconify()
    root.state("normal")
    root.lift()
    root.attributes("-topmost", True)
    root.after(250, lambda: root.attributes("-topmost", False))
    root.focus_force()
    dark_title_bar(root)


def hide_to_tray() -> None:
    root = APP["root"]
    icon = TRAY["icon"]
    if icon is None:            # sin bandeja disponible: se queda en la barra de tareas
        root.iconify()
        return
    root.withdraw()
    if not TRAY["notified"]:
        TRAY["notified"] = True
        try:
            icon.notify("MatchPing sigue funcionando aquí, junto al reloj. Doble clic en el icono para abrirlo; "
                        "para cerrarlo del todo, clic derecho > Salir de MatchPing.", "MatchPing")
        except Exception:
            pass


def on_close() -> None:
    """La X lleva MatchPing a la bandeja (sigue funcionando). Minimizar lo deja en la barra de tareas,
    como cualquier ventana. Para cerrarlo del todo: icono de la bandeja > Salir de MatchPing."""
    if TRAY["icon"] is None:    # sin bandeja disponible, la X cierra el programa
        os._exit(0)
    hide_to_tray()


def dark_check(parent, look, text, var, bg, command=None):
    return tk.Checkbutton(parent, text=text, variable=var, command=command, bg=bg, fg=UI["text2"], activebackground=bg,
                          activeforeground=UI["text"], selectcolor=UI["card"], highlightthickness=0, bd=0,
                          font=look.font("ui", 10), anchor="w", cursor="hand2")


def center(win, w, h) -> None:
    sw, sh = win.winfo_screenwidth(), win.winfo_screenheight()
    win.geometry(f"{w}x{h}+{(sw - w) // 2}+{(sh - h) // 3}")


def autostart_get() -> bool:
    try:
        import winreg
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, RUN_KEY) as k:
            winreg.QueryValueEx(k, "MatchPing")
            return True
    except Exception:
        return False


def autostart_set(on: bool) -> bool:
    """Inicia MatchPing con Windows (minimizado) mediante la clave Run del usuario."""
    try:
        import winreg
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, RUN_KEY, 0, winreg.KEY_SET_VALUE) as k:
            if on:
                winreg.SetValueEx(k, "MatchPing", 0, winreg.REG_SZ, f'"{sys.executable}" --minimizado')
            else:
                try:
                    winreg.DeleteValue(k, "MatchPing")
                except FileNotFoundError:
                    pass
        log("MatchPing se abrirá al iniciar Windows, en la bandeja" if on else "MatchPing ya no se abrirá al iniciar Windows", "ok")
        return True
    except Exception as ex:
        log(f"No pude cambiar el inicio con Windows: {ex}", "err")
        return False


def open_options() -> None:
    w = APP["options"]
    if w is not None and w.winfo_exists():
        w.deiconify()
        w.lift()
        return
    look, px = APP["look"], APP["look"].px
    w = tk.Toplevel(APP["root"])
    APP["options"] = w
    w.withdraw()
    w.title("MatchPing · Opciones")
    set_icon(w)
    w.configure(bg=UI["bg"])
    w.resizable(False, False)
    box = tk.Frame(w, bg=UI["bg"])
    box.pack(fill="both", expand=True, padx=px(24), pady=px(20))
    section(box, look, "OPCIONES", UI["bg"]).pack(anchor="w", pady=(0, px(12)))

    tk.Label(box, text="Cerrar y minimizar", bg=UI["bg"], fg=UI["text"], font=look.font("semibold", 10)).pack(anchor="w")
    tray_ok = TRAY["icon"] is not None
    tk.Label(box, text=("La X lleva MatchPing a la bandeja, junto al reloj, y sigue avisando a tu móvil. "
                        "El botón de minimizar lo deja en la barra de tareas. Para cerrarlo del todo: "
                        "clic derecho en el icono de la bandeja > Salir de MatchPing.") if tray_ok else
             "La bandeja no está disponible en este equipo: la X cierra MatchPing.",
             bg=UI["bg"], fg=UI["text2"] if tray_ok else UI["bad"], font=look.font("ui", 9), justify="left",
             wraplength=px(400)).pack(anchor="w", pady=(px(4), 0))

    tk.Frame(box, bg=UI["border"], height=1).pack(fill="x", pady=px(14))
    tk.Label(box, text="Inicio con Windows", bg=UI["bg"], fg=UI["text"], font=look.font("semibold", 10)).pack(anchor="w")
    auto = tk.BooleanVar(value=autostart_get())
    if FROZEN:
        def set_auto():
            if not autostart_set(auto.get()):
                auto.set(not auto.get())
        dark_check(box, look, "Abrir MatchPing al iniciar Windows (en la bandeja)", auto, UI["bg"], set_auto).pack(
            anchor="w", pady=(px(4), 0))
    else:
        tk.Label(box, text="Disponible en la versión instalada.", bg=UI["bg"], fg=UI["muted"],
                 font=look.font("ui", 9)).pack(anchor="w", pady=(px(4), 0))
    tk.Label(box, text="Al encender el PC, MatchPing arranca directamente en la bandeja, sin mostrar la ventana, "
                       "y queda listo para tu móvil.", bg=UI["bg"], fg=UI["dim"], font=look.font("ui", 8),
             justify="left", wraplength=px(400)).pack(anchor="w", pady=(px(6), 0))
    FlatButton(box, look, "Cerrar", w.destroy, UI["text"], UI["border"], height=34).pack(anchor="e", pady=(px(16), 0))
    center(w, px(460), px(330))
    w.deiconify()
    dark_title_bar(w)


def tray_poll(status_text: str) -> None:
    """Atiende el menú de la bandeja desde el hilo de la ventana (Tkinter no admite otros hilos)."""
    while not TRAY["q"].empty():
        what = TRAY["q"].get()
        if what == "show":
            show_window()
        elif what == "options":
            show_window()
            open_options()
        elif what == "quit":
            try:
                TRAY["icon"].stop()
            except Exception:
                pass
            os._exit(0)
    icon = TRAY["icon"]
    if icon is not None:
        try:
            title = f"MatchPing · {status_text}"
            if icon.title != title:
                icon.title = title
        except Exception:
            pass


def build_window(start_hidden: bool = False) -> tk.Tk:
    root = tk.Tk()
    root.withdraw()
    look = Look(root)
    APP["root"], APP["look"] = root, look
    root.title("MatchPing")
    set_icon(root)
    root.configure(bg=UI["bg"])
    root.geometry(f"{look.px(980)}x{look.px(640)}")
    root.minsize(look.px(900), look.px(600))
    ip = local_ip()
    px = look.px

    # ---------- Barra lateral ----------
    side = tk.Frame(root, bg=UI["side"], width=px(330))
    side.pack(side="left", fill="y")
    side.pack_propagate(False)
    tk.Frame(root, bg=UI["border"], width=1).pack(side="left", fill="y")
    pad = px(24)

    head = tk.Frame(side, bg=UI["side"])
    head.pack(fill="x", padx=pad, pady=(px(26), px(18)))
    gem = gem_image(look, "161D26", 44)
    if gem:
        g = tk.Label(head, image=gem, bg=UI["side"])
        g.image = gem
        g.pack(side="left")
    tk.Label(head, text="MATCHPING", bg=UI["side"], fg=UI["gold"], font=look.font("black", 19)).pack(side="left", padx=(px(12), 0))

    section(side, look, "CONECTA TU MÓVIL", UI["side"]).pack(fill="x", padx=pad, pady=(0, px(10)))
    card = tk.Frame(side, bg=UI["border"], padx=1, pady=1)
    card.pack(fill="x", padx=pad)
    cin = tk.Frame(card, bg=UI["card"], padx=px(14), pady=px(12))
    cin.pack(fill="x")
    tk.Label(cin, text="Dirección", bg=UI["card"], fg=UI["muted"], font=look.font("ui", 9)).pack(anchor="w")
    arow = tk.Frame(cin, bg=UI["card"])
    arow.pack(fill="x", pady=(px(2), 0))
    addr = f"{ip}:{CFG['port']}"
    tk.Label(arow, text=addr, bg=UI["card"], fg=UI["text"], font=look.font("mono", 16)).pack(side="left")

    ic_copy, ic_done = icon_image(look, "copiar"), icon_image(look, "copiado")

    def copy_addr():
        root.clipboard_clear()
        root.clipboard_append(addr)
        log("Dirección copiada al portapapeles", "ok")
        if ic_done:
            copy_btn.set_icon(ic_done)
            root.after(1500, lambda: copy_btn.set_icon(ic_copy))
    if ic_copy:
        copy_btn = IconButton(arow, look, ic_copy, copy_addr)
    else:
        copy_btn = FlatButton(arow, look, "Copiar", copy_addr, UI["text2"], UI["border2"], height=28)
    copy_btn.pack(side="right")
    tk.Frame(cin, bg=UI["border"], height=1).pack(fill="x", pady=px(10))
    tk.Label(cin, text="Código", bg=UI["card"], fg=UI["muted"], font=look.font("ui", 9)).pack(anchor="w")
    tk.Label(cin, text="  ".join(str(CFG["code"])), bg=UI["card"], fg=UI["gold"], font=look.font("black", 24)).pack(anchor="w")
    tk.Label(side, text="Escríbelos en la app MatchPing del móvil.\nLos dos deben estar en la misma red wifi.",
             bg=UI["side"], fg=UI["dim"], font=look.font("ui", 9), justify="left").pack(anchor="w", padx=pad, pady=(px(10), px(18)))

    section(side, look, "ESTADO", UI["side"]).pack(fill="x", padx=pad, pady=(0, px(8)))
    srow = tk.Frame(side, bg=UI["side"])
    srow.pack(fill="x", padx=pad)
    dot = tk.Canvas(srow, width=px(10), height=px(10), bg=UI["side"], highlightthickness=0)
    dot_id = dot.create_oval(1, 1, px(9), px(9), fill=UI["bad"], outline="")
    dot.pack(side="left")
    st_lbl = tk.Label(srow, text="", bg=UI["side"], fg=UI["bad"], font=look.font("semibold", 10))
    st_lbl.pack(side="left", padx=(px(8), 0))
    chips_box = tk.Frame(side, bg=UI["side"])
    chips_box.pack(fill="x", padx=pad, pady=(px(10), 0))

    btns = tk.Frame(side, bg=UI["side"])
    btns.pack(side="bottom", fill="x", padx=pad, pady=(0, px(22)))

    def test_aviso():
        if hub.client_count() == 0:
            log("No pude enviar la prueba: no hay ningún móvil conectado.")
            return
        aviso("prueba", "Prueba", "Si ves esto, el móvil está conectado.")
        log("Aviso de prueba enviado")
    FlatButton(btns, look, "Probar aviso en el móvil", test_aviso, UI["gold"], UI["goldd"], height=40).pack(fill="x", pady=(0, px(8)))
    FlatButton(btns, look, "Abrir carpeta de imágenes", lambda: os.startfile(BASE), UI["text"], UI["border"], height=40).pack(fill="x")


    # ---------- Zona principal ----------
    main = tk.Frame(root, bg=UI["bg"])
    main.pack(side="left", fill="both", expand=True, padx=px(28), pady=(px(26), px(22)))
    top = tk.Frame(main, bg=UI["bg"])
    top.pack(fill="x")
    tl = tk.Frame(top, bg=UI["bg"])
    tl.pack(side="left", fill="x", expand=True)
    section(tl, look, "BOTONES DE DOTA", UI["bg"]).pack(anchor="w")
    tk.Label(tl, text=f"Haz clic en uno para registrarlo: tendrás {CFG['capture_delay']} s para dejarlo a la vista y lo marcas con el mouse.",
             bg=UI["bg"], fg=UI["muted"], font=look.font("ui", 9), wraplength=px(440), justify="left").pack(anchor="w", pady=(px(6), 0))
    count_lbl = tk.Label(top, text="", bg=UI["bg"], fg=UI["text2"], font=look.font("semibold", 10))
    count_lbl.pack(side="right", anchor="s")

    grid = tk.Frame(main, bg=UI["bg"])
    grid.pack(fill="x", pady=(px(14), px(16)))
    grid.columnconfigure(0, weight=1, uniform="c")
    grid.columnconfigure(1, weight=1, uniform="c")
    tiles = {}
    for i, (key, label, tip) in enumerate(BUTTONS_UI):
        t = Tile(grid, look, label, lambda k=key, l=label, tp=tip: start_capture(root, k, l, tp, k == "__panel__"))
        t.grid(row=i // 2, column=i % 2, sticky="ew", padx=(0 if i % 2 == 0 else px(4), px(4) if i % 2 == 0 else 0), pady=px(4))
        tiles[key] = t

    section(main, look, "REGISTRO", UI["bg"]).pack(anchor="w", pady=(px(4), px(8)))
    foot = tk.Frame(main, bg=UI["bg"])
    foot.pack(side="bottom", fill="x", pady=(px(10), 0))
    tk.Label(foot, text="App no oficial · no afiliada a Valve ni Dota 2",
             bg=UI["bg"], fg=UI["dim"], font=look.font("ui", 8)).pack(side="left")
    LinkLabel(foot, look, "Términos y avisos legales", lambda: open_legal(root, look), UI["bg"]).pack(side="right")
    tk.Label(foot, text="·", bg=UI["bg"], fg=UI["dim"], font=look.font("ui", 9)).pack(side="right", padx=px(6))
    LinkLabel(foot, look, "Opciones", open_options, UI["bg"]).pack(side="right")
    logf = tk.Frame(main, bg=UI["border"], padx=1, pady=1)
    logf.pack(fill="both", expand=True)
    box = tk.Text(logf, bg=UI["logbg"], fg=UI["text2"], font=look.font("mono", 9), relief="flat", bd=0, highlightthickness=0,
                  padx=px(12), pady=px(10), wrap="word", state="disabled", cursor="arrow", spacing1=px(2), spacing3=px(2))
    sb = tk.Scrollbar(logf, command=box.yview, bg=UI["card"], troughcolor=UI["logbg"], relief="flat", bd=0)
    box.config(yscrollcommand=sb.set)
    sb.pack(side="right", fill="y")
    box.pack(side="left", fill="both", expand=True)
    box.tag_config("time", foreground=UI["dim"])
    box.tag_config("normal", foreground=UI["text2"])
    box.tag_config("ok", foreground=UI["ok"])
    box.tag_config("gold", foreground=UI["gold"])
    box.tag_config("err", foreground=UI["bad"])

    shown = {"chips": None}

    def chip(text, bad):
        return tk.Label(chips_box, text=text, bg=UI["badbg"] if bad else UI["raised"], fg=UI["bad"] if bad else UI["text2"],
                        font=look.font("ui", 9), padx=px(10), pady=px(3))

    def poll():
        n = hub.client_count()
        ok = n > 0
        st_lbl.config(text=(f"{n} móvil conectado" if n == 1 else f"{n} móviles conectados") if ok else "Ningún móvil conectado",
                      fg=UI["ok"] if ok else UI["bad"])
        dot.itemconfig(dot_id, fill=UI["ok"] if ok else UI["bad"])

        names = {e["name"] for e in ACTIVE_EVENTS}
        chips = [("Vigila: partida", False) if "partida" in names else ("Partida: faltan botones", True),
                 ("Vigila: preparados", False) if "preparados" in names else ("Preparados: faltan botones", True),
                 ("Buscar partida: listo", False) if "turbo" in ACTIVE_SEQUENCES else ("Buscar partida: faltan botones", True)]
        if not CFG.get("panel"):
            chips.append(("Zona del grupo: falta", True))
        if chips != shown["chips"]:
            shown["chips"] = chips
            for w in chips_box.winfo_children():
                w.destroy()
            for text, bad in chips:
                chip(text, bad).pack(anchor="w", pady=(0, px(5)))

        ready = 0
        for k, t in tiles.items():
            r = k in TEMPLATES or (k == "__panel__" and bool(CFG.get("panel")))
            ready += r
            t.set_ready(r)
        total = len(tiles)
        if ready == total:
            count_lbl.config(text=f"{ready} de {total} listos", fg=UI["text2"])
        else:
            count_lbl.config(text=f"{ready} de {total} · falta{'n' if total - ready > 1 else ''} {total - ready}", fg=UI["bad"])

        items = []
        while not log_q.empty():
            items.append(log_q.get())
        if items:
            box.config(state="normal")
            for stamp, msg, lvl in items:
                box.insert("end", stamp + "  ", "time")
                box.insert("end", msg + "\n", lvl)
            box.see("end")
            box.config(state="disabled")
        tray_poll((f"{n} móvil conectado" if n == 1 else f"{n} móviles conectados") if ok else "ningún móvil conectado")
        root.after(400, poll)

    root.after(100, poll)
    root.protocol("WM_DELETE_WINDOW", on_close)   # la X va a la bandeja; minimizar, a la barra de tareas
    if not start_hidden:
        root.deiconify()
        dark_title_bar(root)
    return root


def only_one_instance() -> bool:
    """True si no hay otro MatchPing abierto (en Windows, con un mutex con nombre)."""
    try:
        ctypes.windll.kernel32.CreateMutexW(None, False, "MatchPing_una_sola_ventana")
        return ctypes.windll.kernel32.GetLastError() != 183   # ERROR_ALREADY_EXISTS
    except Exception:
        return True


def main() -> None:
    global hub
    start_min = "--minimizado" in sys.argv
    if not only_one_instance():
        if start_min:
            return
        try:   # ya está abierto (quizá en la bandeja): pedirle que se muestre
            import urllib.request
            urllib.request.urlopen(f"http://127.0.0.1:{CFG['port']}/mostrar", timeout=3).read()
        except Exception:
            r = tk.Tk()
            r.withdraw()
            messagebox.showinfo("MatchPing", "MatchPing ya está abierto. Búscalo en la barra de tareas o junto al reloj.")
            r.destroy()
        return
    hub = Hub(CFG["code"], CFG["port"], on_command, log, on_show=lambda: TRAY["q"].put("show"),
              on_connect=lambda: [search_event()])
    try:
        hub.start()
    except OSError as e:
        log(f"No pude abrir el puerto {CFG['port']}: {e}")
    if not TEMPLATES:
        log("Aún no hay botones registrados: haz clic en cada botón de la derecha para registrarlo.", "gold")
    threading.Thread(target=watch_screen, daemon=True).start()
    log(f"Listo en {local_ip()}:{CFG['port']}")
    if FROZEN:
        log(f"MatchPing {VERSION} · tus datos están en {BASE}")
    load_fonts()
    has_tray = tray_start()
    hidden = start_min and has_tray      # al encender el PC: directo a la bandeja
    root = build_window(start_hidden=hidden)
    if start_min:
        log("Iniciado con Windows: MatchPing está " + ("en la bandeja" if hidden else "minimizado"), "ok")
        if not hidden:
            root.after(300, root.iconify)
    root.mainloop()


if __name__ == "__main__":
    main()
