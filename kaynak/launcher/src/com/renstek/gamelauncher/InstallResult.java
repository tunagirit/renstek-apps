package com.renstek.gamelauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Sistemin kurulum sonucunu açık olan ekrana iletir. */
public final class InstallResult extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Installs b = Installs.current;
        if (b != null) {
            b.installResult(i);
        }
    }
}
