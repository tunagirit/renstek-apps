//! İşletim sistemine yaptırılan işler. Android'de Installs.java'ya gider; iOS sürümünde
//! bu dosyaya karşılığı yazılır, ekran ve kurallar aynı kalır.
use crate::kurallar::Kurulu;
use cekirdek::platform::Waker;
use std::sync::{Mutex, OnceLock};

pub enum Olay {
    /// Güncel oyun listesi; ulaşılamadıysa None
    Liste(Option<String>),
    /// Repo ve son yayının etiketi: "" yayın yok, None ulaşılamadı
    Son(String, Option<String>),
    /// Paket ve adım: "iniyor 42", "kuruluyor 100", "bitti", "hata kod"
    Kurulum(String, String),
    /// Adres ve resim (en, boy, RGBA); indirilemediyse None
    Resim(String, Option<Resim>),
    /// Launcher yeniden öne geldi
    #[cfg_attr(not(target_os = "android"), allow(dead_code))]
    Dondu,
}

pub type Resim = (u16, u16, Vec<u8>);

static KUYRUK: Mutex<Vec<Olay>> = Mutex::new(vec![]);
/// Pencere açılmadan uyandırma istenemez.
static PENCERE: OnceLock<Waker> = OnceLock::new();

fn ekle(o: Olay) {
    KUYRUK.lock().unwrap().push(o);
    if let Some(w) = PENCERE.get() {
        w.wake();
    }
}

/// Pencere açılınca, ana iş parçacığında
pub fn hazir() {
    let _ = PENCERE.set(Waker::new());
}
pub fn olaylar() -> Vec<Olay> {
    std::mem::take(&mut *KUYRUK.lock().unwrap())
}

pub fn kurulu(paket: &str) -> Option<Kurulu> {
    let s = imp::cagir("surum", paket, "")?;
    let (surum, bizim) = s.rsplit_once(' ')?;
    Some(Kurulu { surum: surum.into(), bizim: bizim == "1" })
}
/// Cevap `Olay::Liste`
pub fn liste_sor() {
    imp::cagir("liste", "", "");
}
/// Cevap `Olay::Son`
pub fn son_sor(repo: &str) {
    imp::cagir("son", repo, "");
}
/// Cevap `Olay::Resim`; saklanan resim yenilenince ikinci kez gelebilir
pub fn resim_sor(adres: &str) {
    imp::cagir("resim", adres, "");
}
pub fn izinli() -> bool {
    imp::cagir("izinli", "", "").is_some()
}
pub fn izin_iste() {
    imp::cagir("izin", "", "");
}
/// Gelişmeler `Olay::Kurulum`
pub fn kur(paket: &str, adres: &str) {
    imp::cagir("kur", paket, adres);
}
pub fn vazgec() {
    imp::cagir("vazgec", "", "");
}
pub fn ac(paket: &str) {
    imp::cagir("ac", paket, "");
}
pub fn kaldir(paket: &str) {
    imp::cagir("kaldir", paket, "");
}

/// Açıkken her ekran yenilenişinde bir kare çizilir.
pub fn canlandir(acik: bool) {
    imp::canlandir(acik);
}
/// Ekranın son yenilendiği an (saniye); `canlandir` açılıp ilk kare gelene dek None
pub fn kare_ani() -> Option<f64> {
    imp::kare_ani()
}
/// Kareler sırada beklemesin, ekrana hep en yenisi çıksın. Çizim iş parçacığında çağrılır.
pub fn bekletme() {
    imp::bekletme();
}

#[cfg(target_os = "android")]
mod imp {
    use super::*;
    use std::ffi::c_void;
    use std::sync::atomic::{AtomicBool, AtomicI64, Ordering::Relaxed};
    use cekirdek::miniquad::native::android::{attach_jni_env, ndk_sys, ACTIVITY};
    use cekirdek::miniquad::call_object_method;
    use std::ffi::{CStr, CString};

