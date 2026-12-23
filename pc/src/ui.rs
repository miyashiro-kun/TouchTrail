//! Jendela utama: saklar trail, pilihan trail, pengaturan per trail, dan tombol keluar.
//! Menutup jendela hanya menyembunyikannya; trail tetap jalan lewat ikon tray.
use crate::{config::{self, Cfg}, input::{self, Ev}, mask::solid, trails::LIST};
use std::{mem::{size_of, zeroed}, ptr::{null, null_mut}, sync::{atomic::{AtomicPtr, Ordering::SeqCst}, Mutex}};
use tiny_skia::*;
use windows_sys::Win32::{
    Foundation::{HWND, LPARAM, LRESULT, POINT, RECT, WPARAM},
    Graphics::{Dwm::DwmSetWindowAttribute, Gdi::*},
    System::LibraryLoader::GetModuleHandleW,
    UI::{HiDpi::GetDpiForSystem, Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
};

const CLASS: &str = "TouchTrailMain";
const WM_SHOW: u32 = WM_APP + 2;
const WM_LEAVE: u32 = 0x02A3; // WM_MOUSELEAVE

// ukuran pada skala 100%
const W: f32 = 880.0;
const H: f32 = 552.0;

// Material Design 3, skema gelap dasar
const SURFACE: [u8; 3] = [0x14, 0x12, 0x18];
const CONTAINER_LOW: [u8; 3] = [0x1D, 0x1B, 0x20];
const CONTAINER_HIGHEST: [u8; 3] = [0x36, 0x34, 0x3B];
const PRIMARY: [u8; 3] = [0xD0, 0xBC, 0xFF];
const ON_PRIMARY: [u8; 3] = [0x38, 0x1E, 0x72];
const SECONDARY_CONTAINER: [u8; 3] = [0x4A, 0x44, 0x58];
const ON_SECONDARY_CONTAINER: [u8; 3] = [0xE8, 0xDE, 0xF8];
const ON_SURFACE: [u8; 3] = [0xE6, 0xE0, 0xE9];
const ON_SURFACE_VARIANT: [u8; 3] = [0xCA, 0xC4, 0xD0];
const OUTLINE: [u8; 3] = [0x93, 0x8F, 0x99];
const ERROR: [u8; 3] = [0xF2, 0xB8, 0xB5];

#[derive(Clone, Copy, PartialEq)]
enum Hit { Toggle, Trail(usize), Slider(usize), Reset, Hide, Quit }

const SLIDERS: [&str; 3] = ["Ukuran", "Panjang jejak", "Waktu fade"];
// ujung kiri dan kanan jalur slider
const TRACK: (f32, f32) = (488.0, 836.0);

fn slider_y(i: usize) -> f32 { 160.0 + i as f32 * 72.0 } // tengah jalur
fn slider_x(v: f32) -> f32 { TRACK.0 + (v - config::MIN) / (config::MAX - config::MIN) * (TRACK.1 - TRACK.0) }
fn slider_value(x: f32) -> f32 { config::MIN + (x - TRACK.0) / (TRACK.1 - TRACK.0) * (config::MAX - config::MIN) }

struct View { kind: usize, enabled: bool, cfg: Cfg, hover: Option<Hit>, drag: Option<usize> }
static VIEW: Mutex<View> = Mutex::new(View { kind: 0, enabled: true, cfg: config::DEFAULT, hover: None, drag: None });
static WINDOW: AtomicPtr<core::ffi::c_void> = AtomicPtr::new(null_mut());

fn wide(s: &str) -> Vec<u16> { s.encode_utf16().chain([0]).collect() }

fn scale() -> f32 { unsafe { GetDpiForSystem() as f32 / 96.0 } }

/// Kotak (x, y, w, h) tiap elemen yang bisa diklik, pada skala 100%.
fn area(hit: Hit) -> [f32; 4] {
    match hit {
        Hit::Toggle => [16.0, 68.0, 428.0, 72.0], // seluruh kartu saklar bisa diklik
        Hit::Trail(i) => [16.0 + (i % 2) as f32 * 218.0, 184.0 + (i / 2) as f32 * 56.0, 210.0, 48.0],
        Hit::Slider(i) => [TRACK.0 - 12.0, slider_y(i) - 16.0, TRACK.1 - TRACK.0 + 24.0, 32.0],
        Hit::Reset => [712.0, 344.0, 136.0, 36.0],
        Hit::Hide => [680.0, 496.0, 184.0, 40.0],
        Hit::Quit => [584.0, 496.0, 88.0, 40.0],
    }
}

fn hit_at(x: f32, y: f32) -> Option<Hit> {
    [Hit::Toggle, Hit::Reset, Hit::Hide, Hit::Quit].into_iter()
        .chain((0..SLIDERS.len()).map(Hit::Slider))
        .chain((0..LIST.len()).map(Hit::Trail))
        .find(|&h| {
            let [l, t, w, hh] = area(h);
            x >= l && x < l + w && y >= t && y < t + hh
        })
}

/// Jika aplikasi sudah berjalan, munculkan jendelanya. true = instance ini tidak perlu lanjut.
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
    VIEW.lock().unwrap().kind = kind;
    let instance = GetModuleHandleW(null());
    let class = wide(CLASS);
    let mut wc: WNDCLASSW = zeroed();
    wc.lpfnWndProc = Some(proc);
    wc.hInstance = instance;
    wc.lpszClassName = class.as_ptr();
    wc.hIcon = LoadIconW(instance, 1 as *const u16);
    wc.hCursor = LoadCursorW(null_mut(), IDC_ARROW);
    RegisterClassW(&wc);

    let style = WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX;
    let mut r = RECT { left: 0, top: 0, right: (W * scale()) as i32, bottom: (H * scale()) as i32 };
    AdjustWindowRectEx(&mut r, style, 0, 0);
    let (w, h) = (r.right - r.left, r.bottom - r.top);
    let x = (GetSystemMetrics(SM_CXSCREEN) - w) / 2;
    let y = ((GetSystemMetrics(SM_CYSCREEN) - h) / 2).max(0);
    let hwnd = CreateWindowExW(0, class.as_ptr(), wide("TouchTrail").as_ptr(), style,
        x, y, w, h, null_mut(), null_mut(), instance, null());
    if hwnd.is_null() { return; }
    let dark: i32 = 1; // bilah judul gelap
    DwmSetWindowAttribute(hwnd, 20, &dark as *const i32 as *const _, 4);
    // bilah judul sewarna permukaan (Windows 11; diabaikan di versi lama)
    let caption: u32 = SURFACE[0] as u32 | (SURFACE[1] as u32) << 8 | (SURFACE[2] as u32) << 16;
    DwmSetWindowAttribute(hwnd, 35, &caption as *const u32 as *const _, 4);
    WINDOW.store(hwnd, SeqCst);
    show();
}

