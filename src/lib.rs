mod app;
mod kaydirma;
mod kurallar;
mod metin;
mod sistem;

use cekirdek::miniquad::{conf, start};

pub fn run() {
    let conf = conf::Conf {
        window_title: "Renstek Game Launcher".into(),
        window_width: 420,
        window_height: 760,
        high_dpi: true,
        platform: conf::Platform {
            // Bir şey değişmedikçe çizme: pil harcamaz
            // (cekirdek bekleyen pencereyi Linux'ta uyandıramıyor; orada yalnızca deneme yapılır)
            blocking_event_loop: cfg!(any(windows, target_os = "android")),
            ..Default::default()
        },
        ..Default::default()
    };
    start(conf, || Box::new(app::App::new()));
}

/// Android'de etkinlik açılınca miniquad bunu çağırır.
#[cfg(target_os = "android")]
#[no_mangle]
extern "C" fn quad_main() {
    run();
}
