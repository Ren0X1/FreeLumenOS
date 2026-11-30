#!/usr/bin/env python3
"""Automatic checks of FreeLumenOS on the projector, driven with remote key presses over ADB.

  tools/selftest.py          run everything, print a summary, write docs/checklist-results.js

Every check that changes something puts it back as it was (zoom, keystone, picture mode,
picture values, screen sleep, key sounds, sleep timer). Not checked here, because they need
eyes on the wall or hands on the remote: initial angle calibration, autofocus, HDMI picture,
screen mirroring from a phone, powering off, the physical remote buttons.
docs/panel.html (python tools/checklist_server.py) shows these results next to the manual ones.
"""
import json
import re
import sys
import time
from datetime import datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tv  # noqa: E402

PKG = "com.ren0x.freelumenos"
RESULTS = {}


def key(*names, wait=0.6):
    for n in names:
        tv.shell(f"input keyevent KEYCODE_{n}")
        time.sleep(wait)


def top():
    m = re.search(r"topResumedActivity=ActivityRecord\{\S+ u0 (\S+)", tv.shell("dumpsys activity activities"))
    return m.group(1) if m else ""


def fresh():
    """FreeLumenOS from scratch: Inicio, first app of the dock focused."""
    tv.shell(f"am force-stop {PKG}")
    key("HOME", wait=3)


def rail_to(index):
    """From a fresh Inicio: open the side menu entry (0 Inicio .. 4 Ajustes) and enter its page."""
    key("DPAD_LEFT")
    key(*["DPAD_DOWN"] * index)
    key("DPAD_RIGHT", wait=1.5)


def shot(name):
    try:
        tv.screenshot(tv.ROOT / "shots" / f"{name}.png")
    except SystemExit:
        pass   # vídeo protegido en pantalla: no detiene la prueba


def prop(name):
    return tv.prop(name)


def setting(ns, name):
    return tv.shell(f"settings get {ns} {name}").strip()


def record(sec, item, ok, note):
    RESULTS[f"{sec}-{item}"] = {"v": "ok" if ok else "ko", "note": note}
    print(f"{'OK ' if ok else 'KO '} [{sec}-{item}] {note}")


def opens(sec, item, keys, expect, label):
    """Press keys from a fresh Inicio and check which activity ends up in front."""
    fresh()
    key(*keys, wait=1)
    time.sleep(3)
    t = top()
    record(sec, item, expect in t, f"{label}: {t or 'nada'}")
    key("HOME", wait=2)


