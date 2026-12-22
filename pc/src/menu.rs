//! Menu roda: 5 baris terlihat, yang di tengah adalah trail aktif.
use crate::{mask::solid, trails::LIST};
use std::{mem::{size_of, zeroed}, ptr::null_mut};
use tiny_skia::*;
use windows_sys::Win32::{Foundation::SIZE, Graphics::Gdi::*};

const N: i32 = LIST.len() as i32;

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
}

impl Menu {
    pub unsafe fn new(d: f32) -> Self {
        let labels = LIST.iter().map(|t| label(t.0, (18.0 * d) as i32)).collect();
        Menu { d, labels, x: 0, y: 0, pos: 0.0, target: 0, original: 0, wheel: 0, drag: None }
    }

    pub fn width(&self) -> i32 { (230.0 * self.d) as i32 }
    fn row(&self) -> f32 { 48.0 * self.d }
    pub fn height(&self) -> i32 { (self.row() * 5.0) as i32 }

    pub fn open(&mut self, x: i32, y: i32, current: usize) {
        (self.x, self.y) = (x, y);
        (self.pos, self.target, self.original) = (current as f32, current as i32, current);
        (self.wheel, self.drag) = (0, None);
    }

    pub fn selected(&self) -> usize { self.target.rem_euclid(N) as usize }
    pub fn original(&self) -> usize { self.original }

    pub fn scroll(&mut self, delta: i32) {
        self.wheel += delta;
        self.target -= self.wheel / 120;
        self.wheel %= 120;
    }

    pub fn press(&mut self, y: i32) {
        self.drag = Some((y, self.pos, false));
    }

    pub fn motion(&mut self, y: i32) {
        let (row, threshold) = (self.row(), 6.0 * self.d);
        if let Some((start, from, moved)) = &mut self.drag {
            if ((y - *start) as f32).abs() > threshold { *moved = true; }
            if *moved {
                self.pos = *from - (y - *start) as f32 / row;
                self.target = self.pos.round() as i32;
            }
        }
    }

    /// Klik dilepas. Some(true) = pakai pilihan, Some(false) = batal, None = tetap terbuka.
    pub fn release(&mut self, x: i32, y: i32) -> Option<bool> {
        let (_, _, moved) = self.drag.take()?;
        if moved { return None; }
        if x < self.x || x >= self.x + self.width() || y < self.y || y >= self.y + self.height() {
            return Some(false);
        }
        let offset = ((y - self.y) as f32 / self.row()) as i32 - 2;
        if offset == 0 { return Some(true); }
        self.target += offset;
        None
    }

    pub fn update(&mut self, dt: f32) {
        if !matches!(self.drag, Some((_, _, true))) {
            self.pos += (self.target as f32 - self.pos) * (dt * 16.0).min(1.0);
        }
    }

    pub fn draw(&self) -> Option<Pixmap> {
        let (w, h, d, row) = (self.width() as u32, self.height() as u32, self.d, self.row());
        let mut pm = Pixmap::new(w, h)?;
        let (wf, mid) = (w as f32, h as f32 / 2.0);
        pm.fill(Color::from_rgba8(26, 20, 40, 238));
        // sorotan baris tengah, warnanya mengikuti trail
        let c = LIST[self.selected()].1;
        if let Some(rect) = Rect::from_xywh(0.0, mid - row / 2.0, wf, row) {
            pm.fill_rect(rect, &solid(c[0], c[1], c[2], 0.28), Transform::identity(), None);
        }
        if let Some(rect) = Rect::from_xywh(0.0, mid - row / 2.0, 4.0 * d, row) {
            pm.fill_rect(rect, &solid(c[0], c[1], c[2], 1.0), Transform::identity(), None);
        }
        for i in 0..N {
            let half = N as f32 / 2.0;
            let off = (i as f32 - self.pos + half).rem_euclid(N as f32) - half;
            if off.abs() > 3.0 { continue; }
            let y = mid + off * row;
            let scale = 1.2 - 0.14 * off.abs().min(2.5);
            let c = LIST[i as usize].1;
            if let Some(path) = PathBuilder::from_circle(30.0 * d, y, 8.0 * d * scale) {
                pm.fill_path(&path, &solid(c[0], c[1], c[2], 1.0), FillRule::Winding, Transform::identity(), None);
            }
            let text = &self.labels[i as usize];
            let ts = Transform::from_scale(scale, scale).post_translate(52.0 * d, y - text.height() as f32 * scale / 2.0);
            let paint = PixmapPaint { quality: FilterQuality::Bilinear, ..Default::default() };
            pm.draw_pixmap(0, 0, text.as_ref(), &paint, ts, None);
        }
        // pudar transparan di batas atas dan bawah
        let fade = row * 1.7;
        for (j, line) in pm.data_mut().chunks_exact_mut(w as usize * 4).enumerate() {
            let edge = (j as f32 + 0.5).min(h as f32 - j as f32 - 0.5);
            let t = (edge / fade).clamp(0.0, 1.0);
            let a = t * t * (3.0 - 2.0 * t);
            for v in line { *v = (*v as f32 * a) as u8; }
        }
        Some(pm)
    }
}
