//! LV.999: port dari Lv999Trail.kt. Tidak bergantung pada Windows.
//! Klik: "999" (dominan) atau "Lv UP" muncul, berkedip sambil naik.
//! Tahan/geser: sayap di kursor dengan light trail dan kubus energi.
use crate::mask::{solid, Rng};
use std::{collections::VecDeque, f32::consts::{PI, TAU}};
use tiny_skia::*;

type P = (f32, f32);

const HOLD_MS: f32 = 220.0;
const LIFE: f32 = 950.0;
const FADE_MS: f32 = 450.0;
const TRAIL_MS: f32 = 320.0;
const CUBE_MS: f32 = 750.0;
const MAX_CUBES: usize = 60;
const MAX_GHOSTS: usize = 6;
/// x, y, lebar, tinggi tiap angka pada komposisi 2048 px.
const LAYOUT: [f32; 12] = [36.0, 956.0, 540.0, 620.0, 496.0, 620.0, 736.0, 920.0, 940.0, 356.0, 1072.0, 1080.0];
// koordinat pada komposisi 2618x1472 (sayap kiri; kanan dicerminkan)
const SRC_W: f32 = 2618.0;
const CX: f32 = 1288.0;
const CY: f32 = 778.0;
/// x, y, lebar, tinggi huruf L, v, U, P pada komposisi Lv UP 1344x756.
const LVUP: [f32; 16] = [0.0, 358.0, 343.0, 364.0, 239.0, 268.0, 345.0, 372.0,
    589.0, 41.0, 448.0, 550.0, 871.0, 113.0, 472.0, 541.0];
const LVUP_CHANCE: f32 = 0.25; // sisanya (75%) keluar 999
const PIVOT: [f32; 6] = [1130.0, 665.0, 1040.0, 790.0, 1165.0, 815.0];
const TIP: [f32; 6] = [390.0, 110.0, 340.0, 815.0, 510.0, 1355.0];
const SWING: [f32; 3] = [31.0, 30.0, 26.0];
const BLADE: [f32; 12] = [169.0, 68.0, 1056.0, 675.0, 325.0, 655.0, 763.0, 399.0, 502.0, 803.0, 737.0, 643.0];
const GLOW: [f32; 12] = [-52.0, 36.0, 1256.0, 1280.0, 80.0, 696.0, 1028.0, 912.0, 272.0, 844.0, 896.0, 1136.0];
// sisi: kiri, kanan, atas, bawah, depan, belakang
const FACES: [[usize; 4]; 6] = [[0, 2, 6, 4], [1, 3, 7, 5], [0, 1, 5, 4], [2, 3, 7, 6], [0, 1, 3, 2], [4, 5, 7, 6]];
const SHADE: [f32; 6] = [0.1, 0.0, 0.55, 0.0, 0.3, 0.2];

macro_rules! webp {
    ($name:literal) => { load(include_bytes!(concat!("../assets/lv999_", $name, ".webp"))) };
}

macro_rules! lvup {
    ($name:literal) => { load(include_bytes!(concat!("../assets/lvup_", $name, ".webp"))) };
}

fn load(bytes: &[u8]) -> Pixmap {
    let img = image::load_from_memory(bytes).expect("webp lv999 rusak").to_rgba8();
    let mut pm = Pixmap::new(img.width(), img.height()).expect("ukuran webp lv999 salah");
    for (d, s) in pm.data_mut().chunks_exact_mut(4).zip(img.pixels()) {
        let a = s[3] as u32;
        for i in 0..3 { d[i] = ((s[i] as u32 * a + 127) / 255) as u8; } // premultiplied
        d[3] = s[3];
    }
    pm
}

/// Siluet putih (untuk kedipan angka).
fn whiten(src: &Pixmap) -> Pixmap {
    let mut out = src.clone();
    for p in out.data_mut().chunks_exact_mut(4) {
        let a = p[3];
        p[..3].fill(a);
    }
    out
}

