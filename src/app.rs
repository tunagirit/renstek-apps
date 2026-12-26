//! Ekranlar ve dokunma. Çizim düzeni ve renkler renstek-sudoku ile aynıdır.
use crate::kurallar::{self, Durum, Kurulu, Oyun, Sekil, Yayin};
use crate::metin::{hata, Dizgi, Metin, DIL_ADI, METIN};
use crate::sistem::{self, Olay};
use cekirdek::gfx::{rgb, Color, Gfx, Rect};
use cekirdek::miniquad::{window, EventHandler, KeyCode, KeyMods, MouseButton, TouchPhase};
use cekirdek::platform;
use cekirdek::store::Store;
use cekirdek::text::Texts;
use std::collections::{HashMap, HashSet};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

struct Palette {
    bg: Color,
    card: Color,
    press: Color,
    ink: Color,
    soft: Color,
    faint: Color,
    accent: Color,
    on_accent: Color,
    info: Color,
    bad: Color,
    bad_bg: Color,
}

const LIGHT: Palette = Palette {
    bg: rgb(0xF6F4F2), card: rgb(0xFFFFFF), press: rgb(0xEAE5E0), ink: rgb(0x1C1C1E),
    soft: rgb(0x6B645E), faint: rgb(0xC2BAB2), accent: rgb(0xC94F0A),
    on_accent: rgb(0xFFFFFF), info: rgb(0xFCDDC8), bad: rgb(0xB00034), bad_bg: rgb(0xFAD0DC),
};
const DARK: Palette = Palette {
    bg: rgb(0x111214), card: rgb(0x1C1C1F), press: rgb(0x2E2D30), ink: rgb(0xF1EFEC),
    soft: rgb(0xA8A29C), faint: rgb(0x5A5651), accent: rgb(0xFF8A47),
    on_accent: rgb(0x1C1C1E), info: rgb(0x4F3322), bad: rgb(0xFFD9E3), bad_bg: rgb(0x5A1F33),
};

/// Launcher'ın kendisi; listedeki oyunlarla aynı yoldan güncellenir.
const KENDI: (&str, &str) = ("com.renstek.gamelauncher", "tunagirit/renstek-game-launcher");
const SURUM: &str = env!("CARGO_PKG_VERSION");
/// Öne gelince bu süreden eskiyse yeniden denetlenir.
const YENILEME: Duration = Duration::from_secs(10 * 60);

#[derive(Clone, Copy, PartialEq)]
enum Screen {
    Home,
    Settings,
    Languages,
}

#[derive(Clone, Copy)]
enum Icon {
    Back,
    Gear,
    Refresh,
}

#[derive(Clone)]
enum Is {
    Kur(String),
    Ac(String),
    Kaldir(String),
    Vazgec,
    Denetle,
    IzinVer,
    IzinVazgec,
}

struct Dugme {
    yazi: &'static str,
    ana: bool,
    /// None: basılamaz
    is: Option<Is>,
}

/// Süren kurulum; `yuzde` None ise sistem kuruyor
struct Kurulum {
    paket: String,
    yuzde: Option<u32>,
}

/// Bir oyunun ya da launcher güncellemesinin kutusu
struct Kutu {
    ikon: Vec<Sekil>,
    baslik: String,
    aciklama: String,
    surum: String,
    not: &'static str,
    ilerleme: Option<Option<u32>>,
    dugmeler: Vec<Dugme>,
}

pub struct App {
    g: Gfx,
    dizgi: Dizgi,
    store: Store,
    screen: Screen,
    oyunlar: Vec<Oyun>,
    kurulu: HashMap<String, Kurulu>,
    son: HashMap<String, Yayin>,
    /// Cevabı beklenen repolar
    bekleyen: HashSet<String>,
    denetleniyor: bool,
    /// Kullanıcı mı istedi
    elle: bool,
    ulasilan: usize,
    denendi: Option<Instant>,
    surum_biliniyor: bool,
    kurulum: Option<Kurulum>,
    izin_isteyen: Option<String>,
    mesaj: Option<(String, bool)>,
    theme: usize,
    dil_secimi: Option<usize>,
    dil: usize,
    dark: bool,
    active: bool,
    // dokunma
    mouse: (f32, f32),
    down: Option<(f32, f32)>,
    dragging: bool,
    tap: Option<(f32, f32)>,
    scroll: f32,
    max_scroll: f32,
    speed: f32,
}

fn simdi() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_secs())
}

