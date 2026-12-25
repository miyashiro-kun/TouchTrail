//! Firefly. Tidak bergantung pada Windows.
//! Klik: bros pita muncul, empat pita kupu-kupu mengepak, dua pita panjang berkibar seperti kain.
//! Tahan diam: jam di tengah pusaran api hitam-ungu, dan dua jarum; 1,5 detik kemudian jarum hitam mundur ke 9 lalu lanjut ke kiri sampai 12.
//! Geser: sayap (kepakan sama dengan LV.999, helainya lemas seperti kain), aura hijau-putih, dan kupu-kupu sewarna sayap.
use crate::{lv999::upscale2, mask::{solid, Rng}};
use std::{collections::VecDeque, f32::consts::TAU};
use tiny_skia::*;

type P = (f32, f32);

const HOLD_MS: f32 = 220.0;
const TAP_MS: f32 = 1500.0;
const FADE_MS: f32 = 450.0;
const CLOCK_FADE_MS: f32 = 220.0;
const TRAIL_MS: f32 = 480.0;  // LV.999: 320
const MAX_GHOSTS: usize = 14; // LV.999: 6
const FLY_MS: f32 = 900.0;
const MAX_FLIES: usize = 40;

// urutan jarum (milidetik asli sejak jam muncul)
const HANDS_AT: f32 = 220.0;
const WIND_AT: f32 = 450.0 + 900.0; // jeda 0,9 detik setelah jarum tampil penuh
const WIND_MS: f32 = 400.0;
const SPIN_AT: f32 = WIND_AT + WIND_MS + 120.0;
const SPIN_MS: f32 = 900.0;

// sayap: koordinat pada sayap.webp (sisi kiri; kanan dicerminkan)
const CX: f32 = 586.0;
const CY: f32 = 330.0;
const BLADE: [[f32; 4]; 3] = [[188.0, 233.0, 319.0, 206.0], [177.0, 235.0, 336.0, 588.0], [390.0, 260.0, 177.0, 290.0]];
const PIVOT: [P; 3] = [(500.0, 242.0), (490.0, 258.0), (562.0, 268.0)];
const TIP: [P; 3] = [(200.0, 425.0), (200.0, 800.0), (400.0, 535.0)];
const SWING: [f32; 3] = [22.0, 11.0, 10.0];

// kain: satuan sama dengan sayap.webp
const WAVE: [f32; 3] = [32.0, 48.0, 27.0]; // simpangan ujung tiap helai
const BEND: f32 = 165.0; // lenturan terjauh ujung helai saat diseret
const PULL: f32 = 85.0; // seberapa cepat lenturan itu tercapai menurut kecepatan geser
const NODES: [f32; 3] = [0.34, 0.67, 1.0]; // titik kain di sepanjang helai (0 = pangkal)
const SPRING: [f32; 3] = [21.0, 15.0, 10.5]; // rad/detik; makin ke ujung makin lambat menyusul

macro_rules! webp {
    ($name:literal) => { load(include_bytes!(concat!("../assets/kupu_", $name, ".webp"))) };
}

fn load(bytes: &[u8]) -> Pixmap {
    let img = image::load_from_memory(bytes).expect("webp kupu rusak").to_rgba8();
    let mut pm = Pixmap::new(img.width(), img.height()).expect("ukuran webp kupu salah");
    for (d, s) in pm.data_mut().chunks_exact_mut(4).zip(img.pixels()) {
        let a = s[3] as u32;
        for i in 0..3 { d[i] = ((s[i] as u32 * a + 127) / 255) as u8; } // premultiplied
        d[3] = s[3];
    }
    pm
}

/// Gambar `src` ke persegi (x, y, w, h) dalam koordinat `base`.
fn blit(pm: &mut Pixmap, src: &Pixmap, [x, y, w, h]: [f32; 4], base: Transform, opacity: f32, blend_mode: BlendMode) {
    let paint = PixmapPaint { opacity: opacity.clamp(0.0, 1.0), blend_mode, quality: FilterQuality::Bilinear };
    let ts = base.pre_translate(x, y).pre_scale(w / src.width() as f32, h / src.height() as f32);
    pm.draw_pixmap(0, 0, src.as_ref(), &paint, ts, None);
}

const FIRE: usize = 260; // sisi kanvas api (piksel); diperbesar saat ditempel
pub(crate) const NOISE: usize = 256;

/// Derau halus yang tersambung di tepinya (fbm 4 oktaf), nilai 0..1.
pub(crate) fn noise_map(rng: &mut Rng) -> Vec<f32> {
    let mut out = vec![0.0; NOISE * NOISE];
    for (cells, gain) in [(8, 0.5), (16, 0.27), (32, 0.15), (64, 0.08)] {
        let grid: Vec<f32> = (0..cells * cells).map(|_| rng.f()).collect();
        let step = NOISE / cells;
        for (i, v) in out.iter_mut().enumerate() {
            let (x, y) = (i % NOISE, i / NOISE);
            let (gx, gy) = (x / step, y / step);
            let (fx, fy) = (smooth((x % step) as f32 / step as f32), smooth((y % step) as f32 / step as f32));
            let at = |x: usize, y: usize| grid[(y % cells) * cells + x % cells];
            let top = at(gx, gy) + (at(gx + 1, gy) - at(gx, gy)) * fx;
            let bottom = at(gx, gy + 1) + (at(gx + 1, gy + 1) - at(gx, gy + 1)) * fx;
            *v += (top + (bottom - top) * fy) * gain;
        }
    }
    out
}

pub(crate) fn sample(map: &[f32], x: f32, y: f32) -> f32 {
    let (x0, y0) = (x.floor(), y.floor());
    let (fx, fy) = (x - x0, y - y0);
    let at = |dx: i32, dy: i32| {
        map[((y0 as i32 + dy) & 255) as usize * NOISE + ((x0 as i32 + dx) & 255) as usize]
    };
    let top = at(0, 0) + (at(1, 0) - at(0, 0)) * fx;
    let bottom = at(0, 1) + (at(1, 1) - at(0, 1)) * fx;
    top + (bottom - top) * fy
}

