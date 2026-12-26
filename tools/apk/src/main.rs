//! Gradle olmadan imzalı APK üretir: aapt2 → javac → d8 → zipalign → apksigner
//! (renstek-sudoku içindeki araçla aynı düzen; burada Rust kütüphanesi yok)
//!
//! cargo run -p apk
//!
//! ANDROID_HOME ve JAVA_HOME yoksa ~/Android/Sdk ve ~/Android/jdk17 kullanılır.
//! İmza: APK_ANAHTAR/APK_SIFRE/APK_AD, yoksa ~/Renstek-imza içindeki kalıcı anahtar,
//! o da yoksa deneme anahtarı (~/.android/debug.keystore; yayınlanmaz).

use std::path::{Path, PathBuf};
use std::process::Command;
use std::{env, fs};

const MIN_SDK: &str = "21";
const TARGET_SDK: &str = "37";
const NAME: &str = "renstek-game-launcher";

fn run(c: &mut Command) {
    let s = c.status().unwrap_or_else(|e| panic!("{c:?}: {e}"));
    assert!(s.success(), "başarısız: {c:?}");
}

fn newest(dir: PathBuf) -> PathBuf {
    let num = |p: &PathBuf| -> Vec<u32> {
        let n = p.file_name().unwrap().to_string_lossy().replace("android-", "");
        n.split('.').map(|x| x.parse().unwrap_or(0)).collect()
    };
    let list = fs::read_dir(&dir).unwrap_or_else(|e| panic!("{}: {e}", dir.display()));
    list.map(|e| e.unwrap().path()).max_by_key(num).expect("boş SDK klasörü")
}

fn files(dir: &Path, ext: &str, out: &mut Vec<PathBuf>) {
    for e in fs::read_dir(dir).unwrap() {
        let p = e.unwrap().path();
        if p.is_dir() {
            files(&p, ext, out);
        } else if p.extension().is_some_and(|e| e == ext) {
            out.push(p);
        }
    }
}

fn copy_dir(from: &Path, to: &Path) {
    fs::create_dir_all(to).unwrap();
    for e in fs::read_dir(from).unwrap() {
        let p = e.unwrap().path();
        let t = to.join(p.file_name().unwrap());
        if p.is_dir() {
            copy_dir(&p, &t);
        } else {
            fs::copy(&p, &t).unwrap();
        }
    }
}

