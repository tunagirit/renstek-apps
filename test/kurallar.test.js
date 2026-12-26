const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const { Kurallar: K } = require('../ui/kurallar.js');
const kok = path.join(__dirname, '..');

test('sürümler sayı olarak karşılaştırılır', () => {
  assert(K.yeniMi('v0.1.10', '0.1.9'));
  assert(K.yeniMi('0.2.0', '0.1.99'));
  assert(!K.yeniMi('v0.1.1', '0.1.1'));
  assert(!K.yeniMi('v0.1.0', '0.1.1'));
  assert(!K.yeniMi(null, '0.1.1'));
  assert(!K.yeniMi('v0.2.0-beta', '0.1.1'));
});

test('düğme durumu', () => {
  const biz = { surum: '0.1.1', bizim: true };
  assert.equal(K.durum(undefined, undefined), 'soruluyor');
  assert.equal(K.durum(undefined, null), 'baglanti');
  assert.equal(K.durum(undefined, ''), 'yakinda');
  assert.equal(K.durum(undefined, 'v0.1.1'), 'yukle');
  assert.equal(K.durum(biz, 'v0.1.2'), 'guncelle');
  assert.equal(K.durum(biz, 'v0.1.1'), 'ac');
  assert.equal(K.durum(biz, null), 'ac');
  assert.equal(K.durum({ surum: '0.1.0', bizim: false }, 'v0.1.1'), 'yabanci');
});

test('uzaktan gelen listede yabancı kayıtlar atılır', () => {
  const iyi = { id: 'a', paket: 'com.renstek.a', repo: 'tunagirit/renstek-a', ad: { en: 'A' } };
  const l = K.listeOku(JSON.stringify({ oyunlar: [iyi, null, { ...iyi, paket: 'com.baska.a' },
    { ...iyi, repo: 'baskasi/a' }, { ...iyi, repo: 'tunagirit/../baskasi' }, { ...iyi, ad: undefined }] }));
  assert.deepEqual(l, [iyi]);
  assert.equal(K.listeOku('404: Not Found'), null);
  assert.equal(K.listeOku('{"oyunlar":[]}'), null);
});

test('yayındaki liste geçerli ve çevirileri tam', () => {
  const ham = fs.readFileSync(path.join(kok, 'oyunlar.json'), 'utf8');
  const l = K.listeOku(ham);
  assert.equal(l.length, JSON.parse(ham).oyunlar.length);
  assert.equal(new Set(l.map(g => g.id)).size, l.length);
  for (const g of l) {
    for (const d of ['tr', 'en']) assert(g.ad[d] && g.aciklama[d], g.id + ' ' + d);
    assert.match(g.ikon, /^<svg /);
  }
});

test('apk adresi', () => {
  assert.equal(K.apkAdresi('tunagirit/renstek-sudoku', 'v0.1.1'),
    'https://github.com/tunagirit/renstek-sudoku/releases/download/v0.1.1/renstek-sudoku-0.1.1.apk');
});
