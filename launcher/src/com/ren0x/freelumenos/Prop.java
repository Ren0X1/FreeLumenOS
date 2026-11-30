package com.ren0x.freelumenos;

import android.util.Log;
import java.lang.reflect.Method;

/** Escribe propiedades del sistema (solo funciona porque corremos como uid de sistema). */
final class Prop {
    private static Method set;

    static boolean set(String key, String value) {
        try {
            if (set == null) set = Class.forName("android.os.SystemProperties").getMethod("set", String.class, String.class);
            set.invoke(null, key, value);
            return true;
        } catch (Throwable t) {
            Log.w("FreeLumenProp", "set " + key, t);
            return false;
        }
    }

    private Prop() {}
}
