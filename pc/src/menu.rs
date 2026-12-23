//! Menu roda: 5 baris terlihat, yang di tengah adalah trail aktif.
//! Scroll punya momentum, dan baris muncul satu per satu saat menu dibuka.
//! Baris bergaya Liquid Glass: layar di belakang menu dipotret berulang selagi terbuka, lalu
//! diburamkan di dalam baris dan dibiaskan di tepinya.
use crate::{mask::solid, trails::LIST};
use std::{mem::{size_of, zeroed}, ptr::null_mut};
use tiny_skia::*;
use windows_sys::Win32::{Foundation::SIZE, Graphics::Gdi::*};

const N: i32 = LIST.len() as i32;

// Rasa scroll: makin besar TAU, makin panjang luncurannya (detik).
const TAU_STEP: f32 = 0.14; // satu klik roda / klik baris
const TAU_FLING: f32 = 0.32; // lemparan atau roda diputar cepat
// Kejernihan kaca: makin kecil makin bening
const FROST: f32 = 0.00; // porsi versi buram di isi kaca (0 = bening total)
const TINT: f32 = 0.05;  // lapisan gelap tipis supaya teks tetap terbaca
// Animasi muncul
const REVEAL_STAGGER: f32 = 0.06; // jeda antar baris, dari tengah ke luar
const REVEAL_TIME: f32 = 0.30;
// Animasi tutup
const PICK_TIME: f32 = 0.46;   // trail dipilih
const CANCEL_TIME: f32 = 0.22; // batal

/// Teks putih dari GDI dijadikan pixmap transparan (kecerahan = alpha).
unsafe fn label(text: &str, height: i32) -> Pixmap {
    let wide: Vec<u16> = text.encode_utf16().collect();
    let face: Vec<u16> = "Segoe UI\0".encode_utf16().collect();
    let dc = CreateCompatibleDC(null_mut());
    let font = CreateFontW(-height, 0, 0, 0, 600, 0, 0, 0, 1, 0, 0, 4, 0, face.as_ptr());
    let old_font = SelectObject(dc, font);
    let mut size: SIZE = zeroed();
    GetTextExtentPoint32W(dc, wide.as_ptr(), wide.len() as i32, &mut size);
    let (w, h) = (size.cx.max(1) + 4, size.cy.max(1));
    let mut info: BITMAPINFO = zeroed();
    info.bmiHeader.biSize = size_of::<BITMAPINFOHEADER>() as u32;
    info.bmiHeader.biWidth = w;
    info.bmiHeader.biHeight = -h;
    info.bmiHeader.biPlanes = 1;
    info.bmiHeader.biBitCount = 32;
    let mut bits = null_mut();
    let bmp = CreateDIBSection(dc, &info, DIB_RGB_COLORS, &mut bits, null_mut(), 0);
    let mut out = Pixmap::new(w as u32, h as u32).unwrap();
    if !bmp.is_null() {
        let old = SelectObject(dc, bmp);
        SetBkMode(dc, 1);
        SetTextColor(dc, 0x00FF_FFFF);
        TextOutW(dc, 2, 0, wide.as_ptr(), wide.len() as i32);
        GdiFlush();
        let src = std::slice::from_raw_parts(bits as *const u8, out.data().len());
        for (d, s) in out.data_mut().chunks_exact_mut(4).zip(src.chunks_exact(4)) {
            d.fill(s[1]);
        }
        SelectObject(dc, old);
        DeleteObject(bmp);
    }
    SelectObject(dc, old_font);
    DeleteObject(font);
    DeleteDC(dc);
    out
}

/// Potret layar di belakang menu: versi tajam untuk tepi, versi buram untuk isi.
struct Backdrop { sharp: Pixmap, frost: Pixmap }