struct Ghost { p: P, t: f32, heading: f32 }
struct Cube { p: P, v: P, size: f32, phase: f32, u: f32, born: f32 }
struct Pop { p: P, born: f32, lv_up: bool }

pub struct Lv999 {
    d: f32,
    rng: Rng,
    now: f32,  // milidetik, ikut pengaturan panjang dan fade
    real: f32, // milidetik asli, untuk membedakan klik dan tahan
    digits: [Pixmap; 3],
    flashes: [Pixmap; 3],
    letters: [Pixmap; 4], // L, v, U, P
    letter_flashes: [Pixmap; 4],
    blades: [Pixmap; 3],
    gaps: [Pixmap; 3],
    glows: [Pixmap; 3],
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
    cubes: Vec<Cube>,
    pops: Vec<Pop>,
}

/// Gambar `src` ke persegi (x, y, w, h) dalam koordinat `base`.
fn blit(pm: &mut Pixmap, src: &Pixmap, [x, y, w, h]: [f32; 4], base: Transform, opacity: f32, blend_mode: BlendMode) {
    let paint = PixmapPaint { opacity: opacity.clamp(0.0, 1.0), blend_mode, quality: FilterQuality::Bilinear };
    let ts = base.pre_translate(x, y).pre_scale(w / src.width() as f32, h / src.height() as f32);
    pm.draw_pixmap(0, 0, src.as_ref(), &paint, ts, None);
}

/// Tempel layer setengah resolusi ke kanvas (2x). Jauh lebih ringan daripada draw_pixmap
/// berskala karena piksel kosong, bagian terbesar kanvas, langsung dilewati.
pub(crate) fn upscale2(dst: &mut Pixmap, src: &Pixmap) {
    let (dw, sw, sh) = (dst.width() as usize, src.width() as usize, src.height() as usize);
    let px: &[[u8; 4]] = as_pixels(src.data());
    for (y, row) in dst.data_mut().chunks_exact_mut(dw * 4).enumerate() {
        let (y0, y1) = ((y / 2).min(sh - 1), ((y + 1) / 2).min(sh - 1));
        for (x, d) in row.chunks_exact_mut(4).enumerate() {
            let (x0, x1) = ((x / 2).min(sw - 1), ((x + 1) / 2).min(sw - 1));
            let q = [px[y0 * sw + x0], px[y0 * sw + x1], px[y1 * sw + x0], px[y1 * sw + x1]];
            if q.iter().all(|p| p[3] == 0) { continue; }
            let c = [0, 1, 2, 3].map(|i| (q.iter().map(|p| p[i] as u32).sum::<u32>() + 2) / 4);
            for i in 0..4 { d[i] = (c[i] + (d[i] as u32 * (255 - c[3]) + 127) / 255).min(255) as u8; }
        }
    }
}

fn as_pixels(data: &[u8]) -> &[[u8; 4]] {
    // aman: [u8; 4] tidak butuh perataan khusus dan panjang data kelipatan 4
    unsafe { std::slice::from_raw_parts(data.as_ptr().cast(), data.len() / 4) }
}

fn blend(a: [u8; 3], b: [u8; 3], f: f32) -> [u8; 3] {
    [0, 1, 2].map(|i| (a[i] as f32 * (1.0 - f) + b[i] as f32 * f) as u8)
}

/// Sudut putar bilah (derajat): turun dari pose netral, sedikit melewati lalu diam.
fn angle(i: usize, age: f32) -> f32 {
    let k = ((age - 120.0 - i as f32 * 70.0) / 420.0).clamp(0.0, 1.0);
    let e = 1.0 + 2.7 * (k - 1.0).powi(3) + 1.7 * (k - 1.0).powi(2);
    SWING[i] * e + 1.2 * (age / 420.0 + i as f32).sin() * k
}