impl App {
    pub fn new() -> Self {
        let g = Gfx::new(Texts::load(include_bytes!("../assets/yazi.bin")));
        let dizgi = Dizgi::new(&g.texts);
        let store = Store::open("launcher");
        let (mut theme, mut dil_secimi) = (0, None);
        for l in store.read("ayarlar.txt").unwrap_or_default().lines() {
            match l.split_once('=') {
                Some(("tema", v)) => theme = v.parse().ok().filter(|&t| t < 3).unwrap_or(0),
                Some(("dil", "tr")) => dil_secimi = Some(0),
                Some(("dil", "en")) => dil_secimi = Some(1),
                _ => {}
            }
        }
        let oyunlar = store.read("liste.json").and_then(|s| kurallar::liste(&s))
            .or_else(|| kurallar::liste(include_str!("../oyunlar.json")))
            .expect("gömülü oyun listesi bozuk");
        // Son bilinen sürümler: açılışta düğmeler hemen doğru görünsün
        let mut son = HashMap::new();
        for l in store.read("son.txt").unwrap_or_default().lines() {
            if let Some((r, v)) = l.split_once('=') {
                son.insert(r.to_string(), kurallar::surum(v).map_or(Yayin::Yok, Yayin::Var));
            }
        }
        let mut app = App {
            g, dizgi, store, screen: Screen::Home, oyunlar, kurulu: HashMap::new(),
            surum_biliniyor: !son.is_empty(), son, bekleyen: HashSet::new(), denetleniyor: false,
            elle: false, ulasilan: 0, denendi: None, kurulum: None, izin_isteyen: None, mesaj: None,
            theme, dil_secimi, dil: 1, dark: false, active: true, mouse: (0.0, 0.0), down: None,
            dragging: false, tap: None, scroll: 0.0, max_scroll: 0.0, speed: 0.0,
        };
        sistem::hazir();
        #[cfg(not(target_os = "android"))]
        match std::env::var("LAUNCHER_EKRAN").as_deref() {
            Ok("ayarlar") => app.screen = Screen::Settings,
            Ok("dil") => app.screen = Screen::Languages,
            _ => {}
        }
        app.refresh_system();
        app.kurulular();
        app.izin_sonrasi();
        app.denetle(false);
        app
    }

