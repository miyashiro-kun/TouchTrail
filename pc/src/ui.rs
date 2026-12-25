//! Jendela utama tanpa bingkai: bilah atas (logo, tab, tombol jendela), carousel trail, dan pengaturan.
use crate::{config::{self, Cfg}, input::{self, Ev}, mask::solid, trails::LIST};
use std::{mem::{size_of, zeroed}, path::PathBuf, ptr::{null, null_mut}, sync::{atomic::{AtomicPtr, Ordering::SeqCst}, Mutex}};
use tiny_skia::*;
use windows_sys::Win32::{
    Foundation::{HWND, LPARAM, LRESULT, POINT, RECT, WPARAM},
    Graphics::Gdi::*,
    System::Registry::*,
    System::LibraryLoader::GetModuleHandleW,
    UI::{Controls::Dialogs::*, HiDpi::GetDpiForSystem, Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
};

const CLASS: &str = "TouchTrailMain";
const WM_SHOW: u32 = WM_APP + 2;
const ANIM: usize = 1;
const HOLD: usize = 2;
const WIPE: usize = 3;
const WIPE_S: f32 = 0.45; // lama transisi tab (detik)
const START_W: f32 = 960.0;
const START_H: f32 = 620.0;
const MIN_W: f32 = 760.0;
const MIN_H: f32 = 590.0;
const BAR: f32 = 64.0;

const BG: [u8; 3] = [0xF3, 0xF5, 0xF7];
const WHITE: [u8; 3] = [0xFF, 0xFF, 0xFF];
const BLUE: [u8; 3] = [0x2F, 0x80, 0xED];
const INK: [u8; 3] = [0x1F, 0x3A, 0x4D];
const GREY: [u8; 3] = [0x78, 0x84, 0x90];
const LINE: [u8; 3] = [0xDD, 0xE1, 0xE6];
const BONE: [u8; 3] = [0xC9, 0xCF, 0xD6];
const RED: [u8; 3] = [0xE5, 0x48, 0x4D];

#[derive(Clone, Copy, PartialEq)]
enum Hit { Tab(usize), Min, Tray, Max, Close, Card(usize), Dot(usize), Apply, Toggle, Slider(usize), Reset, Auto }

#[derive(Clone, Copy, PartialEq)]
enum Press { Slider(usize), Card(usize, f32) } // Card: indeks dan x awal

const SLIDERS: [&str; 8] = ["Ukuran", "Panjang jejak", "Waktu fade", "Partikel", "Kepakan",
    "Ukuran jam", "Ukuran bros tap", "Ukuran sayap"];

struct View {
    kind: usize, enabled: bool, cfg: Cfg, tab: usize, focus: usize, pos: f32,
    hover: Option<Hit>, press: Option<Press>, w: f32, h: f32,
    covers: Vec<Option<Pixmap>>, logo: Option<Pixmap>,
    frame: Vec<u8>, old: Vec<u8>, since: Option<std::time::Instant>, back: bool,
    auto: bool,
}
static VIEW: Mutex<View> = Mutex::new(View {
    kind: 0, enabled: true, cfg: config::DEFAULT, tab: 0, focus: 0, pos: 0.0,
    hover: None, press: None, w: START_W, h: START_H, covers: Vec::new(), logo: None,
    frame: Vec::new(), old: Vec::new(), since: None, back: false,
    auto: false,
});
static WINDOW: AtomicPtr<core::ffi::c_void> = AtomicPtr::new(null_mut());

fn wide(s: &str) -> Vec<u16> { s.encode_utf16().chain([0]).collect() }
fn scale() -> f32 { unsafe { GetDpiForSystem() as f32 / 96.0 } }

fn cover_path(i: usize) -> Option<PathBuf> {
    Some(PathBuf::from(std::env::var_os("APPDATA")?).join("TouchTrail").join("sampul").join(LIST[i].0))
}

const RUN_KEY: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";

/// true bila TouchTrail terdaftar untuk dijalankan saat pengguna masuk Windows.
fn autostart() -> bool {
    unsafe {
        RegGetValueW(HKEY_CURRENT_USER, wide(RUN_KEY).as_ptr(), wide("TouchTrail").as_ptr(),
            RRF_RT_REG_SZ, null_mut(), null_mut(), null_mut()) == 0
    }
}

fn set_autostart(on: bool) {
    let (key, name) = (wide(RUN_KEY), wide("TouchTrail"));
    unsafe {
        if !on {
            RegDeleteKeyValueW(HKEY_CURRENT_USER, key.as_ptr(), name.as_ptr());
        } else if let Ok(exe) = std::env::current_exe() {
            let command = wide(&format!("\"{}\" --tray", exe.display()));
            RegSetKeyValueW(HKEY_CURRENT_USER, key.as_ptr(), name.as_ptr(), REG_SZ,
                command.as_ptr().cast(), (command.len() * 2) as u32);
        }
    }
}

fn decode(bytes: &[u8]) -> Option<Pixmap> {
    let img = image::load_from_memory(bytes).ok()?.thumbnail(1000, 1000).to_rgba8();
    let mut pm = Pixmap::new(img.width(), img.height())?;
    for (d, p) in pm.pixels_mut().iter_mut().zip(img.pixels()) {
        *d = ColorU8::from_rgba(p[0], p[1], p[2], p[3]).premultiply();
    }
    Some(pm)
}

/// Sampul pilihan pengguna; bila tidak ada, sampul bawaan (kalau trailnya punya).
fn cover(i: usize) -> Option<Pixmap> {
    cover_path(i).and_then(|p| std::fs::read(p).ok()).and_then(|b| decode(&b))
        .or_else(|| (i == crate::trails::KUPU).then(|| decode(include_bytes!("../assets/kupu_cover.webp"))).flatten())
}

/// Tinggi area carousel.
fn car_h(v: &View) -> f32 { (v.h - BAR - 200.0).clamp(240.0, 360.0) }

/// Kartu carousel MD3 (hero di tengah): lebar mengecil menjauhi tengah.
fn cards(v: &View) -> Vec<[f32; 4]> {
    let (big, mid, small) = (v.w * 0.42, v.w * 0.18, 56.0);
    let lerp = |a: f32, b: f32, t: f32| a + (b - a) * t;
    let widths: Vec<f32> = (0..LIST.len()).map(|i| {
        let d = (i as f32 - v.pos).abs();
        if d <= 1.0 { lerp(big, mid, d) } else if d <= 2.0 { lerp(mid, small, d - 1.0) } else { small }
    }).collect();
    let center = |i: usize| widths[..i].iter().sum::<f32>() + i as f32 * 8.0 + widths[i] / 2.0;
    let a = v.pos.floor() as usize;
    let b = (a + 1).min(LIST.len() - 1);
    let mut x = v.w / 2.0 - lerp(center(a), center(b), v.pos - a as f32);
    widths.iter().map(|&w| { let r = [x, BAR + 32.0, w, car_h(v)]; x += w + 8.0; r }).collect()
}

fn panel(v: &View) -> [f32; 4] { let w = (v.w - 64.0).min(640.0); [(v.w - w) / 2.0, BAR + 24.0, w, 480.0] }

/// Semua area yang bisa diklik; yang lebih dulu menang.
fn zones(v: &View) -> Vec<(Hit, [f32; 4])> {
    let w = v.w;
    let mut z = vec![
        (Hit::Tab(0), [190.0, 0.0, 80.0, BAR]), (Hit::Tab(1), [270.0, 0.0, 90.0, BAR]),
        (Hit::Min, [w - 184.0, 0.0, 46.0, BAR]), (Hit::Tray, [w - 138.0, 0.0, 46.0, BAR]),
        (Hit::Max, [w - 92.0, 0.0, 46.0, BAR]), (Hit::Close, [w - 46.0, 0.0, 46.0, BAR]),
    ];
    if v.tab == 0 {
        let h = car_h(v);
        z.extend(cards(v).into_iter().enumerate().map(|(i, r)| (Hit::Card(i), r)));
        let x = w / 2.0 - LIST.len() as f32 * 10.0;
        z.extend((0..LIST.len()).map(|i| (Hit::Dot(i), [x + i as f32 * 20.0, BAR + 48.0 + h, 20.0, 20.0])));
        z.push((Hit::Apply, [w / 2.0 - 90.0, BAR + 92.0 + h, 180.0, 44.0]));
    } else {
        let [x, y, pw, _] = panel(v);
        z.push((Hit::Toggle, [x + 16.0, y + 16.0, pw - 32.0, 56.0]));
        // lebih dari tiga slider: dua kolom, jadi tinggi panel tetap
        let fields: &[usize] = match v.kind {
            crate::trails::JIXUAN => &[0, 1, 2, 3, 4],
            crate::trails::KUPU => &[0, 1, 2, 5, 6, 7],
            _ => &[0, 1, 2],
        };
        let cols = if fields.len() > 3 { 2 } else { 1 };
        let cw = (pw - 32.0 - (cols - 1) as f32 * 16.0) / cols as f32;
        z.extend(fields.iter().enumerate().map(|(i, &field)| (Hit::Slider(field), [x + 16.0 + (i % cols) as f32 * (cw + 16.0), y + 162.0 + (i / cols) as f32 * 64.0, cw, 32.0])));
        z.push((Hit::Reset, [x + pw - 200.0, y + 364.0, 180.0, 36.0]));
        z.push((Hit::Auto, [x + 16.0, y + 412.0, pw - 32.0, 56.0]));
    }
    z
}

fn hit_at(v: &View, x: f32, y: f32) -> Option<Hit> {
    zones(v).into_iter().find(|(_, [l, t, w, h])| x >= *l && x < l + w && y >= *t && y < t + h).map(|z| z.0)
}

fn track([x, _, w, _]: [f32; 4]) -> (f32, f32) { (x + 12.0, x + w - 12.0) }

pub unsafe fn already_running() -> bool {
    let other = FindWindowW(wide(CLASS).as_ptr(), null());
    if other.is_null() { return false; }
    let mut pid = 0;
    GetWindowThreadProcessId(other, &mut pid);
    AllowSetForegroundWindow(pid);
    PostMessageW(other, WM_SHOW, 0, 0);
    true
}

pub unsafe fn create(kind: usize) {
    {
        let mut v = VIEW.lock().unwrap();
        (v.kind, v.focus, v.pos) = (kind, kind, kind as f32);
        v.covers = (0..LIST.len()).map(cover).collect();
        v.logo = decode(include_bytes!("../assets/icon.png"));
        v.auto = autostart();
    }
    let instance = GetModuleHandleW(null());
    let class = wide(CLASS);
    let mut wc: WNDCLASSW = zeroed();
    wc.style = CS_HREDRAW | CS_VREDRAW;
    wc.lpfnWndProc = Some(proc);
    wc.hInstance = instance;
    wc.lpszClassName = class.as_ptr();
    wc.hIcon = LoadIconW(instance, 1 as *const u16);
    wc.hCursor = LoadCursorW(null_mut(), IDC_ARROW);
    RegisterClassW(&wc);
    let mut work: RECT = zeroed();
    SystemParametersInfoW(SPI_GETWORKAREA, 0, &mut work as *mut RECT as *mut _, 0);
    let w = ((START_W * scale()) as i32).min(work.right - work.left);
    let h = ((START_H * scale()) as i32).min(work.bottom - work.top);
    let hwnd = CreateWindowExW(0, class.as_ptr(), wide("TouchTrail").as_ptr(), WS_OVERLAPPEDWINDOW,
        work.left + (work.right - work.left - w) / 2, work.top + (work.bottom - work.top - h) / 2, w, h,
        null_mut(), null_mut(), instance, null());
    if hwnd.is_null() { return; }
    // jendela tanpa bingkai: minta sudut membulat Windows 11 secara eksplisit
    // (33 = DWMWA_WINDOW_CORNER_PREFERENCE, 2 = DWMWCP_ROUND; diabaikan di Windows 10)
    let corner: i32 = 2;
    windows_sys::Win32::Graphics::Dwm::DwmSetWindowAttribute(hwnd, 33, &corner as *const i32 as *const _, 4);
    WINDOW.store(hwnd, SeqCst);
    // dijalankan otomatis oleh Windows: langsung diam di tray
    let hidden = std::env::args().any(|a| a == "--tray");
    if !hidden { show(); }
}

pub unsafe fn show() {
    let hwnd = WINDOW.load(SeqCst);
    if hwnd.is_null() { return; }
    ShowWindow(hwnd, if IsIconic(hwnd) != 0 { SW_RESTORE } else { SW_SHOW });
    SetForegroundWindow(hwnd);
}

/// true bila titik berada di bilah atas, kartu, atau slider, supaya tahan klik di sana tidak memunculkan trail.
pub unsafe fn on_slider(mut p: POINT) -> bool {
    let hwnd = WINDOW.load(SeqCst);
    if hwnd.is_null() || WindowFromPoint(p) != hwnd || ScreenToClient(hwnd, &mut p) == 0 { return false; }
    let (x, y) = (p.x as f32 / scale(), p.y as f32 / scale());
    y < BAR || matches!(hit_at(&VIEW.lock().unwrap(), x, y), Some(Hit::Card(_) | Hit::Slider(_)))
}

pub unsafe fn sync(kind: usize, enabled: bool, cfg: Cfg) {
    {
        let mut v = VIEW.lock().unwrap();
        if v.kind == kind && v.enabled == enabled && v.cfg == cfg { return; }
        if v.kind != kind { v.focus = kind; }
        (v.kind, v.enabled, v.cfg) = (kind, enabled, cfg);
    }
    let hwnd = WINDOW.load(SeqCst);
    SetTimer(hwnd, ANIM, 15, None);
    InvalidateRect(hwnd, null(), 0);
}

fn ink(c: [u8; 3], a: f32) -> Paint<'static> { solid(c[0], c[1], c[2], a) }

fn rounded(pm: &mut Pixmap, [x, y, w, h]: [f32; 4], r: f32, fill: &Paint, edge: Option<&Paint>, s: f32) {
    if w < 2.0 || h < 2.0 { return; }
    let r = r.min(w / 2.0).min(h / 2.0);
    let k = r * 0.4477; // busur lingkaran dengan kurva kubik
    let mut p = PathBuilder::new();
    p.move_to(x + r, y);
    p.line_to(x + w - r, y);
    p.cubic_to(x + w - k, y, x + w, y + k, x + w, y + r);
    p.line_to(x + w, y + h - r);
    p.cubic_to(x + w, y + h - k, x + w - k, y + h, x + w - r, y + h);
    p.line_to(x + r, y + h);
    p.cubic_to(x + k, y + h, x, y + h - k, x, y + h - r);
    p.line_to(x, y + r);
    p.cubic_to(x, y + k, x + k, y, x + r, y);
    p.close();
    let Some(path) = p.finish() else { return };
    let ts = Transform::from_scale(s, s);
    pm.fill_path(&path, fill, FillRule::Winding, ts, None);
    if let Some(edge) = edge {
        pm.stroke_path(&path, edge, &Stroke { width: 1.0, ..Default::default() }, ts, None);
    }
}

fn dot(pm: &mut Pixmap, x: f32, y: f32, r: f32, p: &Paint, s: f32) {
    if let Some(path) = PathBuilder::from_circle(x, y, r) {
        pm.fill_path(&path, p, FillRule::Winding, Transform::from_scale(s, s), None);
    }
}

fn line(pm: &mut Pixmap, pts: &[(f32, f32)], c: [u8; 3], s: f32) {
    let mut b = PathBuilder::new();
    for (i, &(x, y)) in pts.iter().enumerate() { if i == 0 { b.move_to(x, y) } else { b.line_to(x, y) } }
    let Some(path) = b.finish() else { return };
    let stroke = Stroke { width: 1.5, line_cap: LineCap::Round, line_join: LineJoin::Round, ..Default::default() };
    pm.stroke_path(&path, &ink(c, 1.0), &stroke, Transform::from_scale(s, s), None);
}

/// Gambar mengisi penuh kotak (dipotong di tengah), dengan sudut membulat.
fn picture(pm: &mut Pixmap, img: &Pixmap, rect: [f32; 4], r: f32, s: f32) {
    let [x, y, w, h] = rect;
    let (iw, ih) = (img.width() as f32, img.height() as f32);
    let k = (w / iw).max(h / ih);
    let ts = Transform::from_row(k, 0.0, 0.0, k, x + (w - iw * k) / 2.0, y + (h - ih * k) / 2.0);
    let paint = Paint { shader: Pattern::new(img.as_ref(), SpreadMode::Pad, FilterQuality::Bilinear, 1.0, ts), anti_alias: true, ..Default::default() };
    rounded(pm, rect, r, &paint, None, s);
}

fn shapes(v: &View, s: f32) -> Option<Pixmap> {
    let mut pm = Pixmap::new((v.w * s).round() as u32, (v.h * s).round() as u32)?;
    pm.fill(Color::from_rgba8(BG[0], BG[1], BG[2], 255));
    rounded(&mut pm, [0.0, 0.0, v.w, BAR], 0.0, &ink(WHITE, 1.0), None, s);
    rounded(&mut pm, [0.0, BAR - 1.0, v.w, 2.0], 0.0, &ink(LINE, 1.0), None, s);
    if let Some(logo) = &v.logo { picture(&mut pm, logo, [20.0, 16.0, 32.0, 32.0], 8.0, s); }
    let cards = cards(v);
    for (hit, r) in zones(v) {
        let [x, y, w, h] = r;
        let (cx, cy, over) = (x + w / 2.0, y + h / 2.0, v.hover == Some(hit));
        match hit {
            Hit::Tab(t) => if t == v.tab { rounded(&mut pm, [x + 16.0, BAR - 4.0, w - 32.0, 4.0], 2.0, &ink(BLUE, 1.0), None, s); },
            Hit::Min | Hit::Tray | Hit::Max | Hit::Close => {
                if over { rounded(&mut pm, r, 0.0, &ink(if hit == Hit::Close { RED } else { INK }, if hit == Hit::Close { 0.2 } else { 0.08 }), None, s); }
                match hit {
                    Hit::Min => line(&mut pm, &[(cx - 6.0, cy), (cx + 6.0, cy)], INK, s),
                    Hit::Tray => {
                        line(&mut pm, &[(cx, cy - 7.0), (cx, cy + 2.0)], INK, s);
                        line(&mut pm, &[(cx - 4.0, cy - 2.0), (cx, cy + 2.0), (cx + 4.0, cy - 2.0)], INK, s);
                        line(&mut pm, &[(cx - 7.0, cy + 6.0), (cx + 7.0, cy + 6.0)], INK, s);
                    }
                    Hit::Max => line(&mut pm, &[(cx - 5.0, cy - 5.0), (cx + 5.0, cy - 5.0), (cx + 5.0, cy + 5.0), (cx - 5.0, cy + 5.0), (cx - 5.0, cy - 5.0)], INK, s),
                    _ => {
                        line(&mut pm, &[(cx - 5.0, cy - 5.0), (cx + 5.0, cy + 5.0)], INK, s);
                        line(&mut pm, &[(cx + 5.0, cy - 5.0), (cx - 5.0, cy + 5.0)], INK, s);
                    }
                }
            }
            Hit::Card(i) => {
                let [x, y, w, h] = cards[i];
                if x > v.w || x + w < 0.0 { continue; }
                if let Some(Some(img)) = v.covers.get(i) {
                    picture(&mut pm, img, cards[i], 28.0, s);
                    let stops = vec![GradientStop::new(0.55, Color::TRANSPARENT), GradientStop::new(1.0, Color::from_rgba8(0, 0, 0, 170))];
                    if let Some(shader) = LinearGradient::new(Point::from_xy(x, y), Point::from_xy(x, y + h), stops, SpreadMode::Pad, Transform::identity()) {
                        rounded(&mut pm, cards[i], 28.0, &Paint { shader, anti_alias: true, ..Default::default() }, None, s);
                    }
                } else {
                    // skeleton
                    rounded(&mut pm, cards[i], 28.0, &ink(LINE, 1.0), None, s);
                    dot(&mut pm, x + w / 2.0, y + h * 0.38, (w * 0.16).min(44.0), &ink(BONE, 1.0), s);
                    rounded(&mut pm, [x + 20.0, y + h - 76.0, w - 40.0, 10.0], 5.0, &ink(BONE, 1.0), None, s);
                }
            }
            Hit::Dot(i) => if i == v.focus {
                dot(&mut pm, cx, cy, 6.0, &ink(BLUE, 1.0), s);
                dot(&mut pm, cx, cy, 4.0, &ink(BG, 1.0), s);
            } else { dot(&mut pm, cx, cy, 3.0, &ink(BONE, 1.0), s); },
            Hit::Apply => rounded(&mut pm, r, 22.0, &ink(if v.focus == v.kind { BONE } else { BLUE }, if over { 0.88 } else { 1.0 }), None, s),
            Hit::Toggle => {
                rounded(&mut pm, panel(v), 24.0, &ink(WHITE, 1.0), None, s);
                let tx = x + w - 60.0;
                rounded(&mut pm, [tx, cy - 16.0, 52.0, 32.0], 16.0, &ink(if v.enabled { BLUE } else { BONE }, 1.0), None, s);
                dot(&mut pm, tx + if v.enabled { 36.0 } else { 16.0 }, cy, 12.0, &ink(WHITE, 1.0), s);
            }
            Hit::Auto => {
                let tx = x + w - 60.0;
                rounded(&mut pm, [tx, cy - 16.0, 52.0, 32.0], 16.0, &ink(if v.auto { BLUE } else { BONE }, 1.0), None, s);
                dot(&mut pm, tx + if v.auto { 36.0 } else { 16.0 }, cy, 12.0, &ink(WHITE, 1.0), s);
            }
            Hit::Slider(i) => {
                let (a, b) = track(r);
                let k = a + (v.cfg.get(i) - config::min(i)) / (config::MAX - config::min(i)) * (b - a);
                rounded(&mut pm, [a, cy - 2.0, b - a, 4.0], 2.0, &ink(LINE, 1.0), None, s);
                rounded(&mut pm, [a, cy - 2.0, k - a, 4.0], 2.0, &ink(BLUE, 1.0), None, s);
                dot(&mut pm, k, cy, 10.0, &ink(BLUE, 1.0), s);
            }
            Hit::Reset => rounded(&mut pm, r, 18.0, &ink(BLUE, if over { 0.14 } else { 0.07 }), None, s),
        }
    }
    Some(pm)
}

struct Label { text: String, rect: [f32; 4], size: f32, bold: bool, color: [u8; 3], align: u32 }

fn labels(v: &View) -> Vec<Label> {
    let l = |t: &str, rect, size, bold, color, align| Label { text: t.into(), rect, size, bold, color, align };
    let mut out = vec![l("TouchTrail", [62.0, 0.0, 120.0, BAR], 20.0, true, INK, LEFT)];
    for (hit, r) in zones(v) {
        let [x, y, w, h] = r;
        match hit {
            Hit::Tab(t) => out.push(l(["Trail", "Setting"][t], r, 15.0, t == v.tab, if t == v.tab { BLUE } else { INK }, CENTER)),
            Hit::Card(i) if w >= 100.0 && x < v.w && x + w > 0.0 => {
                let color = if matches!(v.covers.get(i), Some(Some(_))) { WHITE } else { INK };
                out.push(l(LIST[i].0, [x + 20.0, y + h - 52.0, w - 40.0, 30.0], 18.0, true, color, LEFT));
            }
            Hit::Apply => out.push(l(if v.focus == v.kind { "Sedang dipakai" } else { "Terapkan" }, r, 15.0, true, WHITE, CENTER)),
            Hit::Toggle => out.push(l("Trail aktif di seluruh layar", r, 16.0, false, INK, LEFT)),
            Hit::Slider(i) => {
                let rect = [x + 12.0, y - 22.0, w - 24.0, 22.0];
                out.push(l(SLIDERS[i], rect, 14.0, false, GREY, LEFT));
                out.push(l(&format!("{:.2}×", v.cfg.get(i)), rect, 14.0, true, BLUE, RIGHT));
            }
            Hit::Auto => out.push(l("Jalankan saat Windows menyala", r, 16.0, false, INK, LEFT)),
            Hit::Reset => out.push(l("Kembalikan bawaan", r, 14.0, true, BLUE, CENTER)),
            _ => {}
        }
    }
    if v.tab == 0 {
        out.push(l("Tahan klik pada kartu untuk ganti sampul.", [0.0, BAR + 144.0 + car_h(v), v.w, 20.0], 12.0, false, GREY, CENTER));
    } else {
        let [x, y, w, _] = panel(v);
        out.push(l(&format!("Pengaturan {}", LIST[v.kind].0), [x + 28.0, y + 90.0, w - 56.0, 30.0], 18.0, true, INK, LEFT));
    }
    out
}

const LEFT: u32 = 0;
const CENTER: u32 = 1;
const RIGHT: u32 = 2;

unsafe fn text(dc: HDC, s: f32, label: &str, [x, y, w, h]: [f32; 4], size: f32, bold: bool, rgb: [u8; 3], align: u32) {
    let font = CreateFontW(-((size * s) as i32), 0, 0, 0, if bold { 600 } else { 400 }, 0, 0, 0, 1, 0, 0, 5, 0, wide("Segoe UI").as_ptr());
    let old = SelectObject(dc, font);
    SetTextColor(dc, rgb[0] as u32 | (rgb[1] as u32) << 8 | (rgb[2] as u32) << 16);
    let mut r = RECT { left: (x * s) as i32, top: (y * s) as i32, right: ((x + w) * s) as i32, bottom: ((y + h) * s) as i32 };
    let t = wide(label);
    let align = [DT_LEFT, DT_CENTER, DT_RIGHT][align as usize];
    DrawTextW(dc, t.as_ptr(), -1, &mut r, align | DT_VCENTER | DT_SINGLELINE | DT_NOPREFIX | DT_END_ELLIPSIS);
    SelectObject(dc, old);
    DeleteObject(font);
}

/// Transisi tab: isi baru tersingkap di balik jejak cahaya bergelombang. Piksel BGRA.
fn wipe(new: &mut [u8], old: &[u8], w: usize, top: usize, t: f32, back: bool) {
    let h = new.len() / 4 / w;
    let (wf, ease) = (w as f32, t * t * (3.0 - 2.0 * t));
    let (amp, tail) = (wf * 0.05, wf * 0.22);
    for y in top..h {
        let k = y as f32 / h as f32;
        let edge = ease * (wf + 2.0 * amp + tail) - amp + (k * 9.0 + t * 7.0).sin() * amp;
        // warna jejak: biru di atas, ungu di bawah (urutan B, G, R)
        let glow = [0xED as f32 + k * 8.0, 0x80 as f32 - k * 50.0, 0x2F as f32 + k * 120.0];
        for x in 0..w {
            let i = (y * w + x) * 4;
            let d = if back { (w - 1 - x) as f32 } else { x as f32 } - edge;
            if d > 0.0 {
                new[i..i + 4].copy_from_slice(&old[i..i + 4]);
            } else if d > -tail {
                let a = (1.0 + d / tail).powi(3);
                let core = if d > -3.0 { 1.0 } else { 0.0 }; // tepi putih terang
                for c in 0..3 {
                    let mixed = new[i + c] as f32 * (1.0 - a) + glow[c] * a;
                    new[i + c] = (mixed + (255.0 - mixed) * core) as u8;
                }
            }
        }
    }
}

unsafe fn paint(hwnd: HWND) {
    let mut ps: PAINTSTRUCT = zeroed();
    let screen = BeginPaint(hwnd, &mut ps);
    let s = scale();
    let mut v = VIEW.lock().unwrap();
    if let Some(pm) = shapes(&v, s) {
        let (w, h) = (pm.width() as i32, pm.height() as i32);
        let dc = CreateCompatibleDC(screen);
        let mut info: BITMAPINFO = zeroed();
        info.bmiHeader.biSize = size_of::<BITMAPINFOHEADER>() as u32;
        info.bmiHeader.biWidth = w;
        info.bmiHeader.biHeight = -h;
        info.bmiHeader.biPlanes = 1;
        info.bmiHeader.biBitCount = 32;
        let mut bits = null_mut();
        let bmp = CreateDIBSection(screen, &info, DIB_RGB_COLORS, &mut bits, null_mut(), 0);
        if !bmp.is_null() {
            let dst = std::slice::from_raw_parts_mut(bits as *mut u8, pm.data().len());
            for (d, p) in dst.chunks_exact_mut(4).zip(pm.data().chunks_exact(4)) {
                d.copy_from_slice(&[p[2], p[1], p[0], 255]);
            }
            let old = SelectObject(dc, bmp);
            SetBkMode(dc, 1); // transparan

            for l in labels(&v) {
                text(dc, s, &l.text, l.rect, l.size, l.bold, l.color, l.align);
            }

            GdiFlush(); // teks GDI harus selesai sebelum pikselnya diolah
            let px = std::slice::from_raw_parts_mut(bits as *mut u8, pm.data().len());
            if let Some(since) = v.since {
                // jendela berubah ukuran di tengah transisi: lewati saja
                if v.old.len() == px.len() {
                    let t = (since.elapsed().as_secs_f32() / WIPE_S).min(1.0);
                    wipe(px, &v.old, w as usize, (BAR * s) as usize, t, v.back);
                }
            }
            v.frame.clear();
            v.frame.extend_from_slice(px);

            BitBlt(screen, 0, 0, w, h, dc, 0, 0, SRCCOPY);
            SelectObject(dc, old);
            DeleteObject(bmp);
        }
        DeleteDC(dc);
    }
    EndPaint(hwnd, &ps);
}

/// Menu tahan klik: ganti atau hapus sampul. VIEW tidak boleh terkunci selama menu/dialog terbuka.
unsafe fn cover_menu(hwnd: HWND, i: usize) {
    let Some(path) = cover_path(i) else { return };
    let menu = CreatePopupMenu();
    AppendMenuW(menu, MF_STRING, 1, wide("Ganti sampul").as_ptr());
    if path.exists() { AppendMenuW(menu, MF_STRING, 2, wide("Hapus sampul").as_ptr()); }
    let mut p = POINT { x: 0, y: 0 };
    GetCursorPos(&mut p);
    let id = TrackPopupMenu(menu, TPM_RETURNCMD, p.x + 8, p.y + 8, 0, hwnd, null());
    DestroyMenu(menu);
    if id == 2 && std::fs::remove_file(&path).is_ok() { VIEW.lock().unwrap().covers[i] = cover(i); }
    if id == 1 {
        let filter = wide("Gambar\0*.png;*.jpg;*.jpeg;*.webp\0");
        let mut file = [0u16; 1024];
        let mut o: OPENFILENAMEW = zeroed();
        o.lStructSize = size_of::<OPENFILENAMEW>() as u32;
        o.hwndOwner = hwnd;
        o.lpstrFilter = filter.as_ptr();
        o.lpstrFile = file.as_mut_ptr();
        o.nMaxFile = file.len() as u32;
        o.Flags = OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST | OFN_NOCHANGEDIR;
        if GetOpenFileNameW(&mut o) == 0 { return; }
        let end = file.iter().position(|&c| c == 0).unwrap_or(0);
        let Ok(bytes) = std::fs::read(String::from_utf16_lossy(&file[..end])) else { return };
        let Some(img) = decode(&bytes) else { return };
        if let Some(dir) = path.parent() { let _ = std::fs::create_dir_all(dir); }
        let _ = std::fs::write(&path, &bytes);
        VIEW.lock().unwrap().covers[i] = Some(img);
    }
    InvalidateRect(hwnd, null(), 0);
}

fn go(hwnd: HWND, i: usize) {
    VIEW.lock().unwrap().focus = i.min(LIST.len() - 1);
    unsafe { SetTimer(hwnd, ANIM, 15, None); InvalidateRect(hwnd, null(), 0); }
}

unsafe extern "system" fn proc(hwnd: HWND, msg: u32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
    let s = scale();
    let x = (lparam & 0xFFFF) as i16 as f32 / s;
    let y = ((lparam >> 16) & 0xFFFF) as i16 as f32 / s;
    let at = || hit_at(&VIEW.lock().unwrap(), x, y);
    let redraw = || { InvalidateRect(hwnd, null(), 0); };
    let slide = |i: usize| {
        let v = VIEW.lock().unwrap();
        if let Some((_, r)) = zones(&v).into_iter().find(|z| z.0 == Hit::Slider(i)) {
            let (a, b) = track(r);
            input::push(Ev::Set(i, config::min(i) + (x - a) / (b - a) * (config::MAX - config::min(i))));
        }
    };
    match msg {
        // buang bingkai bawaan; saat maximize, sisihkan tepi yang keluar layar
        WM_NCCALCSIZE => {
            if IsZoomed(hwnd) != 0 {
                let r = &mut *(lparam as *mut RECT);
                let b = GetSystemMetrics(SM_CXSIZEFRAME) + GetSystemMetrics(SM_CXPADDEDBORDER);
                r.left += b; r.top += b; r.right -= b; r.bottom -= b;
            }
            return 0;
        }
        WM_NCHITTEST => {
            let mut p = POINT { x: (lparam & 0xFFFF) as i16 as i32, y: ((lparam >> 16) & 0xFFFF) as i16 as i32 };
            ScreenToClient(hwnd, &mut p);
            let (x, y) = (p.x as f32 / s, p.y as f32 / s);
            let v = VIEW.lock().unwrap();
            if IsZoomed(hwnd) == 0 {
                let (l, r, t, b) = (x < 6.0, x > v.w - 6.0, y < 6.0, y > v.h - 6.0);
                let edge = match (l, r, t, b) {
                    (true, _, true, _) => HTTOPLEFT, (_, true, true, _) => HTTOPRIGHT,
                    (true, _, _, true) => HTBOTTOMLEFT, (_, true, _, true) => HTBOTTOMRIGHT,
                    (true, ..) => HTLEFT, (_, true, ..) => HTRIGHT,
                    (_, _, true, _) => HTTOP, (.., true) => HTBOTTOM, _ => HTNOWHERE,
                };
                if edge != HTNOWHERE { return edge as LRESULT; }
            }
            return if y < BAR && hit_at(&v, x, y).is_none() { HTCAPTION } else { HTCLIENT } as LRESULT;
        }
        WM_GETMINMAXINFO => {
            (*(lparam as *mut MINMAXINFO)).ptMinTrackSize = POINT { x: (MIN_W * s) as i32, y: (MIN_H * s) as i32 };
        }
        WM_SIZE if wparam as u32 != SIZE_MINIMIZED => {
            {
                let mut v = VIEW.lock().unwrap();
                v.w = (lparam & 0xFFFF) as f32 / s;
                v.h = ((lparam >> 16) & 0xFFFF) as f32 / s;
            }
            redraw();
        }
        WM_TIMER if wparam == ANIM => {
            {
                let mut v = VIEW.lock().unwrap();
                let d = v.focus as f32 - v.pos;
                if d.abs() < 0.005 { v.pos = v.focus as f32; KillTimer(hwnd, ANIM); } else { v.pos += d * 0.22; }
            }
            redraw();
        }
        WM_TIMER if wparam == WIPE => {
            {
                let mut v = VIEW.lock().unwrap();
                if v.since.map_or(true, |t| t.elapsed().as_secs_f32() >= WIPE_S) {
                    v.since = None;
                    KillTimer(hwnd, WIPE);
                }
            }
            redraw();
        }
        WM_TIMER if wparam == HOLD => {
            KillTimer(hwnd, HOLD);
            let held = VIEW.lock().unwrap().press.take();
            ReleaseCapture();
            if let Some(Press::Card(i, _)) = held { cover_menu(hwnd, i); }
        }
        WM_LBUTTONDOWN => {
            let press = match at() {
                Some(Hit::Slider(i)) => Some(Press::Slider(i)),
                Some(Hit::Card(i)) => Some(Press::Card(i, x)),
                _ => None,
            };
            if let Some(p) = press {
                VIEW.lock().unwrap().press = Some(p);
                SetCapture(hwnd);
                match p { Press::Slider(i) => slide(i), Press::Card(..) => { SetTimer(hwnd, HOLD, 500, None); } }
            }
        }
        WM_MOUSEMOVE => {
            let press = VIEW.lock().unwrap().press;
            match press {
                Some(Press::Slider(i)) => slide(i),
                // geser kartu: pindah satu item dan batalkan tahan
                Some(Press::Card(_, x0)) if (x - x0).abs() > 40.0 => {
                    VIEW.lock().unwrap().press = None;
                    KillTimer(hwnd, HOLD);
                    ReleaseCapture();
                    let f = VIEW.lock().unwrap().focus;
                    go(hwnd, if x < x0 { f + 1 } else { f.saturating_sub(1) });
                }
                _ => {
                    let h = at();
                    let changed = std::mem::replace(&mut VIEW.lock().unwrap().hover, h) != h;
                    if changed { redraw(); }
                    SetCursor(LoadCursorW(null_mut(), if h.is_some() { IDC_HAND } else { IDC_ARROW }));
                }
            }
        }
        WM_SETCURSOR if (lparam & 0xFFFF) as u32 == HTCLIENT => return 1,
        WM_LBUTTONUP => {
            let press = VIEW.lock().unwrap().press.take();
            KillTimer(hwnd, HOLD);
            if press.is_some() { ReleaseCapture(); }
            match press {
                Some(Press::Slider(_)) => input::push(Ev::Commit),
                Some(Press::Card(i, _)) => go(hwnd, i),
                None => {
                    let hit = at();
                    let (focus, kind) = { let v = VIEW.lock().unwrap(); (v.focus, v.kind) };
                    match hit {
                        Some(Hit::Tab(t)) => {
                            let mut v = VIEW.lock().unwrap();
                            if v.tab != t {
                                v.old = v.frame.clone();
                                v.since = Some(std::time::Instant::now());
                                (v.tab, v.back, v.hover) = (t, t == 0, None);
                                SetTimer(hwnd, WIPE, 15, None);
                            }
                        }
                        Some(Hit::Min) => { ShowWindow(hwnd, SW_MINIMIZE); }
                        Some(Hit::Tray) => { ShowWindow(hwnd, SW_HIDE); }
                        Some(Hit::Max) => { ShowWindow(hwnd, if IsZoomed(hwnd) != 0 { SW_RESTORE } else { SW_MAXIMIZE }); }
                        Some(Hit::Close) => PostQuitMessage(0),
                        Some(Hit::Dot(i)) => go(hwnd, i),
                        Some(Hit::Apply) if focus != kind => input::push(Ev::Select(focus)),
                        Some(Hit::Toggle) => input::push(Ev::Toggle),
                        Some(Hit::Reset) => input::push(Ev::Reset),
                        Some(Hit::Auto) => {
                            set_autostart(!autostart());
                            VIEW.lock().unwrap().auto = autostart();
                        }
                        _ => {}
                    }
                    redraw();
                }
            }
        }
        WM_MOUSEWHEEL => {
            let (focus, tab) = { let v = VIEW.lock().unwrap(); (v.focus, v.tab) };
            if tab == 0 { go(hwnd, if ((wparam >> 16) as i16) < 0 { focus + 1 } else { focus.saturating_sub(1) }); }
        }
        WM_PAINT => paint(hwnd),
        WM_ERASEBKGND => return 1,
        WM_CLOSE => PostQuitMessage(0),
        WM_SHOW => show(),
        _ => return DefWindowProcW(hwnd, msg, wparam, lparam),
    }
    0
}
