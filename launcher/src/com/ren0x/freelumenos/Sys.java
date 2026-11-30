package com.ren0x.freelumenos;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import java.net.NetworkInterface;
import java.util.Collections;

/**
 * Ajustes generales y energía. Lo que Android ya hace bien (Wi-Fi, Bluetooth, idioma, fecha,
 * teclado, restablecer) se abre en los Ajustes de Android TV del sistema, no en los de MagCubic.
 */
final class Sys {
    private static final String TAG = "FreeLumenSys";
    private static final String TV = "com.android.tv.settings";

    static void wifi(Context c)      { tv(c, ".connectivity.NetworkActivity", "Wi-Fi"); }
    static void bluetooth(Context c) { tv(c, ".accessories.AddAccessoryActivity", "Bluetooth"); }
    static void language(Context c)  { tv(c, ".system.LanguageActivity", "Idioma"); }
    static void dateTime(Context c)  { tv(c, ".system.DateTimeActivity", "Fecha y hora"); }
    static void keyboard(Context c)  { tv(c, ".inputmethod.KeyboardActivity", "Teclado"); }
    static void about(Context c)     { tv(c, ".about.AboutActivity", "Información"); }
    static void factoryReset(Context c) { tv(c, ".oemlink.FactoryResetActivity", "Restablecer"); }
    static void android(Context c)   { tv(c, ".MainSettings", "Ajustes de Android"); }

    private static void tv(Context c, String cls, String what) {
        Stock.start(c, new Intent().setComponent(new ComponentName(TV, TV + cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), what);
    }

    // ---------------------------------------------------------------- sonido de teclas

    static boolean keySounds(Context c) {
        return Settings.System.getInt(c.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 0) == 1;
    }

    static void setKeySounds(Context c, boolean on) {
        Settings.System.putInt(c.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, on ? 1 : 0);
        AudioManager am = c.getSystemService(AudioManager.class);
        if (on) am.loadSoundEffects(); else am.unloadSoundEffects();
    }

    // ---------------------------------------------------------------- reposo de pantalla

    /** Minutos; Integer.MAX_VALUE en la última opción = nunca (como en el firmware). */
    static final int[] SCREEN_OFF = {5, 10, 20, 60, -1};

    static int screenOffIndex(Context c) {
        int ms = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 300000);
        for (int i = 0; i < SCREEN_OFF.length - 1; i++) if (ms <= SCREEN_OFF[i] * 60000) return i;
        return SCREEN_OFF.length - 1;
    }

    static void setScreenOff(Context c, int index) {
        int min = SCREEN_OFF[Math.floorMod(index, SCREEN_OFF.length)];
        Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, min < 0 ? Integer.MAX_VALUE : min * 60000);
    }

    // ---------------------------------------------------------------- apagado programado

    static final int[] SLEEP = {0, 15, 30, 60, 90, 120};
    static final long WARNING_MS = 60_000;
    private static final String PREFS = "sleep";

    /** Minutos que faltan para apagarse, o 0 si no hay apagado programado. */
    static int sleepLeft(Context c) {
        long at = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("at", 0);
        long left = at - System.currentTimeMillis();
        return left > 0 ? (int) Math.ceil(left / 60000.0) : 0;
    }

    static void setSleep(Context c, int minutes) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = warningIntent(c);
        am.cancel(pi);
        SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (minutes <= 0) {
            e.remove("at").apply();
            return;
        }
        long at = System.currentTimeMillis() + minutes * 60_000L;
        e.putLong("at", at).apply();
        // el aviso sale un minuto antes; desde él se puede cancelar
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at - WARNING_MS, pi);
    }

    private static PendingIntent warningIntent(Context c) {
        Intent i = new Intent(c, SleepActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------------------------------------------------------------- energía

    static void shutdown(Context c) {
        try {
            PowerManager pm = c.getSystemService(PowerManager.class);
            PowerManager.class.getMethod("shutdown", boolean.class, String.class, boolean.class).invoke(pm, false, "freelumenos", false);
        } catch (Throwable t) {
            Log.w(TAG, "shutdown", t);
        }
    }

    static void reboot(Context c) {
        c.getSystemService(PowerManager.class).reboot(null);
    }

    /** Reposo: apaga la imagen como el botón de encendido del mando. */
    static void sleep(Context c) {
        try {
            PowerManager pm = c.getSystemService(PowerManager.class);
            PowerManager.class.getMethod("goToSleep", long.class).invoke(pm, SystemClock.uptimeMillis());
        } catch (Throwable t) {
            Log.w(TAG, "goToSleep", t);
        }
    }

    // ---------------------------------------------------------------- información

    static String info(Context c) {
        StringBuilder s = new StringBuilder();
        String ver = "";
        try { ver = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception ignored) {}
        line(s, c.getString(R.string.info_freelumen), "v" + ver);
        line(s, c.getString(R.string.info_android), Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        line(s, c.getString(R.string.info_chip), Stock.prop("ro.board.platform", "?") + " · " + Stock.prop("ro.hardware", "?"));
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        line(s, c.getString(R.string.info_resolution), Math.max(dm.widthPixels, dm.heightPixels) + " × " + Math.min(dm.widthPixels, dm.heightPixels));
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(mi);
        line(s, c.getString(R.string.info_memory), c.getString(R.string.info_free_of, mb(mi.availMem), mb(mi.totalMem)));
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        line(s, c.getString(R.string.info_storage), c.getString(R.string.info_free_of, gb(fs.getAvailableBytes()), gb(fs.getTotalBytes())));
        line(s, c.getString(R.string.info_mac), mac());
        line(s, c.getString(R.string.info_serial), Stock.prop("ro.serialno", "?"));
        return s.toString().trim();
    }

    private static void line(StringBuilder s, String k, String v) {
        s.append(k).append(":  ").append(v).append('\n');
    }

    private static String mb(long b) { return (b / (1024 * 1024)) + " MB"; }

    private static String gb(long b) { return String.format(java.util.Locale.getDefault(), "%.1f GB", b / (1024.0 * 1024 * 1024)); }

    private static String mac() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!"wlan0".equals(ni.getName())) continue;
                byte[] a = ni.getHardwareAddress();
                if (a == null) break;
                StringBuilder sb = new StringBuilder();
                for (byte b : a) sb.append(sb.length() > 0 ? ":" : "").append(String.format("%02X", b));
                return sb.toString();
            }
        } catch (Exception ignored) {}
        return "?";
    }

    private Sys() {}
}
