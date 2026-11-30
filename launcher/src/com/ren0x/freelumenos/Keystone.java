package com.ren0x.freelumenos;

import android.content.Context;
import android.content.Intent;

/**
 * Trapecio, escala y posición, con las mismas propiedades y avisos que usa el firmware:
 *
 *  persist.sys.tpryauto      1 = trapecio automático (lo aplica el servicio "hotack" del sistema)
 *  persist.sys.zoom.value    8 enteros: esquinas lb, lt, rt, rb (x,y) del trapecio manual/escala
 *  persist.htc.keystone.*    copia de las esquinas que el sistema relee al arrancar
 *  persist.sys.zoom_value    paso de la escala digital, 0..ZOOM_MAX
 *  persist.sys.panelvalue    posición de montaje
 *  android.intent.hotack_keystone / android.intent.projective_mode: avisan al servicio del sistema
 */
final class Keystone {
    // índices del array de esquinas
    static final int LT_X = 0, LT_Y = 1, RT_X = 2, RT_Y = 3, LB_X = 4, LB_Y = 5, RB_X = 6, RB_Y = 7;
    static final int ZOOM_MAX = 20;
    /** Desplazamiento máximo sumando las dos esquinas de un mismo lado (manualKeystoneWidth/Height). */
    static final int MAX_SPAN = 1000;

    static boolean auto() { return Stock.flag("persist.sys.tpryauto"); }

    static void setAuto(Context c, boolean on) {
        Prop.set("persist.sys.tpryauto", on ? "1" : "0");
        if (on) {
            Intent i = new Intent("android.intent.hotack_keystone").addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            i.putExtra("ratio", 1);
            i.putExtra("keystone", 1);
            c.sendBroadcast(i);
        } else {
            // vuelve a las esquinas manuales guardadas
            Hw.setKeystone(c, saved());
        }
    }

    /** Esquinas guardadas, en el orden de los índices de arriba. */
    static int[] saved() {
        int[] k = new int[8];
        String[] v = Stock.prop("persist.sys.zoom.value", "0,0,0,0,0,0,0,0").split(",");
        if (v.length == 8) {
            try {
                // la propiedad guarda lb, lt, rt, rb
                k[LB_X] = Integer.parseInt(v[0].trim()); k[LB_Y] = Integer.parseInt(v[1].trim());
                k[LT_X] = Integer.parseInt(v[2].trim()); k[LT_Y] = Integer.parseInt(v[3].trim());
                k[RT_X] = Integer.parseInt(v[4].trim()); k[RT_Y] = Integer.parseInt(v[5].trim());
                k[RB_X] = Integer.parseInt(v[6].trim()); k[RB_Y] = Integer.parseInt(v[7].trim());
            } catch (NumberFormatException ignored) {}
        }
        return k;
    }

    static void save(int[] k) {
        Prop.set("persist.sys.zoom.value", k[LB_X] + "," + k[LB_Y] + "," + k[LT_X] + "," + k[LT_Y] + ","
                + k[RT_X] + "," + k[RT_Y] + "," + k[RB_X] + "," + k[RB_Y]);
        Prop.set("persist.htc.keystone.ltx", "" + k[LT_X]);
        Prop.set("persist.htc.keystone.lty", "" + k[LT_Y]);
        Prop.set("persist.htc.keystone.rtx", "" + k[RT_X]);
        Prop.set("persist.htc.keystone.rty", "" + k[RT_Y]);
        Prop.set("persist.htc.keystone.lbx", "" + k[LB_X]);
        Prop.set("persist.htc.keystone.lby", "" + k[LB_Y]);
        Prop.set("persist.htc.keystone.rbx", "" + k[RB_X]);
        Prop.set("persist.htc.keystone.rby", "" + k[RB_Y]);
    }

    static boolean manualIsSet() {
        for (int v : saved()) if (v != 0) return true;
        return false;
    }

    static void reset(Context c) {
        int[] zero = new int[8];
        Hw.setKeystone(c, zero);
        save(zero);
        Prop.set("persist.sys.zoom_value", "0");
    }

    // ---------------------------------------------------------------- escala

    static int zoom() {
        try {
            return Math.max(0, Math.min(ZOOM_MAX, Integer.parseInt(Stock.prop("persist.sys.zoom_value", "0").trim())));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Tamaño de la imagen en % para un paso de escala (cada paso recorta 16 px de 1920). */
    static int zoomPercent(int step) {
        return Math.round(100f - step * 16 * 100f / 1920f);
    }

    /**
     * Escala digital: encoge la imagen por igual desde las cuatro esquinas, manteniendo 16:9,
     * y avisa al servicio del sistema, que es quien la aplica.
     */
    static void setZoom(Context c, int step) {
        step = Math.max(0, Math.min(ZOOM_MAX, step));
        Prop.set("persist.sys.zoom_value", String.valueOf(step));
        int x = 16 * step / 2, y = 9 * step / 2;
        save(new int[]{x, y, x, y, x, y, x, y});
        Intent i = new Intent("android.intent.hotack_keystone").addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        i.putExtra("zoom", 1);
        c.sendBroadcast(i);
    }

    // ---------------------------------------------------------------- posición

    static void setMirror(Context c, int mode) {
        if (!Hw.setMirror(c, mode)) return;
        Prop.set("persist.sys.panelvalue", String.valueOf(mode));
        if (auto()) {
            c.sendBroadcast(new Intent("android.intent.projective_mode").addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
        }
    }

    // ---------------------------------------------------------------- ángulo inicial

    /**
     * Toma la inclinación actual como "recto". Igual que el firmware: quita trapecio y escala,
     * apaga el automático mientras mide y lo vuelve a poner después.
     */
    static boolean calibrateAngle(Context c) {
        boolean wasAuto = auto();
        reset(c);
        Prop.set("persist.sys.keystone_offset", "0");
        if (wasAuto) Prop.set("persist.sys.tpryauto", "0");
        boolean ok = Hw.calibrateAngle();
        if (wasAuto) setAuto(c, true);
        return ok;
    }

    private Keystone() {}
}
