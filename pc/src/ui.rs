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
const START_W: f32 = 880.0;
const START_H: f32 = 552.0;
const MIN_W: f32 = 360.0;
const MIN_H: f32 = 360.0;
const WIDE: f32 = 840.0; // mulai lebar ini dipakai dua kolom
const MAX_CONTENT: f32 = 1180.0;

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
enum Hit { Toggle, Trail(usize), Slider(usize), Reset, Hide, Quit, Scrollbar }

#[derive(Clone, Copy, PartialEq)]
enum Drag { Slider(usize), Scroll(f32) } // Scroll: jarak kursor dari atas batang

const SLIDERS: [&str; 3] = ["Ukuran", "Panjang jejak", "Waktu fade"];

/// Posisi semua elemen untuk satu ukuran jendela, sudah digeser sesuai gulungan.
struct Layout {
    title: [f32; 4],
    switch: [f32; 4],
    heading: [f32; 4],
    cards: Vec<[f32; 4]>,
    hint: [f32; 4],
    panel: [f32; 4],
    sliders: [[f32; 4]; 3],
    reset: [f32; 4],
    note: [f32; 4],
    hide: [f32; 4],
    quit: [f32; 4],
    thumb: Option<[f32; 4]>, // batang gulung, bila isi lebih tinggi dari jendela
    max_scroll: f32,
}

fn layout(w: f32, h: f32, scroll: f32) -> Layout {
    let cw = (w - 32.0).min(MAX_CONTENT);
    let left = ((w - cw) / 2.0).floor();
    let wide = w >= WIDE;
    let col = if wide { ((cw - 16.0) / 2.0).floor() } else { cw };
    // 3, 2, atau 1 kolom kartu trail sesuai ruang
    let cols = if col >= 640.0 { 3 } else if col >= 380.0 { 2 } else { 1 };
    let card_w = (col - (cols - 1) as f32 * 8.0) / cols as f32;
    let grid_end = 184.0 + LIST.len().div_ceil(cols) as f32 * 56.0 - 8.0;
    let left_end = grid_end + 28.0;
    let (px, py, pw) = if wide { (left + col + 16.0, 68.0, cw - col - 16.0) } else { (left, left_end + 16.0, cw) };
    let bottom = left_end.max(py + 352.0) + 12.0;
    let content_h = bottom + 56.0;
    let max_scroll = (content_h - h).max(0.0);
    let scroll = scroll.clamp(0.0, max_scroll);
    let at = |x: f32, y: f32, w: f32, h: f32| [x, y - scroll, w, h];
    let by = bottom.max(h - 56.0); // tombol menempel di bawah bila ada ruang
    let hide_x = left + cw - 184.0;
    let thumb = (max_scroll > 0.0).then(|| {
        let th = (h * h / content_h).max(32.0);
        [w - 10.0, scroll / max_scroll * (h - th), 6.0, th]
    });
    Layout {
        title: at(left + 8.0, 16.0, cw - 16.0, 36.0),
        switch: at(left, 68.0, col, 72.0),
        heading: at(left + 8.0, 152.0, col - 16.0, 24.0),
        cards: (0..LIST.len())
            .map(|i| at(left + (i % cols) as f32 * (card_w + 8.0), 184.0 + (i / cols) as f32 * 56.0, card_w, 48.0))
            .collect(),
        hint: at(left + 8.0, grid_end + 8.0, col - 16.0, 20.0),
        panel: at(px, py, pw, 324.0),
        sliders: [0, 1, 2].map(|i| at(px + 16.0, py + 76.0 + i as f32 * 72.0, pw - 32.0, 32.0)),
        reset: at(px + pw - 172.0, py + 276.0, 156.0, 36.0),
        note: at(px + 16.0, py + 332.0, pw - 32.0, 20.0),
        hide: at(hide_x, by, 184.0, 40.0),
        quit: at(hide_x - 96.0, by, 88.0, 40.0),
        thumb,
        max_scroll,
    }
}

/// Ujung kiri dan kanan jalur slider.
fn track([x, _, w, _]: [f32; 4]) -> (f32, f32) { (x + 12.0, x + w - 12.0) }

fn slider_value(x: f32, rect: [f32; 4]) -> f32 {
    let (a, b) = track(rect);
    config::MIN + (x - a) / (b - a) * (config::MAX - config::MIN)
}

