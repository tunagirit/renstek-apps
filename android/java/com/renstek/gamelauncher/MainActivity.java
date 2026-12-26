package com.renstek.gamelauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/** Arayüz assets içindeki HTML'dir; burada yalnızca pencere ve sistem işleri var. */
public final class MainActivity extends Activity {
    private FrameLayout root;
    private WebView web;
    private Bridge bridge;
    private volatile String mode;
    private boolean panel;
    /** OnBackInvokedCallback; o sınıf Android 13'ten önce yok */
    private Object back;

    @Override
    @SuppressWarnings({"deprecation", "SetJavaScriptEnabled"})
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mode = getPreferences(MODE_PRIVATE).getString("tema", "oto");
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if (Build.VERSION.SDK_INT < 35) {
            // Koyu ikon çizemeyen sürümlerde çubukların arkası hafif koyu kalır
            w.setStatusBarColor(Build.VERSION.SDK_INT >= 23 ? Color.TRANSPARENT : 0x66000000);
            w.setNavigationBarColor(Build.VERSION.SDK_INT >= 26 ? Color.TRANSPARENT : 0x66000000);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams p = w.getAttributes();
            p.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(p);
        }

        root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(s.left, s.top, s.right, s.bottom);
            } else {
                v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            }
            return i;
        });

        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); // assets bundan etkilenmez
        s.setAllowContentAccess(false);
        // Köprü yalnızca kendi sayfamızda kalsın: hiçbir bağlantı bu pencerede açılmaz
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return true;
            }
        });
        bridge = new Bridge(this, web);
        web.addJavascriptInterface(bridge, "Android");
        root.addView(web);
        setContentView(root);
        applyTheme();
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        bridge.resumed(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        bridge.resumed(false);
        web.onPause();
    }

    @Override
    protected void onDestroy() {
        bridge.close();
        root.removeAllViews();
        web.destroy();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        themeChanged();
    }

    String theme() {
        return mode;
    }

    void setThemeMode(String m) {
        mode = m;
        getPreferences(MODE_PRIVATE).edit().putString("tema", m).apply();
        themeChanged();
    }

    private void themeChanged() {
        applyTheme();
        bridge.emit("tema", String.valueOf(isDark()));
    }

    void setPanel(boolean open) {
        if (panel == open) {
            return;
        }
        panel = open;
        if (Build.VERSION.SDK_INT >= 33) {
            OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
            if (open) {
                OnBackInvokedCallback c = () -> bridge.emit("geri", "null");
                back = c;
                d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, c);
            } else {
                d.unregisterOnBackInvokedCallback((OnBackInvokedCallback) back);
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (panel) {
            bridge.emit("geri", "null");
        } else {
            super.onBackPressed();
        }
    }

    boolean isDark() {
        if (!"oto".equals(mode)) {
            return "koyu".equals(mode);
        }
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void applyTheme() {
        root.setBackgroundColor(isDark() ? 0xFF111214 : 0xFFF6F4F2);
        int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!isDark() && Build.VERSION.SDK_INT >= 23) {
            f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (!isDark() && Build.VERSION.SDK_INT >= 26) {
            f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(f);
    }

    /** Ekranda değilken pencere açılamaz; Bridge bunu dönüşte yeniden dener. */
    boolean show(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
