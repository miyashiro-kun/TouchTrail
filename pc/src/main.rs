#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod config;
mod input;
mod jixuan;
mod kupu;
mod lv999;
mod mask;
mod melody;
mod menu;
mod piano;
mod rasengan;
mod song;
mod spectrum;
mod trails;
mod tray;
mod ui;
mod ygo;
mod ygo_assets;
mod ygo_aura;

use input::{down, Ev, ENABLED, MENU_OPEN, OBS};
use std::{path::PathBuf, sync::atomic::Ordering::SeqCst, mem::{size_of, zeroed}, ptr::{null, null_mut}, thread, time::{Duration, Instant}};
use tiny_skia::Pixmap;
use windows_sys::Win32::{
    Foundation::{HWND, POINT, SIZE},
    Graphics::{Dwm::DwmFlush, Gdi::*},
    System::LibraryLoader::GetModuleHandleW,
    UI::{HiDpi::*, Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
};

fn config() -> Option<PathBuf> {
    Some(PathBuf::from(std::env::var_os("APPDATA")?).join("TouchTrail").join("trail10.txt"))
}

fn read(p: PathBuf) -> Option<usize> {
    std::fs::read_to_string(p).ok()?.trim().parse().ok()
}

fn load() -> usize {
    config()
        .and_then(|p| {
            // pilihan versi lama (trail6 s.d. trail9) digeser mengikuti urutan baru
            read(p.clone()).or_else(|| {
                let ninth = read(p.with_file_name("trail9.txt")).or_else(|| {
                let eighth = read(p.with_file_name("trail8.txt")).or_else(|| {
                    let seventh = read(p.with_file_name("trail7.txt"))
                        .or_else(|| read(p.with_file_name("trail6.txt")).map(|i| if i >= 1 { i + 1 } else { i }));
                    // Robin pindah dari indeks 10 ke 2
                    seventh.map(|i| match i { 10 => 2, 2..=9 => i + 1, _ => i })
                });
                // Ji Xuan disisipkan di indeks 3
                eighth.map(|i| if i >= 3 { i + 1 } else { i })
                });
                // Kupu Waktu disisipkan di indeks 2, setelah LV.999
                ninth.map(|i| if i >= 2 { i + 1 } else { i })
            })
        })
        .filter(|&i| i < trails::LIST.len())
        .unwrap_or(0)
}

fn settings_path() -> Option<PathBuf> {
    Some(config()?.with_file_name("pengaturan.txt"))
}

fn save(kind: usize) {
    if let Some(p) = config() {
        if let Some(dir) = p.parent() { let _ = std::fs::create_dir_all(dir); }
        let _ = std::fs::write(p, kind.to_string());
    }
}

/// Menampilkan isi pixmap sebagai jendela transparan di posisi (x, y).
unsafe fn present(hwnd: HWND, pm: &Pixmap, x: i32, y: i32) {
    let (w, h) = (pm.width() as i32, pm.height() as i32);
    let screen = GetDC(null_mut());
    let mem = CreateCompatibleDC(screen);

    let mut info: BITMAPINFO = zeroed();
    info.bmiHeader.biSize = size_of::<BITMAPINFOHEADER>() as u32;
    info.bmiHeader.biWidth = w;
    info.bmiHeader.biHeight = -h; // baris dari atas ke bawah
    info.bmiHeader.biPlanes = 1;
    info.bmiHeader.biBitCount = 32;
    info.bmiHeader.biCompression = BI_RGB;

    let mut bits = null_mut();
    let bmp = CreateDIBSection(screen, &info, DIB_RGB_COLORS, &mut bits, null_mut(), 0);
    if !bmp.is_null() {
        let dst = std::slice::from_raw_parts_mut(bits as *mut u8, pm.data().len());
        // tiny-skia: RGBA, Windows: BGRA (sama-sama premultiplied)
        for (d, s) in dst.chunks_exact_mut(4).zip(pm.data().chunks_exact(4)) {
            d.copy_from_slice(&[s[2], s[1], s[0], s[3]]);
        }
        let old = SelectObject(mem, bmp);
        let pos = POINT { x, y };
        let size = SIZE { cx: w, cy: h };
        let src = POINT { x: 0, y: 0 };
        let blend = BLENDFUNCTION {
            BlendOp: AC_SRC_OVER as u8,
            BlendFlags: 0,
            SourceConstantAlpha: 255,
            AlphaFormat: AC_SRC_ALPHA as u8,
        };
        UpdateLayeredWindow(hwnd, screen, &pos, &size, mem, &src, 0, &blend, ULW_ALPHA);
        SelectObject(mem, old);
        DeleteObject(bmp);
    }
    DeleteDC(mem);
    ReleaseDC(null_mut(), screen);
}

/// Taruh overlay di urutan teratas tanpa mengambil fokus dari game.
unsafe fn raise(hwnd: HWND) {
    SetWindowPos(hwnd, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
}

fn main() {
    unsafe {
        SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        if ui::already_running() { return; }
        let instance = GetModuleHandleW(null());
        let class: Vec<u16> = "TouchTrail\0".encode_utf16().collect();
        let mut wc: WNDCLASSW = zeroed();
        wc.lpfnWndProc = Some(DefWindowProcW);
        wc.hInstance = instance;
        wc.lpszClassName = class.as_ptr();
        RegisterClassW(&wc);

        let overlay = || CreateWindowExW(
            WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE,
            class.as_ptr(), class.as_ptr(), WS_POPUP,
            0, 0, 1, 1, null_mut(), null_mut(), instance, null(),
        );
        let (hwnd, menu_hwnd) = (overlay(), overlay());
        if hwnd.is_null() || menu_hwnd.is_null() { return; }
        // menu tidak ikut terpotret, jadi latar di belakangnya aman dipotret berulang
        let live = SetWindowDisplayAffinity(menu_hwnd, WDA_EXCLUDEFROMCAPTURE) != 0;
        let mut grabbed = Instant::now();

        let seed = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|t| t.subsec_nanos())
            .unwrap_or(1);
        let scale = GetDpiForSystem() as f32 / 96.0;
        let mut masks = mask::Masks::new(scale, seed);
        let mut fx = trails::Fx::new(scale, seed);
        let mut menu = menu::Menu::new(scale);
        let mut ball = rasengan::Rasengan::new(scale, seed);
        let mut cards = ygo::Ygo::new(scale, seed);
        let mut wings = lv999::Lv999::new(scale, seed);
        let mut kupu = kupu::Kupu::new(scale, seed);
        let mut spec = spectrum::Spectrum::new(scale);
        let mut bird = jixuan::JiXuan::new(scale, seed);
        let mut melody = melody::Melody::new(scale, seed);
        let mut kind = load();
        let mut settings = config::load(settings_path().as_deref());
        let mut size = 1.0; // ukuran yang sedang diterapkan
        let mut blocked = false; // tekan yang dipakai untuk menggeser slider
        let tray_hwnd = tray::create();
        ui::create(kind);
        input::start();
        let mut last = Instant::now();
        let mut was_down = false;
        let mut visible = false;
        let mut obs = false; // Mode OBS sedang diterapkan
        let mut blank = false; // overlay selayar sudah dikosongkan
        let mut showing = false; // menu sudah tampil
        let mut raised = Instant::now();

        'run: loop {
            let mut msg: MSG = zeroed();
            while PeekMessageW(&mut msg, null_mut(), 0, 0, PM_REMOVE) != 0 {
                if msg.message == WM_QUIT { break 'run; }
                DispatchMessageW(&msg);
            }
            // Mode OBS: overlay jadi jendela biasa selayar penuh, supaya muncul di Window Capture
            if OBS.load(SeqCst) != obs {
                obs = !obs;
                ShowWindow(hwnd, SW_HIDE); // gaya jendela diganti selagi tersembunyi
                (visible, blank) = (false, false);
                let listing = if obs { WS_EX_APPWINDOW } else { WS_EX_TOOLWINDOW };
                let style = WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOPMOST | WS_EX_NOACTIVATE | listing;
                SetWindowLongW(hwnd, GWL_EXSTYLE, style as i32);
                let name = if obs { "TouchTrail Overlay" } else { "TouchTrail" };
                let name: Vec<u16> = name.encode_utf16().chain([0]).collect();
                SetWindowTextW(hwnd, name.as_ptr());
            }
            // Ctrl + Alt + Q untuk keluar
            if down(VK_CONTROL) && down(VK_MENU) && down(b'Q' as u16) { break; }

            let dt = last.elapsed().as_secs_f32().min(0.05);
            last = Instant::now();
            let cfg = settings[kind];
            if cfg.size != size {
                size = cfg.size;
                let d = scale * size;
                masks.set_scale(d);
                fx.set_scale(d);
                cards.set_scale(d);
                ball.set_scale(d);
                spec.set_scale(d);
                wings.set_scale(d);
                kupu.set_scale(d);
                melody.set_scale(d);
                bird.set_scale(d);
            }
            // panjang memperlambat waktu efek; fade hanya berlaku setelah tombol dilepas
            let t = dt / (cfg.length * if was_down && !blocked { 1.0 } else { cfg.fade });
            masks.update(t);
            fx.update(t);
            cards.update(t);
            ball.update(t);
            spec.update(t);
            wings.update(t, dt);
            if kind == trails::KUPU { kupu.sizes = [cfg.clock, cfg.bros, cfg.wing]; }
            kupu.update(t, dt);
            melody.update(t, dt);
            (bird.amount, bird.speed) = (cfg.amount, cfg.speed);
            bird.update(t);

            // game sering menaruh jendelanya di atas overlay, jadi naikkan lagi secara berkala
            if (visible || showing) && raised.elapsed() >= Duration::from_millis(250) {
                raised = Instant::now();
                raise(hwnd);
                if showing { raise(menu_hwnd); } // menu tetap di atas trail
            }

            let mut p = POINT { x: 0, y: 0 };
            let has_cursor = GetCursorPos(&mut p) != 0;

            // Menu pilihan trail
            let mut close = None;
            for ev in input::take() {
                match ev {
                    Ev::Open(x, y) => {
                        let mut mi: MONITORINFO = zeroed();
                        mi.cbSize = size_of::<MONITORINFO>() as u32;
                        GetMonitorInfoW(MonitorFromPoint(POINT { x, y }, MONITOR_DEFAULTTONEAREST), &mut mi);
                        let r = mi.rcWork;
                        let (w, h) = (menu.width(), menu.height());
                        let mx = (x - w / 2).min(r.right - w).max(r.left);
                        let my = (y - h / 2).min(r.bottom - h).max(r.top);
                        menu.open(mx, my, kind);
                        // dibuka lagi selagi animasi tutup: sembunyikan dulu agar tidak ikut terpotret
                        if showing {
                            ShowWindow(menu_hwnd, SW_HIDE);
                            DwmFlush();
                        }
                        menu.capture();
                        raised = Instant::now() - Duration::from_secs(1); // naikkan di frame berikutnya
                        close = None;
                        showing = true;
                    }
                    Ev::Press(y) => menu.press(y),
                    Ev::Release(x, y) => close = menu.release(x, y).or(close),
                    Ev::Wheel(delta) => menu.scroll(delta),
                    Ev::Cancel => close = Some(false),
                    Ev::Toggle => tray::toggle(tray_hwnd),
                    Ev::Select(i) => {
                        kind = i;
                        save(kind);
                    }
                    Ev::Set(field, v) => settings[kind].set(field, v),
                    Ev::Reset => {
                        settings[kind] = config::DEFAULT;
                        config::save(settings_path().as_deref(), &settings);
                    }
                    Ev::ResetTune => melody.reset_tune(),
                    Ev::Commit => config::save(settings_path().as_deref(), &settings),
                }
            }
            if showing {
                if !menu.closing() {
                    if down(VK_ESCAPE) { close = Some(false); }
                    if !ENABLED.load(SeqCst) { close = Some(false); }
                    if has_cursor { menu.motion(p.y); }
                }
                menu.update(dt);
                if !menu.closing() {
                    kind = menu.selected(); // yang di tengah = aktif
                    if let Some(keep) = close {
                        if !keep { kind = menu.original(); }
                        save(kind);
                        // mouse langsung bisa dipakai lagi selagi animasi tutup berjalan
                        MENU_OPEN.store(false, SeqCst);
                        menu.close(keep);
                    }
                }
                if menu.closed() {
                    showing = false;
                    ShowWindow(menu_hwnd, SW_HIDE);
                } else {
                    // potret ulang sekitar 30 fps supaya pembiasan mengikuti layar
                    if live && grabbed.elapsed() >= Duration::from_millis(33) {
                        grabbed = Instant::now();
                        menu.capture();
                    }
                    if let Some(pm) = menu.draw() {
                        present(menu_hwnd, &pm, menu.x, menu.y);
                        // tampilkan setelah digambar, supaya isi lama tidak berkedip sebelum animasi
                        ShowWindow(menu_hwnd, SW_SHOWNOACTIVATE);
                    }
                }
            }

            // Trail
            let enabled = ENABLED.load(SeqCst);
            ui::sync(kind, enabled, settings[kind]);
            if !enabled {
                masks.clear();
                fx.clear();
                cards.clear();
                ball.clear();
                spec.clear();
                wings.clear();
                kupu.clear();
                melody.clear();
                bird.clear();
            } else if kind == trails::YUGIOH && !showing {
                cards.prepare();
            }
            // audio dibuka setelah menu ditutup, supaya scroll menu tidak tersendat
            if !showing { spec.listen(enabled && kind == trails::SPECTRUM, dt); }
            if !showing { melody.listen(enabled && kind == trails::MELODY, dt); }
            if has_cursor {
                let is_down = down(VK_LBUTTON);
                if is_down && !was_down { blocked = ui::on_slider(p); }
                if is_down && !blocked && enabled && !down(VK_RBUTTON) && !MENU_OPEN.load(SeqCst) {
                    let (x, y) = (p.x as f32, p.y as f32);
                    match kind {
                        0 => masks.drag(x, y, !was_down),
                        trails::LV999 => wings.drag(x, y, !was_down),
                        trails::KUPU => kupu.drag(x, y, !was_down),
                        trails::YUGIOH => cards.drag(x, y, !was_down),
                        trails::RASENGAN => ball.drag(x, y, !was_down),
                        trails::SPECTRUM => spec.drag(x, y, !was_down),
                        trails::MELODY => melody.drag(x, y, !was_down),
                        trails::JIXUAN => bird.drag(x, y, !was_down),
                        _ => fx.drag(kind, x, y, !was_down),
                    }
                }
                was_down = is_down;
            }

            let found = bounds(&masks, fx.points().chain(cards.points()).chain(ball.points()).chain(spec.points()).chain(wings.points()).chain(kupu.points()).chain(melody.points()).chain(bird.points()), 70.0 * scale * size);
            let active = found.is_some();
            // Mode OBS: ukuran tetap selayar utama, dan sekali digambar kosong saat efek habis
            let frame = if !obs {
                found
            } else if active || !blank {
                Some((0, 0, GetSystemMetrics(SM_CXSCREEN) as u32, GetSystemMetrics(SM_CYSCREEN) as u32))
            } else {
                None
            };
            match frame {
                Some((x, y, w, h)) => {
                    if let Some(mut pm) = Pixmap::new(w, h) {
                        masks.draw(&mut pm, x as f32, y as f32);
                        fx.draw(&mut pm, x as f32, y as f32);
                        cards.draw(&mut pm, x as f32, y as f32);
                        ball.draw(&mut pm, x as f32, y as f32);
                        spec.draw(&mut pm, x as f32, y as f32);
                        wings.draw(&mut pm, x as f32, y as f32);
                        kupu.draw(&mut pm, x as f32, y as f32);
                        melody.draw(&mut pm, x as f32, y as f32);
                        bird.draw(&mut pm, x as f32, y as f32);
                        present(hwnd, &pm, x, y);
                        blank = !active;
                        if !visible {
                            ShowWindow(hwnd, SW_SHOWNOACTIVATE);
                            raise(hwnd);
                            if showing { raise(menu_hwnd); }
                            visible = true;
                        }
                    }
                    DwmFlush(); // ikuti refresh rate layar
                }
                None => {
                    if visible && !obs {
                        ShowWindow(hwnd, SW_HIDE);
                        visible = false;
                    }
                    thread::sleep(Duration::from_millis(8));
                }
            }
        }
        tray::remove(tray_hwnd);
    }
}

/// Gabungan area topeng dan trail lainnya.
fn bounds(masks: &mask::Masks, points: impl Iterator<Item = (f32, f32)>, pad: f32) -> Option<(i32, i32, u32, u32)> {
    let mut b = masks.bounds().map(|(x, y, w, h)| (x as f32, y as f32, x as f32 + w as f32, y as f32 + h as f32));
    for (x, y) in points {
        let (l, t, r, bt) = b.unwrap_or((x - pad, y - pad, x + pad, y + pad));
        b = Some((l.min(x - pad), t.min(y - pad), r.max(x + pad), bt.max(y + pad)));
    }
    b.map(|(l, t, r, bt)| {
        let (l, t) = (l.floor(), t.floor());
        (l as i32, t as i32, (r - l).min(8000.0) as u32, (bt - t).min(8000.0) as u32)
    })
}