/// Salin area layar. None bila gagal; menu lalu memakai baris pekat biasa.
unsafe fn grab(x: i32, y: i32, w: i32, h: i32) -> Option<Pixmap> {
    let screen = GetDC(null_mut());
    let dc = CreateCompatibleDC(screen);
    let mut info: BITMAPINFO = zeroed();
    info.bmiHeader.biSize = size_of::<BITMAPINFOHEADER>() as u32;
    info.bmiHeader.biWidth = w;
    info.bmiHeader.biHeight = -h;
    info.bmiHeader.biPlanes = 1;
    info.bmiHeader.biBitCount = 32;
    let mut bits = null_mut();
    let bmp = CreateDIBSection(screen, &info, DIB_RGB_COLORS, &mut bits, null_mut(), 0);
    let mut out = None;
    if !bmp.is_null() {
        let old = SelectObject(dc, bmp);
        if BitBlt(dc, 0, 0, w, h, screen, x, y, SRCCOPY) != 0 {
            GdiFlush();
            out = Pixmap::new(w as u32, h as u32).map(|mut pm| {
                let src = std::slice::from_raw_parts(bits as *const u8, pm.data().len());
                // Windows: BGRA, tiny-skia: RGBA
                for (d, s) in pm.data_mut().chunks_exact_mut(4).zip(src.chunks_exact(4)) {
                    d.copy_from_slice(&[s[2], s[1], s[0], 255]);
                }
                pm
            });
        }
        SelectObject(dc, old);
        DeleteObject(bmp);
    }
    DeleteDC(dc);
    ReleaseDC(null_mut(), screen);
    out
}

/// Kecilkan 4x, box blur tiga kali (mendekati Gaussian), lalu besarkan lagi.
fn frost(src: &Pixmap, radius: i32) -> Option<Pixmap> {
    let (w, h) = ((src.width() / 4).max(1), (src.height() / 4).max(1));
    let paint = PixmapPaint { quality: FilterQuality::Bilinear, ..Default::default() };
    let mut small = Pixmap::new(w, h)?;
    let down = Transform::from_scale(w as f32 / src.width() as f32, h as f32 / src.height() as f32);
    small.draw_pixmap(0, 0, src.as_ref(), &paint, down, None);
    let (w, h) = (w as i32, h as i32);
    for pass in 0..6 {
        let from = small.data().to_vec();
        let (dx, dy) = if pass % 2 == 0 { (1, 0) } else { (0, 1) };
        for (i, px) in small.data_mut().chunks_exact_mut(4).enumerate() {
            let (x, y) = (i as i32 % w, i as i32 / w);
            let mut sum = [0u32; 4];
            for k in -radius..=radius {
                let j = (((y + k * dy).clamp(0, h - 1) * w + (x + k * dx).clamp(0, w - 1)) * 4) as usize;
                for c in 0..4 { sum[c] += from[j + c] as u32; }
            }
            for c in 0..4 { px[c] = (sum[c] / (radius as u32 * 2 + 1)) as u8; }
        }
    }
    let mut out = Pixmap::new(src.width(), src.height())?;
    let up = Transform::from_scale(src.width() as f32 / w as f32, src.height() as f32 / h as f32);
    out.draw_pixmap(0, 0, small.as_ref(), &paint, up, None);
    Some(out)
}

pub struct Menu {
    d: f32,
    labels: Vec<Pixmap>,
    shadows: Vec<Pixmap>, // teks versi hitam, supaya terbaca di latar terang
    backdrop: Option<Backdrop>,
    pub x: i32,
    pub y: i32,
    pos: f32,
    target: i32,
    original: usize,
    wheel: i32,
    drag: Option<(i32, f32, bool)>, // y awal, posisi awal, sudah bergeser
    vel: f32,     // kecepatan seret, baris per detik
    last: f32,    // posisi pada frame sebelumnya
    tau: f32,     // lamanya luncuran yang sedang berjalan
    caught: bool, // tekan dipakai untuk menghentikan luncuran, bukan memilih
    age: f32,     // detik sejak menu dibuka
    closing: Option<(bool, f32)>, // (dipakai?, detik sejak mulai menutup)
}