    fn m(&self) -> &'static Metin {
        &METIN[self.dil]
    }

    /// Sistem teması ve dili çalışırken de değişebilir.
    fn refresh_system(&mut self) {
        self.dark = match self.theme {
            0 => platform::dark_mode(),
            t => t == 2,
        };
        self.dil = self.dil_secimi.unwrap_or_else(|| !platform::locale().starts_with("tr") as usize);
        platform::set_bars(self.dark);
    }

    fn save_settings(&mut self) {
        let dil = self.dil_secimi.map_or("auto", |d| ["tr", "en"][d]);
        self.store.write("ayarlar.txt", &format!("tema={}\ndil={dil}\n", self.theme));
        self.refresh_system();
    }

    // ---- oyun durumu ----

    fn kurulular(&mut self) {
        self.kurulu = self.oyunlar.iter()
            .filter_map(|o| Some((o.paket.clone(), sistem::kurulu(&o.paket)?)))
            .collect();
    }

    fn son(&self, repo: &str) -> Yayin {
        self.son.get(repo).copied().unwrap_or(Yayin::Soruluyor)
    }

    fn denetle(&mut self, elle: bool) {
        if self.denetleniyor || self.kurulum.is_some() {
            return;
        }
        self.denetleniyor = true;
        self.elle = elle;
        self.ulasilan = 0;
        self.mesaj = None;
        sistem::liste_sor();
    }

    fn denetim_bitti(&mut self) {
        self.denetleniyor = false;
        if self.ulasilan > 0 {
            self.denendi = Some(Instant::now());
            self.surum_biliniyor = true;
            let l: Vec<_> = self.son.iter().filter_map(|(r, y)| match y {
                Yayin::Var(v) => Some(format!("{r}={}\n", kurallar::yazi(*v))),
                Yayin::Yok => Some(format!("{r}=\n")),
                _ => None,
            }).collect();
            self.store.write("son.txt", &l.concat());
        }
        self.kurulular();
        if self.kurulum.is_some() {
            return;
        }
        let eksik = self.ulasilan < self.oyunlar.len() + 1;
        // Kendiliğinden denetimde tek bir adresin yanıt vermemesi kullanıcıyı meşgul etmez
        if if self.elle { eksik } else { self.ulasilan == 0 && !self.surum_biliniyor } {
            self.mesaj = Some((hata(self.dil, "baglanti").into(), true));
        } else if self.elle && !self.yeni_var() {
            self.mesaj = Some((self.m().guncel.into(), false));
        }
    }

    fn yeni_var(&self) -> bool {
        kurallar::yeni_var(SURUM, self.son(KENDI.1)) || self.oyunlar.iter()
            .any(|o| kurallar::durum(self.kurulu.get(&o.paket), self.son(&o.repo)) == Durum::Guncelle)
    }

    fn kur(&mut self, paket: &str) {
        if self.kurulum.is_some() {
            return;
        }
        let repo = if paket == KENDI.0 { KENDI.1.to_string() } else {
            let Some(o) = self.oyunlar.iter().find(|o| o.paket == paket) else { return };
            o.repo.clone()
        };
        let Yayin::Var(v) = self.son(&repo) else { return };
        self.mesaj = None;
        if !sistem::izinli() {
            return self.izin_bekle(Some(paket.into()));
        }
        self.izin_bekle(None);
        self.kurulum = Some(Kurulum { paket: paket.into(), yuzde: Some(0) });
        sistem::kur(paket, &kurallar::apk_adresi(&repo, v));
    }

    /// İzin ekranındayken Android launcher'ı kapatabilir; hangi oyunun beklediği bu yüzden saklanır.
    fn izin_bekle(&mut self, paket: Option<String>) {
        match &paket {
            Some(p) => self.store.write("izin.txt", &format!("{} {p}", simdi())),
            None => self.store.remove("izin.txt"),
        }
        self.izin_isteyen = paket;
    }

    fn izin_sonrasi(&mut self) {
        let Some(s) = self.store.read("izin.txt") else { return };
        let bekleyen = s.split_once(' ')
            .filter(|(an, _)| an.parse().is_ok_and(|a: u64| simdi().saturating_sub(a) < YENILEME.as_secs()));
        match bekleyen {
            None => self.izin_bekle(None),
            Some((_, p)) => {
                if sistem::izinli() {
                    self.izin_bekle(None);
                    self.kur(p);
                } else {
                    self.izin_isteyen = Some(p.into());
                }
            }
        }
    }

    fn yap(&mut self, is: Is) {
        match is {
            Is::Kur(p) => self.kur(&p),
            Is::Ac(p) => sistem::ac(&p),
            Is::Kaldir(p) => sistem::kaldir(&p),
            Is::Vazgec => {
                sistem::vazgec();
                self.kurulum = None;
                self.kurulular();
            }
            Is::Denetle => self.denetle(true),
            Is::IzinVer => sistem::izin_iste(),
            Is::IzinVazgec => self.izin_bekle(None),
        }
    }

    fn olay(&mut self, o: Olay) {
        match o {
            Olay::Liste(s) => {
                if let Some((s, l)) = s.and_then(|s| kurallar::liste(&s).map(|l| (s, l))) {
                    self.oyunlar = l;
                    self.store.write("liste.json", &s);
                }
                self.bekleyen = self.oyunlar.iter().map(|o| o.repo.clone()).chain([KENDI.1.into()]).collect();
                for r in &self.bekleyen {
                    sistem::son_sor(r);
                }
            }
            Olay::Son(repo, v) => {
                if !self.bekleyen.remove(&repo) {
                    return;
                }
                match v {
                    Some(v) => {
                        self.ulasilan += 1;
                        self.son.insert(repo, kurallar::surum(&v).map_or(Yayin::Yok, Yayin::Var));
                    }
                    None => {
                        self.son.entry(repo).or_insert(Yayin::Ulasilamadi);
                    }
                }
                if self.bekleyen.is_empty() {
                    self.denetim_bitti();
                }
            }
            Olay::Kurulum(paket, adim) => {
                // Vazgeçilen kurulumdan geç gelenler sayılmaz
                if self.kurulum.as_ref().is_none_or(|k| k.paket != paket) {
                    return;
                }
                match adim.split_once(' ').unwrap_or((&adim, "")) {
                    ("iniyor", n) => self.kurulum = Some(Kurulum { paket, yuzde: Some(n.parse().unwrap_or(0)) }),
                    ("kuruluyor", _) => self.kurulum = Some(Kurulum { paket, yuzde: None }),
                    (son, kod) => {
                        self.kurulum = None;
                        self.kurulular();
                        let ad = self.oyunlar.iter().find(|o| o.paket == paket).map(|o| &o.ad[self.dil]);
                        self.mesaj = match (son, kod, ad) {
                            ("bitti", _, Some(ad)) => Some((format!("{ad} {}", self.m().hazir), false)),
                            ("bitti", ..) | (_, "vazgecildi", _) => None,
                            _ => Some((hata(self.dil, kod).into(), true)),
                        };
                    }
                }
            }
            Olay::Dondu => {
                self.kurulular();
                self.izin_sonrasi();
                if self.denendi.is_none_or(|t| t.elapsed() > YENILEME) {
                    self.denetle(false);
                }
            }
        }
    }

    fn back(&mut self) {
        match self.screen {
            Screen::Home => platform::leave(),
            Screen::Settings => self.git(Screen::Home),
            Screen::Languages => self.git(Screen::Settings),
        }
    }
    fn git(&mut self, s: Screen) {
        self.screen = s;
        (self.scroll, self.speed) = (0.0, 0.0);
        self.mesaj = None;
    }

    // ---- çizim yardımcıları ----

    fn p(&self) -> &'static Palette {
        if self.dark { &DARK } else { &LIGHT }
    }
    fn hit(&mut self, r: Rect) -> bool {
        let hit = self.tap.is_some_and(|p| r.has(p));
        if hit {
            self.tap = None;
        }
        hit
    }
    fn pressed(&self, r: Rect) -> bool {
        !self.dragging && self.down.is_some_and(|p| r.has(p)) && r.has(self.mouse)
    }
    #[allow(clippy::too_many_arguments)]
    fn label(&mut self, s: &str, x: f32, cy: f32, align: f32, size: f32, max: f32, c: Color) -> f32 {
        let i = self.dizgi.diz(&mut self.g.texts, s);
        self.g.text(|t| &t.langs[0].text[i], x, cy, align, size, max, c)
    }
    fn bol(&mut self, s: &str, size: f32, w: f32) -> Vec<String> {
        // Harfler tam boya yuvarlandığından ölçü de yuvarlanır
        self.dizgi.bol(&mut self.g.texts, s, size.round(), w)
    }
    /// Satırları alt alta yazar, bittiği y'yi döndürür.
    fn satirlar(&mut self, l: &[String], x: f32, mut y: f32, size: f32, w: f32, c: Color) -> f32 {
        for s in l {
            self.label(s, x, y + size * SATIR / 2.0, 0.0, size, w, c);
            y += size * SATIR;
        }
        y
    }

    fn button(&mut self, r: Rect, d: &Dugme, u: f32) {
        let p = self.p();
        let basili = d.is.is_some() && self.pressed(r);
        let (bg, fg) = match (d.ana, d.is.is_some()) {
            (_, false) => (p.press, p.faint),
            (true, _) => (p.accent, p.on_accent),
            _ => (p.press, p.ink),
        };
        self.g.rect(r, 12.0 * u, bg);
        if basili {
            self.g.rect(r, 12.0 * u, [0.0, 0.0, 0.0, 0.15]);
        }
        let c = r.center();
        self.label(d.yazi, c.0, c.1, 0.5, 17.0 * u, r.w - 16.0 * u, fg);
        if let Some(is) = &d.is {
            if self.hit(r) {
                self.yap(is.clone());
            }
        }
    }

    fn icon(&mut self, icon: Icon, c: (f32, f32), u: f32, color: Color) {
        let at = |x: f32, y: f32| (c.0 + x * u, c.1 + y * u);
        let w = 2.0 * u;
        let g = &mut self.g;
        let mut path = |pts: &[(f32, f32)]| {
            for s in pts.windows(2) {
                g.line(at(s[0].0, s[0].1), at(s[1].0, s[1].1), w, color);
            }
        };
        match icon {
            Icon::Back => {
                path(&[(0.0, -7.0), (-7.0, 0.0), (0.0, 7.0)]);
                path(&[(-7.0, 0.0), (8.0, 0.0)]);
            }
            Icon::Gear => {
                for i in 0..8 {
                    let (s, k) = (i as f32 * std::f32::consts::FRAC_PI_4).sin_cos();
                    path(&[(6.5 * k, 6.5 * s), (9.0 * k, 9.0 * s)]);
                }
                let ring = |r: f32| Rect::new(c.0 - r * u, c.1 - r * u, 2.0 * r * u, 2.0 * r * u);
                self.g.frame(ring(7.0), 7.0 * u, w, color);
                self.g.frame(ring(3.4), 3.4 * u, w, color);
            }
            Icon::Refresh => {
                let yay: Vec<_> = (0..=20).map(|i| {
                    let (s, k) = (-0.7 - i as f32 * 0.255).sin_cos();
                    (8.0 * k, 8.0 * s)
                }).collect();
                path(&yay);
                path(&[(7.6, -9.6), (6.6, -4.6), (1.6, -5.4)]);
            }
        }
    }

    fn icon_button(&mut self, icon: Icon, r: Rect, u: f32, color: Color) -> bool {
        if self.pressed(r) {
            self.g.rect(r, 24.0 * u, self.p().press);
        }
        self.icon(icon, r.center(), 1.1 * u, color);
        self.hit(r)
    }

    fn oyun_ikonu(&mut self, l: &[Sekil], r: Rect) {
        let k = r.w / 64.0;
        for s in l {
            if !s.yol.is_empty() {
                for n in s.yol.windows(2) {
                    let at = |p: (f32, f32)| (r.x + p.0 * k, r.y + p.1 * k);
                    self.g.line(at(n[0]), at(n[1]), s.cizgi * k, s.renk);
                }
                continue;
            }
            let q = Rect::new(r.x + s.x * k, r.y + s.y * k, s.w * k, s.h * k);
            if s.cizgi > 0.0 {
                self.g.frame(q, s.r * k, s.cizgi * k, s.renk);
            } else {
                self.g.rect(q, s.r * k, s.renk);
            }
        }
    }

    // ---- ekranlar ----

    /// Kurulum sürerken başka iş başlatılamaz.
    fn dugme(&self, yazi: &'static str, ana: bool, is: Is) -> Dugme {
        Dugme { yazi, ana, is: self.kurulum.is_none().then_some(is) }
    }

    /// Kurulum ya da izin beklemesi varsa kutunun alt kısmı ona ayrılır.
    fn surec(&self, k: &mut Kutu, paket: &str) -> bool {
        let m = self.m();
        if let Some(x) = self.kurulum.as_ref().filter(|x| x.paket == paket) {
            k.ilerleme = Some(x.yuzde);
            k.dugmeler = vec![Dugme { yazi: m.vazgec, ana: false, is: Some(Is::Vazgec) }];
        } else if self.izin_isteyen.as_deref() == Some(paket) {
            k.not = m.izin;
            k.dugmeler = vec![self.dugme(m.vazgec, false, Is::IzinVazgec), self.dugme(m.izin_ver, true, Is::IzinVer)];
        } else {
            return false;
        }
        true
    }

    fn oyun_kutusu(&self, o: &Oyun) -> Kutu {
        let (m, p) = (self.m(), || o.paket.clone());
        let (kurulu, son) = (self.kurulu.get(&o.paket), self.son(&o.repo));
        let durum = kurallar::durum(kurulu, son);
        let mut surum = match (kurulu, son) {
            (Some(k), _) => format!("{} {}", m.surum, k.surum),
            (None, Yayin::Var(v)) => format!("{} {}", m.surum, kurallar::yazi(v)),
            _ => String::new(),
        };
        if let (Durum::Guncelle, Yayin::Var(v)) = (durum, son) {
            surum += &format!(" · {} {}", m.yeni, kurallar::yazi(v));
        }
        let mut k = Kutu {
            ikon: o.ikon.clone(), baslik: o.ad[self.dil].clone(), aciklama: o.aciklama[self.dil].clone(),
            surum, not: "", ilerleme: None, dugmeler: vec![],
        };
        if self.surec(&mut k, &o.paket) {
            return k;
        }
        let kapali = |yazi| Dugme { yazi, ana: false, is: None };
        k.dugmeler = match durum {
            Durum::Ac => vec![self.dugme(m.oyna, true, Is::Ac(p()))],
            Durum::Guncelle => vec![
                self.dugme(m.oyna, false, Is::Ac(p())), self.dugme(m.guncelle, true, Is::Kur(p())),
            ],
            Durum::Yukle => vec![self.dugme(m.yukle, true, Is::Kur(p()))],
            Durum::Yabanci => {
                k.not = m.yabanci;
                vec![self.dugme(m.oyna, false, Is::Ac(p())), self.dugme(m.kaldir, true, Is::Kaldir(p()))]
            }
            Durum::Baglanti => vec![self.dugme(m.tekrar, false, Is::Denetle)],
            Durum::Soruluyor => vec![kapali(m.soruluyor)],
            Durum::Yakinda => vec![kapali(m.yakinda)],
        };
        k
    }

    fn kendi_kutusu(&self) -> Option<Kutu> {
        let m = self.m();
        if !kurallar::yeni_var(SURUM, self.son(KENDI.1)) {
            return None;
        }
        let mut k = Kutu {
            ikon: vec![], baslik: m.kendi.into(), aciklama: m.kendi_not.into(), surum: String::new(),
            not: "", ilerleme: None, dugmeler: vec![self.dugme(m.guncelle, true, Is::Kur(KENDI.0.into()))],
        };
        self.surec(&mut k, KENDI.0);
        Some(k)
    }

    /// Kutuyu çizer, yüksekliğini döndürür.
    fn kutu(&mut self, x: f32, y: f32, w: f32, k: &Kutu, u: f32) -> f32 {
        let p = self.p();
        let (pad, satir) = (16.0 * u, SATIR * u);
        let ic = w - 2.0 * pad;
        let ikon = if k.ikon.is_empty() { 0.0 } else { 80.0 * u };
        let aciklama = self.bol(&k.aciklama, 15.0 * u, ic - ikon);
        let not = self.bol(k.not, 15.0 * u, ic);
        let yazi_h = 26.0 * u + aciklama.len() as f32 * 15.0 * satir + if k.surum.is_empty() { 0.0 } else { 20.0 * u };
        let ust = yazi_h.max(if ikon > 0.0 { 64.0 * u } else { 0.0 });
        let not_h = if not.is_empty() { 0.0 } else { 12.0 * u + not.len() as f32 * 15.0 * satir };
        let ilerleme_h = if k.ilerleme.is_some() { 48.0 * u } else { 0.0 };
        let h = pad + ust + not_h + ilerleme_h + 16.0 * u + 48.0 * u + pad;

        let r = Rect::new(x, y, w, h);
        if ikon > 0.0 {
            self.g.rect(r, 14.0 * u, p.card);
            self.oyun_ikonu(&k.ikon, Rect::new(x + pad, y + pad + (ust - 64.0 * u) / 2.0, 64.0 * u, 64.0 * u));
        } else {
            self.g.rect(r, 14.0 * u, p.info);
        }
        let tx = x + pad + ikon;
        let soluk = if ikon > 0.0 { p.soft } else { p.ink };
        let mut ty = y + pad + (ust - yazi_h) / 2.0;
        self.label(&k.baslik, tx, ty + 12.0 * u, 0.0, 19.0 * u, ic - ikon, p.ink);
        ty = self.satirlar(&aciklama, tx, ty + 26.0 * u, 15.0 * u, ic - ikon, soluk);
        self.label(&k.surum, tx, ty + 11.0 * u, 0.0, 13.0 * u, ic - ikon, soluk);

        let mut y = y + pad + ust;
        if !not.is_empty() {
            y = self.satirlar(&not, x + pad, y + 12.0 * u, 15.0 * u, ic, p.soft);
        }
        if let Some(yuzde) = k.ilerleme {
            let m = self.m();
            let cy = y + 26.0 * u;
            self.label(if yuzde.is_some() { m.iniyor } else { m.kuruluyor }, x + pad, cy, 0.0, 15.0 * u, ic * 0.7, soluk);
            if let Some(n) = yuzde {
                let s = if self.dil == 0 { format!("%{n}") } else { format!("{n}%") };
                self.label(&s, x + pad + ic, cy, 1.0, 15.0 * u, ic * 0.3, soluk);
            }
            let bar = Rect::new(x + pad, y + 42.0 * u, ic, 6.0 * u);
            self.g.rect(bar, 3.0 * u, p.press);
            let dolu = ic * yuzde.unwrap_or(100) as f32 / 100.0;
            if dolu >= 1.0 {
                self.g.rect(Rect { w: dolu.max(6.0 * u), ..bar }, 3.0 * u, p.accent);
            }
            y += 48.0 * u;
        }
        y += 16.0 * u;
        let (n, ara) = (k.dugmeler.len() as f32, 10.0 * u);
        let bw = (ic - ara * (n - 1.0)) / n;
        for (i, d) in k.dugmeler.iter().enumerate() {
            self.button(Rect::new(x + pad + i as f32 * (bw + ara), y, bw, 48.0 * u), d, u);
        }
        h
    }

    /// Bittiği y'yi döndürür.
    fn home(&mut self, a: Rect, u: f32) -> f32 {
        let (p, m) = (self.p(), self.m());
        let cy = a.y + 24.0 * u;
        let w = self.label("renstek ", a.x, cy, 0.0, 26.0 * u, a.w, p.ink);
        self.label(m.oyunlar, a.x + w, cy, 0.0, 26.0 * u, a.w - w - 92.0 * u, p.accent);
        // Dişli bütün Renstek oyunlarında bu köşede, bu boyda ve bu renkte
        let gear = Rect::new(a.x + a.w - 40.0 * u, a.y, 48.0 * u, 48.0 * u);
        if self.icon_button(Icon::Gear, gear, u, p.soft) {
            self.git(Screen::Settings);
            return a.y;
        }
        let bos = !self.denetleniyor && self.kurulum.is_none();
        let yenile = Rect { x: gear.x - gear.w, ..gear };
        if self.icon_button(Icon::Refresh, yenile, u, if bos { p.soft } else { p.faint }) && bos {
            self.denetle(true);
        }
        let mut y = a.y + 60.0 * u;
        if let Some((s, kotu)) = self.mesaj.clone() {
            let l = self.bol(&s, 15.0 * u, a.w - 32.0 * u);
            let h = l.len() as f32 * 15.0 * SATIR * u + 24.0 * u;
            self.g.rect(Rect::new(a.x, y, a.w, h), 14.0 * u, if kotu { p.bad_bg } else { p.info });
            self.satirlar(&l, a.x + 16.0 * u, y + 12.0 * u, 15.0 * u, a.w - 32.0 * u, if kotu { p.bad } else { p.ink });
            y += h + 12.0 * u;
        }
        // Kutular çizimden önce hazırlanır: basılan düğme durumu değiştirebilir
        let oyunlar: Vec<Kutu> = self.oyunlar.iter().map(|o| self.oyun_kutusu(o)).collect();
        for k in self.kendi_kutusu().into_iter().chain(oyunlar) {
            y += self.kutu(a.x, y, a.w, &k, u) + 12.0 * u;
        }
        self.label(&format!("Renstek Game Launcher {SURUM}"), a.x + a.w / 2.0, y + 18.0 * u, 0.5, 13.0 * u, a.w, p.soft);
        y + 36.0 * u
    }

    /// Geri düğmesi ve başlık; içeriğin başladığı y'yi döndürür.
    fn header(&mut self, a: Rect, title: &str, u: f32) -> f32 {
        let p = self.p();
        let r = Rect::new(a.x - 8.0 * u, a.y, 48.0 * u, 48.0 * u);
        if self.pressed(r) {
            self.g.rect(r, 24.0 * u, p.press);
        }
        self.icon(Icon::Back, r.center(), u, p.ink);
        self.label(title, a.x + a.w / 2.0, r.center().1, 0.5, 20.0 * u, a.w - 150.0 * u, p.ink);
        if self.hit(r) {
            self.back();
        }
        a.y + 56.0 * u
    }

    fn settings(&mut self, a: Rect, u: f32) -> f32 {
        let (p, m) = (self.p(), self.m());
        let mut y = self.header(a, m.ayarlar, u) + 12.0 * u;
        if self.screen != Screen::Settings {
            return y;
        }
        self.label(m.tema, a.x + 4.0 * u, y + 10.0 * u, 0.0, 15.0 * u, a.w, p.soft);
        y += 28.0 * u;
        let bar = Rect::new(a.x, y, a.w, 52.0 * u);
        self.g.rect(bar, 14.0 * u, p.card);
        let w = a.w / 3.0;
        for i in 0..3 {
            let r = Rect::new(a.x + i as f32 * w, y, w, bar.h).inset(4.0 * u);
            let on = self.theme == i;
            if on || self.pressed(r) {
                self.g.rect(r, 10.0 * u, if on { p.accent } else { p.press });
            }
            let (cx, cy) = r.center();
            let col = if on { p.on_accent } else { p.ink };
            self.label(m.temalar[i], cx, cy, 0.5, 15.0 * u, r.w - 10.0 * u, col);
            if self.hit(r) {
                self.theme = i;
                self.save_settings();
            }
        }
        y += 80.0 * u;
        self.label(m.dil, a.x + 4.0 * u, y + 10.0 * u, 0.0, 15.0 * u, a.w, p.soft);
        y += 28.0 * u;
        let r = Rect::new(a.x, y, a.w, 56.0 * u);
        self.g.rect(r, 14.0 * u, if self.pressed(r) { p.press } else { p.card });
        let cy = r.center().1;
        self.label(DIL_ADI[self.dil], r.x + 18.0 * u, cy, 0.0, 17.0 * u, a.w * 0.55, p.ink);
        if self.dil_secimi.is_none() {
            self.label(m.oto, r.x + r.w - 18.0 * u, cy, 1.0, 14.0 * u, a.w * 0.35, p.soft);
        }
        if self.hit(r) {
            self.git(Screen::Languages);
        }
        y + r.h
    }

    fn languages(&mut self, a: Rect, u: f32) -> f32 {
        let (p, m) = (self.p(), self.m());
        let top = self.header(a, m.dil, u);
        if self.screen != Screen::Languages {
            return top;
        }
        let (row, w) = (52.0 * u, a.w / 2.0);
        for i in 0..=DIL_ADI.len() {
            // 0: otomatik (tam satır)
            let (r, yazi) = if i == 0 {
                (Rect::new(a.x, top, a.w, row), m.oto)
            } else {
                let k = i - 1;
                (Rect::new(a.x + (k % 2) as f32 * w, top + (1 + k / 2) as f32 * row, w, row), DIL_ADI[k])
            };
            let r = r.inset(3.0 * u);
            let on = self.dil_secimi == i.checked_sub(1);
            self.g.rect(r, 10.0 * u, if on { p.accent } else if self.pressed(r) { p.press } else { p.card });
            let (cx, cy) = r.center();
            self.label(yazi, cx, cy, 0.5, 16.0 * u, r.w - 16.0 * u, if on { p.on_accent } else { p.ink });
            if self.hit(r) {
                self.dil_secimi = i.checked_sub(1);
                self.save_settings();
                self.git(Screen::Settings);
            }
        }
        top + (1 + DIL_ADI.len().div_ceil(2)) as f32 * row
    }

    fn frame(&mut self) {
        let (w, h) = window::screen_size();
        let p = self.p();
        self.g.begin(p.bg);
        let [il, it, ir, ib] = platform::insets();
        let full = Rect::new(il, it, (w - il - ir).max(1.0), (h - it - ib).max(1.0));
        let dp = platform::scale();
        let u = olcek(full.w, full.h, dp);
        let alan = |en: f32| {
            let cw = (full.w - 32.0 * u).min(en * u);
            Rect::new(full.x + (full.w - cw) / 2.0, full.y + 12.0 * u - self.scroll, cw, full.h)
        };
        let (ana, ayar, dil) = (alan(if full.w > full.h * 1.1 { 520.0 } else { 380.0 }), alan(420.0), alan(520.0));
        // Durum çubuğunun altına kayan düğmelere dokunulmasın
        self.tap = self.tap.filter(|t| t.1 >= it);
        let bas = self.scroll;
        let son = match self.screen {
            Screen::Home => self.home(ana, u),
            Screen::Settings => self.settings(ayar, u),
            Screen::Languages => self.languages(dil, u),
        };
        self.max_scroll = (son + bas + 12.0 * u - (full.y + full.h)).max(0.0);
        if self.scroll > self.max_scroll {
            self.scroll = self.max_scroll;
            window::schedule_update();
        }
        self.g.rect(Rect::new(0.0, 0.0, w, it), 0.0, p.bg);
        self.tap = None;
        self.g.end();
    }

    fn kaydir(&mut self, d: f32) {
        self.scroll = (self.scroll + d).clamp(0.0, self.max_scroll);
    }

    fn touched(&mut self) {
        self.active = true;
        window::schedule_update();
    }
}