pub unsafe fn show() {
    let hwnd = WINDOW.load(SeqCst);
    if hwnd.is_null() { return; }
    ShowWindow(hwnd, if IsIconic(hwnd) != 0 { SW_RESTORE } else { SW_SHOW });
    SetForegroundWindow(hwnd);
}

/// true bila titik layar berada di slider jendela ini, supaya menggeser slider tidak memunculkan trail.
pub unsafe fn on_slider(mut p: POINT) -> bool {
    let hwnd = WINDOW.load(SeqCst);
    if hwnd.is_null() || WindowFromPoint(p) != hwnd || ScreenToClient(hwnd, &mut p) == 0 { return false; }
    let s = scale();
    matches!(hit_at(p.x as f32 / s, p.y as f32 / s), Some(Hit::Slider(_)))
}

/// Samakan tampilan dengan keadaan aplikasi (bisa berubah dari menu roda atau tray).
pub unsafe fn sync(kind: usize, enabled: bool, cfg: Cfg) {
    {
        let mut v = VIEW.lock().unwrap();
        if v.kind == kind && v.enabled == enabled && v.cfg == cfg { return; }
        (v.kind, v.enabled, v.cfg) = (kind, enabled, cfg);
    }
    InvalidateRect(WINDOW.load(SeqCst), null(), 0);
}