impl Menu {
    pub unsafe fn new(d: f32) -> Self {
        let labels: Vec<Pixmap> = LIST.iter().map(|t| label(t.0, (18.0 * d) as i32)).collect();
        let shadows = labels.iter().map(|l| {
            let mut s = l.clone();
            for px in s.data_mut().chunks_exact_mut(4) { px[..3].fill(0); }
            s
        }).collect();
        Menu { d, labels, shadows, backdrop: None, x: 0, y: 0, pos: 0.0, target: 0, original: 0, wheel: 0, drag: None,
               vel: 0.0, last: 0.0, tau: TAU_STEP, caught: false, age: 0.0, closing: None }
    }

    pub fn width(&self) -> i32 { (310.0 * self.d) as i32 }
    fn row(&self) -> f32 { 46.0 * self.d }
    fn gap(&self) -> f32 { 8.0 * self.d }
    fn pitch(&self) -> f32 { self.row() + self.gap() } // jarak antar pusat baris
    pub fn height(&self) -> i32 { (self.pitch() * 5.0) as i32 }

    pub fn open(&mut self, x: i32, y: i32, current: usize) {
        (self.x, self.y) = (x, y);
        (self.pos, self.target, self.original) = (current as f32, current as i32, current);
        (self.wheel, self.drag) = (0, None);
        (self.vel, self.last, self.tau) = (0.0, current as f32, TAU_STEP);
        (self.caught, self.age, self.closing) = (false, 0.0, None);
        self.backdrop = None; // jangan pakai potret dari bukaan sebelumnya
    }

    /// Potret layar di posisi menu. Panggil setelah `open`, selagi jendela menu tersembunyi.
    pub unsafe fn capture(&mut self) {
        let radius = (3.0 * self.d).round().max(1.0) as i32;
        // gagal memotret: pakai potret sebelumnya
        let Some(sharp) = grab(self.x, self.y, self.width(), self.height()) else { return };
        // FROST = 0 berarti buram tidak terlihat, jadi tidak perlu dihitung
        let blurred = if FROST > 0.0 { frost(&sharp, radius) } else { Some(sharp.clone()) };
        if let Some(frost) = blurred {
            self.backdrop = Some(Backdrop { sharp, frost });
        }
    }

    pub fn selected(&self) -> usize { (self.pos.round() as i32).rem_euclid(N) as usize }
    pub fn original(&self) -> usize { self.original }

    /// Mulai animasi tutup. `keep` = trail dipilih, bukan dibatalkan.
    pub fn close(&mut self, keep: bool) {
        self.closing = Some((keep, 0.0));
        self.drag = None;
        self.target = self.pos.round() as i32;
    }
    pub fn closing(&self) -> bool { self.closing.is_some() }
    /// Animasi tutup selesai, jendela boleh disembunyikan.
    pub fn closed(&self) -> bool {
        matches!(self.closing, Some((keep, t)) if t >= if keep { PICK_TIME } else { CANCEL_TIME })
    }

    pub fn scroll(&mut self, delta: i32) {
        self.wheel += delta;
        let steps = -(self.wheel / 120);
        self.wheel %= 120;
        if steps == 0 { return; }
        let left = self.target as f32 - self.pos;
        // berbalik arah: buang sisa luncuran supaya langsung menurut
        if left * (steps as f32) < 0.0 { self.target = self.pos.round() as i32; }
        // roda diputar lagi saat masih meluncur: tambah dorongan
        let fast = left * (steps as f32) > 0.4;
        self.tau = if fast { TAU_FLING } else { TAU_STEP };
        self.target += if fast { steps * 2 } else { steps };
        self.target = self.target.clamp(self.pos.round() as i32 - 2 * N, self.pos.round() as i32 + 2 * N);
    }

    pub fn press(&mut self, y: i32) {
        self.caught = (self.target as f32 - self.pos).abs() > 0.5;
        self.target = self.pos.round() as i32;
        (self.vel, self.last, self.tau) = (0.0, self.pos, TAU_STEP);
        self.drag = Some((y, self.pos, false));
    }

    pub fn motion(&mut self, y: i32) {
        let (pitch, threshold) = (self.pitch(), 6.0 * self.d);
        if let Some((start, from, moved)) = &mut self.drag {
            if ((y - *start) as f32).abs() > threshold { *moved = true; }
            if *moved {
                self.pos = *from - (y - *start) as f32 / pitch;
                self.target = self.pos.round() as i32;
            }
        }
    }

