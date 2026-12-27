//! Ekranlar ve dokunma. Çizim düzeni ve renkler renstek-sudoku ile aynıdır.
use crate::kaydirma::Kaydirma;
use crate::kurallar::{self, Durum, Kurulu, Oyun, Sekil, Yayin};
use crate::metin::{hata, Dizgi, Metin, DIL_ADI, METIN};
use crate::sistem::{self, Olay};
use cekirdek::gfx::{rgb, Color, Gfx, Rect};
use cekirdek::miniquad::{window, EventHandler, KeyCode, KeyMods, MouseButton, TextureId, TouchPhase};
use cekirdek::platform::{self, Haptic};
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
    /// Bir oyunun ayrıntıları
    Detail,
    /// Tam ekran görüntü
    Shot,
}

#[derive(Clone, Copy)]
enum Icon {
    Back,
    Gear,
    Refresh,
    /// Kutuya dokununca ayrıntı açılır
    More,
}

#[derive(Clone)]
enum Is {
    Kur(String),
    /// Güncellemesi olan her şey, sırayla
    Tumu,
    Ac(String),
    Kaldir(String),
    Vazgec,
    Denetle,
    IzinVer,
    IzinVazgec,
}

enum Resim {
    Bekliyor,
    Yok,
    Hazir(TextureId, f32, f32),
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
    /// Dokununca ayrıntısı açılacak paket
    ayrinti: Option<String>,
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
    /// "Tümünü güncelle" ile bekleyenler ve baştaki sayıları (0: toplu güncelleme yok)
    sira: Vec<String>,
    toplam: usize,
    toplu_hata: Option<String>,
    izin_isteyen: Option<String>,
    mesaj: Option<(String, bool)>,
    theme: usize,
    dil_secimi: Option<usize>,
    dil: usize,
    /// Titreşim baştan açıktır, ayarlardan kapatılır
    titresim: bool,
    /// Kare bitince titreşecek
    titre: bool,
    dark: bool,
    active: bool,
    // dokunma
    mouse: (f32, f32),
    down: Option<(f32, f32)>,
    dragging: bool,
    tap: Option<(f32, f32)>,
    /// Son dokunma olayının anı; farede yok
    dokunma: Option<f64>,
    /// Kayan listeyi durduran dokunuş düğmeye basmaz
    durduran: bool,
    yatay: bool,
    dikey: Kaydirma,
    /// Görüntü şeridi ya da tam ekran görüntü sayfaları
    yan: Kaydirma,
    /// Dönünce liste bıraktığın yerde kalsın
    ana_konum: f32,
    serit: Option<Rect>,
    serit_konum: f32,
    sayfa_eni: f32,
    ilk_sayfa: usize,
    baslangic: Instant,
    onceki_kare: Option<f64>,
    canli: bool,
    basildi: f64,
    /// Ayrıntısı açık oyunun paketi
    secili: String,
    resimler: HashMap<String, Resim>,
    /// Hazırlanmış simgeler: hangisi, kaç piksel, rengi ve zemini
    simgeler: HashMap<(usize, u16, [u32; 3], [u32; 3]), TextureId>,
}

/// Dişli, yenile, geri: renstek-app-launcher'daki çizimler, 256x256, piksel başına bir bit
const SIMGELER: &[u8; 3 * 8192] = include_bytes!("../assets/simgeler.bin");

/// Simgeyi istenen boya indirir; resimler saydam olmadığından zemin de boyanır
fn simge(hangi: usize, px: usize, renk: [f32; 3], zemin: [f32; 3]) -> Vec<u8> {
    let bit = &SIMGELER[hangi * 8192..][..8192];
    let mut out = Vec::with_capacity(px * px * 4);
    for i in 0..px * px {
        let ara = |k: usize| k * 256 / px..((k + 1) * 256 / px).max(k * 256 / px + 1);
        let (mut dolu, mut hepsi) = (0u32, 0u32);
        for y in ara(i / px) {
            for x in ara(i % px) {
                dolu += (bit[y * 32 + x / 8] >> (7 - x % 8) & 1) as u32;
                hepsi += 1;
            }
        }
        let a = dolu as f32 / hepsi as f32;
        out.extend((0..3).map(|c| ((zemin[c] + (renk[c] - zemin[c]) * a) * 255.0).round() as u8));
        out.push(255);
    }
    out
}

#[test]
fn icons_fit_every_size() {
    for px in [20, 26, 52, 117, 300] {
        for i in 0..3 {
            let v = simge(i, px, [1.0; 3], [0.0; 3]);
            assert_eq!(v.len(), px * px * 4);
            // Köşe boş, içinde dolu yer var
            assert_eq!(v[0], 0);
            assert!(v.chunks(4).any(|p| p[0] == 255));
        }
    }
}

