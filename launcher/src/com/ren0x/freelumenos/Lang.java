package com.ren0x.freelumenos;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import java.util.Locale;

/**
 * Idioma de FreeLumenOS, independiente del de Android: inglés por defecto, y el que se elija en
 * Ajustes se guarda. Cada pantalla lo aplica en attachBaseContext() con wrap().
 */
final class Lang {
    /** En este orden en el selector de Ajustes. */
    static final String[] CODES = {"en", "es", "de", "fr"};
    /** Cada idioma con su propio nombre, para que se reconozca aunque no entiendas el actual. */
    static final String[] NAMES = {"English", "Español", "Deutsch", "Français"};
    private static final String PREFS = "ui", KEY = "lang";

    static String code(Context c) {
        try {
            String v = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, CODES[0]);
            for (String code : CODES) if (code.equals(v)) return v;
        } catch (Exception ignored) {
            // antes de desbloquear el almacenamiento las preferencias no están disponibles
        }
        return CODES[0];
    }

    static int index(Context c) {
        String v = code(c);
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(v)) return i;
        return 0;
    }

    static void set(Context c, int index) {
        SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putString(KEY, CODES[Math.floorMod(index, CODES.length)]).commit();   // commit: la pantalla se recrea justo después
    }

    /** El contexto con el idioma de FreeLumenOS aplicado (textos, fechas, mayúsculas). */
    static Context wrap(Context base) {
        Locale l = new Locale(code(base));
        Locale.setDefault(l);
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(l);
        return base.createConfigurationContext(cfg);
    }

    private Lang() {}
}
