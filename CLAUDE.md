# Renstek Apps

Renstek oyunlarını ve uygulamalarını yükleyip güncelleyen Android uygulaması. Eski adı Renstek Game Launcher'dı; App Launcher da bununla birleşti; numara 0.1.0'dan yeniden başladı. Paket adı güncelleme sürsün diye `com.renstek.gamelauncher` kaldı. Saf Java ve Canvas, harici kütüphane yok. Eski Rust launcher (0.4.1 ve öncesi) bırakıldı, kodu buraya taşınmaz. iOS sonra: Apple başka uygulama kurmaya izin vermez.

- `oyunlar.json`: `oyunlar` ve `uygulamalar` dizileri, iki sekmenin listesi; kayıt biçimleri aynı. Launcher bunu `main` dalından okur, APK'ya da gömülür. `main`'e giden değişiklik hemen yayındadır.
- `kaynak/cekirdek`: renstek-sudoku'daki ortak kod ve yazı tipleri. Farkı yalnızca `Ui.java`'daki kaydırma (Android'in `Scroller` ve `VelocityTracker`'ı); Sudoku'ya da aynen alınabilir.
- `kaynak/launcher/src`: `App.java` ekranlar · `Installs.java` ağ, imza denetimi, kurulum · `Rules.java` sürüm ve düğme kuralları (testli) · `Game.java` liste kaydı ve simge çizimi · `Roots.java` eski Android sertifikaları
- `kaynak/launcher/assets/<kod>.txt`: 82 dil. Yeni metin 82 dosyaya da eklenir; `diller.js` denetler.

## Komutlar
- Test: `sh kaynak/test.sh` · APK: `node kaynak/derle.js` → `dist/` · deneme imzasıyla: `node kaynak/derle.js deneme`
- Android 5.0 – 17 desteklenir. Yeni Android çağrıları sürüm denetimiyle yapılır.
- Legacy paketi (Android 1.1–4.4): `node kaynak/derle-legacy.js`, ekranlar ortak, ağ ve kurulum `kaynak/legacy/` içinde. Her sürümde iki paket birlikte yayınlanır (`renstek-apps-<sürüm>.apk` ve `-legacy.apk`); oyunlarda da Legacy paketi eksik olursa eski telefonda kurulum hata verir.
- Eski Android GitHub'a bağlanamaz (TLS 1.2 yok): Legacy her şeyi `http://renstek.com/renstek-legacy.php` üzerinden alır. Kaynağı `kaynak/site/` içindedir; değişirse kullanıcı hosting paneline elle yükler. Yeni sürümleri en geç 10 dakikada kendisi görür.
- Yol şifresiz olduğu için paket kurulmadan `Seal` ile denetlenir (`kaynak/legacy/test/SealTest.java`); bu denetim gevşetilmez.
- `App`, `Game`, `Rules` ve `MainActivity` iki pakette ortaktır: Android 1.1'den sonraki çağrı buraya yazılmaz, `Modern` içinden geçer.

## Kurallar
- **Tasarım ve simgeler renstek-sudoku ile birebir aynıdır:** karolar, renkler, düğmeler, paneller, ayarlar ve dil ekranı oradaki `App.java`'dan alındı. Birinde değişen ötekinde de değişir.
- Alt çubuk oyunlardakiyle aynı (`App.toolbar`): ana ekranda sürüm, yenile ve ayarlar; sayfalarda geri. Yatık telefonda sağda durur, tam ekran görüntüde yoktur.
- Simge: turuncu zeminde beyaz alışveriş çantası, içinde dört uygulama karesi (biri daire); oyunlardaki çerçeve kullanılmaz. Dört yerde birlikte değişir: `branding/renstek-apps.svg`, `res/drawable/icon.xml`, `icon_on.xml`, `assets/simge.svg`.
- Launcher kendi listesinde yalnızca kendi güncellemesi varken görünür.
- Ekran yalnızca bir şey değişince çizilir.
- İndirilecek adres, paket adı ve imza denetimi `Installs.java`'da kalır; uzaktan gelen listeye güvenilmez.
- Kurulum izni indirmeden önce istenir: izin değişince Android launcher'ı kapatır, bekleyen oyun saklanan kayıttan sürer.
- Android 5.0–7.1 GitHub'ın kök sertifikalarını tanımaz; `Roots.java` eksikleri `kaynak/launcher/res/raw/kokler.txt`'ten ekler. GitHub sertifika sağlayıcısını değiştirirse bu dosya güncellenir. Ağ değişikliği Android 5'te de denenir.
- Değişiklikler ekranı uygulamanın kendi reposundaki `CHANGELOG.md` (Türkçe) ve `CHANGELOG.en.md` (diğer diller) dosyalarını `main` dalından okur; ikisi de her yayında birlikte güncellenir. Biçim: `## [0.1.0] – 2027-01-01` ve altında `- ` maddeleri. Launcher'ınki pakete de gömülür.
- Sürüm bilgisi GitHub API'sinden değil `/releases/latest` yönlendirmesinden okunur (API sınırı saatte 60 istek).
- Yayınlar `~/Renstek-imza` içindeki kalıcı anahtarla imzalanır (repoya girmez). Yayından önce `apksigner verify --print-certs` ile bak; özet `Installs.java` içindeki `CERT` ile aynı olmalı.
- Yayın etiketi `v0.1.0`, dosya adı `renstek-apps-0.1.0.apk`; launcher kendini buradan günceller.

