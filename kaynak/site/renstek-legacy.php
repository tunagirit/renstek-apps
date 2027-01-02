<?php
/*
 * Renstek Apps Legacy'nin veri kaynağı. Eski Android GitHub'a bağlanamadığı için liste ve paketler buradan gider.
 * Yalnızca Renstek oyunlarının listesini, sürümünü, günlüğünü, görüntüsünü ve Legacy paketini verir; başka her istek 404 alır.
 * PHP 5.6 ve üstü, curl. İndirilenler yanındaki gizli klasörde saklanır.
 */
error_reporting(0);
@ini_set('display_errors', '0');
@set_time_limit(180);
header('X-Robots-Tag: noindex, nofollow');
header('X-Content-Type-Options: nosniff');

define('DEPO', __DIR__ . '/.renstek-legacy');
define('RAW', 'https://raw.githubusercontent.com/');
define('KEND', 'tunagirit/renstek-apps');
define('TAZE', 600);

function yok($kod = 404)
{
    http_response_code($kod);
    header('Content-Type: text/plain');
    header('Cache-Control: no-store');
    exit;
}

function al($ad)
{
    return isset($_GET[$ad]) && is_string($_GET[$ad]) ? $_GET[$ad] : '';
}

/** Adresi dosyaya indirir; HTTP kodunu döndürür, ağ hatasında 0. */
function indir($url, $hedef, $enCok)
{
    $gecici = $hedef . '.' . getmypid() . mt_rand() . '.tmp';
    $f = fopen($gecici, 'wb');
    if (!$f) return 0;
    $c = curl_init($url);
    curl_setopt_array($c, array(
        CURLOPT_FILE => $f,
        CURLOPT_FOLLOWLOCATION => true,
        CURLOPT_MAXREDIRS => 5,
        CURLOPT_PROTOCOLS => CURLPROTO_HTTPS,
        CURLOPT_REDIR_PROTOCOLS => CURLPROTO_HTTPS,
        CURLOPT_CONNECTTIMEOUT => 10,
        CURLOPT_TIMEOUT => 120,
        CURLOPT_IPRESOLVE => CURL_IPRESOLVE_V4,
        CURLOPT_USERAGENT => 'renstek-apps',
        CURLOPT_NOPROGRESS => false,
        CURLOPT_PROGRESSFUNCTION => function ($x, $toplam, $inen) use ($enCok) {
            return max($toplam, $inen) > $enCok ? 1 : 0;
        },
    ));
    $tamam = curl_exec($c);
    $kod = $tamam ? (int) curl_getinfo($c, CURLINFO_HTTP_CODE) : 0;
    unset($c);
    if (!fclose($f)) $kod = 0;
    if ($kod === 200 && filesize($gecici) > 0 && @rename($gecici, $hedef)) return 200;
    @unlink($gecici);
    return $kod === 200 ? 0 : $kod;
}

/** Saklanan dosya tazeyse o, değilse yenisi; GitHub'a ulaşılamazsa eskisi. Hiç yoksa null. */
function getir($ad, $url, $omur, $enCok)
{
    $d = DEPO . '/' . $ad;
    clearstatcache();
    if (is_file($d) && time() - filemtime($d) < $omur) return $d;
    $kod = indir($url, $d, $enCok);
    if ($kod !== 200 && is_file($d)) {
        // GitHub'a ulaşılamıyorken her istek beklemesin: bir dakika sonra yeniden denenir
        @touch($d, time() - $omur + 60);
    }
    return is_file($d) ? $d : null;
}

function liste()
{
    $d = getir('oyunlar.json', RAW . KEND . '/main/oyunlar.json', TAZE, 2 << 20);
    if (!$d) yok(503);
    $j = json_decode(file_get_contents($d), true);
    if (!is_array($j)) {
        @unlink($d);
        yok(503);
    }
    return array($d, $j);
}

/** Listedeki repolar: ad => görüntü yolları. */
function repolar($j)
{
    $r = array(KEND => array());
    foreach (array('oyunlar', 'uygulamalar') as $k) {
        foreach (isset($j[$k]) && is_array($j[$k]) ? $j[$k] : array() as $o) {
            if (!isset($o['repo']) || !is_string($o['repo']) || !preg_match('~^tunagirit/[A-Za-z0-9_-][A-Za-z0-9._-]*$~D', $o['repo'])) continue;
            $r[$o['repo']] = isset($o['gorseller']) && is_array($o['gorseller']) ? $o['gorseller'] : array();
        }
    }
    return $r;
}

