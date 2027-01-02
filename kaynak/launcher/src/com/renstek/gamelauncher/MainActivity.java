package com.renstek.gamelauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.Window;

public class MainActivity extends Activity {
    private Installs installs;
    private App app;

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        installs = new Installs(this);
        app = new App(this, installs);
        installs.listener = app;
        setContentView(app);
        app.requestFocus();
        app.start();
    }

    protected void onResume() {
        super.onResume();
        installs.resumed(true);
    }

    /** Eski Android'de öbür ekrandan dönünce ilk kare görünmeyebilir: ekran kısa aralıkla yeniden çizilir. */
    public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        if (on && app != null) for (int i = 1; i <= 3; i++) app.postInvalidateDelayed(i * 150);
    }

    protected void onPause() {
        super.onPause();
        installs.resumed(false);
        app.pause();
    }

    protected void onDestroy() {
        installs.close();
        app.close();
        super.onDestroy();
    }

    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        app.configured();
    }

    /** Ekranda değilken pencere açılamaz. */
    boolean show(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
