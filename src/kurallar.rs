//! Ekrandan ve işletim sisteminden bağımsız kurallar: sürüm, oyun listesi, düğme durumu.
use cekirdek::gfx::{rgb, Color};
use serde_json::Value;

pub type Surum = [u32; 3];

/// "v0.1.10" → [0, 1, 10]; sürüm değilse None
pub fn surum(s: &str) -> Option<Surum> {
    let mut out = [0; 3];
    let mut p = s.strip_prefix('v').unwrap_or(s).split('.');
    for o in &mut out {
        let n = p.next()?;
        if n.is_empty() || !n.bytes().all(|b| b.is_ascii_digit()) {
            return None;
        }
        *o = n.parse().ok()?;
    }
    p.next().is_none().then_some(out)
}

pub fn yazi(v: Surum) -> String {
    format!("{}.{}.{}", v[0], v[1], v[2])
}

/// `repo` yayınlarındaki APK'nın adresi
pub fn apk_adresi(repo: &str, v: Surum) -> String {
    let (v, ad) = (yazi(v), repo.rsplit('/').next().unwrap());
    format!("https://github.com/{repo}/releases/download/v{v}/{ad}-{v}.apk")
}

#[derive(Clone, Debug, PartialEq)]
pub struct Kurulu {
    pub surum: String,
    /// Kalıcı Renstek anahtarıyla mı imzalı
    pub bizim: bool,
}

/// Son yayın hakkında bilinen
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Yayin {
    Soruluyor,
    Ulasilamadi,
    Yok,
    Var(Surum),
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Durum {
    Soruluyor,
    Baglanti,
    Yakinda,
    Yukle,
    Ac,
    Guncelle,
    Yabanci,
}

pub fn yeni_var(kurulu: &str, son: Yayin) -> bool {
    matches!((surum(kurulu), son), (Some(k), Yayin::Var(s)) if s > k)
}

pub fn durum(kurulu: Option<&Kurulu>, son: Yayin) -> Durum {
    match (kurulu, son) {
        (Some(k), _) if !k.bizim => Durum::Yabanci,
        (Some(k), _) if yeni_var(&k.surum, son) => Durum::Guncelle,
        (Some(_), _) => Durum::Ac,
        (None, Yayin::Var(_)) => Durum::Yukle,
        (None, Yayin::Yok) => Durum::Yakinda,
        (None, Yayin::Ulasilamadi) => Durum::Baglanti,
        (None, Yayin::Soruluyor) => Durum::Soruluyor,
    }
}

/// Türkçe, İngilizce
pub type Ceviri = [String; 2];

pub struct Oyun {
    pub paket: String,
    pub repo: String,
    pub ad: Ceviri,
    pub aciklama: Ceviri,
    pub ikon: Vec<Sekil>,
    /// Ekran görüntülerinin adresleri
    pub gorseller: Vec<String>,
    /// Türkçe, İngilizce: başlık ve açıklama
    pub ozellikler: [Vec<(String, String)>; 2],
}

/// Uzaktan gelen liste: bozuk ya da yabancı kayıtlar atılır, hiç kayıt kalmazsa None
pub fn liste(metin: &str) -> Option<Vec<Oyun>> {
    let kok: Value = serde_json::from_str(metin).ok()?;
    let l: Vec<Oyun> = kok["oyunlar"].as_array()?.iter().filter_map(oyun).collect();
    (!l.is_empty()).then_some(l)
}

fn oyun(v: &Value) -> Option<Oyun> {
    let uygun = |s: &&str| {
        !s.is_empty() && s.bytes().all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'-'))
    };
    let (paket, repo) = (v["paket"].as_str()?, v["repo"].as_str()?);
    paket.strip_prefix("com.renstek.").filter(uygun)?;
    repo.strip_prefix("tunagirit/").filter(uygun)?;
    let ceviri = |v: &Value| -> Option<Ceviri> {
        let en = v["en"].as_str()?;
        Some([v["tr"].as_str().unwrap_or(en).into(), en.into()])
    };
    let gorsel = |v: &Value| {
        let s = v.as_str()?;
        let duz = s.bytes().all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'-' | b'/'));
        (duz && !s.contains("..")).then(|| format!("https://raw.githubusercontent.com/{repo}/main/{s}"))
    };
    let ozellik = |dil: &str| -> Vec<(String, String)> {
        let l = v["ozellikler"][dil].as_array().or(v["ozellikler"]["en"].as_array());
        l.into_iter().flatten().filter_map(|o| Some((o[0].as_str()?.into(), o[1].as_str()?.into()))).collect()
    };
    Some(Oyun {
        gorseller: v["gorseller"].as_array().into_iter().flatten().filter_map(gorsel).collect(),
        ozellikler: ["tr", "en"].map(ozellik),
        paket: paket.into(),
        repo: repo.into(),
        ad: ceviri(&v["ad"])?,
        aciklama: ceviri(&v["aciklama"]).unwrap_or_default(),
        ikon: v["ikon"].as_str().map_or(vec![], ikon),
    })
}

