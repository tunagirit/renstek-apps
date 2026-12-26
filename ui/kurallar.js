// Ekrandan ve işletim sisteminden bağımsız kurallar; test/kurallar.test.js ile denenir.
// Eski WebView'lerde de çalışması için sade JavaScript.
(function (out) {
  'use strict';

  // "v0.1.10" → [0, 1, 10]; sürüm değilse null
  function parcala(s) {
    var m = /^v?(\d+)\.(\d+)\.(\d+)$/.exec(s || '');
    return m && [+m[1], +m[2], +m[3]];
  }
  function yeniMi(a, b) {
    var x = parcala(a), y = parcala(b);
    if (!x || !y) return false;
    for (var i = 0; i < 3; i++) if (x[i] !== y[i]) return x[i] > y[i];
    return false;
  }

  // Uzaktan gelen liste: bozuk ya da yabancı kayıtlar atılır, hiç kayıt kalmazsa null
  function listeOku(metin) {
    var o;
    try { o = JSON.parse(metin); } catch (e) { return null; }
    if (!o || !Array.isArray(o.oyunlar)) return null;
    var l = o.oyunlar.filter(function (g) {
      return g && /^[a-z0-9-]+$/.test(g.id) && /^com\.renstek\.[a-z0-9_.]+$/.test(g.paket) &&
        /^tunagirit\/[A-Za-z0-9._-]+$/.test(g.repo) && g.ad && typeof g.ad.en === 'string';
    });
    return l.length ? l : null;
  }

  function ceviri(o, dil) { return (o && (o[dil] || o.en)) || ''; }

  function apkAdresi(repo, surum) {
    var v = parcala(surum).join('.');
    return 'https://github.com/' + repo + '/releases/download/v' + v + '/' + repo.split('/')[1] + '-' + v + '.apk';
  }

  // kurulu: {surum, bizim} ya da undefined
  // son: "v0.1.1" | "" (yayın yok) | null (öğrenilemedi) | undefined (soruluyor)
  function durum(kurulu, son) {
    if (kurulu) {
      if (!kurulu.bizim) return 'yabanci';
      return yeniMi(son, kurulu.surum) ? 'guncelle' : 'ac';
    }
    if (parcala(son)) return 'yukle';
    return son === undefined ? 'soruluyor' : son === null ? 'baglanti' : 'yakinda';
  }

  out.Kurallar = { parcala: parcala, yeniMi: yeniMi, listeOku: listeOku, ceviri: ceviri, apkAdresi: apkAdresi, durum: durum };
})(typeof module === 'object' ? module.exports : window);