fn main() {
    let root = Path::new(env!("CARGO_MANIFEST_DIR")).ancestors().nth(2).unwrap().to_path_buf();
    let home = PathBuf::from(env::var_os("USERPROFILE").or(env::var_os("HOME")).unwrap());
    let var = |k: &str, d: &str| env::var_os(k).map_or_else(|| home.join(d), PathBuf::from);
    let (sdk, jdk) = (var("ANDROID_HOME", "Android/Sdk"), var("JAVA_HOME", "Android/jdk17"));
    let exe = |p: PathBuf| p.with_extension(env::consts::EXE_EXTENSION);
    let java = |n: &str| Command::new(exe(jdk.join("bin").join(n)));
    let tools = newest(sdk.join("build-tools"));
    let platform = newest(sdk.join("platforms")).join("android.jar");

    // 0.2.13 -> 2013: her yeni sürümde büyür
    let version = env!("CARGO_PKG_VERSION");
    let v: Vec<u32> = version.split('.').map(|n| n.parse().unwrap()).collect();
    let code = v[0] * 1_000_000 + v[1] * 1_000 + v[2];

    let target = env::var_os("CARGO_TARGET_DIR").map_or_else(|| root.join("target"), PathBuf::from);
    let work = target.join("apk");
    let _ = fs::remove_dir_all(&work);
    let [assets, stage, classes] = ["assets", "icerik", "sinif"].map(|d| work.join(d));
    fs::create_dir_all(&stage).unwrap();

    // 1. Arayüz ve gömülü oyun listesi
    copy_dir(&root.join("ui"), &assets);
    fs::copy(root.join("oyunlar.json"), assets.join("oyunlar.json")).unwrap();

    // 2. Kaynaklar ve bildirim
    let aapt = exe(tools.join("aapt2"));
    let (res, raw) = (work.join("res.zip"), work.join("ham.apk"));
    run(Command::new(&aapt).args(["compile", "--dir"]).arg(root.join("android/res")).arg("-o").arg(&res));
    run(Command::new(&aapt).arg("link").arg("-o").arg(&raw).arg("-I").arg(&platform)
        .arg("--manifest").arg(root.join("android/AndroidManifest.xml")).arg("-A").arg(&assets)
        .args(["--min-sdk-version", MIN_SDK, "--target-sdk-version", TARGET_SDK])
        .args(["--version-name", version, "--version-code", &code.to_string()])
        .arg(&res));

    // 3. Java
    let mut src = vec![];
    files(&root.join("android/java"), "java", &mut src);
    let boot = env::join_paths([&platform, &tools.join("core-lambda-stubs.jar")]).unwrap();
    run(java("javac").args(["-nowarn", "-Xlint:-options", "-source", "8", "-target", "8", "-encoding", "UTF-8"])
        .arg("-bootclasspath").arg(&boot).arg("-d").arg(&classes).args(&src));
    let mut cls = vec![];
    files(&classes, "class", &mut cls);
    run(java("java").arg("-cp").arg(tools.join("lib/d8.jar")).arg("com.android.tools.r8.D8")
        .args(["--release", "--min-api", MIN_SDK, "--lib"]).arg(&platform)
        .arg("--output").arg(&stage).args(&cls));

    // 4. Paketle, hizala, imzala
    run(java("jar").args(["--update", "--no-manifest", "--file"]).arg(&raw).arg("-C").arg(&stage).arg("."));
    let aligned = work.join("hizali.apk");
    run(Command::new(exe(tools.join("zipalign"))).args(["-f", "4"]).arg(&raw).arg(&aligned));

    let own = home.join("Renstek-imza");
    let (key, pass, alias) = match env::var_os("APK_ANAHTAR") {
        Some(k) => (PathBuf::from(k), env::var("APK_SIFRE").unwrap(), env::var("APK_AD").unwrap()),
        None if own.join("renstek-oyunlar.keystore").exists() => {
            println!("kalıcı anahtarla imzalanıyor");
            let pass = fs::read_to_string(own.join("sifre.txt")).expect("sifre.txt okunamadı");
            (own.join("renstek-oyunlar.keystore"), pass.trim().to_string(), "renstek".into())
        }
        None => {
            let k = home.join(".android/debug.keystore");
            if !k.exists() {
                fs::create_dir_all(k.parent().unwrap()).unwrap();
                run(java("keytool").args(["-genkeypair", "-storepass", "android", "-keypass", "android"])
                    .args(["-alias", "androiddebugkey", "-dname", "CN=Android Debug,O=Android,C=US"])
                    .args(["-keyalg", "RSA", "-keysize", "2048", "-validity", "10000", "-keystore"]).arg(&k));
            }
            println!("DENEME anahtarıyla imzalanıyor: bu dosyayı yayınlama");
            (k, "android".into(), "androiddebugkey".into())
        }
    };
    let dist = root.join("dist");
    fs::create_dir_all(&dist).unwrap();
    let out = dist.join(format!("{NAME}-{version}.apk"));
    run(java("java").arg("-jar").arg(tools.join("lib/apksigner.jar"))
        .args(["sign", "--v4-signing-enabled", "false", "--ks-pass", "env:APK_SIFRE_", "--ks-key-alias", &alias, "--ks"]).arg(&key)
        .env("APK_SIFRE_", &pass).arg("--out").arg(&out).arg(&aligned));
    println!("{} ({} KB, sürüm kodu {code})", out.display(), fs::metadata(&out).unwrap().len() / 1024);
}