fn ink(c: [u8; 3], a: f32) -> Paint<'static> { solid(c[0], c[1], c[2], a) }

fn rounded(pm: &mut Pixmap, [x, y, w, h]: [f32; 4], r: f32, fill: &Paint, edge: Option<&Paint>, s: f32) {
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

/// Ikon centang berpusat di (x, y).
fn check(pm: &mut Pixmap, x: f32, y: f32, p: &Paint, s: f32) {
    let mut b = PathBuilder::new();
    b.move_to(x - 5.0, y);
    b.line_to(x - 1.5, y + 3.5);
    b.line_to(x + 5.5, y - 3.5);
    let Some(path) = b.finish() else { return };
    let stroke = Stroke { width: 2.0, line_cap: LineCap::Round, line_join: LineJoin::Round, ..Default::default() };
    pm.stroke_path(&path, p, &stroke, Transform::from_scale(s, s), None);
}

/// Bentuk-bentuk jendela (tanpa teks).
fn shapes(v: &View, s: f32) -> Option<Pixmap> {
    let mut pm = Pixmap::new((W * s) as u32, (H * s) as u32)?;
    pm.fill(Color::from_rgba8(SURFACE[0], SURFACE[1], SURFACE[2], 255));
    // lapisan keadaan MD3: 8% saat kursor di atasnya
    let state = |pm: &mut Pixmap, hit: Hit, r: f32, c: [u8; 3]| {
        if v.hover == Some(hit) { rounded(pm, area(hit), r, &ink(c, 0.08), None, s); }
    };

    // kartu saklar
    rounded(&mut pm, area(Hit::Toggle), 16.0, &ink(CONTAINER_LOW, 1.0), None, s);
    state(&mut pm, Hit::Toggle, 16.0, ON_SURFACE);
    let track = [376.0, 88.0, 52.0, 32.0];
    if v.enabled {
        rounded(&mut pm, track, 16.0, &ink(PRIMARY, 1.0), None, s);
        dot(&mut pm, 412.0, 104.0, 12.0, &ink(ON_PRIMARY, 1.0), s);
        check(&mut pm, 412.0, 104.0, &ink(PRIMARY, 1.0), s);
    } else {
        rounded(&mut pm, [377.0, 89.0, 50.0, 30.0], 15.0, &ink(OUTLINE, 1.0), None, s);
        rounded(&mut pm, [379.0, 91.0, 46.0, 26.0], 13.0, &ink(CONTAINER_HIGHEST, 1.0), None, s);
        dot(&mut pm, 392.0, 104.0, 8.0, &ink(OUTLINE, 1.0), s);
    }

    for (i, (_, c)) in LIST.iter().enumerate() {
        let chosen = v.kind == i;
        let card = area(Hit::Trail(i));
        let fill = ink(if chosen { SECONDARY_CONTAINER } else { CONTAINER_LOW }, 1.0);
        rounded(&mut pm, card, 12.0, &fill, None, s);
        state(&mut pm, Hit::Trail(i), 12.0, ON_SURFACE);
        let mid = card[1] + card[3] / 2.0;
        dot(&mut pm, card[0] + 22.0, mid, 7.0, &ink(*c, 1.0), s);
        if chosen { check(&mut pm, card[0] + card[2] - 20.0, mid, &ink(ON_SECONDARY_CONTAINER, 1.0), s); }
    }

    // pengaturan trail terpilih
    rounded(&mut pm, [460.0, 68.0, 404.0, 324.0], 16.0, &ink(CONTAINER_LOW, 1.0), None, s);
    for i in 0..SLIDERS.len() {
        let (y, x) = (slider_y(i), slider_x(v.cfg.get(i)));
        rounded(&mut pm, [TRACK.0, y - 2.0, TRACK.1 - TRACK.0, 4.0], 2.0, &ink(CONTAINER_HIGHEST, 1.0), None, s);
        rounded(&mut pm, [TRACK.0, y - 2.0, (x - TRACK.0).max(4.0), 4.0], 2.0, &ink(PRIMARY, 1.0), None, s);
        if v.drag == Some(i) || v.hover == Some(Hit::Slider(i)) { dot(&mut pm, x, y, 20.0, &ink(PRIMARY, 0.12), s); }
        dot(&mut pm, x, y, 10.0, &ink(PRIMARY, 1.0), s);
    }
    state(&mut pm, Hit::Reset, 18.0, PRIMARY);

    // tombol tonal dan tombol teks, berbentuk pil
    rounded(&mut pm, area(Hit::Hide), 20.0, &ink(SECONDARY_CONTAINER, 1.0), None, s);
    state(&mut pm, Hit::Hide, 20.0, ON_SECONDARY_CONTAINER);
    state(&mut pm, Hit::Quit, 20.0, ERROR);
    Some(pm)
}

const LEFT: u32 = 0;
const CENTER: u32 = 1;
const RIGHT: u32 = 2;

struct Label { text: String, rect: [f32; 4], size: f32, bold: bool, color: [u8; 3], align: u32 }

/// Semua teks jendela.
fn labels(v: &View) -> Vec<Label> {
    let l = |text: &str, rect, size, bold, color| Label { text: text.into(), rect, size, bold, color, align: LEFT };
    let status = if v.enabled { "Aktif di seluruh layar" } else { "Dimatikan" };
    let mut out = vec![
        l("TouchTrail", [24.0, 16.0, 300.0, 36.0], 24.0, false, ON_SURFACE),
        l("Trail aktif", [32.0, 80.0, 320.0, 26.0], 16.0, false, ON_SURFACE),
        l(status, [32.0, 106.0, 320.0, 22.0], 14.0, false, ON_SURFACE_VARIANT),
        l("Pilih trail", [24.0, 152.0, 300.0, 24.0], 14.0, true, PRIMARY),
        l("Tahan klik kiri untuk memakai trail.", [24.0, 464.0, 412.0, 20.0], 12.0, false, ON_SURFACE_VARIANT),
        Label { align: CENTER, ..l("Sembunyikan ke tray", area(Hit::Hide), 14.0, true, ON_SECONDARY_CONTAINER) },
        Label { align: CENTER, ..l("Keluar", area(Hit::Quit), 14.0, true, ERROR) },
    ];
    for (i, &(name, _)) in LIST.iter().enumerate() {
        let [x, y, w, h] = area(Hit::Trail(i));
        let chosen = v.kind == i;
        let color = if chosen { ON_SECONDARY_CONTAINER } else { ON_SURFACE };
        let size = if name.len() > 18 { 12.0 } else { 14.0 };
        out.push(l(name, [x + 38.0, y, w - 68.0, h], size, chosen, color));
    }
    out.push(l(&format!("Pengaturan {}", LIST[v.kind].0), [476.0, 80.0, 372.0, 28.0], 16.0, true, ON_SURFACE));
    for (i, name) in SLIDERS.iter().enumerate() {
        let rect = [488.0, slider_y(i) - 40.0, 348.0, 22.0];
        out.push(l(name, rect, 14.0, false, ON_SURFACE_VARIANT));
        out.push(Label { align: RIGHT, ..l(&format!("{:.2}×", v.cfg.get(i)), rect, 14.0, true, PRIMARY) });
    }
    out.push(Label { align: CENTER, ..l("Kembalikan bawaan", area(Hit::Reset), 14.0, true, PRIMARY) });
    out.push(l("Tersimpan sendiri-sendiri untuk tiap trail.", [476.0, 400.0, 388.0, 20.0], 12.0, false, ON_SURFACE_VARIANT));
    out
}

unsafe fn text(dc: HDC, s: f32, label: &str, [x, y, w, h]: [f32; 4], size: f32, bold: bool, rgb: [u8; 3], align: u32) {
    let font = CreateFontW(-((size * s) as i32), 0, 0, 0, if bold { 600 } else { 400 }, 0, 0, 0, 1, 0, 0, 5, 0, wide("Segoe UI").as_ptr());
    let old = SelectObject(dc, font);
    SetTextColor(dc, rgb[0] as u32 | (rgb[1] as u32) << 8 | (rgb[2] as u32) << 16);
    let mut r = RECT { left: (x * s) as i32, top: (y * s) as i32, right: ((x + w) * s) as i32, bottom: ((y + h) * s) as i32 };
    let t = wide(label);
    let align = [DT_LEFT, DT_CENTER, DT_RIGHT][align as usize];
    DrawTextW(dc, t.as_ptr(), -1, &mut r, align | DT_VCENTER | DT_SINGLELINE | DT_NOPREFIX);
    SelectObject(dc, old);
    DeleteObject(font);
}

unsafe fn paint(hwnd: HWND) {
    let mut ps: PAINTSTRUCT = zeroed();
    let screen = BeginPaint(hwnd, &mut ps);
    let s = scale();
    let v = VIEW.lock().unwrap();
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

            BitBlt(screen, 0, 0, w, h, dc, 0, 0, SRCCOPY);
            SelectObject(dc, old);
            DeleteObject(bmp);
        }
        DeleteDC(dc);
    }
    EndPaint(hwnd, &ps);
}