/** Bütün repoların son sürümü, her satırda "repo etiket". Hepsine aynı anda sorulur. */
function surumler($repolar)
{
    $d = DEPO . '/surumler.txt';
    $eski = array();
    if (is_file($d)) foreach (explode("\n", file_get_contents($d)) as $s) {
        $p = explode(' ', $s);
        if (count($p) === 2) $eski[$p[0]] = $p[1];
    }
    clearstatcache();
    if ($eski && time() - filemtime($d) < TAZE && !array_diff_key($repolar, $eski)) return $eski;
    $m = curl_multi_init();
    $hepsi = array();
    foreach ($repolar as $repo => $x) {
        $c = curl_init('https://github.com/' . $repo . '/releases/latest');
        curl_setopt_array($c, array(
            CURLOPT_NOBODY => true,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_FOLLOWLOCATION => false,
            CURLOPT_PROTOCOLS => CURLPROTO_HTTPS,
            CURLOPT_CONNECTTIMEOUT => 8,
            CURLOPT_TIMEOUT => 15,
            CURLOPT_IPRESOLVE => CURL_IPRESOLVE_V4,
            CURLOPT_USERAGENT => 'renstek-apps',
        ));
        curl_multi_add_handle($m, $c);
        $hepsi[$repo] = $c;
    }
    do {
        $s = curl_multi_exec($m, $suren);
        if ($suren && curl_multi_select($m, 1) === -1) usleep(50000);
    } while ($suren && $s === CURLM_OK);
    $yeni = array();
    foreach ($hepsi as $repo => $c) {
        $to = (string) curl_getinfo($c, CURLINFO_REDIRECT_URL);
        if (preg_match('~/releases/tag/(v\d{1,6}\.\d{1,6}\.\d{1,6})$~D', $to, $p)) $yeni[$repo] = $p[1];
        elseif (isset($eski[$repo])) $yeni[$repo] = $eski[$repo];
        curl_multi_remove_handle($m, $c);
    }
    if ($yeni) {
        $s = '';
        foreach ($yeni as $repo => $v) $s .= $repo . ' ' . $v . "\n";
        $g = $d . '.' . getmypid() . mt_rand() . '.tmp';
        if (file_put_contents($g, $s) === strlen($s)) @rename($g, $d);
        else @unlink($g);
    }
    return $yeni;
}

function gonder($dosya, $tur, $sure)
{
    while (ob_get_level()) ob_end_clean();
    header('Content-Type: ' . $tur);
    header('Content-Length: ' . filesize($dosya));
    header('Cache-Control: max-age=' . $sure);
    if ($_SERVER['REQUEST_METHOD'] !== 'HEAD') readfile($dosya);
    exit;
}

$is = al('is');
if (!in_array($is, array('liste', 'surum', 'paket', 'gunluk', 'resim'), true) || !in_array($_SERVER['REQUEST_METHOD'], array('GET', 'HEAD'), true)) yok();
if (!function_exists('curl_init')) yok(503);
if (!is_dir(DEPO) && !@mkdir(DEPO, 0755) && !is_dir(DEPO)) yok(503);
// Klasör dışarıdan açılmasın
if (!is_file(DEPO . '/.htaccess')) {
    file_put_contents(DEPO . '/.htaccess', "<IfModule mod_authz_core.c>\nRequire all denied\n</IfModule>\n<IfModule !mod_authz_core.c>\nDeny from all\n</IfModule>\n");
    file_put_contents(DEPO . '/index.html', '');
}

list($d, $j) = liste();
if ($is === 'liste') gonder($d, 'application/json; charset=utf-8', 60);
$repolar = repolar($j);
if ($is === 'surum') {
    $v = surumler($repolar);
    if (!$v) yok(503);
    $s = '';
    foreach ($v as $r => $e) $s .= $r . ' ' . $e . "\n";
    header('Content-Type: text/plain; charset=utf-8');
    header('Cache-Control: max-age=60');
    header('Content-Length: ' . strlen($s));
    echo $s;
    exit;
}

$repo = 'tunagirit/' . al('repo');
if (!isset($repolar[$repo])) yok();
$ad = substr($repo, 10);
if ($is === 'gunluk') {
    $f = al('dil') === 'tr' ? 'CHANGELOG.md' : 'CHANGELOG.en.md';
    $d = getir($ad . '_' . $f, RAW . $repo . '/main/' . $f, TAZE, 1 << 20);
    if (!$d) yok();
    gonder($d, 'text/plain; charset=utf-8', 60);
}
if ($is === 'resim') {
    $yol = al('yol');
    if (!in_array($yol, $repolar[$repo], true) || !preg_match('~^[A-Za-z0-9_-][A-Za-z0-9._/-]*\.(png|jpg)$~D', $yol, $p) || strpos($yol, '..') !== false) yok();
    $d = getir($ad . '_' . str_replace('/', '_', $yol), RAW . $repo . '/main/' . $yol, 86400, 8 << 20);
    if (!$d) yok();
    gonder($d, $p[1] === 'png' ? 'image/png' : 'image/jpeg', 86400);
}

// Yalnızca son sürümün Legacy paketi
$v = surumler($repolar);
if (!isset($v[$repo])) yok(503);
$n = substr($v[$repo], 1);
if (al('surum') !== $n) yok();
$f = $ad . '-' . $n . '-legacy.apk';
$yeni = !is_file(DEPO . '/' . $f);
// Aynı etiketin dosyası değişmez
$d = getir($f, 'https://github.com/' . $repo . '/releases/download/v' . $n . '/' . $f, 10 * 365 * 86400, 40 << 20);
if (!$d) yok(503);
if ($yeni) foreach ((array) glob(DEPO . '/' . $ad . '-[0-9]*-legacy.apk') as $x) if (basename($x) !== $f) @unlink($x);
header('Content-Disposition: attachment; filename="' . $f . '"');
gonder($d, 'application/vnd.android.package-archive', 86400);