/// Api hitam-ungu yang berpusar. Jari-jari r: 1.0 = tepi kanvas, cincin jam sekitar 0.6.
fn fire(map: &[f32], time: f32) -> Option<Pixmap> {
    let mut pm = Pixmap::new(FIRE as u32, FIRE as u32)?;
    let half = FIRE as f32 / 2.0;
    for (i, px) in pm.data_mut().chunks_exact_mut(4).enumerate() {
        let x = ((i % FIRE) as f32 + 0.5 - half) / half;
        let y = ((i / FIRE) as f32 + 0.5 - half) / half;
        let r = x.hypot(y);
        if !(0.36..1.0).contains(&r) { continue; }
        let turn = y.atan2(x) / TAU; // -0.5..0.5
        // lidah api: derau dipelintir menurut jari-jari, berputar, dan menjalar ke luar.
        // Kelipatan 256 pada `turn` membuat sambungan di 180 derajat tidak terlihat.
        let a = sample(map, (turn + r * 0.55) * 512.0 - time * 70.0, r * 150.0 - time * 55.0);
        let b = sample(map, (turn + r * 0.9) * 768.0 - time * 125.0, r * 230.0 - time * 90.0 + 90.0);
        let flame = a * 0.65 + b * 0.35;
        // tepi luar bergerigi mengikuti derau; bagian tengah jam dibiarkan bersih
        let reach = 0.66 + (flame - 0.5) * 0.9;
        let body = smooth((r - 0.36) / 0.2) * smooth((reach + 0.17 - r) / 0.3) * smooth((1.0 - r) / 0.1);
        let alpha = (body * (0.75 + 1.3 * smooth((flame - 0.3) / 0.4))).min(1.0);
        if alpha <= 0.004 { continue; }
        // hitam -> ungu tua -> ungu terang -> lembayung nyaris putih di inti lidah
        let heat = smooth((flame - 0.4) / 0.34) * (1.0 - 0.35 * smooth((r - 0.7) / 0.3));
        let stops = [[8.0, 0.0, 18.0], [62.0, 8.0, 150.0], [142.0, 60.0, 255.0], [228.0, 200.0, 255.0]];
        let k = heat * 2.999;
        let (n, f) = (k as usize, k.fract());
        for c in 0..3 { px[c] = ((stops[n][c] + (stops[n + 1][c] - stops[n][c]) * f) * alpha) as u8; }
        px[3] = (alpha * 255.0) as u8;
    }
    Some(pm)
}

/// Tempel api ke persegi (x, y, side). Jauh lebih ringan daripada draw_pixmap berskala
/// karena piksel kosong langsung dilewati. screen = mode Screen, selain itu SourceOver.
pub(crate) fn stretch(dst: &mut Pixmap, src: &Pixmap, x: f32, y: f32, side: f32, opacity: f32, screen: bool) {
    let a = (opacity.clamp(0.0, 1.0) * 256.0) as u32;
    if a == 0 || side < 2.0 { return; }
    let (dw, dh, sw) = (dst.width() as i32, dst.height() as i32, src.width() as usize);
    let step = sw as f32 / side; // piksel sumber per piksel layar
    let last = (sw - 1) as f32 * 256.0;
    let at = |v: i32, o: f32| (((v as f32 + 0.5 - o) * step - 0.5) * 256.0).clamp(0.0, last) as usize;
    let (from, to) = ((x.floor() as i32).max(0), ((x + side).ceil() as i32).min(dw));
    let cols: Vec<usize> = (from..to).map(|i| at(i, x)).collect();
    let (src, out) = (src.data(), dst.data_mut());
    for j in (y.floor() as i32).max(0)..((y + side).ceil() as i32).min(dh) {
        let v = at(j, y);
        let (top, fy) = (v >> 8, (v & 255) as u32);
        let bottom = (top + 1).min(sw - 1);
        for (i, &u) in (from..to).zip(&cols) {
            let (left, fx) = (u >> 8, (u & 255) as u32);
            let right = (left + 1).min(sw - 1);
            let q = [top * sw + left, top * sw + right, bottom * sw + left, bottom * sw + right].map(|p| p * 4);
            if q.iter().all(|&p| src[p + 3] == 0) { continue; }
            let w = [(256 - fx) * (256 - fy), fx * (256 - fy), (256 - fx) * fy, fx * fy];
            let c = [0, 1, 2, 3].map(|c| ((0..4).map(|n| src[q[n] + c] as u32 * w[n]).sum::<u32>() >> 16) * a >> 8);
            let d = &mut out[(j * dw + i) as usize * 4..][..4];
            for k in 0..4 {
                let under = d[k] as u32;
                let kept = if screen { under * (255 - c[k]) } else { under * (255 - c[3]) };
                d[k] = (c[k] + (kept + 127) / 255).min(255) as u8;
            }
        }
    }
}

pub(crate) fn smooth(k: f32) -> f32 { let k = k.clamp(0.0, 1.0); k * k * (3.0 - 2.0 * k) }

/// 0 -> 1 dengan sedikit melewati tujuan; s makin besar, makin jauh lewatnya.
fn back(k: f32, s: f32) -> f32 {
    let k = k.clamp(0.0, 1.0) - 1.0;
    1.0 + (s + 1.0) * k * k * k + s * k * k
}

/// Warna kupu-kupu, diambil dari sayap: pangkal, tengah, ujung.
const TINTS: [[[u8; 3]; 3]; 3] = [
    [[245, 235, 240], [95, 225, 225], [15, 80, 140]],
    [[255, 210, 228], [180, 180, 225], [40, 145, 195]],
    [[232, 255, 250], [60, 238, 232], [20, 115, 165]],
];

/// Sudut jarum hitam (derajat, searah jarum jam dari angka 12).
fn hand_angle(t: f32) -> f32 {
    if t < SPIN_AT {
        // ke kiri, ke angka 9: ease in-out kubik
        let k = ((t - WIND_AT) / WIND_MS).clamp(0.0, 1.0);
        let e = if k < 0.5 { 4.0 * k * k * k } else { 1.0 - (2.0 - 2.0 * k).powi(3) / 2.0 };
        -90.0 * e
    } else {
        // terus ke kiri sampai 12: mulai pelan, lalu lewat sedikit
        let k = ((t - SPIN_AT) / SPIN_MS).clamp(0.0, 1.0);
        -90.0 - 270.0 * back(k.powf(1.5), 1.35)
    }
}

