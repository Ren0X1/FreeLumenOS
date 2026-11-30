package com.ren0x.freelumenos;

import android.content.Context;
import android.util.Log;
import dalvik.system.PathClassLoader;
import java.io.File;
import java.lang.reflect.Method;

/**
 * Puente con el hardware del proyector.
 *
 * Allwinner no instala su SDK de TV en el sistema: viene dentro del APK del launcher de
 * fábrica (com.softwinner.tv.AwTvDisplayManager, com.softwinner.PQControl), que habla por
 * HIDL con el servicio vendor.aw.homlet.tvsystem.tvserver. En vez de copiar ese código,
 * cargamos esas clases directamente del APK de fábrica, que vive en /product (solo lectura)
 * y sigue ahí aunque MagCubic se desactive. Solo se cargan estas clases: nada de MagCubic
 * (ni su Application ni su telemetría) llega a ejecutarse.
 */
final class Hw {
    private static final String TAG = "FreeLumenHw";
    private static final String STOCK_APK = "/product/app/MagcubicOS/MagcubicOS.apk";
    private static ClassLoader loader;
    private static Object display, pq;

    static synchronized ClassLoader loader(Context c) throws Exception {
        if (loader == null) {
            if (!new File(STOCK_APK).exists()) throw new IllegalStateException(STOCK_APK + " not found");
            loader = new PathClassLoader(STOCK_APK, c.getClassLoader());
        }
        return loader;
    }

    static boolean available(Context c) {
        try {
            display(c);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "Allwinner SDK not available", t);
            return false;
        }
    }

    private static Object display(Context c) throws Exception {
        if (display == null) {
            Class<?> k = loader(c).loadClass("com.softwinner.tv.AwTvDisplayManager");
            display = k.getMethod("getInstance").invoke(null);
        }
        return display;
    }

    private static Object pq(Context c) throws Exception {
        if (pq == null) {
            // Sin Context: el constructor con Context lee una lista de recursos del APK de fábrica
            // que con nuestro contexto no existe. Los métodos que usamos van directos al servicio.
            Class<?> k = loader(c).loadClass("com.softwinner.PQControl");
            pq = k.getConstructor().newInstance();
        }
        return pq;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object mirrorType(Context c) throws Exception {
        Class e = loader(c).loadClass("com.softwinner.tv.common.AwTvDisplayTypes$EnumPanelConfigType");
        return Enum.valueOf(e, "E_AW_PANEL_CONFIG_MIRROR");
    }

    private static Method find(Object o, String name, int args) {
        for (Method m : o.getClass().getMethods()) if (m.getName().equals(name) && m.getParameterTypes().length == args) return m;
        throw new IllegalArgumentException(o.getClass().getName() + "." + name + "/" + args);
    }

    // ---------------------------------------------------------------- imagen proyectada

    /** Posición de montaje: 0 frontal, 1 trasera, 2 techo frontal, 3 techo trasera. */
    static int getMirror(Context c) {
        try {
            Object d = display(c);
            return (Integer) find(d, "factoryGetPanelValue", 1).invoke(d, mirrorType(c));
        } catch (Throwable t) {
            Log.w(TAG, "getMirror", t);
            return Integer.parseInt(Stock.prop("persist.sys.panelvalue", "0"));
        }
    }

    static boolean setMirror(Context c, int mode) {
        try {
            Object d = display(c);
            find(d, "factorySetPanelValue", 2).invoke(d, mirrorType(c), mode);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "setMirror", t);
            return false;
        }
    }

    /**
     * Esquinas del trapecio, en píxeles hacia dentro desde cada esquina de la imagen.
     * El orden de setKeystoreValue es abajo-izq, abajo-der, arriba-izq, arriba-der.
     */
    static boolean setKeystone(Context c, int[] k) {
        try {
            Object d = display(c);
            find(d, "setKeystoreValue", 10).invoke(d, 100.0f, 100.0f,
                    k[Keystone.LB_X], k[Keystone.LB_Y], k[Keystone.RB_X], k[Keystone.RB_Y],
                    k[Keystone.LT_X], k[Keystone.LT_Y], k[Keystone.RT_X], k[Keystone.RT_Y]);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "setKeystone", t);
            return false;
        }
    }

    /** Calibración del ángulo inicial con el sensor de inclinación (android.os.PrjScreen). */
    static boolean calibrateAngle() {
        try {
            Class.forName("android.os.PrjScreen").getMethod("set_angle_offset").invoke(null);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "calibrateAngle", t);
            return false;
        }
    }

    // ---------------------------------------------------------------- calidad de imagen

    static final int BRIGHTNESS = 1, CONTRAST = 2, SATURATION = 3, HUE = 4, SHARPNESS = 5;

    static int getBasic(Context c, int which) {
        try {
            Object p = pq(c);
            return (Integer) find(p, "getBasicControl", 1).invoke(p, which);
        } catch (Throwable t) {
            Log.w(TAG, "getBasic " + which, t);
            return -1;
        }
    }

    static void setBasic(Context c, int which, int value) {
        try {
            Object p = pq(c);
            find(p, "setBasicControl", 2).invoke(p, which, value);
        } catch (Throwable t) {
            Log.w(TAG, "setBasic " + which, t);
        }
    }

    /** standard, cinema, vivid o custom. */
    static String getPictureMode(Context c) {
        try {
            Object p = pq(c);
            return String.valueOf(find(p, "getPictureModeName", 0).invoke(p));
        } catch (Throwable t) {
            Log.w(TAG, "getPictureMode", t);
            return "";
        }
    }

    static void setPictureMode(Context c, String mode) {
        try {
            Object p = pq(c);
            find(p, "setPictureMode", 1).invoke(p, mode);
        } catch (Throwable t) {
            Log.w(TAG, "setPictureMode", t);
        }
    }

    private Hw() {}
}
