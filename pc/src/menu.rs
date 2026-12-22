//! Menu roda: 5 baris terlihat, yang di tengah adalah trail aktif.
//! Scroll punya momentum, dan baris muncul satu per satu saat menu dibuka.
use crate::{mask::solid, trails::LIST};
use std::{mem::{size_of, zeroed}, ptr::null_mut};
use tiny_skia::*;
use windows_sys::Win32::{Foundation::SIZE, Graphics::Gdi::*};

const N: i32 = LIST.len() as i32;

// Rasa scroll: makin besar TAU, makin panjang luncurannya (detik).
const TAU_STEP: f32 = 0.14; // satu klik roda / klik baris
const TAU_FLING: f32 = 0.32; // lemparan atau roda diputar cepat
// Animasi muncul
const REVEAL_STAGGER: f32 = 0.06; // jeda antar baris, dari tengah ke luar
const REVEAL_TIME: f32 = 0.30;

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

pub struct Menu {
    d: f32,
    labels: Vec<Pixmap>,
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
}

impl Menu {
    pub unsafe fn new(d: f32) -> Self {
        let labels = LIST.iter().map(|t| label(t.0, (18.0 * d) as i32)).collect();
        Menu { d, labels, x: 0, y: 0, pos: 0.0, target: 0, original: 0, wheel: 0, drag: None,
               vel: 0.0, last: 0.0, tau: TAU_STEP, caught: false, age: 0.0 }
    }

    pub fn width(&self) -> i32 { (230.0 * self.d) as i32 }
    fn row(&self) -> f32 { 46.0 * self.d }
    fn gap(&self) -> f32 { 8.0 * self.d }
    fn pitch(&self) -> f32 { self.row() + self.gap() } // jarak antar pusat baris
    pub fn height(&self) -> i32 { (self.pitch() * 5.0) as i32 }

    pub fn open(&mut self, x: i32, y: i32, current: usize) {
        (self.x, self.y) = (x, y);
        (self.pos, self.target, self.original) = (current as f32, current as i32, current);
        (self.wheel, self.drag) = (0, None);
        (self.vel, self.last, self.tau) = (0.0, current as f32, TAU_STEP);
        (self.caught, self.age) = (false, 0.0);
    }

    pub fn selected(&self) -> usize { (self.pos.round() as i32).rem_euclid(N) as usize }
    pub fn original(&self) -> usize { self.original }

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

    /// Satu baris: kartu membulat berisi titik warna dan nama trail.
    /// `focus` 1.0 = tepat di tengah, 0.0 = sejauh satu baris atau lebih.
    fn item(&self, i: usize, focus: f32) -> Option<Pixmap> {
        let (d, w, h) = (self.d, self.width() as f32 - 16.0 * self.d, self.row());
        let mut pm = Pixmap::new(w as u32, h as u32)?;
        let c = LIST[i].1;
        let card = rounded(w, h, 14.0 * d)?;
        let id = Transform::identity();
        pm.fill_path(&card, &solid(26, 20, 40, 0.93), FillRule::Winding, id, None);
        if focus > 0.0 {
            // sorotan warna trail pada baris tengah
            pm.fill_path(&card, &solid(c[0], c[1], c[2], 0.28 * focus), FillRule::Winding, id, None);
            let line = Stroke { width: 1.5 * d, ..Default::default() };
            pm.stroke_path(&card, &solid(c[0], c[1], c[2], focus), &line, id, None);
        }
        let (mid, scale) = (h / 2.0, 1.0 + 0.14 * focus);
        if let Some(dot) = PathBuilder::from_circle(22.0 * d, mid, 7.0 * d * scale) {
            pm.fill_path(&dot, &solid(c[0], c[1], c[2], 1.0), FillRule::Winding, id, None);
        }
        let text = &self.labels[i];
        let ts = Transform::from_scale(scale, scale).post_translate(42.0 * d, mid - text.height() as f32 * scale / 2.0);
        let paint = PixmapPaint { quality: FilterQuality::Bilinear, ..Default::default() };
        pm.draw_pixmap(0, 0, text.as_ref(), &paint, ts, None);
        Some(pm)
    }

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
            let Some(item) = self.item(i as usize, (1.0 - off.abs()).max(0.0)) else { continue };
            let scale = (1.0 - 0.05 * off.abs().min(2.0)) * (0.88 + 0.12 * e);
            // bergeser keluar dari tengah sambil masuk dari kiri
            let x = wf / 2.0 - item.width() as f32 * scale / 2.0 - (1.0 - e) * 28.0 * self.d;
            let y = mid + off * pitch * (0.6 + 0.4 * e) - item.height() as f32 * scale / 2.0;
            let paint = PixmapPaint { opacity: e, quality: FilterQuality::Bilinear, ..Default::default() };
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