/// Sama dengan LV.999: turun dari pose terangkat, sedikit melewati lalu diam (bernapas pelan).
fn flap(i: usize, age: f32) -> f32 {
    let k = ((age - 120.0 - i as f32 * 70.0) / 420.0).clamp(0.0, 1.0);
    SWING[i] * (1.0 - back(k, 1.7)) - 1.2 * (age / 420.0 + i as f32).sin() * k
}

fn wing_scale(d: f32, age: f32) -> f32 { 240.0 * d * back(age / 220.0, 1.2) / 828.0 }

/// Pita panjang sebagai kain: tiap baris digeser oleh gelombang yang merambat ke ujung.
/// Pangkal diam, makin ke ujung makin bebas. (y0, len) dalam koordinat tap.webp.
fn cloth(src: &Pixmap, y0: f32, len: f32, age: f32, phase: f32) -> Option<Pixmap> {
    let (w, h) = (src.width() as usize, src.height() as usize);
    let k = w as f32 / 864.0; // piksel aset per piksel tap.webp
    let mut out = Pixmap::new(src.width(), src.height())?;
    let strength = 0.4 + 0.6 * (-age / 650.0).exp();
    for (y, (row, from)) in out.data_mut().chunks_exact_mut(w * 4).zip(src.data().chunks_exact(w * 4)).enumerate().take(h) {
        let s = ((y as f32 / k - y0) / len).clamp(0.0, 1.0);
        let wave = age / 135.0 - s * 3.6 + phase;
        let dx = 30.0 * k * s.powf(1.4) * wave.sin() * strength;
        let shade = 1.0 + 0.22 * s.sqrt() * wave.cos() * strength; // lipatan menangkap cahaya
        let (base, f) = ((-dx).floor() as isize, -dx - (-dx).floor());
        for x in 0..w {
            let at = |i: isize, c: usize| if i >= 0 && (i as usize) < w { from[i as usize * 4 + c] as f32 } else { 0.0 };
            let i = x as isize + base;
            let a = at(i, 3) * (1.0 - f) + at(i + 1, 3) * f;
            if a < 0.5 { continue; }
            for c in 0..3 { row[x * 4 + c] = ((at(i, c) * (1.0 - f) + at(i + 1, c) * f) * shade).min(a) as u8; }
            row[x * 4 + 3] = a as u8;
        }
    }
    Some(out)
}

/// Lenturan satu helai pada satu saat. Pangkal (engsel) diam, makin ke ujung makin lemas.
struct Sway { pivot: P, axis: P, len: f32, amp: f32, time: f32, phase: f32, bend: [f32; 3] }

impl Sway {
    /// s: 0 di pangkal, 1 di ujung. Hasil: geseran tegak lurus sumbu helai, dan terang lipatan.
    fn at(&self, s: f32) -> (f32, f32) {
        let s = s.clamp(0.0, 1.2);
        let free = s * s.sqrt(); // pangkal nyaris kaku
        let slow = self.time / 230.0 - s * 4.4 + self.phase;
        let fast = self.time / 137.0 - s * 8.5 + self.phase * 2.3;
        let shift = free * self.amp * (slow.sin() + 0.38 * fast.sin()) + self.curve(s);
        let shade = 1.0 + 0.17 * s.min(1.0) * (0.75 * slow.cos() + 0.25 * fast.cos());
        (shift, shade)
    }

    /// Lengkung halus (Catmull-Rom) lewat pangkal dan titik-titik kain.
    fn curve(&self, s: f32) -> f32 {
        let [a, b, c] = self.bend;
        let p = [-a, 0.0, a, b, c, 2.0 * c - b];
        let x = s.min(1.0) * 3.0;
        let i = (x as usize).min(2);
        let t = x - i as f32;
        let [p0, p1, p2, p3] = [p[i], p[i + 1], p[i + 2], p[i + 3]];
        0.5 * (2.0 * p1 + (p2 - p0) * t + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t * t
            + (3.0 * p1 - p0 - 3.0 * p2 + p3) * t * t * t)
    }
}

/// Satu titik kain: simpangan tegak lurus helai (satuan sayap.webp) dan kecepatannya per detik.
#[derive(Clone, Copy, Default)]
struct Knot { q: f32, v: f32 }
/// [sisi][helai][titik]
type Weave<T> = [[[T; 3]; 3]; 2];

/// Lenturkan `src` yang menempati persegi `rect`. Geserannya tegak lurus sumbu, jadi posisi
/// sepanjang sumbu tidak berubah dan gambar tidak pernah terlipat menimpa dirinya sendiri.
fn drape(src: &Pixmap, [x, y, w, h]: [f32; 4], sway: &Sway, lit: bool) -> Option<(Pixmap, [f32; 4])> {
    let (sw, sh) = (src.width() as usize, src.height() as usize);
    let (kx, ky) = (sw as f32 / w, sh as f32 / h); // piksel aset per satuan
    let (ax, ay) = sway.axis;
    let (nx, ny) = (-ay, ax);
    // tabel menurut posisi sepanjang sumbu, supaya sinus tidak dihitung per piksel
    const STEPS: usize = 128;
    let table: [(f32, f32); STEPS + 1] = std::array::from_fn(|i| sway.at(i as f32 / STEPS as f32 * 1.2));
    // ruang tambahan sebesar geseran terjauh saja, supaya tidak terpotong dan tidak boros
    let reach = table.iter().fold(0.0f32, |m, t| m.max(t.0.abs()));
    let (mx, my) = ((reach * nx.abs() * kx).ceil() + 1.0, (reach * ny.abs() * ky).ceil() + 1.0);
    let (dw, dh) = (sw + 2 * mx as usize, sh + 2 * my as usize);
    let rect = [x - mx / kx, y - my / ky, dw as f32 / kx, dh as f32 / ky];
    let mut out = Pixmap::new(dw as u32, dh as u32)?;
    let from = src.data();
    // hitungan per piksel memakai bilangan bulat (skala 256) karena dijalankan tiap frame
    let fixed = table.map(|(shift, shade)| (shift, (shade * 256.0) as u32));
    let step = ax / kx / sway.len / 1.2 * STEPS as f32; // pertambahan indeks tabel per piksel ke kanan
    let (du, dv) = (nx * kx, ny * ky);
    for (j, row) in out.data_mut().chunks_exact_mut(dw * 4).enumerate() {
        let py = rect[1] + (j as f32 + 0.5) / ky - sway.pivot.1;
        let qx = rect[0] + 0.5 / kx - sway.pivot.0;
        let start = (qx * ax + py * ay) / sway.len / 1.2 * STEPS as f32;
        for (i, px) in row.chunks_exact_mut(4).enumerate() {
            let t = (start + step * i as f32).clamp(0.0, STEPS as f32);
            let n = (t as usize).min(STEPS - 1);
            let shift = fixed[n].0 + (fixed[n + 1].0 - fixed[n].0) * (t - n as f32);
            let u = i as f32 - mx - shift * du;
            let v = j as f32 - my - shift * dv;
            if u <= -1.0 || v <= -1.0 || u >= sw as f32 || v >= sh as f32 { continue; }
            // digeser 1 dulu supaya pembulatan ke bawah cukup dengan memotong
            let (u, v) = (((u + 1.0) * 256.0) as usize, ((v + 1.0) * 256.0) as usize);
            let (a, b) = ((u >> 8) as isize - 1, (v >> 8) as isize - 1);
            let (fu, fv) = ((u & 255) as u32, (v & 255) as u32);
            let get = |a: isize, b: isize| -> [u8; 4] {
                if a < 0 || b < 0 || a >= sw as isize || b >= sh as isize { return [0; 4]; }
                let p = (b as usize * sw + a as usize) * 4;
                [from[p], from[p + 1], from[p + 2], from[p + 3]]
            };
            let q = [get(a, b), get(a + 1, b), get(a, b + 1), get(a + 1, b + 1)];
            if q[0][3] | q[1][3] | q[2][3] | q[3][3] == 0 { continue; }
            let w = [(256 - fu) * (256 - fv), fu * (256 - fv), (256 - fu) * fv, fu * fv];
            let c: [u32; 4] = std::array::from_fn(|k| {
                (q[0][k] as u32 * w[0] + q[1][k] as u32 * w[1] + q[2][k] as u32 * w[2] + q[3][k] as u32 * w[3] + 32768) >> 16
            });
            let shade = if lit { fixed[n].1 } else { 256 };
            for k in 0..3 { px[k] = ((c[k] * shade) >> 8).min(c[3]) as u8; }
            px[3] = c[3] as u8;
        }
    }
    trim(out, rect)
}