/// Satır aralığı (yazı boyunun katı)
const SATIR: f32 = 1.42;

/// Sudoku ile aynı: tasarım 360x540 dp (yatayda 600x320), büyük ekranda en çok 1.5 kat büyür
fn olcek(w: f32, h: f32, dp: f32) -> f32 {
    let sigan = if w > h * 1.1 { (w / 600.0).min(h / 320.0) } else { (w / 360.0).min(h / 540.0) };
    sigan.min(dp * 1.5)
}

impl EventHandler for App {
    fn update(&mut self) {
        for o in sistem::olaylar() {
            self.olay(o);
            window::schedule_update();
        }
        if !self.active {
            // miniquad yüzey yokken boşuna dönebiliyor; arka planda pil harcatma
            std::thread::sleep(Duration::from_millis(50));
        }
        if self.down.is_none() && self.speed.abs() > 0.5 {
            self.kaydir(-self.speed);
            self.speed *= 0.94;
            window::schedule_update();
        }
    }

    fn draw(&mut self) {
        let had_tap = self.tap.is_some();
        self.frame();
        // Dokunma durumu değiştirdiyse yeni halini hemen göster
        if had_tap {
            window::schedule_update();
        }
    }

    fn resize_event(&mut self, _: f32, _: f32) {
        window::schedule_update();
    }

