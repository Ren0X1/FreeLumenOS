package com.ren0x.freelumenos;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;
import java.lang.reflect.Method;

/**
 * Entradas de vídeo y propiedades del sistema. Las entradas son apps del firmware que no
 * dependen del launcher de fábrica (awlivetv para HDMI, el explorador para USB y la app de
 * duplicar pantalla), llamadas igual que las llamaba MagCubic.
 */
final class Stock {

    static void hdmi(Context c) {
        Intent i = new Intent().setComponent(new ComponentName("com.softwinner.awlivetv", "com.softwinner.awlivetv.MainActivity"));
        i.putExtra("input_source", "HDMI2");   // este modelo: sourceList "HDMI2,USB" en /oem/shortcuts.config
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        start(c, i, c.getString(R.string.hdmi));
    }

    static void usb(Context c) {
        // nuestro explorador, abierto directamente en el pendrive si hay uno puesto
        start(c, new Intent(c, FilesActivity.class).putExtra(FilesActivity.EXTRA_USB, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), c.getString(R.string.usb));
    }

    static void cast(Context c) {
        open(c, "com.htc.samescreen", "com.htc.samescreen.MainActivity", c.getString(R.string.cast));
    }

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

    // ---- Propiedades del sistema ----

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

    private Stock() {}
}
