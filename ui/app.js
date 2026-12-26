// Ekran. Sistem işleri window.Android (Bridge.java) üzerinden yapılır.
(function () {
  'use strict';
  var K = window.Kurallar, A = window.Android;
  var bilgi = JSON.parse(A.info());
  var KENDI = { paket: bilgi.paket, repo: 'tunagirit/renstek-game-launcher' };
  var YENILEME = 10 * 60 * 1000;

  var METINLER = {
    tr: {
      ad: 'Türkçe', ayarlar: 'ayarlar', kapat: 'Ayarları kapat', dil: 'Dil', tema: 'Tema',
      oto: 'Otomatik', acik: 'Açık', koyu: 'Koyu',
      baslik: 'oyunlar', yenile: 'Güncellemeleri denetle', yukle: 'Yükle', guncelle: 'Güncelle', ac: 'Oyna',
      kaldir: 'Kaldır', vazgec: 'Vazgeç', iniyor: 'İndiriliyor', kuruluyor: 'Kuruluyor', tekrar: 'Tekrar dene',
      soruluyor: 'Denetleniyor…', yakinda: 'Yakında', yeni: 'Yeni sürüm', surum: 'Sürüm',
      yabanci: 'Telefondaki sürüm eski imzayla kurulmuş, üzerine güncellenemez. Kaldırıp yeniden yükle; bu oyundaki kayıtlar silinir.',
      kendi: 'Launcher güncellemesi hazır', kendiNot: 'Kurulunca uygulama kapanır, yeniden aç.',
      izin: 'Telefonun, oyun yükleyebilmesi için launcher’a izin vermeni istiyor. Açılan ekranda izni aç ve geri dön; yükleme kendiliğinden başlar.', izinVer: 'İzin ver',
      guncel: 'Her şey güncel.', bitti: ' hazır.',
      h_baglanti: 'İnternete bağlanılamadı. Bağlantını denetleyip tekrar dene.',
      h_yok: 'Dosya sunucuda bulunamadı. Daha sonra tekrar dene.',
      h_guvenlik: 'İndirilen dosya Renstek imzası taşımıyor, kurulmadı.',
      h_uyumsuz: 'Bu sürüm telefonunda çalışmıyor.',
      h_yer: 'Telefonda yeterli boş yer yok.',
      h_cakisma: 'Telefondaki sürümle uyuşmuyor. Önce onu kaldır.',
      h_kurulum: 'Kurulamadı. Tekrar dene.'
    },
    en: {
      ad: 'English', ayarlar: 'settings', kapat: 'Close settings', dil: 'Language', tema: 'Theme',
      oto: 'Automatic', acik: 'Light', koyu: 'Dark',
      baslik: 'games', yenile: 'Check for updates', yukle: 'Install', guncelle: 'Update', ac: 'Play',
      kaldir: 'Uninstall', vazgec: 'Cancel', iniyor: 'Downloading', kuruluyor: 'Installing', tekrar: 'Try again',
      soruluyor: 'Checking…', yakinda: 'Coming soon', yeni: 'New version', surum: 'Version',
      yabanci: 'The version on your phone has an old signature and can’t be updated. Uninstall it, then install again; its saved games will be deleted.',
      kendi: 'Launcher update available', kendiNot: 'The app closes when it’s installed. Open it again.',
      izin: 'Your phone needs you to allow this launcher to install games. Turn it on in the next screen and come back; the install starts by itself.', izinVer: 'Allow',
      guncel: 'Everything is up to date.', bitti: ' is ready.',
      h_baglanti: 'Couldn’t connect. Check your internet and try again.',
      h_yok: 'The file wasn’t found on the server. Try again later.',
      h_guvenlik: 'The downloaded file isn’t signed by Renstek, so it wasn’t installed.',
      h_uyumsuz: 'This version doesn’t work on your phone.',
      h_yer: 'Not enough free space on your phone.',
      h_cakisma: 'It conflicts with the version on your phone. Uninstall that first.',
      h_kurulum: 'Couldn’t install. Try again.'
    }
  };
  var dil, METIN;

  // ---- Küçük yardımcılar ----
  function $(id) { return document.getElementById(id); }
  function el(ad, sinif, icerik) {
    var e = document.createElement(ad);
    if (sinif) e.className = sinif;
    if (typeof icerik === 'string') e.textContent = icerik;
    else (icerik || []).forEach(function (c) { if (c) e.appendChild(c); });
    return e;
  }
  function dugme(yazi, sinif, is) {
    var b = el('button', sinif, yazi);
    b.onclick = is;
    return b;
  }
  function oku(ad) { try { return JSON.parse(localStorage.getItem(ad)); } catch (e) { return null; } }
  function yaz(ad, v) { try { localStorage.setItem(ad, JSON.stringify(v)); } catch (e) { /* kayıt şart değil */ } }

  var bekleyen = {}, sira = 0;
  function sor(ad, veri) {
    return new Promise(function (r) {
      var id = ++sira;
      bekleyen[id] = r;
      if (veri === undefined) A[ad](id); else A[ad](id, veri);
    });
  }

  // ---- Durum ----
  var oyunlar = K.listeOku(oku('liste')) || K.listeOku(bilgi.liste);
  var son = oku('son') || {};      // repo → son yayın etiketi
  var kurulu = {};
  var is = null;                   // {paket, adim, yuzde}
  var deniyor = false, denendi = 0;

  var dilSecimi = METINLER[oku('dil')] ? oku('dil') : 'oto';
  var ayarda = false;

  function dilUygula() {
    dil = dilSecimi !== 'oto' ? dilSecimi : METINLER[bilgi.dil] ? bilgi.dil : 'en';
    METIN = METINLER[dil];
    document.documentElement.lang = dil;
  }
  function ayarAc(acik) {
    ayarda = acik;
    A.panel(acik);
    mesaj('');
    ciz();
    window.scrollTo(0, 0);
  }

  function kurulular() {
    kurulu = JSON.parse(A.installed(JSON.stringify(oyunlar.map(function (g) { return g.paket; }))));
  }
  function mesaj(yazi, hata) {
    $('mesaj').textContent = yazi || '';
    $('mesaj').className = hata ? 'hata' : '';
  }

  function denetle(elle) {
    if (deniyor || is) return;
    deniyor = true;
    mesaj('');
    ciz();
    var ulasilan = 0, eksik = 0;
    sor('catalog').then(function (s) {
      var l = K.listeOku(s);
      if (l) { oyunlar = l; yaz('liste', s); }
      return Promise.all(oyunlar.concat(KENDI).map(function (g) {
        return sor('latest', g.repo).then(function (v) {
          if (v !== null) { ulasilan++; son[g.repo] = v; }
          else { eksik++; if (son[g.repo] === undefined) son[g.repo] = null; }
        });
      }));
    }).then(function () {
      deniyor = false;
      if (ulasilan) { denendi = Date.now(); yaz('son', son); }
      kurulular();
      ciz();
      if (is) return;
      // Kendiliğinden denetimde tek bir adresin yanıt vermemesi kullanıcıyı meşgul etmez
      if (elle ? eksik : !ulasilan && !oku('son')) mesaj(METIN.h_baglanti, true);
      else if (elle && !yeniVar()) mesaj(METIN.guncel);
    });
  }
  function yeniVar() {
    return K.yeniMi(son[KENDI.repo], bilgi.surum) || oyunlar.some(function (g) {
      return K.durum(kurulu[g.paket], son[g.repo]) === 'guncelle';
    });
  }

  // İzin ekranındayken launcher kapanabilir; hangi oyunun beklediği bu yüzden saklanır
  var izinIsteyen = null;
  function izinBekle(paket) {
    izinIsteyen = paket;
    yaz('izin', paket && { paket: paket, an: Date.now() });
  }
  function izinSonrasi() {
    var x = oku('izin');
    if (!x || is) return;
    if (Date.now() - x.an > YENILEME) { izinBekle(null); return; }
    izinIsteyen = x.paket;
    var g = oyunlar.concat(KENDI).filter(function (o) { return o.paket === x.paket; })[0];
    if (g && K.parcala(son[g.repo]) && A.canInstall()) kur(g);
  }
  function izinKutusu() {
    return [el('p', 'not', METIN.izin), el('div', 'dugmeler', [
      dugme(METIN.vazgec, '', function () { izinBekle(null); ciz(); }),
      dugme(METIN.izinVer, 'ana', function () { A.allowInstalls(); })
    ])];
  }

  function kur(g) {
    if (is) return;
    mesaj('');
    if (!A.canInstall()) { izinBekle(g.paket); ciz(); return; }
    izinBekle(null);
    is = { paket: g.paket, adim: 'iniyor', yuzde: 0 };
    ciz();
    A.install(g.paket, K.apkAdresi(g.repo, son[g.repo]));
  }
  function vazgec() { A.cancel(); is = null; kurulular(); ciz(); }

  // ---- Çizim ----
  function ilerleme() {
    var ic = el('i'), iniyor = is.adim === 'iniyor';
    ic.style.width = is.yuzde + '%';
    return [
      el('div', 'adim', [el('span', '', METIN[is.adim]), iniyor && el('span', '', dil === 'tr' ? '%' + is.yuzde : is.yuzde + '%')]),
      el('div', 'cubuk', [ic]),
      el('div', 'dugmeler', [dugme(METIN.vazgec, '', vazgec)])
    ];
  }
  function dugmeler(l) {
    l.forEach(function (b) { b.disabled = b.disabled || !!is; });
    return el('div', 'dugmeler', l);
  }
  function kart(g) {
    var k = kurulu[g.paket], v = son[g.repo], d = K.durum(k, v);
    var resim = el('img');
    resim.alt = '';
    resim.src = 'data:image/svg+xml,' + encodeURIComponent(g.ikon || '');
    var surum = k ? METIN.surum + ' ' + k.surum : K.parcala(v) ? METIN.surum + ' ' + K.parcala(v).join('.') : '';
    if (d === 'guncelle') surum += ' · ' + METIN.yeni + ' ' + K.parcala(v).join('.');
    var c = el('article', 'kart', [
      el('div', 'ust', [resim, el('div', '', [
        el('h2', '', K.ceviri(g.ad, dil)), el('p', '', K.ceviri(g.aciklama, dil)), surum && el('p', 'surum', surum)
      ])])
    ]);
    if (is && is.paket === g.paket) {
      ilerleme().forEach(function (e) { c.appendChild(e); });
      return c;
    }
    if (izinIsteyen === g.paket) {
      izinKutusu().forEach(function (e) { c.appendChild(e); });
      return c;
    }
    var ac = function (sinif) { return dugme(METIN.ac, sinif, function () { A.open(g.paket); }); };
    var kapali = function (yazi) { var b = dugme(yazi, ''); b.disabled = true; return b; };
    if (d === 'yabanci') c.appendChild(el('p', 'not', METIN.yabanci));
    c.appendChild(dugmeler({
      ac: function () { return [ac('ana')]; },
      guncelle: function () { return [ac(''), dugme(METIN.guncelle, 'ana', function () { kur(g); })]; },
      yukle: function () { return [dugme(METIN.yukle, 'ana', function () { kur(g); })]; },
      yabanci: function () { return [ac(''), dugme(METIN.kaldir, 'ana', function () { A.uninstall(g.paket); })]; },
      baglanti: function () { return [dugme(METIN.tekrar, '', function () { denetle(true); })]; },
      soruluyor: function () { return [kapali(METIN.soruluyor)]; },
      yakinda: function () { return [kapali(METIN.yakinda)]; }
    }[d]()));
    return c;
  }
  function doldur(kutu, l) {
    kutu.textContent = '';
    l.forEach(function (e) { if (e) kutu.appendChild(e); });
  }
  // Tek seçimli liste: [[değer, yazı]]
  function secim(baslik, l, secili, sec) {
    var f = el('fieldset', '', [el('legend', '', baslik)]);
    f.setAttribute('role', 'radiogroup');
    f.setAttribute('aria-label', baslik);
    l.forEach(function (x) {
      var b = dugme('', 'secenek', function () { sec(x[0]); ciz(); });
      b.appendChild(el('span', '', x[1]));
      b.insertAdjacentHTML('beforeend', '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>');
      b.setAttribute('role', 'radio');
      b.setAttribute('aria-checked', String(x[0] === secili));
      f.appendChild(b);
    });
    return f;
  }
  function ayarlar() {
    var diller = Object.keys(METINLER).map(function (d) { return [d, METINLER[d].ad]; });
    return [
      secim(METIN.tema, [['oto', METIN.oto], ['acik', METIN.acik], ['koyu', METIN.koyu]], bilgi.tema, function (v) {
        bilgi.tema = v;
        A.theme(v); // "tema" olayıyla döner
      }),
      secim(METIN.dil, [['oto', METIN.oto]].concat(diller), dilSecimi, function (v) {
        dilSecimi = v;
        yaz('dil', v);
        dilUygula();
      })
    ];
  }
  function ciz() {
    $('baslik').textContent = ayarda ? METIN.ayarlar : METIN.baslik;
    $('ayar').setAttribute('aria-label', ayarda ? METIN.kapat : METIN.ayarlar);
    $('ayar').setAttribute('aria-expanded', String(ayarda));
    $('yenile').setAttribute('aria-label', METIN.yenile);
    $('yenile').hidden = $('oyunlar').hidden = ayarda;
    $('ayarlar').hidden = !ayarda;
    doldur($('ayarlar'), ayarda ? ayarlar() : []);
    var yeni = K.yeniMi(son[KENDI.repo], bilgi.surum);
    $('kendi').hidden = !yeni || ayarda;
    doldur($('kendi'), !yeni ? [] : [el('h2', '', METIN.kendi), el('p', '', METIN.kendiNot)].concat(
      is && is.paket === KENDI.paket ? ilerleme() : izinIsteyen === KENDI.paket ? izinKutusu()
        : [dugmeler([dugme(METIN.guncelle, 'ana', function () { kur(KENDI); })])]));
    doldur($('oyunlar'), oyunlar.map(kart));
    $('yenile').disabled = !!is;
    $('yenile').className = 'yuvarlak' + (deniyor ? ' donuyor' : '');
  }

  // ---- Android'den gelenler ----
  window.olay = function (ad, v) {
    if (ad === 'yanit') {
      var r = bekleyen[v.id];
      delete bekleyen[v.id];
      if (r) r(v.deger);
    } else if (ad === 'tema') {
      document.documentElement.className = v ? 'koyu' : '';
    } else if (ad === 'geri') {
      ayarAc(false);
    } else if (ad === 'dondu') {
      kurulular();
      izinSonrasi();
      ciz();
      if (Date.now() - denendi > YENILEME) denetle(false);
    } else if (ad === 'kurulum' && is && is.paket === v.paket) {
      if (v.adim === 'iniyor' || v.adim === 'kuruluyor') {
        is = v;
      } else {
        is = null;
        kurulular();
        var g = oyunlar.filter(function (x) { return x.paket === v.paket; })[0];
        if (v.adim === 'bitti' && g) mesaj(K.ceviri(g.ad, dil) + METIN.bitti);
        else if (v.hata && v.hata !== 'vazgecildi') mesaj(METIN['h_' + v.hata], true);
      }
      ciz();
    }
  };

  dilUygula();
  document.documentElement.className = bilgi.koyu ? 'koyu' : '';
  $('ayar').onclick = function () { ayarAc(!ayarda); };
  $('yenile').onclick = function () { denetle(true); };
  $('alt').textContent = 'Renstek Game Launcher ' + bilgi.surum;
  kurulular();
  izinSonrasi();
  ciz();
  denetle(false);
})();