    fn mouse_button_down_event(&mut self, b: MouseButton, x: f32, y: f32) {
        if b == MouseButton::Left {
            self.mouse = (x, y);
            self.down = Some((x, y));
            self.dragging = false;
            self.speed = 0.0;
            self.touched();
        }
    }
    fn mouse_button_up_event(&mut self, b: MouseButton, x: f32, y: f32) {
        if b != MouseButton::Left {
            return;
        }
        self.mouse = (x, y);
        if let Some(d) = self.down.take() {
            if !self.dragging {
                // Basılan yer sayılır; parmak kalkarken biraz kayabilir
                self.tap = Some(d);
            }
        }
        self.touched();
    }
    fn mouse_motion_event(&mut self, x: f32, y: f32) {
        let dy = y - self.mouse.1;
        self.mouse = (x, y);
        let Some(d) = self.down else { return };
        let limit = 10.0 * platform::scale();
        if (x - d.0).abs() > limit || (y - d.1).abs() > limit {
            self.dragging = true;
        }
        if self.dragging {
            self.kaydir(-dy);
            self.speed = self.speed * 0.5 + dy * 0.5;
        }
        self.touched();
    }
    fn touch_event(&mut self, phase: TouchPhase, _id: u64, x: f32, y: f32) {
        match phase {
            TouchPhase::Started => self.mouse_button_down_event(MouseButton::Left, x, y),
            TouchPhase::Moved => self.mouse_motion_event(x, y),
            TouchPhase::Ended => self.mouse_button_up_event(MouseButton::Left, x, y),
            // Sistem hareketi (geri kaydırma gibi) dokunma sayılmasın
            TouchPhase::Cancelled => {
                self.down = None;
                self.touched();
            }
        }
    }
    fn mouse_wheel_event(&mut self, _: f32, y: f32) {
        self.kaydir(-y.signum() * 60.0 * platform::scale());
        self.touched();
    }

    fn key_down_event(&mut self, k: KeyCode, _: KeyMods, repeat: bool) {
        self.touched();
        match k {
            KeyCode::Escape | KeyCode::Back if !repeat => self.back(),
            KeyCode::PageUp | KeyCode::Up => self.mouse_wheel_event(0.0, 1.0),
            KeyCode::PageDown | KeyCode::Down => self.mouse_wheel_event(0.0, -1.0),
            _ => {}
        }
    }

    fn window_minimized_event(&mut self) {
        self.active = false;
        self.down = None;
    }
    fn window_restored_event(&mut self) {
        self.refresh_system();
        self.touched();
    }
}
