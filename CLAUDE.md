# Renstek Game Launcher

Renstek oyunlarını yükleyip güncelleyen Android uygulaması. iOS sonra: Apple başka uygulama kurmaya izin vermez, yöntem seçilmedi.

- `oyunlar.json`: oyun listesi. Launcher bunu `main` dalından okur, APK'ya da gömülür. `main`'e giden değişiklik hemen yayındadır.
- `ui/kurallar.js`: sürüm, liste ve düğme kuralları (testli) · `ui/app.js`: ekran
- `android/java`: `Bridge.java` ağ, imza denetimi, kurulum · `MainActivity.java` pencere
- `tools/apk`: Gradle'sız imzalı APK

## Komutlar
- Test: `node --test`
- APK: `cargo run -p apk` → `dist/`

## Kurallar
- İndirilecek adres, paket adı ve imza denetimi `Bridge.java`'da kalır; uzaktan gelen listeye güvenilmez.
- Sürüm bilgisi GitHub API'sinden değil `/releases/latest` yönlendirmesinden okunur (API sınırı saatte 60 istek).
- Arayüz kodu eski WebView'lerde çalışacak sadelikte kalır (ES5 + Promise); renkler renstek-sudoku ile aynıdır.
- Yayınlar `~/Renstek-imza` içindeki kalıcı anahtarla imzalanır (repoya girmez). Yayından önce `apksigner verify --print-certs` ile bak; özet `Bridge.java` içindeki `CERT` ile aynı olmalı.
- Yayın etiketi `v0.1.0`, dosya adı `renstek-game-launcher-0.1.0.apk`; launcher kendini buradan günceller.

## Sürüm numaraları
- Numara `Cargo.toml` içinde. İlk yayın `0.1.0`; düzeltme üçüncü haneyi, yeni özellik ikinciyi artırır. `1.0.0`'a geçilmez, harfli numara kullanılmaz, ayrıca onay istenmez.
