package com.ren0x.freelumenos;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;
import java.lang.reflect.Method;

/**
 * Lo que el proyector ya sabe hacer, llamado igual que lo llama el launcher de fábrica
 * (MagCubic OS, descompilado). Fase 2: los ajustes del proyector abren las pantallas
 * de MagCubic; en la fase 3 se sustituyen por pantallas propias.
 * Como corremos con el uid de sistema, podemos abrir también sus pantallas no exportadas.
 */
final class Stock {
    static final String MAGCUBIC = "com.htc.magcubicos";
    private static final String SET = MAGCUBIC + ".activity.settings.";

    static void hdmi(Context c) {
        // MainActivity.startSource() de MagCubic
        Intent i = new Intent().setComponent(new ComponentName("com.softwinner.awlivetv", "com.softwinner.awlivetv.MainActivity"));
        i.putExtra("input_source", "HDMI2");   // este modelo: sourceList "HDMI2,USB" en /oem/shortcuts.config
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        start(c, i, "HDMI");
    }

    static void usb(Context c) {
        open(c, "com.hisilicon.explorer", "com.hisilicon.explorer.activity.MainExplorerActivity", "USB");
    }

    static void cast(Context c) {
        open(c, "com.htc.samescreen", "com.htc.samescreen.MainActivity", "Duplicar pantalla");
    }

    static void projector(Context c) { open(c, MAGCUBIC, SET + "ProjectActivity", "Proyector"); }
    static void picture(Context c)   { open(c, MAGCUBIC, SET + "DisplaySettingsActivity", "Imagen"); }
    static void other(Context c)     { open(c, MAGCUBIC, SET + "OtherSettingsActivity", "Energía"); }
    static void settings(Context c)  { open(c, MAGCUBIC, SET + "MainSettingActivity", "Ajustes"); }
    static void wifi(Context c)      { open(c, MAGCUBIC, SET + "WifiActivity", "Wi-Fi"); }
    static void bluetooth(Context c) { open(c, MAGCUBIC, SET + "BluetoothActivity", "Bluetooth"); }
    /** Menú de apagado de fábrica: Apagar (con cuenta atrás), Reiniciar, Altavoz Bluetooth. */
    static void power(Context c)     { open(c, MAGCUBIC, SET + "PowerActivity", "Apagar"); }

    static void open(Context c, String pkg, String cls, String what) {
        Intent i = new Intent().setComponent(new ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        start(c, i, what);
    }

    static void start(Context c, Intent i, String what) {
        try {
            c.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(c, c.getString(R.string.cannot_open, what), Toast.LENGTH_SHORT).show();
        }
    }

    // ---- Propiedades del sistema (las mismas que escribe MagCubic) ----

    static String prop(String key, String def) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            return (String) get.invoke(null, key, def);
        } catch (Exception e) {
            return def;
        }
    }

    static boolean flag(String key) {
        String v = prop(key, "0");
        return "1".equals(v) || "true".equalsIgnoreCase(v);
    }

    static boolean autoKeystone() { return flag("persist.sys.tpryauto"); }
    static boolean autoFocus()    { return flag("persist.sys.vafocus"); }

    /** Escala digital: 8 valores separados por comas, todos 0 = imagen completa. */
    static boolean zoomed() {
        for (String s : prop("persist.sys.zoom.value", "0").split(",")) {
            if (!s.trim().isEmpty() && !"0".equals(s.trim())) return true;
        }
        return false;
    }

    private Stock() {}
}
