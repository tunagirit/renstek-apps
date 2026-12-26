<p align="center"><img src="branding/renstek-game-launcher.svg" width="112" alt=""></p>

# Renstek Game Launcher

Renstek oyunlarını Android telefon ve tablette tek yerden yükleyen, açan ve güncelleyen uygulama. İlk oyun: [Sudoku](https://github.com/tunagirit/renstek-sudoku).

- Oyunlar GitHub yayınlarından iner; hesap, reklam ve izleme yok.
- Yalnızca Renstek imzası taşıyan dosyalar kurulur.
- Launcher kendini de günceller.
- Oyunlar launcher olmadan da açılır.
- Ayarlardan dil (Türkçe, İngilizce) ve tema (açık, koyu) seçimi; ikisi de baştan telefona uyar. Android 5.0 ve üstü.

iOS sürümü henüz yok.

## Kurulum

1. [Son sürümden](../../releases/latest) `renstek-game-launcher-….apk` dosyasını telefona indirip aç.
2. Telefon isterse bu kaynaktan yüklemeye izin ver. İlk oyunu yüklerken launcher da kendisi için aynı izni ister.

## Yeni oyun eklemek

`oyunlar.json` dosyasına kayıt ekleyip `main` dalına gönder; launcher'ı yeniden yayınlamak gerekmez. Oyunun:

- paket adı `com.renstek.` ile başlar,
- yayın etiketi `v0.1.0`, dosyası `<repo adı>-0.1.0.apk` biçimindedir,
- APK'sı kalıcı Renstek anahtarıyla imzalıdır,
- ikonu yalnızca `rect`, `circle` ve düz çizgili `path` içeren bir SVG'dir,
- adı ve açıklaması Latin harfleriyle yazılır.

## Geliştirme

Rust ile yazıldı; çizim, yazı ve kayıt için [renstek-sudoku](https://github.com/tunagirit/renstek-sudoku) içindeki `cekirdek` kullanılır. İndirme ve kurulum Android'in Java arayüzleriyle yapılır.

```
cargo test             # kurallar, oyun listesi, yazılar
cargo run              # bilgisayarda hızlı deneme (kurulum taklit edilir)
cargo run -p apk       # imzalı APK → dist/
```

APK için JDK 17+, Android SDK (platform 37) ve NDK 29 gerekir. Varsayılan yerleri `~/Android/jdk17` ve `~/Android/Sdk`; `JAVA_HOME` ve `ANDROID_HOME` ile değiştirilebilir.

---

© 2026 Renstek. Tüm hakları saklıdır: [LICENSE](LICENSE).

Üçüncü taraf: [miniquad](https://github.com/not-fl3/miniquad) (MIT ya da Apache-2.0; `QuadNative.java` oradan alınmıştır, lisans metni renstek-sudoku içindeki [UCUNCU-TARAF.md](https://github.com/tunagirit/renstek-sudoku/blob/main/UCUNCU-TARAF.md) dosyasında), Noto Sans (SIL OFL 1.1, [lisans](assets/NOTO-LISANS.txt)); diğer Rust bağımlılıkları `Cargo.lock` içinde.
