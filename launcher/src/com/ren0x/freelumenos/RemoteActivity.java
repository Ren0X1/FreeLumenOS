package com.ren0x.freelumenos;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Destino de los botones especiales del mando (ver Firmware). Cada botón llega por un alias
 * distinto de esta actividad; según el alias abre lo que toca y se cierra sin dibujar nada.
 */
public class RemoteActivity extends Activity {
    static final String EXTRA_OPEN = "open";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String alias = getComponentName().getClassName();
        String what = alias.substring(alias.lastIndexOf('.') + 1);
        switch (what) {
            case "Wifi": Sys.wifi(this); break;
            case "Bluetooth": Sys.bluetooth(this); break;
            case "Power":
                // en reposo, el botón de encendido solo devuelve la luz; si no, nuestro menú
                if (StandbyActivity.wakeIfActive()) break;
                // fall through

            default:
                // InitAngle, Keystone, Settings, Power: los abre el inicio
                startActivity(new Intent(this, HomeActivity.class)
                        .putExtra(EXTRA_OPEN, what)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }
}