/// Buang tepi yang kosong: menempel piksel transparan tetap memakan waktu.
fn trim(pm: Pixmap, [x, y, w, h]: [f32; 4]) -> Option<(Pixmap, [f32; 4])> {
    let (pw, ph) = (pm.width() as usize, pm.height() as usize);
    let (mut l, mut t, mut r, mut b) = (pw, ph, 0, 0);
    for (j, row) in pm.data().chunks_exact(pw * 4).enumerate() {
        let Some(first) = row.chunks_exact(4).position(|p| p[3] != 0) else { continue };
        let last = row.chunks_exact(4).rposition(|p| p[3] != 0).unwrap_or(first);
        (l, r) = (l.min(first), r.max(last));
        (t, b) = (t.min(j), b.max(j));
    }
    if l > r { return None; }
    let (l, t) = (l.saturating_sub(1), t.saturating_sub(1));
    let (r, b) = ((r + 2).min(pw), (b + 2).min(ph));
    let cut = pm.as_ref().clone_rect(IntRect::from_xywh(l as i32, t as i32, (r - l) as u32, (b - t) as u32)?)?;
    let (ux, uy) = (w / pw as f32, h / ph as f32);
    Some((cut, [x + l as f32 * ux, y + t as f32 * uy, (r - l) as f32 * ux, (b - t) as f32 * uy]))
}

type Cloth = Option<(Pixmap, [f32; 4])>;
/// Satu helai yang sudah dilenturkan: cahaya, celah, dan gambarnya.
struct Sail { glow: Cloth, gap: Cloth, blade: Cloth }

struct Ghost { p: P, t: f32, heading: f32 }
struct Fly { p: P, v: P, size: f32, phase: f32, born: f32, facing: f32, tint: usize }
struct Tap { p: P, born: f32 }
struct Clock { p: P, shown: f32, released: Option<f32> } // shown: waktu asli

pub struct Kupu {
    d: f32,
    pub sizes: [f32; 3], // pengali ukuran jam, bros, sayap
    rng: Rng,
    now: f32,  // milidetik, ikut pengaturan panjang dan fade
    real: f32, // milidetik asli
    tap: [Pixmap; 7], // pita kiri/kanan, kupu bawah kiri/kanan, kupu atas kiri/kanan, bros
    core: Pixmap, // cahaya di lubang bros
    aura: Pixmap, // pendarannya
    noise: Vec<f32>,
    face: Pixmap,
    dark: Pixmap,
    white: Pixmap,
    halo: Pixmap,
    purple: [Pixmap; 2], // glow ungu jarum hitam dan putih
    blades: [Pixmap; 3],
    glows: [Pixmap; 3],
    gaps: [Pixmap; 3],
    pressed: bool,
    holding: bool,
    moved: bool,
    down_at: f32,
    start: P,
    head: Option<P>,
    shown_at: Option<f32>,
    released_at: Option<f32>,
    heading: f32, // derajat: 0 = atas, 90 = kanan
    target: f32,
    anchor: P,
    moved_at: f32,
    last_spawn: f32,
    history: VecDeque<Ghost>,
    knots: Weave<Knot>,
    rest: Option<Weave<P>>, // posisi layar titik kain (tanpa lentur) pada frame lalu
    gust: f32,    // 0..1, seberapa kencang sayap digeser
    flutter: f32, // jam gelombang; berjalan lebih cepat saat digeser
    flies: Vec<Fly>,
    taps: Vec<Tap>,
    clock: Option<Clock>,
}

