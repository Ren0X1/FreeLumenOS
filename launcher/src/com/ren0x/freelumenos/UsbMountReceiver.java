package com.ren0x.freelumenos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/**
 * Al meter un pendrive, com.htc.closedialog (la app china que no se puede desactivar: lleva el
 * enfoque del mando y la temperatura) saca un aviso azul "¿Quieres abrir la unidad usb?". Lo
 * decide /oem/config.ini (showUsbDialog), que es de solo lectura, pero el propio servicio
 * escucha com.htc.hideUsbDialog para cerrarlo. Se lo mandamos varias veces durante los primeros
 * segundos, porque no sabemos si su receptor va antes o después que el nuestro.
 */
public class UsbMountReceiver extends BroadcastReceiver {
    private static final long[] DELAYS = {0, 300, 700, 1200, 2000, 3000};

    @Override
    public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MEDIA_MOUNTED.equals(i.getAction())) return;
        PendingResult pr = goAsync();
        Context app = c.getApplicationContext();
        Handler h = new Handler(Looper.getMainLooper());
        for (long d : DELAYS) h.postDelayed(() -> app.sendBroadcast(new Intent("com.htc.hideUsbDialog").setPackage("com.htc.closedialog")), d);
        h.postDelayed(pr::finish, DELAYS[DELAYS.length - 1] + 100);
    }
}