/// Skala sayap (piksel layar per piksel komposisi), termasuk animasi muncul.
fn wing_scale(d: f32, age: f32) -> f32 {
    let k = (age / 220.0).clamp(0.0, 1.0);
    let pop = 1.0 + 2.2 * (k - 1.0).powi(3) + 1.2 * (k - 1.0).powi(2);
    320.0 * d * pop / SRC_W
}

impl Lv999 {
    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    pub fn new(d: f32, seed: u32) -> Self {
        let digits = [webp!("0"), webp!("1"), webp!("2")];
        let flashes = [whiten(&digits[0]), whiten(&digits[1]), whiten(&digits[2])];
        let letters = [lvup!("0"), lvup!("1"), lvup!("2"), lvup!("3")];
        let letter_flashes = [0, 1, 2, 3].map(|i| whiten(&letters[i]));
        Lv999 {
            letters, letter_flashes,
            d, rng: Rng(seed | 1), now: 0.0, real: 0.0, digits, flashes,
            blades: [webp!("blade0"), webp!("blade1"), webp!("blade2")],
            gaps: [webp!("gap0"), webp!("gap1"), webp!("gap2")],
            glows: [webp!("glow0"), webp!("glow1"), webp!("glow2")],
            pressed: false, holding: false, moved: false, down_at: 0.0, start: (0.0, 0.0),
            head: None, shown_at: None, released_at: None, heading: 0.0, target: 0.0,
            anchor: (0.0, 0.0), moved_at: 0.0, last_spawn: 0.0,
            history: VecDeque::new(), cubes: vec![], pops: vec![],
        }
    }

    pub fn clear(&mut self) {
        (self.pressed, self.holding) = (false, false);
        (self.head, self.shown_at, self.released_at) = (None, None, None);
        self.history.clear();
        self.cubes.clear();
        self.pops.clear();
    }