impl Kupu {
    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    pub fn new(d: f32, seed: u32) -> Self {
        let mut rng = Rng(seed | 1);
        let noise = noise_map(&mut rng);
        Kupu {
            d, rng, noise, sizes: [1.0; 3],
            core: webp!("tap_core"), aura: webp!("tap_halo"), now: 0.0, real: 0.0,
            tap: [webp!("tap_ribbon_l"), webp!("tap_ribbon_r"), webp!("tap_low_l"), webp!("tap_low_r"),
                  webp!("tap_up_l"), webp!("tap_up_r"), webp!("tap_body")],
            face: webp!("clock"), dark: webp!("hand_dark"), white: webp!("hand_white"), halo: webp!("hand_glow"),
            purple: [webp!("hand_purple_dark"), webp!("hand_purple_white")],
            blades: [webp!("blade0"), webp!("blade1"), webp!("blade2")],
            glows: [webp!("glow0"), webp!("glow1"), webp!("glow2")],
            gaps: [webp!("gap0"), webp!("gap1"), webp!("gap2")],
            pressed: false, holding: false, moved: false, down_at: 0.0, start: (0.0, 0.0),
            head: None, shown_at: None, released_at: None, heading: 0.0, target: 0.0,
            anchor: (0.0, 0.0), moved_at: 0.0, last_spawn: 0.0,
            history: VecDeque::new(), knots: Default::default(), rest: None, gust: 0.0, flutter: 0.0, flies: vec![], taps: vec![], clock: None,
        }
    }

    pub fn clear(&mut self) {
        (self.pressed, self.holding) = (false, false);
        (self.head, self.shown_at, self.released_at, self.clock) = (None, None, None, None);
        self.history.clear();
        self.flies.clear();
        self.taps.clear();
    }