fn simdi() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_secs())
}

impl App {
    pub fn new() -> Self {
        let g = Gfx::new(Texts::load(include_bytes!("../assets/yazi.bin")));
        let dizgi = Dizgi::new(&g.texts);
        let store = Store::open("launcher");
        let (mut theme, mut dil_secimi, mut titresim) = (0, None, true);
        for l in store.read("ayarlar.txt").unwrap_or_default().lines() {
            match l.split_once('=') {
                Some(("tema", v)) => theme = v.parse().ok().filter(|&t| t < 3).unwrap_or(0),
                Some(("titresim", v)) => titresim = v != "0",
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
            elle: false, ulasilan: 0, denendi: None, kurulum: None, sira: vec![], toplam: 0, toplu_hata: None, izin_isteyen: None, mesaj: None,
            theme, dil_secimi, dil: 1, titresim, titre: false, dark: false, active: true, mouse: (0.0, 0.0), down: None,
            dragging: false, tap: None, dokunma: None, durduran: false, yatay: false,
            dikey: Kaydirma::default(), yan: Kaydirma::default(), ana_konum: 0.0, serit: None, serit_konum: 0.0, sayfa_eni: 0.0,
            ilk_sayfa: 0, baslangic: Instant::now(), onceki_kare: None, canli: false, basildi: 0.0,
            secili: String::new(), resimler: HashMap::new(), simgeler: HashMap::new(),
        };
        sistem::hazir();
        sistem::bekletme();
        #[cfg(not(target_os = "android"))]
        match std::env::var("LAUNCHER_EKRAN").as_deref() {
            Ok("ayarlar") => app.screen = Screen::Settings,
            Ok("dil") => app.screen = Screen::Languages,
            Ok("ayrinti") => app.ayrinti(app.oyunlar[0].paket.clone()),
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
        self.store.write("ayarlar.txt", &format!("tema={}\ndil={dil}\ntitresim={}\n", self.theme, self.titresim as u8));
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
        !self.guncellenecek().is_empty()
    }

    /// Launcher en sonda: kendini güncelleyince kapanır.
    fn guncellenecek(&self) -> Vec<String> {
        let kendi = kurallar::yeni_var(SURUM, self.son(KENDI.1)).then(|| KENDI.0.to_string());
        self.oyunlar.iter()
            .filter(|o| kurallar::durum(self.kurulu.get(&o.paket), self.son(&o.repo)) == Durum::Guncelle)
            .map(|o| o.paket.clone()).chain(kendi).collect()
    }

    fn ad(&self, paket: &str) -> String {
        self.oyunlar.iter().find(|o| o.paket == paket)
            .map_or_else(|| "Renstek Game Launcher".into(), |o| o.ad[self.dil].clone())
    }

    fn toplu(&mut self, paketler: Vec<String>) {
        self.toplam = paketler.len();
        self.sira = paketler;
        self.toplu_hata = None;
        self.siradaki();
    }

    fn siradaki(&mut self) {
        while self.kurulum.is_none() && self.izin_isteyen.is_none() && !self.sira.is_empty() {
            let p = self.sira.remove(0);
            self.kur(&p);
        }
        if self.kurulum.is_none() && self.izin_isteyen.is_none() {
            self.toplam = 0;
        }
    }

    fn topluyu_birak(&mut self) {
        self.sira.clear();
        self.toplam = 0;
    }

    /// Toplu güncellemede biri bitti; bir oyunun hatası ötekileri durdurmaz.
    fn toplu_adim(&mut self, paket: &str, son: &str, kod: &str) {
        if son != "bitti" && kod != "vazgecildi" {
            let h = format!("{}: {}", self.ad(paket), hata(self.dil, kod));
            self.toplu_hata.get_or_insert(h);
            if matches!(kod, "baglanti" | "yer") {
                self.sira.clear();
            }
        }
        self.siradaki();
        if self.toplam == 0 {
            self.mesaj = match self.toplu_hata.take() {
                Some(h) => Some((h, true)),
                None => (!self.yeni_var()).then(|| (self.m().guncel.into(), false)),
            };
        }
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
            Some(p) => self.store.write("izin.txt", &format!("{} {p} {}", simdi(), self.sira.join(" "))),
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
            Some((_, l)) => {
                let mut l = l.split_whitespace().map(String::from);
                let Some(p) = l.next() else { return self.izin_bekle(None) };
                self.sira = l.collect();
                if !self.sira.is_empty() {
                    self.toplam = self.toplam.max(self.sira.len() + 1);
                }
                if sistem::izinli() {
                    self.izin_bekle(None);
                    self.kur(&p);
                } else {
                    self.izin_isteyen = Some(p);
                }
            }
        }
    }

    fn yap(&mut self, is: Is) {
        match is {
            Is::Kur(p) => self.kur(&p),
            Is::Tumu => self.toplu(self.guncellenecek()),
            Is::Ac(p) => sistem::ac(&p),
            Is::Kaldir(p) => sistem::kaldir(&p),
            Is::Vazgec => {
                sistem::vazgec();
                self.kurulum = None;
                self.topluyu_birak();
                self.kurulular();
            }
            Is::Denetle => self.denetle(true),
            Is::IzinVer => sistem::izin_iste(),
            Is::IzinVazgec => {
                self.topluyu_birak();
                self.izin_bekle(None);
            }
        }
    }

    fn olay(&mut self, o: Olay) {
        match o {
            Olay::Liste(s) => {
                if let Some((s, l)) = s.and_then(|s| kurallar::liste(&s).map(|l| (s, l))) {
                    self.oyunlar = l;
                    self.store.write("liste.json", &s);
                }
                // Açılamayan görseller "Tekrar dene" ile yeniden istenir
                if matches!(self.screen, Screen::Detail | Screen::Shot) {
                    self.resimleri_iste();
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
                        if self.toplam > 0 {
                            return self.toplu_adim(&paket, son, kod);
                        }
                        let ad = self.oyunlar.iter().find(|o| o.paket == paket).map(|o| &o.ad[self.dil]);
                        self.mesaj = match (son, kod, ad) {
                            ("bitti", _, Some(ad)) => Some((format!("{ad} {}", self.m().hazir), false)),
                            ("bitti", ..) | (_, "vazgecildi", _) => None,
                            _ => Some((hata(self.dil, kod).into(), true)),
                        };
                    }
                }
            }
            Olay::Resim(adres, r) => {
                // Ayrıntı ekranından çıkıldıysa gelen resim yer kaplamasın
                if !self.resimler.contains_key(&adres) {
                    return;
                }
                let yeni = match r {
                    Some((w, h, px)) => Resim::Hazir(self.g.load_image(w, h, &px), w as f32, h as f32),
                    None => Resim::Yok,
                };
                if let Some(Resim::Hazir(id, ..)) = self.resimler.insert(adres, yeni) {
                    self.g.drop_image(id);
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
            Screen::Detail => {
                for (_, r) in self.resimler.drain() {
                    if let Resim::Hazir(id, ..) = r {
                        self.g.drop_image(id);
                    }
                }
                self.git(Screen::Home);
            }
            Screen::Shot => {
                self.git(Screen::Detail);
                (self.yan.konum, self.yan.azami) = (self.serit_konum, self.serit_konum);
            }
        }
    }

    fn git(&mut self, s: Screen) {
        if self.screen == Screen::Home {
            self.ana_konum = self.dikey.konum;
        }
        // Tam ekran görüntüden dönünce ayrıntı bıraktığın yerde kalır
        if self.screen != Screen::Shot && s != Screen::Shot {
            self.dikey = Kaydirma::default();
        }
        if s == Screen::Home {
            // Sınır ilk çizimde yeniden hesaplanır
            (self.dikey.konum, self.dikey.azami) = (self.ana_konum, self.ana_konum);
        }
        self.yan = Kaydirma::default();
        self.serit = None;
        self.screen = s;
        self.mesaj = None;
    }

    fn ayrinti(&mut self, paket: String) {
        self.git(Screen::Detail);
        self.secili = paket;
        self.resimleri_iste();
    }

    fn secili(&self) -> Option<&Oyun> {
        self.oyunlar.iter().find(|o| o.paket == self.secili)
    }

    fn resimleri_iste(&mut self) {
        for a in self.secili().map_or(vec![], |o| o.gorseller.clone()) {
            if !matches!(self.resimler.get(&a), Some(Resim::Bekliyor | Resim::Hazir(..))) {
                sistem::resim_sor(&a);
                self.resimler.insert(a, Resim::Bekliyor);
            }
        }
    }

    /// Bu görüntüyü tam ekran açar.
    fn goruntu(&mut self, i: usize) {
        self.serit_konum = self.yan.konum;
        self.git(Screen::Shot);
        let w = window::screen_size().0;
        self.sayfa_eni = w;
        self.yan.azami = w * i as f32;
        self.yan.konum = self.yan.azami;
    }

    fn saat(&self) -> f64 {
        self.baslangic.elapsed().as_secs_f64()
    }

    // ---- çizim yardımcıları ----

    fn p(&self) -> &'static Palette {
        if self.dark { &DARK } else { &LIGHT }
    }
    fn hit(&mut self, r: Rect) -> bool {
        let hit = self.tap.is_some_and(|p| r.has(p));
        if hit {
            self.tap = None;
            self.titre = true;
        }
        hit
    }
    fn pressed(&self, r: Rect) -> bool {
        !self.dragging && !self.durduran && self.down.is_some_and(|p| r.has(p)) && r.has(self.mouse)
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
        let hangi = match icon {
            Icon::Gear => 0,
            Icon::Refresh => 1,
            Icon::Back => 2,
            Icon::More => {
                let at = |x: f32, y: f32| (c.0 + x * u, c.1 + y * u);
                for (a, b) in [(at(-2.5, -5.0), at(2.5, 0.0)), (at(2.5, 0.0), at(-2.5, 5.0))] {
                    self.g.line(a, b, 2.0 * u, color);
                }
                return;
            }
        };
        let px = (if hangi == 2 { 24.0 } else { 26.0 } * u).round().clamp(8.0, 512.0) as u16;
        let r = Rect::new((c.0 - px as f32 / 2.0).round(), (c.1 - px as f32 / 2.0).round(), px as f32, px as f32);
        let p = self.p();
        let dugme = Rect::new(c.0 - 24.0 * u, c.1 - 24.0 * u, 48.0 * u, 48.0 * u);
        let zemin = if self.pressed(dugme) { p.press } else { p.bg };
        let uc = |c: Color| [c[0], c[1], c[2]];
        let key = (hangi, px, uc(color).map(f32::to_bits), uc(zemin).map(f32::to_bits));
        // Tema ya da ekran boyu değişince eskiler birikmesin
        if self.simgeler.len() > 24 {
            for (_, id) in self.simgeler.drain() {
                self.g.drop_image(id);
            }
        }
        let g = &mut self.g;
        let id = *self.simgeler.entry(key).or_insert_with(|| g.load_image(px, px, &simge(hangi, px as usize, uc(color), uc(zemin))));
        self.g.image(id, r, 0.0);
    }

    fn icon_button(&mut self, icon: Icon, r: Rect, u: f32, color: Color) -> bool {
        if self.pressed(r) {
            self.g.rect(r, 24.0 * u, self.p().press);
        }
        self.icon(icon, r.center(), u, color);
        self.hit(r)
    }

    fn oyun_ikonu(&mut self, l: &[Sekil], r: Rect) {
        // Ekranda olmayan ikonun yüzlerce parçası her karede yeniden çizilmesin
        if r.y > self.g.h || r.y + r.h < 0.0 {
            return;
        }
        let k = r.w / 64.0;
        for s in l {
            if !s.yazi.is_empty() {
                self.label(&s.yazi, r.x + s.x * k, r.y + s.y * k, 0.5, s.h * k, r.w, s.renk);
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
        } else if self.sira.iter().any(|s| s == paket) {
            k.dugmeler = vec![Dugme { yazi: m.sirada, ana: false, is: None }];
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
            surum, not: "", ilerleme: None, dugmeler: vec![], ayrinti: Some(p()),
        };
        if self.surec(&mut k, &o.paket) {
            return k;
        }
        let kapali = |yazi| Dugme { yazi, ana: false, is: None };
        // Başka bir oyun kurulurken de oynanabilir
        let oyna = |ana| Dugme { yazi: m.oyna, ana, is: Some(Is::Ac(p())) };
        k.dugmeler = match durum {
            Durum::Ac => vec![oyna(true)],
            Durum::Guncelle => vec![
                oyna(false), self.dugme(m.guncelle, true, Is::Kur(p())),
            ],
            Durum::Yukle => vec![self.dugme(m.yukle, true, Is::Kur(p()))],
            Durum::Yabanci => {
                k.not = m.yabanci;
                vec![oyna(false), self.dugme(m.kaldir, true, Is::Kaldir(p()))]
            }
            Durum::Baglanti => vec![self.dugme(m.tekrar, false, Is::Denetle)],
            Durum::Soruluyor => vec![kapali(m.soruluyor)],
            Durum::Yakinda => vec![kapali(m.yakinda)],
        };
        k
    }

    /// Birden çok güncelleme varsa ya da toplu güncelleme sürüyorsa
    fn toplu_kutu(&self) -> Option<Kutu> {
        let m = self.m();
        let mut k = Kutu {
            ikon: vec![], baslik: String::new(), aciklama: String::new(), surum: String::new(),
            not: "", ilerleme: None, dugmeler: vec![], ayrinti: None,
        };
        let suren = self.kurulum.as_ref().map(|x| &x.paket).or(self.izin_isteyen.as_ref());
        if let (Some(p), true) = (suren, self.toplam > 0) {
            k.baslik = format!("{} {}/{}", m.guncelleniyor, self.toplam - self.sira.len(), self.toplam);
            k.aciklama = self.ad(p);
            self.surec(&mut k, p);
            return Some(k);
        }
        let l = self.guncellenecek();
        if l.len() < 2 || suren.is_some() {
            return None;
        }
        k.baslik = format!("{} {}", l.len(), m.guncelleme_var);
        k.aciklama = l.iter().map(|p| self.ad(p)).collect::<Vec<_>>().join(", ");
        k.dugmeler = vec![self.dugme(m.tumunu, true, Is::Tumu)];
        Some(k)
    }

    fn kendi_kutusu(&self) -> Option<Kutu> {
        let m = self.m();
        if !kurallar::yeni_var(SURUM, self.son(KENDI.1)) {
            return None;
        }
        let mut k = Kutu {
            ikon: vec![], baslik: m.kendi.into(), aciklama: m.kendi_not.into(), surum: String::new(),
            not: "", ilerleme: None, dugmeler: vec![self.dugme(m.guncelle, true, Is::Kur(KENDI.0.into()))], ayrinti: None,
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
        if k.ayrinti.is_some() {
            self.icon(Icon::More, (x + w - pad - 3.0 * u, ty + 12.0 * u), u, p.faint);
        }
        self.label(&k.baslik, tx, ty + 12.0 * u, 0.0, 19.0 * u, ic - ikon - 16.0 * u, p.ink);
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
        // Düğmeler dışında kalan her yer
        if let Some(paket) = &k.ayrinti {
            if self.hit(r) {
                self.ayrinti(paket.clone());
            }
        }
        h
    }

    /// Yüksekliğini döndürür, mesaj yoksa 0.
    fn mesaj_kutusu(&mut self, a: Rect, y: f32, u: f32) -> f32 {
        let p = self.p();
        let Some((s, kotu)) = self.mesaj.clone() else { return 0.0 };
        let l = self.bol(&s, 15.0 * u, a.w - 32.0 * u);
        let h = l.len() as f32 * 15.0 * SATIR * u + 24.0 * u;
        self.g.rect(Rect::new(a.x, y, a.w, h), 14.0 * u, if kotu { p.bad_bg } else { p.info });
        self.satirlar(&l, a.x + 16.0 * u, y + 12.0 * u, 15.0 * u, a.w - 32.0 * u, if kotu { p.bad } else { p.ink });
        h + 12.0 * u
    }

    /// Bittiği y'yi döndürür.
    fn home(&mut self, a: Rect, u: f32) -> f32 {
        let (p, m) = (self.p(), self.m());
        let cy = a.y + 24.0 * u;
        let w = self.label("renstek ", a.x, cy, 0.0, 26.0 * u, a.w, p.ink);
        self.label(m.oyunlar, a.x + w, cy, 0.0, 26.0 * u, a.w - w - 92.0 * u, p.accent);
        // Dişli bütün Renstek oyunlarında bu köşede, bu boyda ve bu renkte
        let gear = Rect::new(a.x + a.w - 40.0 * u, a.y, 48.0 * u, 48.0 * u);
        if self.icon_button(Icon::Gear, gear, u, p.ink) {
            self.git(Screen::Settings);
            return a.y;
        }
        let bos = !self.denetleniyor && self.kurulum.is_none();
        let yenile = Rect { x: gear.x - gear.w, ..gear };
        if self.icon_button(Icon::Refresh, yenile, u, if bos { p.ink } else { p.faint }) && bos {
            self.denetle(true);
        }
        let mut y = a.y + 60.0 * u;
        y += self.mesaj_kutusu(a, y, u);
        // Kutular çizimden önce hazırlanır: basılan düğme durumu değiştirebilir
        let oyunlar: Vec<Kutu> = self.oyunlar.iter().map(|o| self.oyun_kutusu(o)).collect();
        for k in self.toplu_kutu().into_iter().chain(self.kendi_kutusu()).chain(oyunlar) {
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

    fn resim(&mut self, adres: &str, r: Rect, radius: f32, u: f32) {
        let p = self.p();
        match self.resimler.get(adres) {
            Some(&Resim::Hazir(id, ..)) => self.g.image(id, r, radius),
            Some(Resim::Yok) => {
                self.g.rect(r, radius, p.card);
                let c = r.center();
                self.label(self.m().resim_yok, c.0, c.1, 0.5, 13.0 * u, r.w - 16.0 * u, p.soft);
            }
            _ => self.g.rect(r, radius, p.card),
        }
    }

    /// En / boy; inmemiş görüntü telefon ekranı sayılır.
    fn oran(&self, adres: &str) -> f32 {
        match self.resimler.get(adres) {
            Some(Resim::Hazir(_, w, h)) => w / h,
            _ => 0.45,
        }
    }

    fn detail(&mut self, a: Rect, full: Rect, u: f32) -> f32 {
        let p = self.p();
        let mut y = self.header(a, "", u);
        let Some(o) = self.secili().filter(|_| self.screen == Screen::Detail) else {
            // Oyun listeden kalktıysa
            if self.screen == Screen::Detail {
                self.back();
            }
            return y;
        };
        let kutu = Kutu { ayrinti: None, ..self.oyun_kutusu(o) };
        let (gorseller, ozellikler) = (o.gorseller.clone(), o.ozellikler[self.dil].clone());
        y += self.mesaj_kutusu(a, y, u);
        y += self.kutu(a.x, y, a.w, &kutu, u) + 16.0 * u;

        if !gorseller.is_empty() {
            let (h, ara) = ((full.h * 0.62).min(360.0 * u), 10.0 * u);
            let en: Vec<f32> = gorseller.iter().map(|g| self.oran(g) * h).collect();
            self.yan.azami = (en.iter().sum::<f32>() + ara * (en.len() - 1) as f32 - a.w).max(0.0);
            self.yan.it(0.0);
            let mut x = a.x - self.yan.konum.round();
            for (i, g) in gorseller.iter().enumerate() {
                let r = Rect::new(x, y, en[i], h);
                if r.x < self.g.w && r.x + r.w > 0.0 && r.y < self.g.h && r.y + r.h > 0.0 {
                    self.resim(g, r, 14.0 * u, u);
                    self.g.frame(r, 14.0 * u, u.max(1.0), p.press);
                }
                if self.hit(r) {
                    if let Some(Resim::Yok) = self.resimler.get(g) {
                        self.resimleri_iste();
                    } else {
                        self.goruntu(i);
                        return y;
                    }
                }
                x += en[i] + ara;
            }
            self.serit = Some(Rect::new(0.0, y, self.g.w, h));
            y += h + 16.0 * u;
        }

        if !ozellikler.is_empty() {
            let (pad, ic) = (16.0 * u, a.w - 32.0 * u);
            let l: Vec<_> = ozellikler.into_iter().map(|(b, s)| (b, self.bol(&s, 15.0 * u, ic))).collect();
            let h: f32 = l.iter().map(|(_, s)| 38.0 * u + s.len() as f32 * 15.0 * SATIR * u).sum();
            self.g.rect(Rect::new(a.x, y, a.w, h + pad), 14.0 * u, p.card);
            for (baslik, s) in l {
                self.label(&baslik, a.x + pad, y + 26.0 * u, 0.0, 16.0 * u, ic, p.ink);
                y = self.satirlar(&s, a.x + pad, y + 38.0 * u, 15.0 * u, ic, p.soft);
            }
            y += pad;
        }
        y + 12.0 * u
    }

    fn shot(&mut self, full: Rect, u: f32) {
        let p = self.p();
        let Some(o) = self.secili() else { return self.back() };
        let gorseller = o.gorseller.clone();
        let (w, n) = (self.g.w, gorseller.len());
        // Ekran döndüyse aynı sayfada kal
        let azami = w * n.saturating_sub(1) as f32;
        if self.yan.azami != azami && !self.yan.kayiyor() && !self.dragging {
            let eski = if self.sayfa_eni > 0.0 { self.sayfa_eni } else { w };
            self.yan.konum *= w / eski;
        }
        self.yan.azami = azami;
        self.sayfa_eni = w;
        let (ust, alt) = (52.0 * u, 36.0 * u);
        let yer = Rect::new(full.x + 12.0 * u, full.y + ust, full.w - 24.0 * u, full.h - ust - alt);
        for (i, g) in gorseller.iter().enumerate() {
            let dx = (i as f32 * w - self.yan.konum).round();
            if dx.abs() >= w {
                continue;
            }
            let oran = self.oran(g);
            let h = yer.h.min(yer.w / oran);
            let r = Rect::new(yer.center().0 - h * oran / 2.0 + dx, yer.center().1 - h / 2.0, h * oran, h);
            self.resim(g, r, 14.0 * u, u);
            self.g.frame(r, 14.0 * u, u.max(1.0), p.press);
        }
        let simdiki = (self.yan.konum / w).round() as usize;
        for i in 0..n {
            let x = w / 2.0 + (i as f32 - (n - 1) as f32 / 2.0) * 16.0 * u;
            let r = Rect::new(x - 4.0 * u, full.y + full.h - alt / 2.0 - 4.0 * u, 8.0 * u, 8.0 * u);
            self.g.rect(r, 4.0 * u, if i == simdiki { p.accent } else { p.faint });
        }
        let r = Rect::new(full.x + 8.0 * u, full.y + 2.0 * u, 48.0 * u, 48.0 * u);
        if self.icon_button(Icon::Back, r, u, p.ink) {
            self.back();
        }
    }

    /// `alt`: ekranın içerik için alt sınırı
    fn settings(&mut self, a: Rect, alt: f32, u: f32) -> f32 {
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
        // Yatayda dil ile titreşim yan yana durur
        let wide = self.g.w > self.g.h * 1.1;
        let w = if wide { (a.w - 12.0 * u) / 2.0 } else { a.w };
        let r = Rect::new(a.x, y, w, 56.0 * u);
        self.g.rect(r, 14.0 * u, if self.pressed(r) { p.press } else { p.card });
        let cy = r.center().1;
        self.label(DIL_ADI[self.dil], r.x + 18.0 * u, cy, 0.0, 17.0 * u, w * 0.5, p.ink);
        if self.dil_secimi.is_none() {
            self.label(m.oto, r.x + r.w - 18.0 * u, cy, 1.0, 14.0 * u, w * 0.35, p.soft);
        }
        if self.hit(r) {
            self.git(Screen::Languages);
        }
        let r = if wide { Rect::new(a.x + a.w - w, y, w, r.h) } else { Rect::new(a.x, y + 68.0 * u, w, r.h) };
        self.g.rect(r, 14.0 * u, if self.pressed(r) { p.press } else { p.card });
        let cy = r.center().1;
        self.label(m.titresim, r.x + 18.0 * u, cy, 0.0, 17.0 * u, r.w - 100.0 * u, p.ink);
        // Aç-kapa düğmesi (44x26)
        let (cx, on) = (r.x + r.w - 40.0 * u, self.titresim);
        self.g.rect(Rect::new(cx - 22.0 * u, cy - 13.0 * u, 44.0 * u, 26.0 * u), 13.0 * u, if on { p.accent } else { p.faint });
        let x = cx + if on { 9.0 } else { -9.0 } * u;
        let top = Rect::new(x - 10.0 * u, cy - 10.0 * u, 20.0 * u, 20.0 * u);
        self.g.rect(top, 10.0 * u, if on { p.on_accent } else { p.card });
        if self.hit(r) {
            self.titresim = !on;
            self.save_settings();
        }
        // Marka yazısı altta durur, sığmazsa listenin sonuna iner
        let foot = (alt - 10.0 * u).max(r.y + r.h + 22.0 * u);
        self.label("renstek", a.x + a.w / 2.0, foot, 0.5, 15.0 * u, a.w, p.soft);
        foot + 10.0 * u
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
        // Tam piksel: yazılar ve kutular birlikte kayar
        let bas = self.dikey.konum.round();
        let alan = |en: f32| {
            let cw = (full.w - 32.0 * u).min(en * u);
            Rect::new(full.x + (full.w - cw) / 2.0, full.y + 12.0 * u - bas, cw, full.h)
        };
        let wide = full.w > full.h * 1.1;
        let (ana, ayar, dil) = (alan(if wide { 520.0 } else { 380.0 }), alan(if wide { 560.0 } else { 420.0 }), alan(520.0));
        // Durum çubuğunun altına kayan düğmelere dokunulmasın
        self.tap = self.tap.filter(|t| t.1 >= it);
        let ekran = self.screen;
        let son = match ekran {
            Screen::Home => self.home(ana, u),
            Screen::Settings => self.settings(ayar, full.y + full.h - 12.0 * u - bas, u),
            Screen::Languages => self.languages(dil, u),
            Screen::Detail => self.detail(ana, full, u),
            Screen::Shot => {
                self.shot(full, u);
                0.0
            }
        };
        if self.screen == ekran && ekran != Screen::Shot {
            self.dikey.azami = (son + bas + 12.0 * u - (full.y + full.h)).max(0.0);
            if self.dikey.konum > self.dikey.azami {
                self.dikey.konum = self.dikey.azami;
                window::schedule_update();
            }
        }
        self.g.rect(Rect::new(0.0, 0.0, w, it), 0.0, p.bg);
        self.tap = None;
        self.g.end();
        if std::mem::take(&mut self.titre) && self.titresim {
            platform::haptic(Haptic::Tap);
        }
    }

    /// O anda parmağın kaydırdığı
    fn kayan(&mut self) -> &mut Kaydirma {
        if self.yatay { &mut self.yan } else { &mut self.dikey }
    }

    fn sayfa_cevir(&mut self, yon: f32) {
        let w = self.g.w;
        let konum = ((self.yan.konum / w).round() + yon) * w;
        self.yan.sayfaya(konum);
        self.touched();
    }

    fn an(&self) -> f64 {
        self.dokunma.unwrap_or_else(|| self.saat())
    }

    fn birak(&mut self) {
        let (t, w, ilk) = (self.an(), self.g.w, self.ilk_sayfa);
        if self.screen == Screen::Shot {
            self.yan.sayfaya_birak(t, w, ilk);
        } else {
            self.kayan().birak(t);
        }
        self.dragging = false;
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
        let t = sistem::kare_ani();
        // Kayma yeni başladıysa ölçülecek önceki kare yoktur
        let dt = t.zip(self.onceki_kare).map_or(0.008, |(t, o)| (t - o).clamp(0.0, 0.05) as f32);
        self.onceki_kare = t;
        for k in [&mut self.dikey, &mut self.yan] {
            if k.kayiyor() {
                k.ilerle(dt);
            }
        }
        // Çizimi ekranın kendi ritmi ister; art arda istenirse kareler birikip gecikir
        let kayiyor = self.dikey.kayiyor() || self.yan.kayiyor();
        if kayiyor || self.canli {
            sistem::canlandir(kayiyor);
        }
        self.canli = kayiyor;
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
        // Yüzey yenilenince ayar sıfırlanır
        sistem::bekletme();
        window::schedule_update();
    }

    fn mouse_button_down_event(&mut self, b: MouseButton, x: f32, y: f32) {
        if b == MouseButton::Left {
            self.mouse = (x, y);
            self.dragging = false;
            self.durduran = self.dikey.kayiyor() || self.yan.kayiyor();
            self.down = Some((x, y));
            self.basildi = self.an();
            self.dikey.dur();
            self.yan.dur();
            self.ilk_sayfa = (self.yan.konum / self.g.w).round() as usize;
            self.touched();
        }
    }
    fn mouse_button_up_event(&mut self, b: MouseButton, x: f32, y: f32) {
        if b != MouseButton::Left {
            return;
        }
        let once = self.mouse;
        self.mouse = (x, y);
        if let Some(d) = self.down.take() {
            if self.dragging {
                // Son hareketler yalnızca kalkış yeriyle bildirilmiş olabilir
                if (x - once.0).abs().max((y - once.1).abs()) > 1.0 {
                    let (t, p) = (self.an(), if self.yatay { x } else { y });
                    self.kayan().oynat(t, p);
                }
                self.birak();
            } else if !self.durduran {
                // Basılan yer sayılır; parmak kalkarken biraz kayabilir
                self.tap = Some(d);
            } else if self.screen == Screen::Shot {
                self.sayfa_cevir(0.0);
            }
        }
        self.touched();
    }
    fn mouse_motion_event(&mut self, x: f32, y: f32) {
        self.mouse = (x, y);
        let Some(d) = self.down else { return };
        let (t, limit) = (self.an(), 8.0 * platform::scale());
        let (dx, dy) = ((x - d.0).abs(), (y - d.1).abs());
        if !self.dragging && dx.max(dy) > limit {
            self.dragging = true;
            self.yatay = match self.screen {
                Screen::Shot => true,
                Screen::Detail => dx > dy && self.serit.is_some_and(|r| r.has(d)),
                _ => false,
            };
            // Telefon yavaşsa ilk hareket uzun gelebilir; eşikten sonrası kaybolmasın
            let (ilk, p) = if self.yatay { (d.0, x) } else { (d.1, y) };
            let t0 = self.basildi;
            self.kayan().bas(t0, ilk + (p - ilk).clamp(-limit, limit));
        }
        if self.dragging {
            let p = if self.yatay { x } else { y };
            self.kayan().oynat(t, p);
        }
        self.touched();
    }
    /// `ms`: basıştan beri geçen süre (MainActivity.java)
    fn touch_event(&mut self, phase: TouchPhase, ms: u64, x: f32, y: f32) {
        self.dokunma = Some(ms as f64 / 1000.0);
        match phase {
            TouchPhase::Started => self.mouse_button_down_event(MouseButton::Left, x, y),
            TouchPhase::Moved => self.mouse_motion_event(x, y),
            TouchPhase::Ended => self.mouse_button_up_event(MouseButton::Left, x, y),
            // Sistem hareketi (geri kaydırma gibi) dokunma sayılmasın
            TouchPhase::Cancelled => {
                self.down = None;
                self.dragging = false;
                if self.screen == Screen::Shot {
                    self.sayfa_cevir(0.0);
                }
                self.touched();
            }
        }
    }
    fn mouse_wheel_event(&mut self, _: f32, y: f32) {
        if self.screen == Screen::Shot {
            return self.sayfa_cevir(-y.signum());
        }
        self.dikey.dur();
        self.dikey.it(-y.signum() * 60.0 * platform::scale());
        self.touched();
    }

    fn key_down_event(&mut self, k: KeyCode, _: KeyMods, repeat: bool) {
        self.touched();
        match k {
            KeyCode::Escape | KeyCode::Back if !repeat => self.back(),
            KeyCode::Left if self.screen == Screen::Shot => self.sayfa_cevir(-1.0),
            KeyCode::Right if self.screen == Screen::Shot => self.sayfa_cevir(1.0),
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