    /// Klik dilepas. Some(true) = pakai pilihan, Some(false) = batal, None = tetap terbuka.
    pub fn release(&mut self, x: i32, y: i32) -> Option<bool> {
        let (_, _, moved) = self.drag.take()?;
        if moved {
            // momentum: tujuan = posisi yang akan dicapai kecepatan lepas, dibulatkan ke baris
            let throw = (self.vel * TAU_FLING).clamp(-2.0 * N as f32, 2.0 * N as f32);
            self.target = (self.pos + throw).round() as i32;
            self.tau = TAU_FLING;
            return None;
        }
        if self.caught { return None; }
        if x < self.x || x >= self.x + self.width() || y < self.y || y >= self.y + self.height() {
            return Some(false);
        }
        let offset = ((y - self.y) as f32 / self.pitch()) as i32 - 2;
        if offset == 0 { return Some(true); }
        self.target += offset;
        None
    }

    pub fn update(&mut self, dt: f32) {
        self.age += dt;
        if let Some((_, t)) = &mut self.closing { *t += dt; }
        if self.drag.is_some() {
            // kecepatan seret dihaluskan; diam sebentar sebelum lepas = tanpa lemparan
            if dt > 0.0 {
                let now = (self.pos - self.last) / dt;
                self.vel += (now - self.vel) * (dt * 30.0).min(1.0);
            }
            self.last = self.pos;
        } else {
            let left = self.target as f32 - self.pos;
            if left.abs() < 0.002 {
                self.pos = self.target as f32;
            } else {
                // peluruhan eksponensial: cepat di awal lalu melambat halus
                self.pos += left * (1.0 - (-dt / self.tau).exp());
            }
        }
    }