struct View { kind: usize, enabled: bool, cfg: Cfg, hover: Option<Hit>, drag: Option<Drag>, w: f32, h: f32, scroll: f32 }
static VIEW: Mutex<View> = Mutex::new(View {
    kind: 0, enabled: true, cfg: config::DEFAULT, hover: None, drag: None, w: START_W, h: START_H, scroll: 0.0,
});
static WINDOW: AtomicPtr<core::ffi::c_void> = AtomicPtr::new(null_mut());

fn wide(s: &str) -> Vec<u16> { s.encode_utf16().chain([0]).collect() }

fn scale() -> f32 { unsafe { GetDpiForSystem() as f32 / 96.0 } }

impl View {
    fn layout(&self) -> Layout { layout(self.w, self.h, self.scroll) }

    fn hit_at(&self, x: f32, y: f32) -> Option<Hit> {
        let l = self.layout();
        let inside = |[left, top, w, h]: [f32; 4]| x >= left && x < left + w && y >= top && y < top + h;
        if let Some([_, top, _, h]) = l.thumb {
            if inside([self.w - 14.0, top, 14.0, h]) { return Some(Hit::Scrollbar); }
        }
        [(Hit::Toggle, l.switch), (Hit::Reset, l.reset), (Hit::Hide, l.hide), (Hit::Quit, l.quit)].into_iter()
            .chain(l.sliders.iter().enumerate().map(|(i, &r)| (Hit::Slider(i), r)))
            .chain(l.cards.iter().enumerate().map(|(i, &r)| (Hit::Trail(i), r)))
            .find(|&(_, r)| inside(r))
            .map(|(hit, _)| hit)
    }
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

/// Ukuran jendela luar (piksel) untuk area isi berukuran w x h pada skala 100%.
unsafe fn outer_size(w: f32, h: f32) -> (i32, i32) {
    let mut r = RECT { left: 0, top: 0, right: (w * scale()) as i32, bottom: (h * scale()) as i32 };
    AdjustWindowRectEx(&mut r, WS_OVERLAPPEDWINDOW, 0, 0);
    (r.right - r.left, r.bottom - r.top)
}

pub unsafe fn create(kind: usize) {
    VIEW.lock().unwrap().kind = kind;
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

    let style = WS_OVERLAPPEDWINDOW; // bisa di-resize, maximize, dan minimize
    let mut work: RECT = zeroed();
    SystemParametersInfoW(SPI_GETWORKAREA, 0, &mut work as *mut RECT as *mut _, 0);
    let (w, h) = outer_size(START_W, START_H);
    // jangan lebih besar dari layar
    let (w, h) = (w.min(work.right - work.left), h.min(work.bottom - work.top));
    let x = work.left + (work.right - work.left - w) / 2;
    let y = work.top + (work.bottom - work.top - h) / 2;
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

/// true bila titik layar berada di slider atau batang gulung, supaya menyeretnya tidak memunculkan trail.
pub unsafe fn on_slider(mut p: POINT) -> bool {
    let hwnd = WINDOW.load(SeqCst);
    if hwnd.is_null() || WindowFromPoint(p) != hwnd || ScreenToClient(hwnd, &mut p) == 0 { return false; }
    let s = scale();
    let hit = VIEW.lock().unwrap().hit_at(p.x as f32 / s, p.y as f32 / s);
    matches!(hit, Some(Hit::Slider(_) | Hit::Scrollbar))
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
    let mut pm = Pixmap::new((v.w * s).round() as u32, (v.h * s).round() as u32)?;
    pm.fill(Color::from_rgba8(SURFACE[0], SURFACE[1], SURFACE[2], 255));
    let l = v.layout();
    // lapisan keadaan MD3: 8% saat kursor di atasnya
    let state = |pm: &mut Pixmap, hit: Hit, rect: [f32; 4], r: f32, c: [u8; 3]| {
        if v.hover == Some(hit) { rounded(pm, rect, r, &ink(c, 0.08), None, s); }
    };

    // kartu saklar
    rounded(&mut pm, l.switch, 16.0, &ink(CONTAINER_LOW, 1.0), None, s);
    state(&mut pm, Hit::Toggle, l.switch, 16.0, ON_SURFACE);
    let [x, y, w, h] = l.switch;
    let (tx, mid) = (x + w - 68.0, y + h / 2.0); // saklar di kanan kartu
    if v.enabled {
        rounded(&mut pm, [tx, mid - 16.0, 52.0, 32.0], 16.0, &ink(PRIMARY, 1.0), None, s);
        dot(&mut pm, tx + 36.0, mid, 12.0, &ink(ON_PRIMARY, 1.0), s);
        check(&mut pm, tx + 36.0, mid, &ink(PRIMARY, 1.0), s);
    } else {
        rounded(&mut pm, [tx + 1.0, mid - 15.0, 50.0, 30.0], 15.0, &ink(OUTLINE, 1.0), None, s);
        rounded(&mut pm, [tx + 3.0, mid - 13.0, 46.0, 26.0], 13.0, &ink(CONTAINER_HIGHEST, 1.0), None, s);
        dot(&mut pm, tx + 16.0, mid, 8.0, &ink(OUTLINE, 1.0), s);
    }

    for (i, (&card, (_, c))) in l.cards.iter().zip(LIST.iter()).enumerate() {
        let chosen = v.kind == i;
        let fill = ink(if chosen { SECONDARY_CONTAINER } else { CONTAINER_LOW }, 1.0);
        rounded(&mut pm, card, 12.0, &fill, None, s);
        state(&mut pm, Hit::Trail(i), card, 12.0, ON_SURFACE);
        let mid = card[1] + card[3] / 2.0;
        dot(&mut pm, card[0] + 22.0, mid, 7.0, &ink(*c, 1.0), s);
        if chosen { check(&mut pm, card[0] + card[2] - 20.0, mid, &ink(ON_SECONDARY_CONTAINER, 1.0), s); }
    }

    // pengaturan trail terpilih
    rounded(&mut pm, l.panel, 16.0, &ink(CONTAINER_LOW, 1.0), None, s);
    for (i, &rect) in l.sliders.iter().enumerate() {
        let (a, b) = track(rect);
        let y = rect[1] + rect[3] / 2.0;
        let x = a + (v.cfg.get(i) - config::MIN) / (config::MAX - config::MIN) * (b - a);
        rounded(&mut pm, [a, y - 2.0, b - a, 4.0], 2.0, &ink(CONTAINER_HIGHEST, 1.0), None, s);
        rounded(&mut pm, [a, y - 2.0, (x - a).max(4.0), 4.0], 2.0, &ink(PRIMARY, 1.0), None, s);
        if v.drag == Some(Drag::Slider(i)) || v.hover == Some(Hit::Slider(i)) { dot(&mut pm, x, y, 20.0, &ink(PRIMARY, 0.12), s); }
        dot(&mut pm, x, y, 10.0, &ink(PRIMARY, 1.0), s);
    }
    state(&mut pm, Hit::Reset, l.reset, 18.0, PRIMARY);

    // tombol tonal dan tombol teks, berbentuk pil
    rounded(&mut pm, l.hide, 20.0, &ink(SECONDARY_CONTAINER, 1.0), None, s);
    state(&mut pm, Hit::Hide, l.hide, 20.0, ON_SECONDARY_CONTAINER);
    state(&mut pm, Hit::Quit, l.quit, 20.0, ERROR);

    if let Some(thumb) = l.thumb {
        let active = v.hover == Some(Hit::Scrollbar) || matches!(v.drag, Some(Drag::Scroll(_)));
        rounded(&mut pm, thumb, 3.0, &ink(OUTLINE, if active { 1.0 } else { 0.5 }), None, s);
    }
    Some(pm)
}

const LEFT: u32 = 0;
const CENTER: u32 = 1;
const RIGHT: u32 = 2;

struct Label { text: String, rect: [f32; 4], size: f32, bold: bool, color: [u8; 3], align: u32 }

/// Semua teks jendela.
fn labels(v: &View) -> Vec<Label> {
    let l = |text: &str, rect, size, bold, color| Label { text: text.into(), rect, size, bold, color, align: LEFT };
    let at = v.layout();
    let [x, y, w, _] = at.switch;
    let status = if v.enabled { "Aktif di seluruh layar" } else { "Dimatikan" };
    let mut out = vec![
        l("TouchTrail", at.title, 24.0, false, ON_SURFACE),
        l("Trail aktif", [x + 16.0, y + 12.0, w - 100.0, 26.0], 16.0, false, ON_SURFACE),
        l(status, [x + 16.0, y + 38.0, w - 100.0, 22.0], 14.0, false, ON_SURFACE_VARIANT),
        l("Pilih trail", at.heading, 14.0, true, PRIMARY),
        l("Tahan klik kiri untuk memakai trail.", at.hint, 12.0, false, ON_SURFACE_VARIANT),
        Label { align: CENTER, ..l("Sembunyikan ke tray", at.hide, 14.0, true, ON_SECONDARY_CONTAINER) },
        Label { align: CENTER, ..l("Keluar", at.quit, 14.0, true, ERROR) },
    ];
    for (i, (&[x, y, w, h], &(name, _))) in at.cards.iter().zip(LIST.iter()).enumerate() {
        let chosen = v.kind == i;
        let color = if chosen { ON_SECONDARY_CONTAINER } else { ON_SURFACE };
        let size = if name.len() > 18 && w < 240.0 { 12.0 } else { 14.0 };
        let room = w - if chosen { 72.0 } else { 46.0 }; // sisakan tempat centang
        out.push(l(name, [x + 38.0, y, room, h], size, chosen, color));
    }
    let [px, py, pw, _] = at.panel;
    out.push(l(&format!("Pengaturan {}", LIST[v.kind].0), [px + 16.0, py + 12.0, pw - 32.0, 28.0], 16.0, true, ON_SURFACE));
    for (i, name) in SLIDERS.iter().enumerate() {
        let [x, y, w, _] = at.sliders[i];
        let rect = [x + 12.0, y - 24.0, w - 24.0, 22.0];
        out.push(l(name, rect, 14.0, false, ON_SURFACE_VARIANT));
        out.push(Label { align: RIGHT, ..l(&format!("{:.2}×", v.cfg.get(i)), rect, 14.0, true, PRIMARY) });
    }
    out.push(Label { align: CENTER, ..l("Kembalikan bawaan", at.reset, 14.0, true, PRIMARY) });
    out.push(l("Tersimpan sendiri-sendiri untuk tiap trail.", at.note, 12.0, false, ON_SURFACE_VARIANT));
    out
}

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
    let x = (lparam & 0xFFFF) as i16 as f32 / s;
    let y = ((lparam >> 16) & 0xFFFF) as i16 as f32 / s;
    let at = || VIEW.lock().unwrap().hit_at(x, y);
    let drag = || VIEW.lock().unwrap().drag;
    let redraw = || { InvalidateRect(hwnd, null(), 0); };
    let hover = |h: Option<Hit>| {
        let changed = std::mem::replace(&mut VIEW.lock().unwrap().hover, h) != h;
        if changed { redraw(); }
    };
    let end_drag = || {
        let ended = VIEW.lock().unwrap().drag.take();
        if let Some(d) = ended {
            if matches!(d, Drag::Slider(_)) { input::push(Ev::Commit); }
            redraw();
        }
    };
    // terapkan posisi kursor ke slider atau gulungan yang sedang diseret
    let apply = |d: Drag| {
        let mut v = VIEW.lock().unwrap();
        let l = v.layout();
        match d {
            Drag::Slider(i) => input::push(Ev::Set(i, slider_value(x, l.sliders[i]))),
            Drag::Scroll(grab) => if let Some([.., th]) = l.thumb {
                v.scroll = ((y - grab) / (v.h - th).max(1.0)).clamp(0.0, 1.0) * l.max_scroll;
                redraw();
            },
        }
    };
    match msg {
        WM_LBUTTONDOWN => {
            let started = match at() {
                Some(Hit::Slider(i)) => Some(Drag::Slider(i)),
                Some(Hit::Scrollbar) => VIEW.lock().unwrap().layout().thumb.map(|t| Drag::Scroll(y - t[1])),
                _ => None,
            };
            if let Some(d) = started {
                VIEW.lock().unwrap().drag = Some(d);
                SetCapture(hwnd);
                apply(d);
                redraw();
            }
        }
        WM_CAPTURECHANGED => end_drag(),
        WM_MOUSEMOVE if drag().is_some() => {
            if let Some(d) = drag() { apply(d); }
        }
        // lepas setelah menyeret tidak boleh dianggap klik tombol
        WM_LBUTTONUP if drag().is_some() => {
            end_drag();
            ReleaseCapture();
        }
        WM_SIZE if wparam as u32 != SIZE_MINIMIZED => {
            {
                let mut v = VIEW.lock().unwrap();
                v.w = (lparam & 0xFFFF) as f32 / s;
                v.h = ((lparam >> 16) & 0xFFFF) as f32 / s;
                v.scroll = v.scroll.min(v.layout().max_scroll);
            }
            redraw();
        }
        WM_GETMINMAXINFO => {
            let (w, h) = outer_size(MIN_W, MIN_H);
            (*(lparam as *mut MINMAXINFO)).ptMinTrackSize = POINT { x: w, y: h };
        }
        WM_MOUSEWHEEL => {
            let notches = (wparam >> 16) as i16 as f32 / 120.0;
            {
                let mut v = VIEW.lock().unwrap();
                let max = v.layout().max_scroll;
                v.scroll = (v.scroll - notches * 56.0).clamp(0.0, max);
                v.hover = None;
            }
            redraw();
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
            Some(Hit::Slider(_) | Hit::Scrollbar) => {}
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
