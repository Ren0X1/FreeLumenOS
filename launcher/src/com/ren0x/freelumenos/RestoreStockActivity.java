package com.ren0x.freelumenos;

import android.app.Activity;
import android.os.Bundle;

/**
 * Vuelta a fábrica (Firmware.release) o volver a reclamar (Firmware.claim), desde la shell:
 *
 *   adb shell am start -n com.ren0x.freelumenos/.RestoreStockActivity                 a fábrica
 *   adb shell am start -n com.ren0x.freelumenos/.RestoreStockActivity --ez claim true  a FreeLumenOS
 *
 * La usan tools/restore.py y freelumenos-setup.{bat,sh}. Protegida con WRITE_SECURE_SETTINGS en
 * el manifiesto: la shell de ADB la tiene y las apps normales no, así que ninguna app puede
 * quitarte FreeLumenOS por su cuenta.
 */
public class RestoreStockActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().getBooleanExtra("claim", false)) Firmware.reclaim(this);
        else Firmware.release(this);
        finish();
    }
}
