package com.ren0x.freelumenos;

import android.content.Context;

/** Modo de imagen y ajustes básicos (brillo, contraste...), a través de PQControl de Allwinner. */
final class Picture {
    /** Valores que entiende PQControl, en el orden en que se recorren con izquierda/derecha. */
    static final String[] MODES = {"standard", "cinema", "vivid", "custom"};
    static final int[] MODE_NAMES = {R.string.pic_standard, R.string.pic_cinema, R.string.pic_vivid, R.string.pic_custom};

    static int modeIndex(Context c) {
        String m = Hw.getPictureMode(c);
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equalsIgnoreCase(m)) return i;
        return 0;
    }

    static void setMode(Context c, int index) {
        Hw.setPictureMode(c, MODES[Math.floorMod(index, MODES.length)]);
    }

    static String modeName(Context c) {
        return c.getString(MODE_NAMES[modeIndex(c)]);
    }

    /** 1..100; -1 si el proyector no responde. */
    static int get(Context c, int which) {
        return Hw.getBasic(c, which);
    }

    static int set(Context c, int which, int value) {
        value = Math.max(1, Math.min(100, value));
        Hw.setBasic(c, which, value);
        return value;
    }

    private Picture() {}
}
