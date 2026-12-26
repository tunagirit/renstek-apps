# Renstek Game Launcher

Renstek oyunlarını yükleyip güncelleyen Android uygulaması. iOS sonra: Apple başka uygulama kurmaya izin vermez, yöntem seçilmedi.

- `oyunlar.json`: oyun listesi. Launcher bunu `main` dalından okur, APK'ya da gömülür. `main`'e giden değişiklik hemen yayındadır.
- `src/kurallar.rs`: sürüm, liste, ikon ve düğme kuralları (testli) · `src/app.rs`: ekranlar · `src/metin.rs`: çeviriler ve yazı dizme
- `src/sistem.rs`: işletim sistemi arayüzü (Android köprüsü, bilgisayarda taklit); iOS karşılığı buraya yazılır
- `android/java`: `Installs.java` ağ, imza denetimi, kurulum · `MainActivity.java` Sudoku'daki ortak kabuk
- `cekirdek` renstek-sudoku'dan sürüm etiketiyle gelir (`Cargo.toml`)
- `tools/apk`: Gradle'sız imzalı APK

## Komutlar
- Test: `cargo test` · APK: `cargo run -p apk` → `dist/`
- Deneme: `cargo run`; durumlar için `LAUNCHER_DENE=eski|yabanci|cevrimdisi|izinsiz|yeni`, ekran için `LAUNCHER_EKRAN=ayarlar|dil`, kayıt klasörü için `OYUN_VERI`
- `assets/harfler.txt` değişince renstek-sudoku'daki `yazi` aracıyla `assets/yazi.bin` yeniden üretilir (sütunlar tek tek harfler, ilki boşluk ölçüsü için "A A")

## Kurallar
- Tasarım Renstek oyunlarıyla birebir aynı kalır: renkler, dişli ve geri ikonu (yeri, boyu, rengi), köşeler, yazı boyları, `olcek`, ayarlar ve dil ekranı renstek-sudoku `app.rs` ile eştir. Birinde değişen ötekinde de değişir.
- Ekran yalnızca bir şey değişince çizilir. OpenGL ES 2 dışına çıkma.
- İndirilecek adres, paket adı ve imza denetimi `Installs.java`'da kalır; uzaktan gelen listeye güvenilmez.
- Kurulum izni indirmeden önce istenir: izin değişince Android launcher'ı kapatır, bekleyen oyun `izin.txt`'den sürer.
- Sürüm bilgisi GitHub API'sinden değil `/releases/latest` yönlendirmesinden okunur (API sınırı saatte 60 istek).
- Yayınlar `~/Renstek-imza` içindeki kalıcı anahtarla imzalanır (repoya girmez). Yayından önce `apksigner verify --print-certs` ile bak; özet `Installs.java` içindeki `CERT` ile aynı olmalı.
- Yayın etiketi `v0.1.0`, dosya adı `renstek-game-launcher-0.1.0.apk`; launcher kendini buradan günceller.

## Sürüm numaraları
- Numara `Cargo.toml` içinde. İlk yayın `0.1.0`; düzeltme üçüncü haneyi, yeni özellik ikinciyi artırır. `1.0.0`'a geçilmez, harfli numara kullanılmaz, ayrıca onay istenmez.
