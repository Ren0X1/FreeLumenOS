package com.ren0x.freelumenos;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Depuración inalámbrica (ADB con TLS). Estos proyectores no tienen el interruptor en sus
 * menús; como app de sistema podemos encenderla nosotros, igual que hace HY300 ADB Opener.
 *
 * Es seguro dejarla puesta: con ro.adb.secure=1 solo entran los ordenadores emparejados antes
 * con el código que enseña Android (Opciones para desarrolladores → Depuración inalámbrica).
 * Android la apaga al reiniciar o cuando cae el Wi-Fi; si el usuario la quiere, FreeLumenOS
 * la vuelve a encender cada vez que arranca el inicio.
 */
final class Adb {
    private static final String PREFS = "adb";

    static boolean on(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), "adb_wifi_enabled", 0) == 1;
    }

    /** Lo que el usuario ha elegido; por defecto encendido (así se instaló FreeLumenOS). */
    static boolean wanted(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("wanted", true);
    }

    static void set(Context c, boolean enable) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("wanted", enable).apply();
        apply(c, enable);
    }

    /** Al arrancar el inicio: deja la depuración como la quiere el usuario. */
    static void restore(Context c) {
        if (!wanted(c)) return;
        if (!PORT.equals(Stock.prop("persist.adb.tcp.port", ""))) Prop.set("persist.adb.tcp.port", PORT);
        if (!on(c)) apply(c, true);
    }

    /** Puerto fijo: adbd lo usa también para la depuración inalámbrica en este firmware. */
    static final String PORT = "5555";

    private static void apply(Context c, boolean enable) {
        try {
            if (enable) {
                // sin esto Android elige un puerto al azar en cada arranque
                if (!PORT.equals(Stock.prop("persist.adb.tcp.port", ""))) Prop.set("persist.adb.tcp.port", PORT);
                Settings.Global.putInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 1);
            }
            Settings.Global.putInt(c.getContentResolver(), "adb_wifi_enabled", enable ? 1 : 0);
        } catch (Exception e) {
            Log.w("FreeLumenAdb", "apply " + enable, e);
        }
    }

    /** "192.168.1.50:5555", o null si está apagada o sin Wi-Fi. */
    static String address(Context c) {
        if (!on(c)) return null;
        String port = Stock.prop("service.adb.tls.port", "");
        if (port.isEmpty() || "0".equals(port)) return null;
        try {
            int ip = c.getSystemService(WifiManager.class).getConnectionInfo().getIpAddress();
            if (ip == 0) return null;
            return (ip & 0xff) + "." + (ip >> 8 & 0xff) + "." + (ip >> 16 & 0xff) + "." + (ip >> 24 & 0xff) + ":" + port;
        } catch (Exception e) {
            return null;
        }
    }

    /** Opciones para desarrolladores de Android TV: ahí está "Emparejar dispositivo con código". */
    static void pair(Context c) {
        Intent i = new Intent().setComponent(new ComponentName("com.android.tv.settings",
                "com.android.tv.settings.system.development.DevelopmentActivity")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Stock.start(c, i, c.getString(R.string.dev_options));
    }

    private Adb() {}
}
