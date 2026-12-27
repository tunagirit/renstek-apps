//! Ekrandaki yazılar ve çalışırken yazı dizme.
use cekirdek::text::{Run, Texts};
use std::collections::HashMap;

pub struct Metin {
    pub oyunlar: &'static str,
    pub yukle: &'static str,
    pub guncelle: &'static str,
    pub oyna: &'static str,
    pub kaldir: &'static str,
    pub vazgec: &'static str,
    pub iniyor: &'static str,
    pub kuruluyor: &'static str,
    pub tekrar: &'static str,
    pub soruluyor: &'static str,
    pub yakinda: &'static str,
    pub yeni: &'static str,
    pub surum: &'static str,
    pub yabanci: &'static str,
    pub izin: &'static str,
    pub izin_ver: &'static str,
    pub kendi: &'static str,
    pub kendi_not: &'static str,
    pub guncel: &'static str,
    pub hazir: &'static str,
    pub ayarlar: &'static str,
    pub tema: &'static str,
    pub temalar: [&'static str; 3],
    pub dil: &'static str,
    pub oto: &'static str,
    pub titresim: &'static str,
    pub resim_yok: &'static str,
    pub tumunu: &'static str,
    /// Önüne sayı gelir
    pub guncelleme_var: &'static str,
    pub guncelleniyor: &'static str,
    pub sirada: &'static str,
}

pub const DIL_ADI: [&str; 2] = ["Türkçe", "English"];

pub const METIN: [Metin; 2] = [
    Metin {
        oyunlar: "oyunlar", yukle: "Yükle", guncelle: "Güncelle", oyna: "Oyna", kaldir: "Kaldır",
        vazgec: "Vazgeç", iniyor: "İndiriliyor", kuruluyor: "Kuruluyor", tekrar: "Tekrar dene",
        soruluyor: "Denetleniyor…", yakinda: "Yakında", yeni: "Yeni sürüm", surum: "Sürüm",
        yabanci: "Telefondaki sürüm eski imzayla kurulmuş, üzerine güncellenemez. Kaldırıp yeniden yükle; bu oyundaki kayıtlar silinir.",
        izin: "Telefonun, oyun yükleyebilmesi için launcher’a izin vermeni istiyor. Açılan ekranda izni aç ve geri dön; yükleme kendiliğinden başlar.",
        izin_ver: "İzin ver", kendi: "Launcher güncellemesi hazır",
        kendi_not: "Kurulunca uygulama kapanır, yeniden aç.", guncel: "Her şey güncel.", hazir: "hazır.",
        ayarlar: "Ayarlar", tema: "Tema", temalar: ["Otomatik", "Açık", "Koyu"], dil: "Dil", oto: "Otomatik", titresim: "Titreşim",
        resim_yok: "Görsel açılamadı", tumunu: "Tümünü güncelle", guncelleme_var: "güncelleme var",
        guncelleniyor: "Güncelleniyor", sirada: "Sırada",
    },
    Metin {
        oyunlar: "games", yukle: "Install", guncelle: "Update", oyna: "Play", kaldir: "Uninstall",
        vazgec: "Cancel", iniyor: "Downloading", kuruluyor: "Installing", tekrar: "Try again",
        soruluyor: "Checking…", yakinda: "Coming soon", yeni: "New version", surum: "Version",
        yabanci: "The version on your phone has an old signature and can’t be updated. Uninstall it, then install again; its saved games will be deleted.",
        izin: "Your phone needs you to allow this launcher to install games. Turn it on in the next screen and come back; the install starts by itself.",
        izin_ver: "Allow", kendi: "Launcher update available",
        kendi_not: "The app closes when it’s installed. Open it again.", guncel: "Everything is up to date.", hazir: "is ready.",
        ayarlar: "Settings", tema: "Theme", temalar: ["Automatic", "Light", "Dark"], dil: "Language", oto: "Automatic", titresim: "Vibration",
        resim_yok: "Couldn’t load image", tumunu: "Update all", guncelleme_var: "updates available",
        guncelleniyor: "Updating", sirada: "Waiting",
    },
];

/// Hata kodları Installs.java'dan gelir.
pub fn hata(dil: usize, kod: &str) -> &'static str {
    let m: [&str; 2] = match kod {
        "baglanti" => ["İnternete bağlanılamadı. Bağlantını denetleyip tekrar dene.", "Couldn’t connect. Check your internet and try again."],
        "yok" => ["Dosya sunucuda bulunamadı. Daha sonra tekrar dene.", "The file wasn’t found on the server. Try again later."],
        "guvenlik" => ["İndirilen dosya Renstek imzası taşımıyor, kurulmadı.", "The downloaded file isn’t signed by Renstek, so it wasn’t installed."],
        "uyumsuz" => ["Bu sürüm telefonunda çalışmıyor.", "This version doesn’t work on your phone."],
        "yer" => ["Telefonda yeterli boş yer yok.", "Not enough free space on your phone."],
        "cakisma" => ["Telefondaki sürümle uyuşmuyor. Önce onu kaldır.", "It conflicts with the version on your phone. Uninstall that first."],
        _ => ["Kurulamadı. Tekrar dene.", "Couldn’t install. Try again."],
    };
    m[dil]
}

