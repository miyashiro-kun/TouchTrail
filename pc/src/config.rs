//! Pengaturan per trail (seperti TrailConfig di Android). Disimpan per nama trail.
use crate::trails::LIST;
use std::path::Path;

pub const MIN: f32 = 0.5;
pub const MAX: f32 = 2.0;

/// 1.0 = bawaan.
#[derive(Clone, Copy, PartialEq)]
pub struct Cfg {
    pub size: f32,
    pub length: f32, // umur jejak
    pub fade: f32,   // lamanya memudar setelah tombol dilepas
    pub amount: f32, // banyaknya jimat (Ji Xuan)
    pub speed: f32,  // kecepatan kepakan (Ji Xuan)
    pub clock: f32,  // ukuran jam (Firefly)
    pub bros: f32,   // ukuran bros saat klik (Firefly)
    pub wing: f32,   // ukuran sayap (Firefly)
}

pub const DEFAULT: Cfg = Cfg { size: 1.0, length: 1.0, fade: 1.0, amount: 1.0, speed: 1.0, clock: 1.0, bros: 1.0, wing: 1.0 };

/// Batas bawah slider ke-i; jimat dan kepakan boleh lebih kecil.
pub fn min(i: usize) -> f32 { if i == 3 || i == 4 { 0.25 } else { MIN } }

impl Cfg {
    pub fn get(&self, i: usize) -> f32 { [self.size, self.length, self.fade, self.amount, self.speed, self.clock, self.bros, self.wing][i] }

    pub fn set(&mut self, i: usize, v: f32) {
        // kelipatan 0.05
        let v = ((v * 20.0).round() / 20.0).clamp(min(i), MAX);
        match i {
            0 => self.size = v,
            1 => self.length = v,
            2 => self.fade = v,
            3 => self.amount = v,
            4 => self.speed = v,
            5 => self.clock = v,
            6 => self.bros = v,
            _ => self.wing = v,
        }
    }
}

/// Satu baris per trail: nama=ukuran,panjang,fade,jimat,kepakan,jam,bros,sayap
pub fn load(path: Option<&Path>) -> Vec<Cfg> {
    let mut out = vec![DEFAULT; LIST.len()];
    let Some(text) = path.and_then(|p| std::fs::read_to_string(p).ok()) else { return out };
    for line in text.lines() {
        let Some((name, values)) = line.split_once('=') else { continue };
        let Some(i) = LIST.iter().position(|t| t.0 == name) else { continue };
        for (field, v) in values.split(',').take(8).enumerate() {
            if let Ok(v) = v.trim().parse::<f32>() {
                if v.is_finite() { out[i].set(field, v); }
            }
        }
    }
    out
}

pub fn save(path: Option<&Path>, all: &[Cfg]) {
    let Some(path) = path else { return };
    if let Some(dir) = path.parent() { let _ = std::fs::create_dir_all(dir); }
    let text: String = LIST.iter().zip(all)
        .map(|(t, c)| format!("{}={}\n", t.0, (0..8).map(|i| format!("{:.2}", c.get(i))).collect::<Vec<_>>().join(",")))
        .collect();
    let _ = std::fs::write(path, text);
}