    /// Satu baris: kapsul kaca berisi titik warna dan nama trail.
    /// `focus` 1.0 = tepat di tengah, 0.0 = sejauh satu baris atau lebih.
    /// `place` = (x, y, skala) baris di dalam menu, supaya kaca memotret bagian layar yang tepat.
    fn item(&self, i: usize, focus: f32, flash: f32, place: (f32, f32, f32)) -> Option<Pixmap> {
        let (d, w, h) = (self.d, self.row_width(), self.row());
        let mut pm = Pixmap::new(w as u32, h as u32)?;
        let c = LIST[i].1;
        let radius = 20.0 * d;
        let card = rounded(w, h, radius)?;
        let id = Transform::identity();
        match &self.backdrop {
            Some(back) => {
                let (x, y, s) = place;
                // dari koordinat potret ke koordinat baris
                let to_row = Transform::from_row(1.0 / s, 0.0, 0.0, 1.0 / s, -x / s, -y / s);
                // clear glass: isi memakai potret tajam, hanya diberi sedikit buram
                pm.fill_path(&card, &glass(&back.sharp, to_row), FillRule::Winding, id, None);
                let mut haze = glass(&back.frost, to_row);
                haze.shader.apply_opacity(FROST);
                pm.fill_path(&card, &haze, FillRule::Winding, id, None);
                // pembiasan: di cincin tepi, latar tampak melengkung seperti lewat lensa
                let lens = 9.0 * d;
                let inner = rounded(w - 2.0 * lens, h - 2.0 * lens, radius - lens)?
                    .transform(Transform::from_translate(lens, lens))?;
                let mut ring = PathBuilder::new();
                ring.push_path(&card);
                ring.push_path(&inner);
                let bend = to_row.post_translate(-w / 2.0, -h / 2.0).post_scale(0.90, 0.65).post_translate(w / 2.0, h / 2.0);
                let shader = Pattern::new(back.sharp.as_ref(), SpreadMode::Pad, FilterQuality::Bilinear, 1.0, bend);
                let paint = Paint { shader, anti_alias: true, ..Default::default() };
                pm.fill_path(&ring.finish()?, &paint, FillRule::EvenOdd, id, None);
                pm.fill_path(&card, &solid(0, 0, 0, TINT), FillRule::Winding, id, None);
            }
            None => pm.fill_path(&card, &solid(26, 20, 40, 0.93), FillRule::Winding, id, None),
        }
        if focus > 0.0 {
            // sorotan warna trail pada baris tengah
            pm.fill_path(&card, &solid(c[0], c[1], c[2], 0.18 * focus), FillRule::Winding, id, None);
        }
        // kilau di bagian atas
        if let Some(paint) = gradient((0.0, 0.0), (0.0, h * 0.6), &[(0.0, 46), (1.0, 0)]) {
            pm.fill_path(&card, &paint, FillRule::Winding, id, None);
        }
        // tepi yang menangkap cahaya: terang di kiri atas dan kanan bawah
        let line = Stroke { width: 1.2 * d, ..Default::default() };
        if let Some(paint) = gradient((0.0, 0.0), (w * 0.3, h * 1.8), &[(0.0, 190), (0.35, 30), (0.65, 14), (1.0, 120)]) {
            pm.stroke_path(&card, &paint, &line, id, None);
        }
        if focus > 0.0 {
            pm.stroke_path(&card, &solid(c[0], c[1], c[2], 0.8 * focus), &line, id, None);
        }
        let (mid, scale) = (h / 2.0, 1.0 + 0.14 * focus);
        if let Some(dot) = PathBuilder::from_circle(22.0 * d, mid, 7.0 * d * scale) {
            pm.fill_path(&dot, &solid(c[0], c[1], c[2], 1.0), FillRule::Winding, id, None);
        }
        let text = &self.labels[i];
        let ts = Transform::from_scale(scale, scale).post_translate(42.0 * d, mid - text.height() as f32 * scale / 2.0);
        let paint = PixmapPaint { quality: FilterQuality::Bilinear, ..Default::default() };
        // tanpa lapisan abu-abu, keterbacaan dijaga oleh bayangan di sekeliling teks
        let shadow = PixmapPaint { opacity: 0.45, ..paint };
        for (dx, dy) in [(-1.0, 0.0), (1.0, 0.0), (0.0, -1.0), (0.0, 1.0), (0.0, 2.0)] {
            pm.draw_pixmap(0, 0, self.shadows[i].as_ref(), &shadow, ts.post_translate(dx * d, dy * d), None);
        }
        pm.draw_pixmap(0, 0, text.as_ref(), &paint, ts, None);
        if flash > 0.0 {
            pm.fill_path(&card, &solid(255, 255, 255, flash), FillRule::Winding, id, None);
        }
        Some(pm)
    }

    fn row_width(&self) -> f32 { self.width() as f32 - 24.0 * self.d }

