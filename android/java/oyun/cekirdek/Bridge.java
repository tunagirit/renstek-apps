package oyun.cekirdek;

/** Sistem bilgisini Rust tarafına aktarır; adı ve yeri cekirdek kütüphanesinde sabit. */
public final class Bridge {
    public static native void system(String dir, String locale, boolean dark, float density,
                              int left, int top, int right, int bottom);
}