/// Oyunlarda yazılar hazır dizilmiş gömülür. Burada oyun adları uzaktan geldiğinden
/// `yazi.bin` tek tek harfleri taşır (sırası `harfler.txt`) ve yazı çalışırken dizilir.
/// Bütün Latin alfabeleri vardır; başka alfabe eklenecekse şekillendirme de gerekir.
pub struct Dizgi {
    harf: HashMap<char, usize>,
    bosluk: i32,
    hazir: HashMap<String, usize>,
}

impl Dizgi {
    pub fn new(t: &Texts) -> Self {
        let mut harf = HashMap::new();
        for (i, s) in include_str!("../assets/harfler.txt").trim_end().split('|').skip(4).enumerate() {
            harf.insert(s.chars().next().unwrap(), i + 1);
        }
        let l = &t.langs[0].text;
        let bosluk = l[0].width - 2 * l[harf[&'A']].width; // "A A"
        Dizgi { harf, bosluk, hazir: HashMap::new() }
    }

    /// Yazıyı dizer; `t.langs[0].text` içindeki yerini döndürür.
    pub fn diz(&mut self, t: &mut Texts, s: &str) -> usize {
        if let Some(&i) = self.hazir.get(s) {
            return i;
        }
        let mut run = Run { width: 0, glyphs: vec![] };
        for c in s.chars() {
            if c.is_whitespace() {
                run.width += self.bosluk;
                continue;
            }
            let k = self.harf.get(&c).unwrap_or(&self.harf[&'?']);
            let h = &t.langs[0].text[*k];
            run.glyphs.extend(h.glyphs.iter().map(|g| (g.0, run.width + g.1, g.2)));
            run.width += h.width;
        }
        let i = t.langs[0].text.len();
        t.langs[0].text.push(run);
        self.hazir.insert(s.into(), i);
        i
    }

    pub fn en(&mut self, t: &mut Texts, s: &str, boy: f32) -> f32 {
        let i = self.diz(t, s);
        t.langs[0].text[i].width as f32 * boy / 1000.0
    }

    /// `en` genişliğine sığan satırlara böler.
    pub fn bol(&mut self, t: &mut Texts, s: &str, boy: f32, en: f32) -> Vec<String> {
        let bosluk = self.bosluk as f32 * boy / 1000.0;
        let (mut out, mut dolu): (Vec<String>, f32) = (vec![], 0.0);
        for k in s.split_whitespace() {
            let w = self.en(t, k, boy);
            match out.last_mut() {
                Some(l) if dolu + bosluk + w <= en => {
                    l.push(' ');
                    l.push_str(k);
                    dolu += bosluk + w;
                }
                _ => {
                    out.push(k.into());
                    dolu = w;
                }
            }
        }
        out
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn kur() -> (Texts, Dizgi) {
        let t = Texts::load(include_bytes!("../assets/yazi.bin"));
        let d = Dizgi::new(&t);
        (t, d)
    }

    #[test]
    fn harfler_ve_yazi_dosyasi_uyumlu() {
        let (t, d) = kur();
        assert_eq!(t.langs[0].text.len(), d.harf.len() + 1);
        assert!(d.bosluk > 100 && d.bosluk < 500, "{}", d.bosluk);
        for (c, i) in &d.harf {
            let r = &t.langs[0].text[*i];
            assert!(r.width > 0 && !r.glyphs.is_empty(), "{c}");
        }
    }

    #[test]
    fn butun_yazilar_cizilebilir() {
        let (_, d) = kur();
        let mut l: Vec<String> = DIL_ADI.map(String::from).to_vec();
        for (i, m) in METIN.iter().enumerate() {
            l.extend([
                m.oyunlar, m.yukle, m.guncelle, m.oyna, m.kaldir, m.vazgec, m.iniyor, m.kuruluyor, m.tekrar,
                m.soruluyor, m.yakinda, m.yeni, m.surum, m.yabanci, m.izin, m.izin_ver, m.kendi, m.kendi_not,
                m.guncel, m.hazir, m.ayarlar, m.tema, m.dil, m.oto, m.titresim,
            ].map(String::from));
            l.extend(m.temalar.map(String::from));
            l.extend(["baglanti", "yok", "guvenlik", "uyumsuz", "yer", "cakisma", "kurulum"].map(|k| hata(i, k).into()));
        }
        for o in crate::kurallar::liste(include_str!("../oyunlar.json")).unwrap() {
            l.extend(o.ad.into_iter().chain(o.aciklama));
        }
        for s in l {
            for c in s.chars().filter(|c| *c != ' ') {
                assert!(d.harf.contains_key(&c), "'{c}' yok: {s}");
            }
        }
    }

    #[test]
    fn satirlara_bolunur() {
        let (mut t, mut d) = kur();
        let s = METIN[0].yabanci;
        let l = d.bol(&mut t, s, 15.0, 280.0);
        assert!(l.len() > 2);
        assert_eq!(l.join(" "), s);
        for x in &l {
            assert!(d.en(&mut t, x, 15.0) <= 280.0, "{x}");
        }
        assert_eq!(d.bol(&mut t, "", 15.0, 280.0).len(), 0);
    }
}