    /// Dipanggil selama tombol kiri ditahan; first = baru ditekan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        self.pressed = true;
        if first || !self.holding {
            (self.down_at, self.start) = (self.real, (x, y));
            (self.moved, self.holding) = (false, true);
            (self.shown_at, self.released_at) = (None, None);
            self.history.clear();
        } else if (x - self.start.0).hypot(y - self.start.1) > 14.0 * self.d {
            self.moved = true;
        }
        self.head = Some((x, y));
    }

    pub fn update(&mut self, dt: f32, real_dt: f32) {
        self.now += dt * 1000.0;
        self.real += real_dt * 1000.0;
        let now = self.now;
        let held = std::mem::take(&mut self.pressed);
        if self.holding && !held {
            self.holding = false;
            if !self.moved && self.shown_at.is_none() && self.real - self.down_at < HOLD_MS {
                let lv_up = self.rng.f() < LVUP_CHANCE;
                self.pops.push(Pop { p: self.start, born: now, lv_up });
                if self.pops.len() > 6 { self.pops.remove(0); }
                self.head = None;
            } else {
                self.released_at = Some(now);
            }
        }
        self.pops.retain(|p| now - p.born < LIFE);
        self.cubes.retain(|c| now - c.born < CUBE_MS);
        if self.released_at.is_some_and(|t| now - t >= FADE_MS) {
            (self.head, self.shown_at, self.released_at) = (None, None, None);
            self.history.clear();
        }

        let Some(head) = self.head else { return };
        if self.shown_at.is_none() {
            if !self.holding || (!self.moved && self.real - self.down_at < HOLD_MS) { return; }
            self.shown_at = Some(now);
            (self.heading, self.target) = (0.0, 0.0);
            (self.anchor, self.moved_at, self.last_spawn) = (self.start, now, now);
        }
        self.steer(head, dt * 1000.0);
        self.history.push_back(Ghost { p: head, t: now, heading: self.heading });
        while self.history.front().is_some_and(|g| now - g.t > TRAIL_MS) { self.history.pop_front(); }

        // kubus baru lahir di bilah, lalu terdorong menjauhi pusat sayap
        if self.holding && now - self.last_spawn >= 45.0 && self.cubes.len() < MAX_CUBES {
            self.last_spawn = now;
            let age = now - self.shown_at.unwrap_or(now);
            for _ in 0..2 { self.spawn_cube(head, age); }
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

    fn spawn_cube(&mut self, (x, y): P, age: f32) {
        let (d, s) = (self.d, wing_scale(self.d, age));
        let r = &mut self.rng;
        let i = ((r.f() * 3.0) as usize).min(2);
        let u = r.r(0.3, 1.0); // 0 = pangkal, 1 = ujung
        let (px, py) = (PIVOT[i * 2], PIVOT[i * 2 + 1]);
        let (dx, dy) = ((TIP[i * 2] - px) * u, (TIP[i * 2 + 1] - py) * u);
        let (sin, cos) = (-angle(i, age)).to_radians().sin_cos();
        let mut ox = (px + dx * cos - dy * sin - CX) * s;
        let oy = (py + dx * sin + dy * cos - CY) * s;
        if r.f() < 0.5 { ox = -ox; }
        let (sin, cos) = self.heading.to_radians().sin_cos(); // ikut arah sayap
        let (ox, oy) = (ox * cos - oy * sin, ox * sin + oy * cos);
        let len = ox.hypot(oy).max(1.0);
        let v = r.r(45.0, 120.0) * d / 1000.0; // piksel per ms
        self.cubes.push(Cube {
            p: (x + ox, y + oy), v: (ox / len * v, oy / len * v + 0.02 * d),
            size: r.r(2.5, 6.5) * d, phase: r.r(0.0, TAU), u, born: self.now,
        });
    }

    /// Titik-titik yang membatasi area gambar.
    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let d = self.d;
        let wing = self.shown_at.and(self.head).into_iter()
            .chain(self.history.iter().map(|g| g.p))
            .flat_map(move |p| [(p.0 - 180.0 * d, p.1 - 180.0 * d), (p.0 + 180.0 * d, p.1 + 180.0 * d)]);
        let pops = self.pops.iter()
            .flat_map(move |q| [(q.p.0 - 130.0 * d, q.p.1 - 200.0 * d), (q.p.0 + 130.0 * d, q.p.1 + 40.0 * d)]);
        let now = self.now;
        let cubes = self.cubes.iter().map(move |c| {
            let t = now - c.born;
            (c.p.0 + c.v.0 * t, c.p.1 + c.v.1 * t)
        });
        wing.chain(pops).chain(cubes)
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        self.draw_wings(pm, ox, oy);
        for p in &self.pops { self.draw_pop(pm, (p.p.0 - ox, p.p.1 - oy), self.now - p.born, p.lv_up); }
    }

    fn draw_wings(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let (Some(head), Some(shown)) = (self.head, self.shown_at) else {
            self.draw_cubes(pm, ox, oy);
            return;
        };
        let (d, now, age) = (self.d, self.now, self.now - shown);
        let fade = self.released_at.map_or(1.0, |t| (1.0 - (now - t) / FADE_MS).clamp(0.0, 1.0));
        let alpha = fade * (age / 220.0 * 2.0).min(1.0);
        let s = wing_scale(d, age);
        let at = |p: P| (p.0 - ox, p.1 - oy);

        // urutan lapisan: light trail -> celah transparan -> kubus -> sayap
        // cahayanya lembut, jadi lapisan ini cukup setengah resolusi (4x lebih ringan)
        let Some(mut layer) = Pixmap::new(pm.width() / 2 + 1, pm.height() / 2 + 1) else { return };
        let half = |p: P| ((p.0 - ox) / 2.0, (p.1 - oy) / 2.0);
        let mut last = head;
        let mut ghosts = 0;
        for g in self.history.iter().rev() {
            if ghosts == MAX_GHOSTS { break; }
            if (g.p.0 - last.0).hypot(g.p.1 - last.1) < 26.0 * d { continue; }
            last = g.p;
            ghosts += 1;
            let q = 1.0 - (now - g.t) / TRAIL_MS;
            self.draw_wing(&mut layer, half(g.p), g.heading, s / 2.0, age, 0.45 * q * alpha, Pass::Glow);
        }
        self.draw_wing(&mut layer, half(head), self.heading, s / 2.0, age, alpha, Pass::Glow);
        self.draw_wing(&mut layer, half(head), self.heading, s / 2.0, age, alpha, Pass::Gap);
        upscale2(pm, &layer);
        self.draw_cubes(pm, ox, oy);
        self.draw_wing(pm, at(head), self.heading, s, age, alpha, Pass::Blade);
    }

    fn draw_wing(&self, pm: &mut Pixmap, (x, y): P, rot: f32, s: f32, age: f32, alpha: f32, pass: Pass) {
        if s <= 0.0 || alpha <= 0.0 { return; }
        for side in [1.0, -1.0] {
            let wing = Transform::from_translate(x, y)
                .pre_concat(Transform::from_rotate(rot))
                .pre_scale(side * s, s)
                .pre_translate(-CX, -CY);
            for i in (0..3).rev() {
                let ts = wing.pre_concat(Transform::from_rotate_at(-angle(i, age), PIVOT[i * 2], PIVOT[i * 2 + 1]));
                let o = i * 4;
                let blade = [BLADE[o], BLADE[o + 1], BLADE[o + 2], BLADE[o + 3]];
                match pass {
                    Pass::Glow => {
                        let pulse = 0.85 + 0.15 * (age / 140.0 + i as f32).sin();
                        let rect = [GLOW[o], GLOW[o + 1], GLOW[o + 2], GLOW[o + 3]];
                        blit(pm, &self.glows[i], rect, ts, alpha * pulse, BlendMode::SourceOver);
                    }
                    Pass::Gap => {
                        let rect = [blade[0] - 160.0, blade[1] - 160.0, blade[2] + 320.0, blade[3] + 320.0];
                        blit(pm, &self.gaps[i], rect, ts, 230.0 / 255.0 * alpha, BlendMode::DestinationOut);
                    }
                    Pass::Blade => blit(pm, &self.blades[i], blade, ts, alpha, BlendMode::SourceOver),
                }
            }
        }
    }

    fn draw_cubes(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let (d, id) = (self.d, Transform::identity());
        let (sin_t, cos_t) = 0.55f32.sin_cos();
        for q in &self.cubes {
            let t = self.now - q.born;
            let life = (1.0 - t / CUBE_MS).clamp(0.0, 1.0);
            let (x, y) = (q.p.0 + q.v.0 * t - ox, q.p.1 + q.v.1 * t - oy);
            let spin = q.phase + t / 260.0 % (2.0 * PI);
            let h = q.size * (0.6 + 0.4 * life);
            let mut corner = [(0.0, 0.0); 8];
            let mut depth = [0.0; 8];
            for n in 0..8 { // 8 titik sudut diputar 3D
                let v = [1, 2, 4].map(|bit| if n & bit == 0 { -h } else { h });
                let rx = v[0] * spin.cos() + v[2] * spin.sin();
                let rz = v[2] * spin.cos() - v[0] * spin.sin();
                corner[n] = (x + rx, y + v[1] * cos_t - rz * sin_t);
                depth[n] = v[1] * sin_t + rz * cos_t;
            }
            // warna gradasi: pangkal ungu-pink, ujung biru-cyan
            let base = blend([0xD4, 0x5C, 0xFF], [0x27, 0xD9, 0xFF], q.u);
            for (f, face) in FACES.iter().enumerate() {
                if face.iter().map(|&n| depth[n]).sum::<f32>() >= 0.0 { continue; } // sisi belakang
                let mut pb = PathBuilder::new();
                pb.move_to(corner[face[0]].0, corner[face[0]].1);
                for &n in &face[1..] { pb.line_to(corner[n].0, corner[n].1); }
                pb.close();
                let Some(path) = pb.finish() else { continue };
                let paint = |c: [u8; 3], a: f32| solid(c[0], c[1], c[2], a / 255.0 * life);
                let stroke = |width: f32| Stroke { width, line_cap: LineCap::Round, ..Default::default() };
                pm.stroke_path(&path, &paint(base, 45.0), &stroke(8.0 * d), id, None); // halo
                pm.stroke_path(&path, &paint(base, 90.0), &stroke(4.0 * d), id, None);
                pm.fill_path(&path, &paint(blend(base, [255; 3], SHADE[f]), 255.0), FillRule::Winding, id, None);
                pm.stroke_path(&path, &paint(blend(base, [255; 3], 0.75), 220.0), &stroke(0.8 * d), id, None);
            }
        }
    }

    fn draw_pop(&self, pm: &mut Pixmap, (px, py): P, age: f32, lv_up: bool) {
        let d = self.d;
        if lv_up { return self.draw_lv_up(pm, (px, py), age); }
        let s = 170.0 * d / 1976.0;
        let (origin_x, origin_y) = (px - 1024.0 * s, py - 966.0 * s - 56.0 * d); // di atas kursor
        for i in 0..3 { // kiri -> tengah -> kanan; kanan paling depan
            let b = i * 4;
            let (w, h) = (LAYOUT[b + 2] * s, LAYOUT[b + 3] * s);
            let c = (origin_x + LAYOUT[b] * s + w / 2.0, origin_y + LAYOUT[b + 1] * s + h / 2.0);
            self.draw_sprite(pm, (&self.digits[i], &self.flashes[i]), c, (w, h), age - i as f32 * 75.0, age);
        }
    }

    /// "Lv UP" huruf demi huruf, di posisi dan dengan animasi yang sama seperti 999.
    fn draw_lv_up(&self, pm: &mut Pixmap, (px, py): P, age: f32) {
        let d = self.d;
        let u = 190.0 * d / 1344.0; // piksel gambar Lv UP
        for i in 0..4 {
            let b = i * 4;
            let (w, h) = (LVUP[b + 2] * u, LVUP[b + 3] * u);
            let c = (px + (LVUP[b] - 672.0) * u + w / 2.0, py - 56.0 * d + (LVUP[b + 1] - 381.0) * u + h / 2.0);
            self.draw_sprite(pm, (&self.letters[i], &self.letter_flashes[i]), c, (w, h), age - i as f32 * 75.0, age);
        }
    }

    /// Muncul, geser naik, dan berkedip (ukuran tetap). own = umur sejak sprite ini muncul.
    fn draw_sprite(&self, pm: &mut Pixmap, (img, flash): (&Pixmap, &Pixmap), (mx, base_y): P,
                   (bw, bh): P, own: f32, age: f32) {
        let k = (own / 110.0).clamp(0.0, 1.0);
        if k <= 0.0 { return; }
        let out = ((LIFE - age) / 180.0).clamp(0.0, 1.0);
        let up = (own / 700.0).clamp(0.0, 1.0);
        let my = base_y - 44.0 * self.d * (1.0 - (1.0 - up) * (1.0 - up));
        let rect = [mx - bw / 2.0, my - bh / 2.0, bw, bh];
        blit(pm, img, rect, Transform::identity(), k * out, BlendMode::SourceOver);
        let blinking = age > 280.0 && age < 700.0;
        if blinking && ((age - 280.0) / 70.0) as i32 % 2 == 0 { // 3 kali kedip
            blit(pm, flash, rect, Transform::identity(), 170.0 / 255.0 * out, BlendMode::SourceOver);
        }
    }
}

#[derive(Clone, Copy)]
enum Pass { Glow, Gap, Blade }