/// İkonun bir parçası; ölçüler 64 birimlik karede
#[derive(Clone, Debug, PartialEq)]
pub struct Sekil {
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
    pub r: f32,
    /// çizgi kalınlığı, 0 = dolu
    pub cizgi: f32,
    pub renk: Color,
    /// doluysa kutu değil, ortası x,y olan h boyunda yazı
    pub yazi: String,
}

/// SVG'nin oyun ikonlarına yeten kısmı: `rect`, `circle` ve ortalı `text`. Başka öğeler atlanır.
fn ikon(svg: &str) -> Vec<Sekil> {
    let mut out = vec![];
    for (t, ic) in svg.split('<').filter_map(|t| t.split_once('>')) {
        let oku = |ad: &str| t.split(&format!(" {ad}=\"")).nth(1)?.split('"').next();
        let sayi = |ad: &str| oku(ad).and_then(|s| s.parse::<f32>().ok()).unwrap_or(0.0);
        let alfa = oku("opacity").and_then(|s| s.parse().ok()).unwrap_or(1.0);
        let boya = |ad: &str| oku(ad).and_then(renk).map(|c| [c[0], c[1], c[2], alfa]);
        if t.starts_with("text ") {
            if let Some(renk) = boya("fill") {
                // SVG'de y taban çizgisi; büyük harf ve rakam boyu yazının 0,714'ü
                let h = sayi("font-size");
                let y = sayi("y") - 0.357 * h;
                out.push(Sekil { x: sayi("x"), y, w: 0.0, h, r: 0.0, cizgi: 0.0, renk, yazi: ic.into() });
            }
            continue;
        }
        let daire = t.starts_with("circle ");
        if !daire && !t.starts_with("rect ") {
            continue;
        }
        let (x, y, w, h, r) = if daire {
            let r = sayi("r");
            (sayi("cx") - r, sayi("cy") - r, 2.0 * r, 2.0 * r, r)
        } else {
            (sayi("x"), sayi("y"), sayi("width"), sayi("height"), sayi("rx"))
        };
        if let Some(renk) = boya("fill") {
            out.push(Sekil { x, y, w, h, r, cizgi: 0.0, renk, yazi: String::new() });
        }
        if let Some(renk) = boya("stroke") {
            // SVG çizgiyi kenarın ortasına, çizici içine koyar
            let c = sayi("stroke-width").max(1.0);
            let k = c / 2.0;
            out.push(Sekil { x: x - k, y: y - k, w: w + c, h: h + c, r: r + k, cizgi: c, renk, yazi: String::new() });
        }
    }
    out
}