    unsafe fn yazi(env: *mut ndk_sys::JNIEnv, s: ndk_sys::jstring) -> Option<String> {
        if s.is_null() {
            return None;
        }
        let p = (**env).GetStringUTFChars.unwrap()(env, s, std::ptr::null_mut());
        let out = CStr::from_ptr(p).to_string_lossy().into_owned();
        (**env).ReleaseStringUTFChars.unwrap()(env, s, p);
        Some(out)
    }

    /// MainActivity.java `call`. Çizim iş parçacığından çağrılır; o iş parçacığı JVM'e yalnızca
    /// çağrı süresince bağlanır (cekirdek/platform.rs ile aynı neden).
    pub fn cagir(is: &str, a: &str, b: &str) -> Option<String> {
        unsafe {
            let env = attach_jni_env();
            let s = |x: &str| {
                let c = CString::new(x).unwrap_or_default();
                (**env).NewStringUTF.unwrap()(env, c.as_ptr() as _)
            };
            let (is, a, b) = (s(is), s(a), s(b));
            let sig = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;";
            let r = call_object_method!(env, ACTIVITY, "call", sig, is, a, b);
            let out = yazi(env, r as _);
            let mut vm = std::ptr::null_mut();
            (**env).GetJavaVM.unwrap()(env, &mut vm);
            (**vm).DetachCurrentThread.unwrap()(vm);
            out
        }
    }

    static KARE: AtomicI64 = AtomicI64::new(0);
    static CANLI: AtomicBool = AtomicBool::new(false);

    #[link(name = "EGL")]
    extern "C" {
        fn eglGetCurrentDisplay() -> *mut c_void;
        fn eglSwapInterval(d: *mut c_void, n: i32) -> u32;
    }

    pub fn bekletme() {
        unsafe { eglSwapInterval(eglGetCurrentDisplay(), 0) };
    }
    pub fn canlandir(acik: bool) {
        if CANLI.swap(acik, Relaxed) != acik {
            KARE.store(0, Relaxed);
            cagir("canli", if acik { "1" } else { "" }, "");
        }
    }
    pub fn kare_ani() -> Option<f64> {
        Some(KARE.load(Relaxed)).filter(|&n| n > 0 && CANLI.load(Relaxed)).map(|n| n as f64 / 1e9)
    }

    /// MainActivity.java `frame`
    #[no_mangle]
    unsafe extern "C" fn Java_com_renstek_gamelauncher_MainActivity_frame(
        _: *mut ndk_sys::JNIEnv, _: ndk_sys::jobject, nanos: i64,
    ) {
        KARE.store(nanos, Relaxed);
        if let Some(w) = PENCERE.get() {
            w.wake();
        }
    }

    /// Installs.java `event`
    #[no_mangle]
    unsafe extern "C" fn Java_com_renstek_gamelauncher_Installs_event(
        env: *mut ndk_sys::JNIEnv, _: ndk_sys::jobject,
        ad: ndk_sys::jstring, anahtar: ndk_sys::jstring, deger: ndk_sys::jstring,
    ) {
        let (ad, k, d) = (yazi(env, ad).unwrap(), yazi(env, anahtar).unwrap(), yazi(env, deger));
        ekle(match ad.as_str() {
            "liste" => Olay::Liste(d),
            "son" => Olay::Son(k, d),
            "kurulum" => Olay::Kurulum(k, d.unwrap_or_default()),
            _ => Olay::Dondu,
        });
    }

    /// Installs.java `image`
    #[no_mangle]
    unsafe extern "C" fn Java_com_renstek_gamelauncher_Installs_image(
        env: *mut ndk_sys::JNIEnv, _: ndk_sys::jobject,
        adres: ndk_sys::jstring, w: i32, h: i32, px: ndk_sys::jbyteArray,
    ) {
        let r = (!px.is_null()).then(|| {
            let n = (**env).GetArrayLength.unwrap()(env, px);
            let mut v = vec![0u8; n as usize];
            (**env).GetByteArrayRegion.unwrap()(env, px, 0, n, v.as_mut_ptr() as _);
            (w as u16, h as u16, v)
        });
        ekle(Olay::Resim(yazi(env, adres).unwrap(), r));
    }
}