unsafe extern "system" fn proc(hwnd: HWND, msg: u32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
    let s = scale();
    let at = || hit_at((lparam & 0xFFFF) as i16 as f32 / s, ((lparam >> 16) & 0xFFFF) as i16 as f32 / s);
    let hover = |h: Option<Hit>| {
        let changed = std::mem::replace(&mut VIEW.lock().unwrap().hover, h) != h;
        if changed { InvalidateRect(hwnd, null(), 0); }
    };
    let x = (lparam & 0xFFFF) as i16 as f32 / s;
    let drag = || VIEW.lock().unwrap().drag;
    let end_drag = || {
        if VIEW.lock().unwrap().drag.take().is_some() {
            input::push(Ev::Commit);
            InvalidateRect(hwnd, null(), 0);
        }
    };
    match msg {
        WM_LBUTTONDOWN => {
            if let Some(Hit::Slider(i)) = at() {
                VIEW.lock().unwrap().drag = Some(i);
                SetCapture(hwnd);
                input::push(Ev::Set(i, slider_value(x)));
                InvalidateRect(hwnd, null(), 0);
            }
        }
        WM_CAPTURECHANGED => end_drag(),
        WM_MOUSEMOVE if drag().is_some() => {
            if let Some(i) = drag() { input::push(Ev::Set(i, slider_value(x))); }
        }
        // lepas setelah menggeser slider tidak boleh dianggap klik tombol
        WM_LBUTTONUP if drag().is_some() => {
            end_drag();
            ReleaseCapture();
        }
        WM_PAINT => paint(hwnd),
        WM_ERASEBKGND => return 1, // digambar penuh di WM_PAINT, jadi tidak berkedip
        WM_MOUSEMOVE => {
            let h = at();
            hover(h);
            let mut track = TRACKMOUSEEVENT { cbSize: size_of::<TRACKMOUSEEVENT>() as u32, dwFlags: TME_LEAVE, hwndTrack: hwnd, dwHoverTime: 0 };
            TrackMouseEvent(&mut track);
            if h.is_some() { SetCursor(LoadCursorW(null_mut(), IDC_HAND)); } else { SetCursor(LoadCursorW(null_mut(), IDC_ARROW)); }
        }
        WM_LEAVE => hover(None),
        // kursor diatur di WM_MOUSEMOVE
        WM_SETCURSOR if (lparam & 0xFFFF) as u32 == HTCLIENT => return 1,
        WM_LBUTTONUP => match at() {
            Some(Hit::Toggle) => input::push(Ev::Toggle),
            Some(Hit::Reset) => input::push(Ev::Reset),
            Some(Hit::Slider(_)) => {}
            Some(Hit::Trail(i)) => input::push(Ev::Select(i)),
            Some(Hit::Hide) => { ShowWindow(hwnd, SW_HIDE); }
            Some(Hit::Quit) => PostQuitMessage(0),
            None => {}
        },
        WM_CLOSE => { ShowWindow(hwnd, SW_HIDE); }
        WM_SHOW => show(),
        _ => return DefWindowProcW(hwnd, msg, wparam, lparam),
    }
    0
}