/// "#F26B1F" ya da "#fff"
fn renk(s: &str) -> Option<Color> {
    let h = s.strip_prefix('#')?;
    let n = u32::from_str_radix(h, 16).ok()?;
    match h.len() {
        6 => Some(rgb(n)),
        3 => Some(rgb((n >> 8 & 15) * 0x110000 + (n >> 4 & 15) * 0x1100 + (n & 15) * 0x11)),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn surumler_sayi_olarak_karsilastirilir() {
        let yeni = |k, s| yeni_var(k, surum(s).map_or(Yayin::Yok, Yayin::Var));
        assert!(yeni("0.1.9", "v0.1.10"));
        assert!(yeni("0.1.99", "0.2.0"));
        assert!(!yeni("0.1.1", "v0.1.1"));
        assert!(!yeni("0.1.1", "v0.1.0"));
        for bozuk in ["", "v", "0.1", "0.1.1.1", "v0.2.0-beta", "0..1", "+1.0.0", "99999999999.0.0"] {
            assert_eq!(surum(bozuk), None, "{bozuk}");
        }
    }

    #[test]
    fn dugme_durumu() {
        let k = |s: &str, bizim| Kurulu { surum: s.into(), bizim };
        let (son, biz) = (Yayin::Var([0, 1, 1]), k("0.1.1", true));
        assert_eq!(durum(None, Yayin::Soruluyor), Durum::Soruluyor);
        assert_eq!(durum(None, Yayin::Ulasilamadi), Durum::Baglanti);
        assert_eq!(durum(None, Yayin::Yok), Durum::Yakinda);
        assert_eq!(durum(None, son), Durum::Yukle);
        assert_eq!(durum(Some(&biz), son), Durum::Ac);
        assert_eq!(durum(Some(&biz), Yayin::Ulasilamadi), Durum::Ac);
        assert_eq!(durum(Some(&k("0.1.0", true)), son), Durum::Guncelle);
        assert_eq!(durum(Some(&k("0.1.0", false)), son), Durum::Yabanci);
    }

    #[test]
    fn uzaktan_gelen_listede_yabanci_kayitlar_atilir() {
        let kayit = |p: &str, r: &str| format!(r#"{{"paket":"{p}","repo":"{r}","ad":{{"en":"A"}}}}"#);
        let l = [
            kayit("com.renstek.a", "tunagirit/renstek-a"), "null".into(), "{}".into(),
            kayit("com.baska.a", "tunagirit/a"), kayit("com.renstek.a", "baskasi/a"),
            kayit("com.renstek.a", "tunagirit/../baskasi"), kayit("com.renstek.", "tunagirit/a"),
        ];
        let l = liste(&format!(r#"{{"oyunlar":[{}]}}"#, l.join(","))).unwrap();
        assert_eq!(l.len(), 1);
        assert_eq!(l[0].ad, ["A", "A"]);
        assert!(liste("404: Not Found").is_none());
        assert!(liste(r#"{"oyunlar":[]}"#).is_none());
    }

    #[test]
    fn yayindaki_liste_gecerli_ve_tam() {
        let ham = include_str!("../oyunlar.json");
        let (l, v): (_, Value) = (liste(ham).unwrap(), serde_json::from_str(ham).unwrap());
        assert_eq!(l.len(), v["oyunlar"].as_array().unwrap().len());
        for (o, v) in l.iter().zip(v["oyunlar"].as_array().unwrap()) {
            for d in ["tr", "en"] {
                assert!(v["ad"][d].is_string() && v["aciklama"][d].is_string(), "{} {d}", o.paket);
            }
            assert!(!o.gorseller.is_empty() && o.ozellikler.iter().all(|l| !l.is_empty()), "{}: ayrıntı eksik", o.paket);
            // Desteklenmeyen öğe ikonda sessizce eksik kalmasın
            let svg = v["ikon"].as_str().unwrap();
            let oge = svg.matches('<').count() - svg.matches("</").count() - 1;
            assert_eq!(o.ikon.len(), oge, "{}: ikonda yalnızca rect, circle ve text kullan", o.paket);
        }
    }

    #[test]
    fn gorsel_adresi_repodan_disari_cikamaz() {
        let l = liste(r#"{"oyunlar":[{"paket":"com.renstek.a","repo":"tunagirit/a","ad":{"en":"A"},
            "gorseller":["docs/oyun.png","../b/x.png","docs/a b.png",3],
            "ozellikler":{"en":[["Fast","Very"],["eksik"]]}}]}"#).unwrap();
        assert_eq!(l[0].gorseller, ["https://raw.githubusercontent.com/tunagirit/a/main/docs/oyun.png"]);
        assert_eq!(l[0].ozellikler[0], [("Fast".to_string(), "Very".to_string())]);
    }

    #[test]
    fn ikon_okunur() {
        let l = ikon(r##"<svg viewBox="0 0 64 64"><rect width="64" height="64" rx="14" fill="#F26B1F"/><circle cx="32" cy="32" r="8" fill="none" stroke="#fff" stroke-width="4" opacity="0.4"/><text x="20" y="30" font-size="10" fill="#fff">7</text><path d="M0 0"/></svg>"##);
        assert_eq!(l.len(), 3);
        assert_eq!((l[2].yazi.as_str(), l[2].x, l[2].y, l[2].h), ("7", 20.0, 26.43, 10.0));
        assert_eq!((l[0].w, l[0].r, l[0].renk), (64.0, 14.0, rgb(0xF26B1F)));
        assert_eq!((l[1].x, l[1].w, l[1].r, l[1].cizgi), (22.0, 20.0, 10.0, 4.0));
        assert_eq!(l[1].renk, [1.0, 1.0, 1.0, 0.4]);
    }

    #[test]
    fn adres() {
        assert_eq!(
            apk_adresi("tunagirit/renstek-sudoku", [0, 1, 1]),
            "https://github.com/tunagirit/renstek-sudoku/releases/download/v0.1.1/renstek-sudoku-0.1.1.apk"
        );
    }
}
