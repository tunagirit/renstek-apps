package com.renstek.gamelauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.Display;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import java.util.Locale;
import oyun.cekirdek.Bridge;
import quad_native.QuadNative;

/** renstek-sudoku içindeki ortak Android kabuğundan alındı, kurulum işleri eklendi. Ekranı Rust çizer. */
public final class MainActivity extends Activity {
    static {
        System.loadLibrary("oyun");
    }

    private boolean resumed, animating, posted;
    private Installs installs;
    private int left, top, right, bottom;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if (Build.VERSION.SDK_INT < 35) {
            // 23 öncesinde ikonlar hep beyaz olduğundan hafif koyu şerit gerekir
            int c = Build.VERSION.SDK_INT >= 26 ? Color.TRANSPARENT : 0x66000000;
            w.setStatusBarColor(Build.VERSION.SDK_INT >= 23 ? Color.TRANSPARENT : c);
            w.setNavigationBarColor(c);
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

        fastestMode();

        installs = new Installs(this);
        GameView view = new GameView();
        setContentView(view);
        setDark(isDark(getResources().getConfiguration()));
        view.requestFocus();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, new OnBackInvokedCallback() {
                    @Override
                    public void onBackInvoked() {
                        back();
                    }
                });
        }
        send();
        QuadNative.activityOnCreate(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        send();
        QuadNative.activityOnResume();
        installs.resumed(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        installs.resumed(false);
        resumed = false;
        QuadNative.activityOnPause();
    }

    @Override
    protected void onDestroy() {
        installs.close();
        super.onDestroy();
        QuadNative.activityOnDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        changed();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        back();
    }

    private static void back() {
        QuadNative.surfaceOnKeyDown(KeyEvent.KEYCODE_BACK);
    }

    private static boolean isDark(Configuration c) {
        return (c.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void send() {
        Configuration c = getResources().getConfiguration();
        Locale l = Build.VERSION.SDK_INT >= 24 ? c.getLocales().get(0) : c.locale;
        Bridge.system(getFilesDir().getPath(), l.toLanguageTag(), isDark(c),
            getResources().getDisplayMetrics().density, left, top, right, bottom);
    }

    private void changed() {
        send();
        if (resumed) {
            QuadNative.activityOnResume();
        }
    }

    // ---- Rust'ın çağırdıkları ----

    /** src/sistem.rs `cagir` */
    public String call(String op, String a, String b) {
        if ("canli".equals(op)) {
            final boolean on = !a.isEmpty();
            runOnUiThread(() -> {
                animating = on;
                nextFrame();
            });
            return null;
        }
        return installs.call(op, a, b);
    }

    /** Ekran yenilendi; `nanos` o an. src/sistem.rs */
    private static native void frame(long nanos);

    private void nextFrame() {
        if (!animating || posted) {
            return;
        }
        posted = true;
        Choreographer.getInstance().postFrameCallback(nanos -> {
            posted = false;
            if (animating) {
                frame(nanos);
                nextFrame();
            }
        });
    }

    /** Aynı çözünürlükteki en hızlı ekran kipi: 90/120 Hz ekranda kaydırma 60'ta kalmasın. */
    @SuppressWarnings("deprecation")
    private void fastestMode() {
        if (Build.VERSION.SDK_INT < 23) {
            return;
        }
        Display d = getWindowManager().getDefaultDisplay();
        Display.Mode best = d.getMode();
        for (Display.Mode m : d.getSupportedModes()) {
            if (m.getPhysicalWidth() == best.getPhysicalWidth()
                    && m.getPhysicalHeight() == best.getPhysicalHeight()
                    && m.getRefreshRate() > best.getRefreshRate()) {
                best = m;
            }
        }
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.preferredDisplayModeId = best.getModeId();
        getWindow().setAttributes(p);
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

    /** Durum çubuğu ikonlarını oyunun temasına uydurur. */
    @SuppressWarnings("deprecation")
    public void setDark(final boolean dark) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
                if (!dark && Build.VERSION.SDK_INT >= 23) {
                    f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                if (!dark && Build.VERSION.SDK_INT >= 26) {
                    f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
                getWindow().getDecorView().setSystemUiVisibility(f);
            }
        });
    }

    /**
     * Dokunma titreşimi; izin istemez, sistemde kapalıysa çalışmaz.
     * 0 geçiş, 1 dokunma, 2 güçlü, 3 kazanma
     */
    public void haptic(final int kind) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                getWindow().getDecorView().performHapticFeedback(
                    kind == 0 ? HapticFeedbackConstants.CLOCK_TICK
                    : kind == 1 ? HapticFeedbackConstants.VIRTUAL_KEY
                    : kind == 3 && Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.LONG_PRESS);
            }
        });
    }

    /** miniquad açılışta çağırır; ekran zaten kenardan kenara, yapacak bir şey yok. */
    public void setFullScreen(boolean on) {}

    /** miniquad arayüzü; oyunlarda yazı girişi yok. */
    public void showKeyboard(boolean show) {}

    /** Ana ekranda geri tuşu: uygulama arka plana geçer. */
    public void leave() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                moveTaskToBack(true);
            }
        });
    }

    private final class GameView extends SurfaceView implements SurfaceHolder.Callback {
        GameView() {
            super(MainActivity.this);
            getHolder().addCallback(this);
            setFocusable(true);
            setFocusableInTouchMode(true);
        }

        @Override
        public void surfaceCreated(SurfaceHolder h) {
            QuadNative.surfaceOnSurfaceCreated(h.getSurface());
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder h) {
            QuadNative.surfaceOnSurfaceDestroyed(h.getSurface());
        }

        @Override
        public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
            QuadNative.surfaceOnSurfaceChanged(h.getSurface(), width, height);
        }

        @Override
        @SuppressWarnings("deprecation")
        public WindowInsets onApplyWindowInsets(WindowInsets i) {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                l = s.left; t = s.top; r = s.right; b = s.bottom;
            } else {
                l = i.getSystemWindowInsetLeft();
                t = i.getSystemWindowInsetTop();
                r = i.getSystemWindowInsetRight();
                b = i.getSystemWindowInsetBottom();
            }
            if (l != left || t != top || r != right || b != bottom) {
                left = l; top = t; right = r; bottom = b;
                changed();
            }
            return i;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            // Tek parmak yeter
            if (e.getPointerId(e.getActionIndex()) != 0 && e.getActionMasked() != MotionEvent.ACTION_MOVE) {
                return true;
            }
            int phase;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN: phase = 2; break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP: phase = 1; break;
                case MotionEvent.ACTION_MOVE: phase = 0; break;
                case MotionEvent.ACTION_CANCEL: phase = 3; break;
                default: return true;
            }
            int k = e.findPointerIndex(0);
            if (k >= 0) {
                // Numara yerine basıştan beri geçen süre (ms) gider: tek parmak var, hız ise
                // olayın işlendiği andan değil gerçek anından ölçülmeli
                QuadNative.surfaceOnTouch((int) (e.getEventTime() - e.getDownTime()), phase, e.getX(k), e.getY(k));
            }
            return true;
        }

        @Override
        public boolean onGenericMotionEvent(MotionEvent e) {
            // Chromebook ve fareli tabletlerde tekerlek
            if (e.getActionMasked() == MotionEvent.ACTION_SCROLL) {
                boolean up = e.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0;
                QuadNative.surfaceOnKeyDown(up ? KeyEvent.KEYCODE_PAGE_UP : KeyEvent.KEYCODE_PAGE_DOWN);
                return true;
            }
            return super.onGenericMotionEvent(e);
        }

        @Override
        public boolean onKeyDown(int code, KeyEvent e) {
            // Ses tuşu gibi sistem tuşları sistemde kalsın
            if (code == KeyEvent.KEYCODE_BACK || e.isSystem()) {
                return super.onKeyDown(code, e);
            }
            QuadNative.surfaceOnKeyDown(code);
            return true;
        }

        @Override
        public boolean onKeyUp(int code, KeyEvent e) {
            if (code == KeyEvent.KEYCODE_BACK || e.isSystem()) {
                return super.onKeyUp(code, e);
            }
            QuadNative.surfaceOnKeyUp(code);
            return true;
        }
    }
}