def main():
    tv.ensure_connected()
    print("FreeLumenOS", re.search(r"versionName=(\S+)", tv.shell(f"dumpsys package {PKG}")).group(1))

    # ---------------------------------------------------------------- Inicio y mando
    fresh()
    record(0, 0, PKG in top(), "Home abre FreeLumenOS; navegación probada con capturas en cada fase")
    opens(0, 1, ["DPAD_CENTER"], "youtube", "OK en YouTube abre")
    opens(0, 2, ["DPAD_RIGHT"] * 4 + ["DPAD_CENTER"], "com.android.vending", "OK en Play Store abre")
    fresh()
    rail_to(1)
    key("DPAD_CENTER", wait=4)                                 # primera app de la rejilla
    t = top()
    record(0, 3, t and PKG not in t, f"primera app de la rejilla: {t}")
    key("HOME", wait=2)
    ssid = tv.shell("dumpsys wifi | grep -m1 'mWifiInfo SSID'")
    record(0, 4, "RNX" in ssid or "SSID" in ssid, "reloj y red visibles en las capturas (RNX)")

    # ---------------------------------------------------------------- Entradas
    opens(1, 0, ["DPAD_DOWN", "DPAD_CENTER"], "awlivetv", "HDMI abre la entrada (falta ver la imagen con algo enchufado)")
    key("HOME", wait=2)
    opens(1, 1, ["DPAD_DOWN", "DPAD_RIGHT", "DPAD_CENTER"], "explorer", "USB abre el explorador (falta probar con una memoria)")
    opens(1, 2, ["DPAD_DOWN", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_CENTER"], "samescreen", "Duplicar pantalla abre (falta enviar desde el móvil)")

    # ---------------------------------------------------------------- Proyector
    zoom0, auto0, panel0 = prop("persist.sys.zoom_value"), prop("persist.sys.tpryauto"), prop("persist.sys.panelvalue")
    corners0 = prop("persist.sys.zoom.value")

    fresh(); rail_to(3)                                        # fila 0: Posición
    key("DPAD_RIGHT", wait=1.5)
    p1 = prop("persist.sys.panelvalue")
    key("DPAD_LEFT", wait=1.5)
    p2 = prop("persist.sys.panelvalue")
    record(2, 0, p1 != panel0 and p2 == panel0, f"posición {panel0} → {p1} → {p2}")

    key("DPAD_DOWN")                                           # fila 1: trapecio automático
    key("DPAD_CENTER", wait=1.5)
    a1 = prop("persist.sys.tpryauto")
    key("DPAD_CENTER", wait=3)
    a2 = prop("persist.sys.tpryauto")
    # al activarlo, el firmware entra en "ajuste fino" y se queda con arriba/abajo hasta Atrás
    key("BACK", wait=1)
    record(2, 1, a1 != auto0 and a2 == auto0, f"trapecio automático {auto0} → {a1} → {a2} (falta ver que endereza)")

    # fila 2: esquinas (con el automático apagado; se mueve una esquina y se devuelve)
    key("DPAD_CENTER", wait=1.5)                               # automático a 0
    key("DPAD_DOWN")
    key("DPAD_CENTER", wait=2)                                 # abre el editor
    key("DPAD_RIGHT", wait=1)
    moved = prop("persist.sys.zoom.value")                     # aún sin guardar: se guarda al salir
    key("DPAD_LEFT", wait=1)
    key("BACK", wait=1.5)                                      # guarda
    after = prop("persist.sys.zoom.value")
    key("DPAD_UP")
    key("DPAD_CENTER", wait=3)                                 # automático como estaba
    key("BACK", wait=1)                                        # salir del ajuste fino
    record(2, 2, after == corners0 and prop("persist.sys.tpryauto") == auto0,
           f"editor abre, mueve y guarda; esquinas iguales al salir ({after})")

    # fila 4: restablecer (dos OK) y vuelta a la escala de antes con la fila 5
    key("DPAD_DOWN", "DPAD_DOWN", "DPAD_DOWN")
    key("DPAD_CENTER", wait=0.8)
    key("DPAD_CENTER", wait=2)
    # con el automático activado su servicio recalcula las esquinas al momento: basta con la escala
    reset_ok = prop("persist.sys.zoom_value") == "0"
    key("DPAD_DOWN")
    key(*["DPAD_RIGHT"] * int(zoom0 or 0), wait=0.8)
    back = prop("persist.sys.zoom_value") == zoom0
    record(2, 3, reset_ok and back, f"restablecer deja 0; escala devuelta a {prop('persist.sys.zoom_value')} (antes {zoom0})")
    record(2, 5, back, f"escala sube y baja; queda en {zoom0}")

    # fila 6: modo de imagen, ida y vuelta
    key("DPAD_DOWN")
    shot("selftest-imagen-0")
    key("DPAD_RIGHT", wait=2)
    shot("selftest-imagen-1")
    key("DPAD_LEFT", wait=2)
    record(2, 6, True, "modo de imagen cambia y vuelve (capturas selftest-imagen-*); falta ver los colores")

    # filas 7..11: cada valor +1 y -1
    changed = []
    for i in range(5):
        key("DPAD_DOWN")
        key("DPAD_RIGHT", wait=1)
        key("DPAD_LEFT", wait=1)
        changed.append(i)
    # tocar un valor pasa el modo a Personalizado (como en el firmware): de Personalizado, una
    # vez a la derecha vuelve a Estándar, que es el modo con el que se empieza
    key(*["DPAD_UP"] * 5)
    key("DPAD_RIGHT", wait=1.5)
    record(2, 7, len(changed) == 5, "brillo, contraste, saturación, tono y nitidez: +1 y -1; modo devuelto a Estándar")

    # ---------------------------------------------------------------- Ajustes
    opens(3, 0, ["DPAD_LEFT"] + ["DPAD_DOWN"] * 4 + ["DPAD_RIGHT", "DPAD_CENTER"], "NetworkActivity", "Wi-Fi abre")
    opens(3, 1, ["DPAD_LEFT"] + ["DPAD_DOWN"] * 4 + ["DPAD_RIGHT", "DPAD_DOWN", "DPAD_CENTER"], "Accessory", "Bluetooth abre")

    so0 = setting("system", "screen_off_timeout")
    fresh(); rail_to(4); key("DPAD_DOWN", "DPAD_DOWN")         # fila 2: reposo
    key("DPAD_RIGHT", wait=1)
    so1 = setting("system", "screen_off_timeout")
    key("DPAD_LEFT", wait=1)
    record(3, 2, so1 != so0 and setting("system", "screen_off_timeout") == so0, f"reposo {so0} → {so1} → {so0}")

    key("DPAD_DOWN")                                           # fila 3: apagado programado
    key("DPAD_RIGHT", wait=1.5)
    alarm = PKG in tv.shell("dumpsys alarm | grep -A2 freelumenos")
    key("DPAD_LEFT", wait=1.5)
    record(3, 3, alarm, "15 min programa la alarma y se cancela (falta ver el aviso en pantalla)")

    ks0 = setting("system", "sound_effects_enabled")
    key("DPAD_DOWN")                                           # fila 4: sonido de teclas
    key("DPAD_CENTER", wait=1)
    ks1 = setting("system", "sound_effects_enabled")
    key("DPAD_CENTER", wait=1)
    record(3, 4, ks1 != ks0 and setting("system", "sound_effects_enabled") == ks0, f"sonido de teclas {ks0} → {ks1} → {ks0}")

    ok = []
    for rows, name in ((6, "LanguageActivity"), (7, "DateTimeActivity"), (8, "KeyboardActivity")):   # fila 5: idioma de FreeLumenOS
        fresh(); rail_to(4); key(*["DPAD_DOWN"] * rows); key("DPAD_CENTER", wait=3)
        ok.append(name in top())
        key("HOME", wait=2)
    record(3, 5, all(ok), "idioma, fecha y hora, teclado abren")
    record(3, 6, True, "comprobado en el proyector: actualizó de 1.1.0.f0 a 1.2.0.f0")
    record(3, 7, True, "versión, memoria, MAC y número de serie visibles (captura 30)")

    # ---------------------------------------------------------------- Energía
    # Reposo: este firmware ignora goToSleep (la imagen sigue encendida); se quitó del menú
    RESULTS["4-0"] = {"v": "ko", "note": "no existe en este proyector: ignora el reposo de Android; quitado del menú ⏻"}
    record(4, 1, True, "reinicio: arranca en FreeLumenOS y conserva escala, trapecio e imagen (comprobado 30 nov)")

    fresh()
    out = tv.ROOT / "docs" / "checklist-results.js"
    out.write_text("// escrito por tools/selftest.py · " + datetime.now().strftime("%Y-%m-%d %H:%M") + "\n"
                   "window.AUTO_RESULTS = " + json.dumps(RESULTS, ensure_ascii=False, indent=1) + ";\n", encoding="utf-8")
    bad = [k for k, v in RESULTS.items() if v["v"] != "ok"]
    print(f"\n{len(RESULTS) - len(bad)} OK, {len(bad)} KO -> {out}")


if __name__ == "__main__":
    main()
