package com.ren0x.freelumenos;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/**
 * El firmware guarda en propiedades del sistema qué app hace de inicio al arrancar y qué abren
 * algunos botones especiales del mando. PhoneWindowManager (services.jar de Allwinner) las lee:
 *
 *   persist.sys.homePackage                       inicio al arrancar (si no, sale MagCubic aunque
 *                                                 el rol HOME sea nuestro)
 *   tecla 347  initPackage + initActivity         calibrar el ángulo inicial
 *   tecla 351  initPackage + bt_class             Bluetooth
 *   tecla 352  initPackage + wifi_class           Wi-Fi
 *   trapecio   manualkeystone_package + _class    ajuste manual de esquinas
 *   encendido  power_package + power_class        botón de encendido (pulsación corta): de
 *                                                 fábrica, el menú de closedialog
 *   (la tecla 348, trapecio automático, la resuelve el sistema solo)
 *   persist.sys.usb0device                        el único puerto USB: 1 = modo dispositivo (para
 *                                                 un PC por cable; así viene de fábrica), 0 = host
 *                                                 (lee pendrives). init.sun50iw15p1.usb.rc lo
 *                                                 aplica al cambiar. ADB va por Wi-Fi, no lo usa.
 *
 * initPackage es el paquete de las tres primeras, así que todas tienen que ser nuestras: van a
 * alias de RemoteActivity. tools/restore.py las devuelve a MagCubic.
 */
final class Firmware {
    private static final String PKG = "com.ren0x.freelumenos";
    private static final String R_ = PKG + ".remote.";
    private static final String[][] PROPS = {
            {"persist.sys.homePackage", PKG},
            {"persist.sys.initPackage", PKG},
            {"persist.sys.initActivity", R_ + "InitAngle"},
            {"persist.sys.bt_class", R_ + "Bluetooth"},
            {"persist.sys.wifi_class", R_ + "Wifi"},
            {"persist.sys.manualkeystone_package", PKG},
            {"persist.sys.manualkeystone_class", R_ + "Keystone"},
            {"persist.sys.settings_package", PKG},
            {"persist.sys.settings_class", R_ + "Settings"},
            {"persist.sys.power_package", PKG},
            {"persist.sys.power_class", R_ + "Power"},
            {"persist.sys.usb0device", "0"},
    };

    /** La pantalla de inicio de MagCubic (solo ese componente; el resto de la app sigue). */
    static final ComponentName STOCK_HOME = new ComponentName("com.htc.magcubicos", "com.htc.magcubicos.activity.MainActivity");

    /** Valores de fábrica de las mismas propiedades (backup/<fecha>/getprop.txt del proyector). */
    private static final String S_ = "com.htc.magcubicos.activity.settings.";
    private static final String[][] STOCK = {
            {"persist.sys.homePackage", "com.htc.magcubicos"},
            {"persist.sys.initPackage", "com.htc.magcubicos"},
            {"persist.sys.initActivity", S_ + "InitAngleActivity"},
            {"persist.sys.bt_class", S_ + "BluetoothActivity"},
            {"persist.sys.wifi_class", S_ + "WifiActivity"},
            {"persist.sys.manualkeystone_package", "com.htc.magcubicos"},
            {"persist.sys.manualkeystone_class", S_ + "CorrectionActivity"},
            {"persist.sys.settings_package", "com.htc.magcubicos"},
            {"persist.sys.settings_class", S_ + "MainSettingActivity"},
            {"persist.sys.power_package", "com.htc.closedialog"},
            {"persist.sys.power_class", "com.htc.closedialog.WeiMiMainActivity"},
            {"persist.sys.usb0device", "1"},
    };
    private static final String PREFS = "firmware";

    /** Al arrancar el inicio: el firmware nos tiene que apuntar a nosotros, no a MagCubic. */
    static void claim(Context c) {
        try {
            if (c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("released", false)) return;
        } catch (Exception ignored) {}
        for (String[] p : PROPS) {
            if (!p[1].equals(Stock.prop(p[0], ""))) Prop.set(p[0], p[1]);
        }
        // Android arranca el inicio antes de desbloquear el almacenamiento del usuario y entonces
        // solo puede elegir apps de la partición del sistema (directBootAware no se respeta en
        // /data). Con la pantalla de inicio de MagCubic desactivada sale un instante la de espera
        // de Android (FallbackHome) y, al desbloquear, FreeLumenOS. La shell de ADB no puede
        // hacer esto con apps del sistema; nosotros, con el uid de sistema, sí.
        try {
            PackageManager pm = c.getPackageManager();
            if (pm.getComponentEnabledSetting(STOCK_HOME) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                pm.setComponentEnabledSetting(STOCK_HOME, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            }
        } catch (Exception e) {
            android.util.Log.w("FreeLumenFirmware", "disable stock home", e);
        }
    }

    /**
     * Devuelve el proyector a fábrica: pantalla de inicio de MagCubic activada otra vez y
     * propiedades del firmware con sus valores originales. La shell de ADB no puede reactivar
     * componentes de apps del sistema, así que lo hacemos nosotros (RestoreStockActivity).
     * Después ya no se vuelven a reclamar, aunque FreeLumenOS se abra antes de desinstalarlo.
     */
    static void release(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("released", true).commit();
        for (String[] p : STOCK) Prop.set(p[0], p[1]);
        try {
            c.getPackageManager().setComponentEnabledSetting(STOCK_HOME,
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
        } catch (Exception e) {
            android.util.Log.w("FreeLumenFirmware", "re-enable stock home", e);
        }
    }

    /** Deshace release(): FreeLumenOS vuelve a quedarse el inicio y los botones del mando. */
    static void reclaim(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("released", false).commit();
        claim(c);
    }

    private Firmware() {}
}
