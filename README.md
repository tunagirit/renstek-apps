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
- APK'sı kalıcı Renstek anahtarıyla imzalıdır.

## Geliştirme

```
node --test            # kurallar ve oyun listesi
cargo run -p apk       # imzalı APK → dist/
```

APK için JDK 17+, Android SDK (platform 37) gerekir; NDK gerekmez. Varsayılan yerleri `~/Android/jdk17` ve `~/Android/Sdk`; `JAVA_HOME` ve `ANDROID_HOME` ile değiştirilebilir.

---

© 2026 Renstek. Tüm hakları saklıdır: [LICENSE](LICENSE). Başlık yazı tipi Space Grotesk, SIL OFL 1.1: [lisans](ui/fonts/space-grotesk-OFL.txt).