## Sürüm numaraları
- Numara `kaynak/launcher/surum.txt` ve `App.VERSION` içinde, ikisi aynı olmalı. Launcher kendi güncellemesini numaraya bakarak bulur, bu yüzden küçültülmez. İç numara (versionCode) 6001000'den başlar, eski launcher'ın (4001) üstüne kurulur. İlk yayın `0.1.0`; düzeltme üçüncü haneyi, yeni özellik ikinciyi artırır. `1.0.0`'a geçilmez, harfli numara kullanılmaz, ayrıca onay istenmez.

## Yeni oyun ya da uygulama eklemek
`oyunlar.json` dosyasındaki `oyunlar` ya da `uygulamalar` dizisine kayıt eklenip `main` dalına gönderilir; launcher'ı yeniden yayınlamak gerekmez. Oyunun ya da uygulamanın:
- paket adı `com.renstek.` ile başlar,
- yayın etiketi `v0.1.0`, dosyası `<repo adı>-0.1.0.apk` biçimindedir,
- APK'sı kalıcı Renstek anahtarıyla imzalıdır,
- ikonu yalnızca `rect`, `circle` ve ortalı `text` içeren bir SVG'dir,
- baştan yazılıp numarası küçüldüyse `enAz` alanı yeni kuşağın en küçük iç numarasıdır (versionCode, 1000000); kurulu olan bundan küçükse güncelleme gösterilir,
- `gorseller` alanı kendi reposunun `main` dalındaki ekran görüntülerinin yollarıdır (dik 540x1200, yatay 1280x800; bir kenar en çok 2048), `ozellikler` alanı README'deki özellik tablosudur (en ve tr).

APK için Node, JDK 17+ ve Android SDK (platform 37) gerekir. Varsayılan yerleri `~/Android/jdk17` ve `~/Android/Sdk`; `JAVA_HOME` ve `ANDROID_HOME` ile değiştirilebilir.

# Yayın düzeni

Bu düzen de Renstek'in tüm projelerinde geçerlidir; yeni uygulamalar ve sonraki yayınlar hep böyle hazırlanır.

- **Simge:** iOS tipi yuvarlak köşeli kare. Köşe eğrisi `renstek-pms/assets/icon.svg` içindeki zemin yoluyla aynıdır (yarıçap yaklaşık %22,4), zemin turuncu `#F26B1F`, çizim beyaz. Windows, Linux ve web simgeleri kenar boşluksuz; macOS `.icns` kenar boşluklu; iPhone (`apple-touch-icon`) ve maskable simgeler tam kare kalır, çünkü köşeyi sistem yuvarlar.
- **README:** en üstte `docs/afis.png` (koyu zemin, solda simge, ad ve İngilizce tanıtım, sağda gerçek ekran görüntüsü). Altında aç / indir düğmeleri, kullanılan dillerin logolu rozetleri, sürüm, platform ve lisans rozetleri. Önce İngilizce, sonra Türkçe anlatım. Kaynaktan derleme ve geliştirme bilgisi yazılmaz, kurulum adımları yazılır.
- **Lisans:** tüm hakları saklıdır. `LICENSE` dosyası olur, README'nin altında da yazar.
- **Sürüm:** yukarıdaki sürümleme kuralı uygulanır; değişiklik günlüğü ya da yayın notu güncellenir ve kurulum dosyaları GitHub Releases'e konur.
- **Launcher:** Android oyunu ve uygulaması buradaki `oyunlar.json` listesine, masaüstü uygulaması Renstek Launcher'a eklenir. Launcher ile kurulan uygulamada uygulama içi güncelleme kapanır, Launcher yoksa açık kalır.
- **Profil:** yeni ürün `tunagirit/tunagirit` README'sindeki listeye eklenir.