/// Bilgisayarda ekranı denemek için taklit. LAUNCHER_DENE: "eski" (0.1.0 kurulu), "yabanci",
/// "cevrimdisi", "izinsiz" ya da "yeni" (launcher güncellemesi); boşsa oyun kurulu değildir.
/// Ekran görüntüleri LAUNCHER_RESIM klasöründen okunur: `renstek-sudoku-oyun.png`
#[cfg(not(target_os = "android"))]
mod imp {
    use super::*;
    use std::{thread, time::Duration};

    static CANLI: Mutex<Option<std::time::Instant>> = Mutex::new(None);
    static KURULU: Mutex<Vec<String>> = Mutex::new(vec![]);

    pub fn canlandir(acik: bool) {
        let mut c = CANLI.lock().unwrap();
        *c = acik.then(|| c.unwrap_or_else(std::time::Instant::now));
        if acik {
            cekirdek::miniquad::window::schedule_update();
        }
    }
    pub fn kare_ani() -> Option<f64> {
        CANLI.lock().unwrap().map(|c| c.elapsed().as_secs_f64())
    }
    pub fn bekletme() {}

    static IS: Mutex<u32> = Mutex::new(0);

    fn resim(adres: &str) -> Option<Resim> {
        let mut p = adres.split('/').skip(4);
        let ad = format!("{}-{}", p.next()?, p.last()?);
        let f = std::fs::File::open(std::path::Path::new(&std::env::var_os("LAUNCHER_RESIM")?).join(ad)).ok()?;
        let mut d = png::Decoder::new(std::io::BufReader::new(f));
        d.set_transformations(png::Transformations::normalize_to_color8() | png::Transformations::ALPHA);
        let mut r = d.read_info().ok()?;
        let mut v = vec![0; r.output_buffer_size()?];
        let i = r.next_frame(&mut v).ok()?;
        (i.color_type == png::ColorType::Rgba).then_some((i.width as u16, i.height as u16, v))
    }

    pub fn cagir(is: &str, a: &str, _b: &str) -> Option<String> {
        let dene = std::env::var("LAUNCHER_DENE").unwrap_or_default();
        let sonra = |ms, o| {
            thread::spawn(move || {
                thread::sleep(Duration::from_millis(ms));
                ekle(o);
            });
        };
        match is {
            "surum" => {
                let ilk = match dene.as_str() {
                    "eski" | "yeni" => Some("0.1.0 1".to_string()),
                    "yabanci" => Some("0.1.0 0".to_string()),
                    _ => None,
                };
                return if KURULU.lock().unwrap().iter().any(|p| p == a) { Some("0.1.1 1".into()) } else { ilk };
            }
            "liste" => sonra(100, Olay::Liste(None)),
            "son" => {
                let kendi = a.ends_with("launcher");
                let v = match dene.as_str() {
                    "cevrimdisi" => None,
                    "yeni" if kendi => Some("v9.0.0"),
                    _ => Some(if kendi { "" } else { "v0.1.1" }),
                };
                sonra(300, Olay::Son(a.into(), v.map(String::from)));
            }
            "resim" => sonra(400, Olay::Resim(a.into(), resim(a))),
            "izinli" => return (dene != "izinsiz").then(String::new),
            "kur" => {
                let no = *IS.lock().unwrap();
                let a = a.to_string();
                thread::spawn(move || {
                    for i in 0..=100 {
                        thread::sleep(Duration::from_millis(15));
                        if *IS.lock().unwrap() != no {
                            return;
                        }
                        ekle(Olay::Kurulum(a.clone(), format!("iniyor {i}")));
                    }
                    KURULU.lock().unwrap().push(a.clone());
                    ekle(Olay::Kurulum(a, "bitti".into()));
                });
            }
            "vazgec" => *IS.lock().unwrap() += 1,
            _ => println!("{is} {a}"),
        }
        None
    }
}