    /// Dipanggil selama tombol kiri ditahan; first = baru ditekan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        self.pressed = true;
        if first || !self.holding {
            (self.down_at, self.start) = (self.real, (x, y));
            (self.moved, self.holding) = (false, true);
            (self.shown_at, self.released_at, self.clock) = (None, None, None);
            self.history.clear();
        } else if (x - self.start.0).hypot(y - self.start.1) > 14.0 * self.d {
            self.moved = true;
        }
        self.head = Some((x, y));
    }

    pub fn update(&mut self, dt: f32, real_dt: f32) {
        self.now += dt * 1000.0;
        self.real += real_dt * 1000.0;
        let (now, real) = (self.now, self.real);
        let held = std::mem::take(&mut self.pressed);
        if self.holding && !held {
            self.holding = false;
            if !self.moved && self.clock.is_none() && real - self.down_at < HOLD_MS {
                self.taps.push(Tap { p: self.start, born: now });
                if self.taps.len() > 4 { self.taps.remove(0); }
                self.head = None;
            } else if let Some(c) = &mut self.clock {
                c.released.get_or_insert(now);
            } else {
                self.released_at = Some(now);
            }
        }
        self.taps.retain(|t| now - t.born < TAP_MS);
        self.flies.retain(|f| now - f.born < FLY_MS);
        if self.clock.as_ref().is_some_and(|c| c.released.is_some_and(|t| now - t >= CLOCK_FADE_MS)) {
            self.clock = None;
        }
        if self.released_at.is_some_and(|t| now - t >= FADE_MS) {
            (self.head, self.shown_at, self.released_at) = (None, None, None);
            self.history.clear();
        }

        // tahan diam = jam
        if self.holding && !self.moved && real - self.down_at >= HOLD_MS {
            let p = self.head.unwrap_or(self.start);
            match &mut self.clock {
                Some(c) => c.p = p,
                None => self.clock = Some(Clock { p, shown: real, released: None }),
            }
        }

        // geser = sayap; jam yang sedang tampil memudar
        if !self.moved { return; }
        let Some(head) = self.head else { return };
        if self.holding {
            if let Some(c) = &mut self.clock { c.released.get_or_insert(now); }
        }
        if self.shown_at.is_none() {
            if !self.holding { return; }
            self.shown_at = Some(now);
            (self.heading, self.target) = (0.0, 0.0);
            (self.anchor, self.moved_at, self.last_spawn) = (self.start, now, now);
            (self.knots, self.rest, self.gust) = (Default::default(), None, 0.0);
        }
        self.steer(head, dt * 1000.0);
        self.weave(head, dt * 1000.0);
        self.history.push_back(Ghost { p: head, t: now, heading: self.heading });
        while self.history.front().is_some_and(|g| now - g.t > TRAIL_MS) { self.history.pop_front(); }

        if self.holding && now - self.last_spawn >= 70.0 && self.flies.len() < MAX_FLIES {
            self.last_spawn = now;
            let age = now - self.shown_at.unwrap_or(now);
            self.spawn_fly(head, age);
        }
    }

    /// Arahkan sayap ke arah geseran; diam sebentar = kembali tegak.
    fn steer(&mut self, (x, y): P, dt_ms: f32) {
        let (dx, dy) = (x - self.anchor.0, y - self.anchor.1);
        if dx.hypot(dy) > 10.0 * self.d {
            self.target = dx.atan2(-dy).to_degrees();
            (self.anchor, self.moved_at) = ((x, y), self.now);
        } else if self.holding && self.now - self.moved_at > 350.0 {
            self.target = 0.0;
        }
        let diff = ((self.target - self.heading) % 360.0 + 540.0) % 360.0 - 180.0; // putaran terpendek
        self.heading = (self.heading + diff * (dt_ms / 110.0).clamp(0.0, 1.0)) % 360.0;
    }

    /// Kain diseret udara: tiap titik ditarik berlawanan dengan arah geraknya sendiri
    /// (geser maupun putar), lewat pegas kurang redam supaya terlambat lalu mengayun.
    fn weave(&mut self, head: P, dt_ms: f32) {
        let Some(shown) = self.shown_at else { return };
        if dt_ms <= 0.0 { return; }
        let age = self.now - shown;
        let scale = wing_scale(self.d * self.sizes[2], age);
        if scale <= 0.0 { return; }
        let (sin, cos) = self.heading.to_radians().sin_cos();
        let turn = |x: f32, y: f32| (x * cos - y * sin, x * sin + y * cos);
        let mut rest: Weave<P> = Default::default();
        let mut normal = [[(0.0, 0.0); 3]; 2];
        for (side, mirror) in [1.0, -1.0].into_iter().enumerate() {
            for i in 0..3 {
                let (px, py) = PIVOT[i];
                let (dx, dy) = (TIP[i].0 - px, TIP[i].1 - py);
                let (fs, fc) = flap(i, age).to_radians().sin_cos();
                let (dx, dy) = (dx * fc - dy * fs, dx * fs + dy * fc);
                let len = dx.hypot(dy);
                normal[side][i] = turn(mirror * -dy / len, dx / len);
                for (n, u) in NODES.into_iter().enumerate() {
                    let (x, y) = turn(mirror * (px + dx * u - CX) * scale, (py + dy * u - CY) * scale);
                    rest[side][i][n] = (head.0 + x, head.1 + y);
                }
            }
        }
        let before = self.rest.replace(rest).unwrap_or(rest);
        let ease = smooth(age / 350.0);
        let mut fastest = 0.0f32;
        for side in 0..2 {
            for i in 0..3 {
                let (nx, ny) = normal[side][i];
                for n in 0..3 {
                    let (now, old) = (rest[side][i][n], before[side][i][n]);
                    let (vx, vy) = ((now.0 - old.0) / dt_ms, (now.1 - old.1) / dt_ms); // piksel per ms
                    fastest = fastest.max(vx.hypot(vy) / self.d);
                    // kecepatan tegak lurus helai, dalam satuan sayap (normal sudah termasuk cerminan)
                    let across = (vx * nx + vy * ny) / scale;
                    let goal = -BEND * (across * PULL / BEND).tanh() * NODES[n].powf(1.3) * ease;
                    let (k, knot) = (SPRING[n], &mut self.knots[side][i][n]);
                    let mut left = (dt_ms / 1000.0).min(0.1);
                    while left > 0.0 {
                        let h = left.min(0.008);
                        left -= h;
                        knot.v += ((goal - knot.q) * k * k - knot.v * 2.0 * 0.32 * k) * h;
                        knot.q = (knot.q + knot.v * h).clamp(-1.25 * BEND, 1.25 * BEND);
                    }
                }
            }
        }
        // kencang = gelombang cepat naik, pelan-pelan reda
        let gust = (fastest / 1.1).min(1.0);
        let settle = if gust > self.gust { 120.0 } else { 420.0 };
        self.gust += (gust - self.gust) * (dt_ms / settle).min(1.0);
        self.flutter += dt_ms * (1.0 + 1.1 * self.gust);
    }

    /// Lenturan helai ke-i di satu sisi (0 = kiri pada gambar asli, 1 = cerminnya).
    fn sway(&self, i: usize, side: usize, age: f32) -> Sway {
        let (px, py) = PIVOT[i];
        let (dx, dy) = (TIP[i].0 - px, TIP[i].1 - py);
        let len = dx.hypot(dy);
        Sway {
            pivot: PIVOT[i], axis: (dx / len, dy / len), len, time: self.flutter,
            amp: WAVE[i] * smooth(age / 500.0) * (0.75 + 0.9 * self.gust),
            phase: i as f32 * 1.9 + side as f32 * 0.8,
            bend: self.knots[side][i].map(|k| k.q),
        }
    }

    fn spawn_fly(&mut self, (x, y): P, age: f32) {
        let (d, s) = (self.d, wing_scale(self.d * self.sizes[2], age));
        let r = &mut self.rng;
        let i = ((r.f() * 3.0) as usize).min(2);
        let u = r.r(0.3, 1.0); // 0 = pangkal, 1 = ujung
        let mut ox = (PIVOT[i].0 + (TIP[i].0 - PIVOT[i].0) * u - CX) * s;
        let oy = (PIVOT[i].1 + (TIP[i].1 - PIVOT[i].1) * u - CY) * s;
        if r.f() < 0.5 { ox = -ox; }
        let (sin, cos) = self.heading.to_radians().sin_cos();
        let (ox, oy) = (ox * cos - oy * sin, ox * sin + oy * cos);
        let len = ox.hypot(oy).max(1.0);
        let v = r.r(35.0, 90.0) * d / 1000.0; // piksel per ms
        // menghadap ke arah terbangnya, dengan sedikit variasi
        let (vx, vy) = (ox / len * v, oy / len * v - 0.02 * d);
        let facing = vx.atan2(-vy).to_degrees() + r.r(-30.0, 30.0);
        let tint = ((r.f() * 3.0) as usize).min(2);
        self.flies.push(Fly {
            facing, tint,
            p: (x + ox, y + oy), v: (vx, vy),
            size: r.r(6.0, 11.0) * d, phase: r.r(0.0, TAU), born: self.now,
        });
    }

    fn fly_at(&self, f: &Fly) -> P {
        let t = self.now - f.born;
        // lintasan lurus yang melambat halus
        let glide = t * (1.0 - 0.35 * t / FLY_MS);
        (f.p.0 + f.v.0 * glide, f.p.1 + f.v.1 * glide)
    }

    /// Titik-titik yang membatasi area gambar.
    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let d = self.d;
        let [jam, bros, wing] = self.sizes;
        let area = move |p: P, x: f32, up: f32, down: f32| [(p.0 - x * d, p.1 - up * d), (p.0 + x * d, p.1 + down * d)];
        let wing = self.shown_at.and(self.head).into_iter()
            .chain(self.history.iter().map(|g| g.p))
            .flat_map(move |p| area(p, 300.0 * wing, 300.0 * wing, 300.0 * wing));
        let taps = self.taps.iter().flat_map(move |t| area(t.p, 130.0 * bros, 130.0 * bros, 270.0 * bros));
        let clock = self.clock.iter().flat_map(move |c| area(c.p, 260.0 * jam, 260.0 * jam, 260.0 * jam));
        let flies = self.flies.iter().map(move |f| self.fly_at(f));
        wing.chain(taps).chain(clock).chain(flies)
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        self.draw_wings(pm, ox, oy);
        self.draw_flies(pm, ox, oy);
        if let Some(c) = &self.clock { self.draw_clock(pm, (c.p.0 - ox, c.p.1 - oy), c); }
        for t in &self.taps { self.draw_tap(pm, (t.p.0 - ox, t.p.1 - oy), self.now - t.born); }
    }

    fn draw_wings(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let (Some(head), Some(shown)) = (self.head, self.shown_at) else { return };
        let (d, now, age) = (self.d, self.now, self.now - shown);
        let fade = self.released_at.map_or(1.0, |t| (1.0 - (now - t) / FADE_MS).clamp(0.0, 1.0));
        let alpha = fade * (age / 220.0 * 2.0).min(1.0);
        let s = wing_scale(d * self.sizes[2], age);

        // lenturkan sekali per frame; bayangan jejak memakai bentuk yang sama
        // tiap helai dikerjakan di utas sendiri supaya frame tetap ringan
        let sails: [[Sail; 3]; 2] = std::thread::scope(|scope| {
            [0, 1].map(|side| [0, 1, 2].map(|i| {
                let sway = self.sway(i, side, age);
                let (glow, gap, blade) = (&self.glows[i], &self.gaps[i], &self.blades[i]);
                scope.spawn(move || {
                    let [bx, by, bw, bh] = BLADE[i];
                    let grow = |m: f32| [bx - m, by - m, bw + 2.0 * m, bh + 2.0 * m];
                    Sail {
                        glow: drape(glow, grow(110.0), &sway, false),
                        gap: drape(gap, grow(40.0), &sway, false),
                        blade: drape(blade, BLADE[i], &sway, true),
                    }
                })
            }))
            .map(|side| side.map(|job| job.join().expect("utas kain gagal")))
        });

        // urutan lapisan: aura -> celah transparan -> sayap (aura cukup setengah resolusi)
        let Some(mut layer) = Pixmap::new(pm.width() / 2 + 1, pm.height() / 2 + 1) else { return };
        let half = |p: P| ((p.0 - ox) / 2.0, (p.1 - oy) / 2.0);
        let mut last = head;
        let mut ghosts = 0;
        for g in self.history.iter().rev() {
            if ghosts == MAX_GHOSTS { break; }
            if (g.p.0 - last.0).hypot(g.p.1 - last.1) < 16.0 * d { continue; }
            last = g.p;
            ghosts += 1;
            let q = (1.0 - (now - g.t) / TRAIL_MS).max(0.0);
            self.draw_wing(&mut layer, &sails, half(g.p), g.heading, s / 2.0, age, 0.42 * q * alpha, Pass::Glow);
        }
        self.draw_wing(&mut layer, &sails, half(head), self.heading, s / 2.0, age, alpha, Pass::Glow);
        self.draw_wing(&mut layer, &sails, half(head), self.heading, s / 2.0, age, alpha, Pass::Gap);
        upscale2(pm, &layer);
        self.draw_wing(pm, &sails, (head.0 - ox, head.1 - oy), self.heading, s, age, alpha, Pass::Blade);
    }

    fn draw_wing(&self, pm: &mut Pixmap, sails: &[[Sail; 3]; 2], (x, y): P, rot: f32, s: f32, age: f32, alpha: f32, pass: Pass) {
        if s <= 0.0 || alpha <= 0.0 { return; }
        for (side, sails) in [1.0, -1.0].into_iter().zip(sails) {
            let wing = Transform::from_translate(x, y)
                .pre_concat(Transform::from_rotate(rot))
                .pre_scale(side * s, s)
                .pre_translate(-CX, -CY);
            for i in (0..3).rev() {
                let ts = wing.pre_concat(Transform::from_rotate_at(flap(i, age), PIVOT[i].0, PIVOT[i].1));
                let (cloth, opacity, mode) = match pass {
                    Pass::Glow => (&sails[i].glow, alpha * (0.85 + 0.15 * (age / 140.0 + i as f32).sin()), BlendMode::SourceOver),
                    Pass::Gap => (&sails[i].gap, 0.85 * alpha, BlendMode::DestinationOut),
                    Pass::Blade => (&sails[i].blade, alpha, BlendMode::SourceOver),
                };
                if let Some((image, rect)) = cloth {
                    blit(pm, image, *rect, ts, opacity, mode);
                }
            }
        }
    }

    /// Kupu-kupu sewarna sayap: halo, dua pasang sayap yang mengepak, dan badan kecil.
    fn draw_flies(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        for f in &self.flies {
            let t = self.now - f.born;
            let life = (1.0 - t / FLY_MS).clamp(0.0, 1.0);
            let alpha = (life * 1.8).min(1.0) * (t / 80.0).min(1.0);
            let (x, y) = self.fly_at(f);
            let (x, y, r) = (x - ox, y - oy, f.size * (0.7 + 0.3 * life));
            let [root, mid, tip] = TINTS[f.tint];
            let halo = [GradientStop::new(0.0, Color::from_rgba8(mid[0], mid[1], mid[2], (130.0 * alpha) as u8)),
                        GradientStop::new(1.0, Color::from_rgba8(mid[0], mid[1], mid[2], 0))];
            let c = Point::from_xy(x, y);
            if let (Some(shader), Some(path)) = (
                RadialGradient::new(c, c, r * 2.4, halo.to_vec(), SpreadMode::Pad, Transform::identity()),
                PathBuilder::from_circle(x, y, r * 2.4),
            ) {
                let paint = Paint { shader, anti_alias: true, ..Default::default() };
                pm.fill_path(&path, &paint, FillRule::Winding, Transform::identity(), None);
            }
            let open = 0.45 + 0.55 * (t / 55.0 + f.phase).cos().abs(); // kepakan
            let mut pb = PathBuilder::new();
            for side in [-1.0, 1.0] {
                let w = side * open;
                // garis lurus semua: sayap depan runcing ke atas, sayap belakang runcing ke bawah
                pb.move_to(0.0, -0.1);
                pb.line_to(1.55 * w, -1.15);
                pb.line_to(1.2 * w, 0.0);
                pb.line_to(0.0, 0.1);
                pb.close();
                pb.move_to(0.0, 0.1);
                pb.line_to(1.1 * w, 0.2);
                pb.line_to(0.8 * w, 1.25);
                pb.line_to(0.0, 0.45);
                pb.close();
            }
            let Some(path) = pb.finish() else { continue };
            let ts = Transform::from_translate(x, y).pre_concat(Transform::from_rotate(f.facing)).pre_scale(r, r);
            // gradasi dari badan ke ujung sayap, seperti lukisan sayapnya
            let stop = |at: f32, c: [u8; 3]| GradientStop::new(at, Color::from_rgba8(c[0], c[1], c[2], (255.0 * alpha) as u8));
            let zero = Point::from_xy(0.0, 0.0);
            if let Some(shader) = RadialGradient::new(zero, zero, 1.6, vec![stop(0.0, root), stop(0.38, mid), stop(0.85, tip)],
                                                      SpreadMode::Pad, Transform::identity()) {
                let paint = Paint { shader, anti_alias: true, ..Default::default() };
                pm.fill_path(&path, &paint, FillRule::Winding, ts, None);
            }
            let edge = Stroke { width: 0.08, miter_limit: 8.0, ..Default::default() };
            pm.stroke_path(&path, &solid(190, 244, 244, 0.8 * alpha), &edge, ts, None);
            let mut body = PathBuilder::new();
            body.move_to(-0.45, -1.0); // sepasang antena lurus
            body.line_to(0.0, -0.4);
            body.line_to(0.45, -1.0);
            body.move_to(0.0, -0.45);
            body.line_to(0.0, 0.55);
            if let Some(body) = body.finish() {
                let line = Stroke { width: 0.18, line_cap: LineCap::Round, ..Default::default() };
                pm.stroke_path(&body, &solid(236, 232, 240, alpha), &line, ts, None);
            }
        }
    }

    fn draw_clock(&self, pm: &mut Pixmap, (x, y): P, c: &Clock) {
        let t = self.real - c.shown;
        let fade = c.released.map_or(1.0, |r| (1.0 - (self.now - r) / CLOCK_FADE_MS).clamp(0.0, 1.0));
        let pop = back(t / 320.0, 1.4);
        let d = self.d * self.sizes[0];
        let u = 330.0 * d / 694.0; // piksel layar per piksel jam.webp
        let origin = Transform::from_translate(x, y).pre_scale(u, u);
        // pusaran api di belakang jam, lalu lapisan tipis di depannya supaya cincinnya terselimuti
        let flames = fire(&self.noise, t / 1000.0);
        let side = 500.0 * d * (0.7 + 0.3 * pop);
        let (left, top) = (x - side / 2.0, y - side / 2.0);
        let burn = fade * (t / 260.0).clamp(0.0, 1.0);
        if let Some(flames) = &flames {
            stretch(pm, flames, left, top, side, burn, false);
        }
        let face = origin.pre_scale(0.6 + 0.4 * pop, 0.6 + 0.4 * pop)
            .pre_concat(Transform::from_rotate(-35.0 * (1.0 - pop)));
        blit(pm, &self.face, [-339.0, -344.0, 694.0, 686.0], face, fade * (t / 160.0).min(1.0), BlendMode::SourceOver);
        if let Some(flames) = &flames {
            stretch(pm, flames, left, top, side, 0.38 * burn, true);
        }

        // jarum menyusul setelah jam
        let k = ((t - HANDS_AT) / 230.0).clamp(0.0, 1.0);
        if k <= 0.0 { return; }
        let (alpha, grow) = (fade * (k * 2.0).min(1.0), back(k, 1.7));
        // 196 = panjang jarum di layar jam (tepi luar angka romawi sekitar 165), 860 = panjangnya di jarum.webp
        let hand = |angle: f32| origin.pre_concat(Transform::from_rotate(angle))
            .pre_scale(196.0 / 860.0, 196.0 / 860.0 * grow);
        let white = hand(0.0).pre_translate(-252.0, -861.0);
        let dark = hand(hand_angle(t)).pre_translate(-255.0, -860.0);
        let pulse = 0.85 + 0.15 * (t / 180.0).sin();
        // glow ungu di lapisan paling bawah, supaya tidak menutupi jarum mana pun
        blit(pm, &self.purple[0], [-130.0, -130.0, 770.0, 1280.0], dark, alpha * pulse, BlendMode::SourceOver);
        blit(pm, &self.purple[1], [-130.0, -130.0, 735.0, 1279.0], white, alpha * pulse, BlendMode::SourceOver);
        blit(pm, &self.halo, [-90.0, -90.0, 655.0, 1199.0], white, alpha * pulse, BlendMode::SourceOver);
        blit(pm, &self.white, [0.0, 0.0, 475.0, 1019.0], white, alpha, BlendMode::SourceOver);
        blit(pm, &self.dark, [0.0, 0.0, 510.0, 1020.0], dark, alpha, BlendMode::SourceOver);
    }

    fn draw_tap(&self, pm: &mut Pixmap, (x, y): P, age: f32) {
        let alpha = (age / 90.0).min(1.0) * ((TAP_MS - age) / 320.0).clamp(0.0, 1.0);
        let pop = back(age / 260.0, 2.0);
        let u = 300.0 * self.d * self.sizes[1] / 1100.0 * (0.55 + 0.45 * pop); // piksel layar per piksel tap.webp
        // bros (432, 270) berada di kursor
        let base = Transform::from_translate(x, y).pre_scale(u, u).pre_translate(-432.0, -270.0);
        let full = [0.0, 0.0, 864.0, 1152.0];

        for (i, len, phase) in [(0, 370.0, 0.0), (1, 740.0, 1.7)] {
            if let Some(ribbon) = cloth(&self.tap[i], 370.0, len, age, phase) {
                blit(pm, &ribbon, full, base, alpha, BlendMode::SourceOver);
            }
        }
        // empat pita kupu-kupu: membuka, lalu mengepak makin pelan
        let open = back((age - 40.0) / 380.0, 1.8);
        let beat = (age / 75.0).sin() * (-age / 600.0).exp() + 0.18 * (age / 230.0).sin();
        let low_beat = ((age - 70.0) / 75.0).sin() * (-age / 600.0).exp() + 0.18 * ((age - 180.0) / 230.0).sin();
        // (lapisan, sisi, engsel, sudut sisi kiri)
        let low = -20.0 * (1.0 - open) + 5.0 * low_beat;
        let up = 30.0 * (1.0 - open) + 8.0 * beat;
        for (i, side, px, py, angle) in [
            (2, 1.0, 400.0, 300.0, low), (3, -1.0, 464.0, 300.0, low),
            (4, 1.0, 405.0, 212.0, up), (5, -1.0, 459.0, 212.0, up),
        ] {
            let ts = base.pre_concat(Transform::from_rotate_at(side * angle, px, py));
            blit(pm, &self.tap[i], full, ts, alpha, BlendMode::SourceOver);
        }
        // lubang bros menyala: pendaran, inti kuning-putih, bros, lalu silau tipis di atas cincin emas
        let shine = smooth(age / 160.0) * (0.92 + 0.08 * (age / 90.0).sin());
        blit(pm, &self.aura, full, base, alpha * shine, BlendMode::SourceOver);
        blit(pm, &self.core, full, base, alpha * smooth(age / 160.0), BlendMode::SourceOver);
        blit(pm, &self.tap[6], full, base, alpha, BlendMode::SourceOver);
        blit(pm, &self.aura, full, base, 0.55 * alpha * shine, BlendMode::Screen);
    }
}

#[derive(Clone, Copy)]
enum Pass { Glow, Gap, Blade }
