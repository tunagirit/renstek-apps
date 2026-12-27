# Renstek Game Launcher

Renstek oyunlarını yükleyip güncelleyen Android uygulaması. iOS sonra: Apple başka uygulama kurmaya izin vermez, yöntem seçilmedi.

- `oyunlar.json`: oyun listesi. Launcher bunu `main` dalından okur, APK'ya da gömülür. `main`'e giden değişiklik hemen yayındadır.
- `src/kurallar.rs`: sürüm, liste, ikon ve düğme kuralları (testli) · `src/kaydirma.rs`: kaydırma (testli) · `src/app.rs`: ekranlar · `src/metin.rs`: çeviriler ve yazı dizme
- `src/sistem.rs`: işletim sistemi arayüzü (Android köprüsü, bilgisayarda taklit); iOS karşılığı buraya yazılır
- `android/java`: `Installs.java` ağ, imza denetimi, kurulum · `MainActivity.java` Sudoku'daki ortak kabuk
- `cekirdek` renstek-sudoku'dan sürüm etiketiyle gelir (`Cargo.toml`)
- `tools/apk`: Gradle'sız imzalı APK

## Komutlar
- Test: `cargo test` · APK: `cargo run -p apk` → `dist/`
- Deneme: `cargo run`; durumlar için `LAUNCHER_DENE=eski|yabanci|cevrimdisi|izinsiz|yeni`, ekran için `LAUNCHER_EKRAN=ayarlar|dil`, kayıt klasörü için `OYUN_VERI`
- `assets/harfler.txt` değişince renstek-sudoku'daki `yazi` aracıyla `assets/yazi.bin` yeniden üretilir (sütunlar tek tek harfler, ilki boşluk ölçüsü için "A A")

## Kurallar
- Tasarım Renstek oyunlarıyla birebir aynı kalır: renkler, dişli ve geri ikonunun yeri, köşeler, yazı boyları, `olcek`, ayarlar ve dil ekranı renstek-sudoku `app.rs` ile eştir. Birinde değişen ötekinde de değişir.
- **renstek-app-launcher ile eş görünür:** kart, ayarlar, ölçek ve üstteki simgeler birlikte değişir. Dişli, yenile ve geri çizimleri oradaki `i_settings`, `i_refresh`, `i_arrow_back` dosyalarından üretilen `assets/simgeler.bin` içindedir (üç simge, 256x256, piksel başına bir bit).
- Launcher simgesi oyunlarla aynı takımdadır: turuncu zemin, beyaz çizim. App Launcher ve Dialer beyaz zeminlidir.
- Ekran yalnızca bir şey değişince çizilir. OpenGL ES 2 dışına çıkma.
- İndirilecek adres, paket adı ve imza denetimi `Installs.java`'da kalır; uzaktan gelen listeye güvenilmez.
- Kurulum izni indirmeden önce istenir: izin değişince Android launcher'ı kapatır, bekleyen oyun `izin.txt`'den sürer.
- Android 5.0–7.1 GitHub'ın kök sertifikalarını tanımaz; `Roots.java` eksikleri `android/res/raw/kokler.txt`'ten ekler. GitHub sertifika sağlayıcısını değiştirirse bu dosya güncellenir. Ağ değişikliği Android 5'te de denenir.
- Sürüm bilgisi GitHub API'sinden değil `/releases/latest` yönlendirmesinden okunur (API sınırı saatte 60 istek).
- Yayınlar `~/Renstek-imza` içindeki kalıcı anahtarla imzalanır (repoya girmez). Yayından önce `apksigner verify --print-certs` ile bak; özet `Installs.java` içindeki `CERT` ile aynı olmalı.
- Yayın etiketi `v0.1.0`, dosya adı `renstek-game-launcher-0.1.0.apk`; launcher kendini buradan günceller.

## Sürüm numaraları
- Numara `Cargo.toml` içinde. İlk yayın `0.1.0`; düzeltme üçüncü haneyi, yeni özellik ikinciyi artırır. `1.0.0`'a geçilmez, harfli numara kullanılmaz, ayrıca onay istenmez.

## Yeni oyun eklemek
`oyunlar.json` dosyasına kayıt eklenip `main` dalına gönderilir; launcher'ı yeniden yayınlamak gerekmez. Oyunun:
- paket adı `com.renstek.` ile başlar,
- yayın etiketi `v0.1.0`, dosyası `<repo adı>-0.1.0.apk` biçimindedir,
- APK'sı kalıcı Renstek anahtarıyla imzalıdır,
- ikonu yalnızca `rect`, `circle` ve ortalı `text` içeren bir SVG'dir,
- adı ve açıklaması Latin harfleriyle yazılır,
- `gorseller` alanı kendi reposunun `main` dalındaki ekran görüntülerinin yollarıdır (dik 540x1200, yatay 1280x800; bir kenar en çok 2048), `ozellikler` alanı README'deki özellik tablosudur (en ve tr).

APK için JDK 17+, Android SDK (platform 37) ve NDK 29 gerekir. Varsayılan yerleri `~/Android/jdk17` ve `~/Android/Sdk`; `JAVA_HOME` ve `ANDROID_HOME` ile değiştirilebilir.

# Yayın düzeni

Bu düzen de Renstek'in tüm projelerinde geçerlidir; yeni uygulamalar ve sonraki yayınlar hep böyle hazırlanır.

- **Simge:** iOS tipi yuvarlak köşeli kare. Köşe eğrisi `renstek-pms/assets/icon.svg` içindeki zemin yoluyla aynıdır (yarıçap yaklaşık %22,4), zemin turuncu `#F26B1F`, çizim beyaz. Windows, Linux ve web simgeleri kenar boşluksuz; macOS `.icns` kenar boşluklu; iPhone (`apple-touch-icon`) ve maskable simgeler tam kare kalır, çünkü köşeyi sistem yuvarlar.
- **README:** en üstte `docs/afis.png` (koyu zemin, solda simge, ad ve İngilizce tanıtım, sağda gerçek ekran görüntüsü). Altında aç / indir düğmeleri, kullanılan dillerin logolu rozetleri, sürüm, platform ve lisans rozetleri. Önce İngilizce, sonra Türkçe anlatım. Kaynaktan derleme ve geliştirme bilgisi yazılmaz, kurulum adımları yazılır.
- **Lisans:** tüm hakları saklıdır. `LICENSE` dosyası olur, README'nin altında da yazar.
- **Sürüm:** yukarıdaki sürümleme kuralı uygulanır; değişiklik günlüğü ya da yayın notu güncellenir ve kurulum dosyaları GitHub Releases'e konur.
- **Launcher:** Android oyunu buradaki `oyunlar.json` listesine, masaüstü uygulaması Renstek Launcher'a eklenir. Launcher ile kurulan uygulamada uygulama içi güncelleme kapanır, Launcher yoksa açık kalır.
- **Profil:** yeni ürün `tunagirit/tunagirit` README'sindeki listeye eklenir.
