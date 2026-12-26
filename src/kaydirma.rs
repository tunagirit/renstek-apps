//! Parmakla kaydırma. Hız olay ya da kare sayısından değil zamandan hesaplanır; böylece
//! 60 Hz ve 120 Hz ekranlarda aynı davranır.

/// Hız, parmağın son bu kadar saniyelik hareketinden ölçülür.
const PENCERE: f64 = 0.1;
/// Parmak bu kadar durup kalktıysa liste kaymaz.
const DURMA: f64 = 0.08;
/// Yavaşlama (1/sn)
const SURTUNME: f32 = 2.6;
/// Bunun altındaki hız durmuş sayılır (piksel/sn).
const YAVAS: f32 = 25.0;

#[derive(Default)]
pub struct Kaydirma {
    pub konum: f32,
    pub azami: f32,
    hiz: f32,
    ornek: Vec<(f64, f32)>,
    /// Doluysa hız yerine buraya doğru gidilir (sayfa sayfa kaydırma).
    hedef: Option<f32>,
}

impl Kaydirma {
    pub fn kayiyor(&self) -> bool {
        self.hiz != 0.0 || self.hedef.is_some()
    }

    pub fn dur(&mut self) {
        self.hiz = 0.0;
        self.hedef = None;
        self.ornek.clear();
    }

    /// Kaydırma parmağın bu yerinden başlar.
    pub fn bas(&mut self, t: f64, p: f32) {
        self.dur();
        self.ornek.push((t, p));
    }

    pub fn oynat(&mut self, t: f64, p: f32) {
        let Some(&(_, once)) = self.ornek.last() else { return self.bas(t, p) };
        self.it(once - p);
        self.ornek.push((t, p));
        // Olaylar seyrek gelse de hız ölçülebilsin: en az iki örnek kalır
        let ilk = self.ornek.iter().position(|o| t - o.0 <= PENCERE).unwrap_or(0).min(self.ornek.len() - 2);
        self.ornek.drain(..ilk);
    }

    pub fn birak(&mut self, t: f64) {
        if let (Some(a), Some(b)) = (self.ornek.first(), self.ornek.last()) {
            if t - b.0 < DURMA && b.0 > a.0 {
                // Aynı karede gelen olaylar süreyi sıfıra yaklaştırmasın
                self.hiz = (a.1 - b.1) / ((b.0 - a.0) as f32).max(0.016);
            }
        }
        self.ornek.clear();
    }

    /// Bırakınca en yakın sayfaya oturur; hızlı kaydırma bir sayfa ilerletir.
    pub fn sayfaya_birak(&mut self, t: f64, sayfa: f32, ilk: usize) {
        self.birak(t);
        let (kesir, ilk) = (self.konum / sayfa, ilk as f32);
        let n = if self.hiz.abs() > sayfa * 0.4 { ilk + self.hiz.signum() } else { kesir.round() };
        self.hiz = 0.0;
        self.sayfaya(n.clamp(ilk - 1.0, ilk + 1.0) * sayfa);
    }

    pub fn sayfaya(&mut self, konum: f32) {
        self.hedef = Some(konum.clamp(0.0, self.azami));
    }

    pub fn it(&mut self, d: f32) {
        self.konum = (self.konum + d).clamp(0.0, self.azami);
    }

    pub fn ilerle(&mut self, dt: f32) {
        if let Some(h) = self.hedef {
            self.konum += (h - self.konum) * (1.0 - (-14.0 * dt).exp());
            if (h - self.konum).abs() < 0.5 {
                self.konum = h;
                self.hedef = None;
            }
        } else if self.hiz != 0.0 {
            let yavas = (-SURTUNME * dt).exp();
            self.it(self.hiz * (1.0 - yavas) / SURTUNME);
            self.hiz *= yavas;
            if self.hiz.abs() < YAVAS || self.konum <= 0.0 || self.konum >= self.azami {
                self.hiz = 0.0;
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 1000 piksel/sn hızla yukarı kaydırıp bırakır, durana dek ilerletir.
    fn firlat(olay_hz: f64, kare_hz: f64, bekle: f64) -> f32 {
        let mut k = Kaydirma { azami: 1e6, ..Default::default() };
        let n = (0.2 * olay_hz) as usize;
        k.bas(0.0, 900.0);
        for i in 1..=n {
            let t = i as f64 / olay_hz;
            k.oynat(t, 900.0 - 1000.0 * t as f32);
        }
        assert!((k.konum - 200.0).abs() < 1.0, "parmağı izlemiyor: {}", k.konum);
        k.birak(0.2 + bekle);
        while k.kayiyor() {
            k.ilerle(1.0 / kare_hz as f32);
        }
        k.konum - 200.0
    }

    #[test]
    fn ekran_hizindan_bagimsiz_kayar() {
        let yol = firlat(60.0, 60.0, 0.0);
        assert!((300.0..450.0).contains(&yol), "{yol}");
        for (o, k) in [(120.0, 120.0), (240.0, 60.0), (240.0, 120.0), (5.0, 60.0), (10.0, 20.0)] {
            assert!((firlat(o, k, 0.0) - yol).abs() < 15.0);
        }
        assert_eq!(firlat(60.0, 60.0, 0.2), 0.0, "duran parmak kaldırılınca kaymamalı");
    }

    #[test]
    fn sinirda_durur_ve_sayfaya_oturur() {
        let mut k = Kaydirma { azami: 100.0, ..Default::default() };
        k.bas(0.0, 0.0);
        k.oynat(0.05, -90.0);
        k.birak(0.05);
        k.ilerle(1.0);
        assert!(k.konum == 100.0 && !k.kayiyor());

        let mut k = Kaydirma { azami: 900.0, konum: 300.0, ..Default::default() };
        k.bas(0.0, 200.0);
        k.oynat(0.1, 140.0);
        k.sayfaya_birak(0.1, 300.0, 1);
        while k.kayiyor() {
            k.ilerle(0.016);
        }
        assert_eq!(k.konum, 600.0);
    }
}