    pub fn draw(&self) -> Option<Pixmap> {
        let (w, h, pitch) = (self.width() as u32, self.height() as u32, self.pitch());
        let mut pm = Pixmap::new(w, h)?; // latar transparan, jadi celah antar baris terlihat
        let (wf, mid) = (w as f32, h as f32 / 2.0);
        for i in 0..N {
            let half = N as f32 / 2.0;
            let off = (i as f32 - self.pos + half).rem_euclid(N as f32) - half;
            if off.abs() > 3.0 { continue; }
            // muncul: baris tengah dulu, lalu menyebar ke atas dan bawah
            let t = ((self.age - off.abs() * REVEAL_STAGGER) / REVEAL_TIME).clamp(0.0, 1.0);
            let e = 1.0 - (1.0 - t).powi(3);
            if e <= 0.0 { continue; }
            // nilai tambahan untuk animasi tutup
            let chosen = i as usize == self.selected();
            let (mut alpha, mut slide, mut spread, mut zoom, mut flash) = (1.0, 0.0, 1.0, 1.0, 0.0);
            match self.closing {
                // dipilih: baris aktif berdenyut dan berkilat, yang lain menyingkir
                Some((true, t)) if chosen => {
                    let pulse = (t / 0.26).min(1.0);
                    zoom = 1.0 + 0.065 * (pulse * std::f32::consts::PI).sin();
                    flash = (1.0 - t / 0.30).max(0.0) * 0.55;
                    let out = ((t - 0.30) / (PICK_TIME - 0.30)).clamp(0.0, 1.0);
                    alpha = 1.0 - out * out;
                    zoom *= 1.0 - 0.12 * out * out;
                }
                Some((true, t)) => {
                    let out = (t / 0.22).min(1.0);
                    alpha = (1.0 - out).powi(2);
                    spread = 1.0 + 0.35 * out * out;
                    zoom = 1.0 - 0.10 * out;
                }
                // batal: baris terluar dulu, lalu merapat ke tengah sambil keluar ke kiri
                Some((false, t)) => {
                    let delay = (2.0 - off.abs()).max(0.0) * 0.025;
                    let out = ((t - delay) / (CANCEL_TIME - 0.05)).clamp(0.0, 1.0);
                    let out = out * out;
                    (alpha, slide, spread, zoom) = (1.0 - out, out, 1.0 - 0.4 * out, 1.0 - 0.12 * out);
                }
                None => {}
            }
            if alpha <= 0.0 { continue; }
            let scale = (1.0 - 0.05 * off.abs().min(2.0)) * (0.88 + 0.12 * e) * zoom;
            // bergeser keluar dari tengah sambil masuk dari kiri
            // ukuran dibulatkan sama seperti pixmap baris
            let (iw, ih) = (self.row_width().floor(), self.row().floor());
            let x = wf / 2.0 - iw * scale / 2.0 - ((1.0 - e) + slide) * 28.0 * self.d;
            let y = mid + off * pitch * (0.6 + 0.4 * e) * spread - ih * scale / 2.0;
            let focus = (1.0 - off.abs()).max(0.0);
            let Some(item) = self.item(i as usize, focus, flash, (x, y, scale)) else { continue };
            let paint = PixmapPaint { opacity: e * alpha, quality: FilterQuality::Bilinear, ..Default::default() };
            pm.draw_pixmap(0, 0, item.as_ref(), &paint, Transform::from_scale(scale, scale).post_translate(x, y), None);
        }
        // pudar transparan di batas atas dan bawah
        let fade = pitch * 1.5;
        for (j, line) in pm.data_mut().chunks_exact_mut(w as usize * 4).enumerate() {
            let edge = (j as f32 + 0.5).min(h as f32 - j as f32 - 0.5);
            let t = (edge / fade).clamp(0.0, 1.0);
            let a = t * t * (3.0 - 2.0 * t);
            for v in line { *v = (*v as f32 * a) as u8; }
        }
        Some(pm)
    }
}

/// Isian bergambar potret layar, digeser sesuai `ts`.
fn glass(src: &Pixmap, ts: Transform) -> Paint<'_> {
    let shader = Pattern::new(src.as_ref(), SpreadMode::Pad, FilterQuality::Bilinear, 1.0, ts);
    Paint { shader, anti_alias: true, ..Default::default() }
}

/// Gradasi putih; tiap titik = (posisi, alpha).
fn gradient(from: (f32, f32), to: (f32, f32), stops: &[(f32, u8)]) -> Option<Paint<'static>> {
    let stops = stops.iter().map(|&(p, a)| GradientStop::new(p, Color::from_rgba8(255, 255, 255, a))).collect();
    let (from, to) = (Point::from_xy(from.0, from.1), Point::from_xy(to.0, to.1));
    let shader = LinearGradient::new(from, to, stops, SpreadMode::Pad, Transform::identity())?;
    Some(Paint { shader, anti_alias: true, ..Default::default() })
}

fn rounded(w: f32, h: f32, r: f32) -> Option<Path> {
    let (a, b, c, e) = (1.0, 1.0, w - 1.0, h - 1.0); // sisakan 1px untuk garis tepi
    let mut p = PathBuilder::new();
    p.move_to(a + r, b);
    p.line_to(c - r, b);
    p.quad_to(c, b, c, b + r);
    p.line_to(c, e - r);
    p.quad_to(c, e, c - r, e);
    p.line_to(a + r, e);
    p.quad_to(a, e, a, e - r);
    p.line_to(a, b + r);
    p.quad_to(a, b, a + r, b);
    p.close();
    p.finish()
}
