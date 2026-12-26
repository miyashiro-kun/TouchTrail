//! Robin.
//! Klik: not emas dan kilauan.
//! Suara: lagu dari file robin.mp3, berbunyi selama ditekan (lihat song.rs); tanpa file = piano.
//! Tahan (diam): tongkat di kursor, lalu spiral tangga nada tumbuh dari belakangnya.
//! Geser: tongkat dan spiral hilang, hanya garis melodi (paranada) yang mengikuti jejak kursor;
//! not-nya berloncatan mengikuti suara, serta bulu putih dan not ungu berjatuhan.
use crate::{mask::{solid, Rng}, piano::Piano, song::Song, spectrum::{Spectrum, BANDS}};
use std::{collections::VecDeque, f32::consts::{PI, TAU}};
use tiny_skia::*;

type P = (f32, f32);
type Rgb = [u8; 3];

const HOLD_MS: f32 = 220.0;
const FADE_MS: f32 = 450.0;
// spiral
const SPIRAL_DELAY: f32 = 500.0; // jeda setelah tongkat muncul
const SPIRAL_GROW: f32 = 1400.0;
const INNER: f32 = 34.0; // jari-jari awal, tersembunyi di balik tongkat
const OUTER: f32 = 250.0;
const TURNS: f32 = 2.5;
const CHUNKS: usize = 36; // potongan garis, supaya ujungnya bisa memudar halus
const STEPS: usize = 8; // titik per potongan
const SPIRAL_NOTES: usize = 14;
const JUMP: f32 = 4.5; // loncatan not terjauh, dalam jarak antar garis
const TWINKLES: usize = 34; // kelap-kelip di sepanjang garis
// garis melodi saat geser
const IDLE_MS: f32 = 350.0; // kursor diam selama ini = kembali ke mode tahan
const TRAIL_MS: f32 = 1100.0; // umur jejak
const TRAIL_MAX: f32 = 700.0; // panjang jejak terjauh
const TRAIL_STEP: f32 = 7.0; // jarak antar titik setelah disampel ulang
const TRAIL_GAP: f32 = 6.5; // jarak antar garis paranada
const NOTE_SPACE: f32 = 52.0; // jarak antar not di sepanjang jejak
const NOTE_FLOW: f32 = 0.07; // kecepatan not mengalir ke ekor, per milidetik
const SWAP_S: f32 = 0.16; // lama spiral memudar saat mulai digeser
// kepakan sayap bawah; titik putar dalam piksel gambar 400x400
const FLAP_MS: f32 = 1400.0;
const PIVOT_L: P = (166.0, 292.5);
const PIVOT_R: P = (222.0, 286.5);
const SWING_L: f32 = 18.0;
const SWING_R: f32 = 22.0;
// partikel
const POP_MS: f32 = 900.0;
const FEATHER_MS: f32 = 1600.0;
const DROP_MS: f32 = 1300.0;
const SPARK_MS: f32 = 650.0;
const EMBLEM_MS: f32 = 1100.0;
const MAX_TILT: f32 = 0.24; // kemiringan 3D tongkat, sekitar 14 derajat
const ROLL: f32 = 7.0; // derajat
const DEPTH: f32 = 700.0; // jarak kamera dalam piksel gambar
const EMBLEM_SIZE: f32 = 114.0; // 40% lebih kecil dari 190
const EMBLEM_TILT: f32 = 30.0; // derajat, searah jarum jam
// pita di bawah lambang
const RIB_N: usize = 11; // titik di garis tengah
const RIB_STAR: usize = 3; // titik tempat bintang perak
const RIB_DT: f32 = 8.0; // langkah simulasi, milidetik
const MAX_PARTS: usize = 160;

const PURPLE: Rgb = [170, 80, 255];
const WHITE: Rgb = [255, 255, 255];
const HALO: Rgb = [228, 224, 255]; // pendar putih kebiruan
/// Nada tiap klik, berurutan lalu diulang: melodi tangan kanan dari dua potongan partitur.
const TUNE: [f32; 28] = [
    659.25, 659.25, 659.25, 523.25, 659.25, 698.46, 698.46, 659.25, 523.25, // E5 E5 E5 C5 E5 F5 F5 E5 C5
    659.25, 659.25, 659.25, 659.25, 523.25, 659.25, 659.25, 493.88, // E5 E5 E5 E5 C5 E5 E5 B4
    659.25, 659.25, 523.25, 659.25, 698.46, 698.46, 659.25, 987.77, 880.0, 783.99, 698.46, // E5 E5 C5 E5 F5 F5 E5 B5 A5 G5 F5
];

#[derive(Clone, Copy)]
enum Kind { Gold, Feather, Note, Spark, Emblem }

struct Part { kind: Kind, p: P, v: P, size: f32, phase: f32, shape: usize, born: f32 }

fn life(kind: Kind) -> f32 {
    match kind { Kind::Gold => POP_MS, Kind::Feather => FEATHER_MS, Kind::Note => DROP_MS, Kind::Spark => SPARK_MS, Kind::Emblem => EMBLEM_MS }
}

/// Posisi partikel pada umur `t` milidetik.
fn position(q: &Part, t: f32, d: f32) -> P {
    let (x, y) = (q.p.0 + q.v.0 * t, q.p.1 + q.v.1 * t);
    match q.kind {
        // bulu jatuh pelan sambil berayun
        Kind::Feather => (x + (t / 260.0 + q.phase).sin() * 16.0 * d, y + 0.000035 * d * t * t),
        Kind::Note => (x + (t / 200.0 + q.phase).sin() * 7.0 * d, y + 0.000025 * d * t * t),
        Kind::Gold => (x, y + 0.000045 * d * t * t),
        Kind::Spark => (x, y + 0.00002 * d * t * t),
        Kind::Emblem => (q.p.0, q.p.1), // diam di tempat
    }
}

/// Pita kain: rantai titik di garis tengah dengan integrasi Verlet. Titik teratas dijepit di bawah
/// lambang, sisanya jatuh oleh gravitasi dan tertiup angin yang merambat. Koordinat relatif terhadap jepitan.
struct Ribbon {
    d: f32,
    p: [P; RIB_N],
    old: [P; RIB_N],
    time: f32,
    side: f32,   // arah kibasan: 1 atau -1
    breeze: f32,
    gust: f32,
    period: f32,
    curl: f32,
    phase: f32,
}

impl Ribbon {
    fn new(d: f32, rng: &mut Rng) -> Self {
        // gerak diacak tiap klik: arah kibasan, sudut awal, dan pola angin
        let side = if rng.f() < 0.5 { 1.0 } else { -1.0 };
        let swing = rng.r(0.1, 0.7); // radian
        let (breeze, gust) = (rng.r(0.15, 0.6), rng.r(0.1, 0.4));
        let (period, curl, phase) = (rng.r(90.0, 220.0), rng.r(0.3, 0.9), rng.r(0.0, TAU));
        let seg = 104.0 * d / (RIB_N - 1) as f32;
        // mulai terayun ke sisi berlawanan, sehingga mengibas ke arah angin saat muncul
        let p: [P; RIB_N] = std::array::from_fn(|i| (-(side * swing).sin() * seg * i as f32, swing.cos() * seg * i as f32));
        Ribbon { d, p, old: p, time: 0.0, side, breeze, gust, period, curl, phase }
    }

    /// Majukan simulasi sampai waktu `t` (ms) dengan langkah tetap.
    fn step(&mut self, t: f32) {
        let seg = 104.0 * self.d / (RIB_N - 1) as f32;
        while self.time + RIB_DT <= t {
            self.time += RIB_DT;
            let g = 0.004 * self.d * RIB_DT * RIB_DT;
            for i in 1..RIB_N {
                let wind = self.side * (self.breeze + self.gust * (self.time / self.period - i as f32 * self.curl + self.phase).sin());
                let (at, old) = (self.p[i], self.old[i]);
                self.old[i] = at;
                self.p[i] = (at.0 + (at.0 - old.0) * 0.94 + g * wind, at.1 + (at.1 - old.1) * 0.94 + g);
            }
            for _ in 0..6 {
                for i in 0..RIB_N - 1 { self.link(i, i + 1, seg, 1.0); }
                for i in 0..RIB_N - 2 { self.link(i, i + 2, seg * 2.0, 0.04); } // tahanan tekuk, lembut
            }
        }
    }

    fn link(&mut self, a: usize, b: usize, rest: f32, stiff: f32) {
        let (dx, dy) = (self.p[b].0 - self.p[a].0, self.p[b].1 - self.p[a].1);
        let len = dx.hypot(dy);
        if len < 0.001 { return; }
        let wa = if a == 0 { 0.0 } else { 1.0 };
        let k = stiff * (len - rest) / len / (wa + 1.0);
        self.p[a].0 += dx * k * wa;
        self.p[a].1 += dy * k * wa;
        self.p[b].0 -= dx * k;
        self.p[b].1 -= dy * k;
    }

    /// Garis menurun pada posisi melintang `f` (0 = tepi kiri, 1 = tepi kanan).
    fn column(&self, f: f32) -> [P; RIB_N] {
        std::array::from_fn(|i| {
            let (a, b) = (self.p[i.saturating_sub(1)], self.p[(i + 1).min(RIB_N - 1)]);
            let len = (b.0 - a.0).hypot(b.1 - a.1).max(0.001);
            let (tx, ty) = ((b.0 - a.0) / len, (b.1 - a.1) / len);
            let across = -(f - 0.5) * (16.0 + 18.0 * i as f32 / (RIB_N - 1) as f32) * self.d;
            let slant = if i == RIB_N - 1 { f * 16.0 * self.d } else { 0.0 }; // ujung miring
            (self.p[i].0 + ty * across + tx * slant, self.p[i].1 - tx * across + ty * slant)
        })
    }

    fn draw(&self, pm: &mut Pixmap, (x, y): P, scale: f32, alpha: f32) {
        if scale <= 0.0 || alpha <= 0.0 { return; }
        let d = self.d;
        let ts = Transform::from_scale(scale, scale).post_translate(x, y);
        let line = |width: f32| Stroke { width: width * d, line_cap: LineCap::Round, line_join: LineJoin::Round, ..Default::default() };

        let (left, right) = (self.column(0.0), self.column(1.0));
        let mut pb = PathBuilder::new();
        pb.move_to(left[0].0, left[0].1);
        for p in left.iter().skip(1).chain(right.iter().rev()) { pb.line_to(p.0, p.1); }
        pb.close();
        if let Some(path) = pb.finish() {
            let stop = |at: f32, c: Rgb| GradientStop::new(at, Color::from_rgba8(c[0], c[1], c[2], (255.0 * alpha) as u8));
            if let Some(shader) = LinearGradient::new(
                Point::from_xy(0.0, 0.0), Point::from_xy(30.0 * d, 100.0 * d),
                vec![stop(0.0, [42, 26, 99]), stop(0.5, [74, 69, 184]), stop(1.0, [34, 20, 122])],
                SpreadMode::Pad, Transform::identity(),
            ) {
                let cloth = Paint { shader, anti_alias: true, ..Default::default() };
                pm.fill_path(&path, &cloth, FillRule::Winding, ts, None);
            }
            pm.stroke_path(&path, &paint([22, 10, 69], alpha), &line(1.6), ts, None);
        }

        for f in [0.16, 0.5, 0.84] {
            let col = self.column(f);
            let mut pb = PathBuilder::new();
            pb.move_to(col[0].0, col[0].1);
            for p in col.iter().skip(1) { pb.line_to(p.0, p.1); }
            if let Some(path) = pb.finish() {
                pm.stroke_path(&path, &paint([230, 207, 154], alpha), &line(1.1), ts, None);
            }
        }

        // bintang perak delapan ujung, ikut bergerak bersama kain
        let (cx, cy) = self.p[RIB_STAR];
        let points: [P; 16] = std::array::from_fn(|i| {
            let r = d * if i % 2 == 1 { 2.0 } else if i % 4 == 0 { 9.0 } else { 5.5 };
            let a = i as f32 * TAU / 16.0;
            (cx + r * a.sin(), cy - r * a.cos())
        });
        if let Some(star) = shape(&points) {
            pm.fill_path(&star, &paint([233, 230, 245], alpha), FillRule::Winding, ts, None);
        }
    }
}

pub struct Melody {
    d: f32,
    rng: Rng,
    now: f32,  // milidetik, ikut pengaturan panjang dan fade
    real: f32, // milidetik asli, untuk membedakan klik dan tahan
    root: Pixmap, // pangkal sayap, diam di paling bawah
    body: Pixmap,
    wing_l: Pixmap,
    wing_r: Pixmap,
    notes: [Vec<Path>; 3],
    emblem: [Pixmap; 5], // dasar, rantai kiri, rantai kanan, bintang besar, bintang kecil
    feathers: [Pixmap; 4], // lurus sampai sangat melengkung, pendar sudah menyatu
    star: Vec<Path>,
    piano: Piano,
    song: Song,
    step: usize, // nada berikutnya di TUNE
    ears: Spectrum, // hanya dipakai untuk menangkap suara sistem
    level: [f32; BANDS], // level yang sudah dihaluskan
    usual: [f32; BANDS], // rata-rata lambat, untuk mengenali hentakan
    pressed: bool,
    holding: bool,
    moved: bool,
    down_at: f32,
    start: P,
    head: Option<P>,
    shown_at: Option<f32>,
    released_at: Option<f32>,
    dropped: P, // tempat bulu terakhir dijatuhkan
    trail: VecDeque<(P, f32)>, // jejak geser: posisi dan waktu, terbaru di belakang
    rest: P, // titik acuan untuk mengenali gerakan
    moved_at: Option<f32>, // waktu asli gerakan terakhir
    spiral_from: f32, // waktu spiral mulai tumbuh
    spiral_vis: f32, // tongkat dan spiral: 0 = tersembunyi (sedang digeser), 1 = tampil
    staff_from: f32, // waktu tongkat mulai muncul
    parts: Vec<Part>,
    lean: P, // kemiringan tongkat: vektor -1..1 searah geseran
    aim: P,
    last: P, // posisi kursor di frame sebelumnya
    ribbon: Option<Ribbon>, // milik lambang klik yang sedang tampil
}

fn load(bytes: &[u8]) -> Pixmap {
    let img = image::load_from_memory(bytes).expect("png tongkat rusak").to_rgba8();
    let mut pm = Pixmap::new(img.width(), img.height()).expect("ukuran png tongkat salah");
    for (d, s) in pm.data_mut().chunks_exact_mut(4).zip(img.pixels()) {
        let a = s[3] as u32;
        for i in 0..3 { d[i] = ((s[i] as u32 * a + 127) / 255) as u8; } // premultiplied
        d[3] = s[3];
    }
    pm
}

/// Geser sejajar garis antar kedua gantungan: ujung rantai tetap menempel, bagian tengah berayun.
fn sway(a: P, b: P, k: f32) -> Transform {
    let len = (b.0 - a.0).hypot(b.1 - a.1);
    let (ux, uy) = ((b.0 - a.0) / len, (b.1 - a.1) / len);
    let (nx, ny) = (-uy, ux);
    let na = nx * a.0 + ny * a.1;
    Transform::from_row(1.0 + k * ux * nx, k * uy * nx, k * ux * ny, 1.0 + k * uy * ny, -k * ux * na, -k * uy * na)
}

/// Perspektif di sekitar tengah tongkat (194, 215): sisi yang searah geseran menjauh.
/// tiny-skia tidak punya transformasi perspektif, jadi tiap piksel tujuan dicari asalnya.
fn tilted(src: Pixmap, lean: P) -> Pixmap {
    let len = lean.0.hypot(lean.1);
    if len < 0.01 { return src; }
    let (ux, uy) = (lean.0 / len, lean.1 / len);
    let angle = len.min(1.0) * MAX_TILT;
    let (s, c) = angle.sin_cos();
    let (w, h) = (src.width() as usize, src.height() as usize);
    let Some(mut out) = Pixmap::new(src.width(), src.height()) else { return src };
    let from = src.data();
    for (i, px) in out.data_mut().chunks_exact_mut(4).enumerate() {
        let (x, y) = ((i % w) as f32 - 194.0, (i / w) as f32 - 215.0);
        let (par, perp) = (x * ux + y * uy, y * ux - x * uy);
        let a = par * DEPTH / (DEPTH * c - par * s);
        let b = perp * (DEPTH + a * s) / DEPTH;
        let (sx, sy) = (a * ux - b * uy + 194.0, a * uy + b * ux + 215.0);
        if sx < 0.0 || sy < 0.0 || sx >= (w - 1) as f32 || sy >= (h - 1) as f32 { continue; }
        let (x0, y0) = (sx as usize, sy as usize);
        let (fx, fy) = (sx - x0 as f32, sy - y0 as f32);
        let at = (y0 * w + x0) * 4;
        for n in 0..4 {
            let top = from[at + n] as f32 * (1.0 - fx) + from[at + 4 + n] as f32 * fx;
            let bottom = from[at + w * 4 + n] as f32 * (1.0 - fx) + from[at + w * 4 + 4 + n] as f32 * fx;
            px[n] = (top * (1.0 - fy) + bottom * fy + 0.5) as u8;
        }
    }
    out
}

/// Kepala not: oval miring.
fn head(x: f32, y: f32) -> Option<Path> {
    PathBuilder::from_oval(Rect::from_xywh(-1.25, -0.9, 2.5, 1.8)?)?
        .transform(Transform::from_rotate(-22.0).post_translate(x, y))
}

fn bar(x: f32, y: f32, w: f32, h: f32) -> Option<Path> {
    Some(PathBuilder::from_rect(Rect::from_xywh(x, y, w, h)?))
}

fn shape(points: &[P]) -> Option<Path> {
    let mut pb = PathBuilder::new();
    for (i, p) in points.iter().enumerate() {
        if i == 0 { pb.move_to(p.0, p.1) } else { pb.line_to(p.0, p.1) }
    }
    pb.close();
    pb.finish()
}

/// Tiga bentuk not: seperempat, seperdelapan, dan sepasang berbalok. Satuan: kepala = 1.
fn note_shapes() -> [Vec<Path>; 3] {
    let stem = |x: f32| bar(x, -5.0, 0.4, 5.0);
    let quarter = [head(0.0, 0.0), stem(0.8)];
    let flag = shape(&[(1.0, -5.0), (2.0, -3.8), (3.0, -2.8), (2.7, -1.4), (2.4, -2.8), (1.2, -3.6)]);
    let eighth = [head(0.0, 0.0), stem(0.8), flag];
    let beam = shape(&[(-1.2, -5.0), (3.2, -5.6), (3.2, -4.5), (-1.2, -3.9)]);
    let pair = [head(-2.0, 0.2), head(2.0, -0.4), bar(-1.2, -4.6, 0.4, 4.8), bar(2.8, -5.2, 0.4, 4.8), beam];
    [
        quarter.into_iter().flatten().collect(),
        eighth.into_iter().flatten().collect(),
        pair.into_iter().flatten().collect(),
    ]
}

/// Kilau empat sudut.
fn star_shape() -> Vec<Path> {
    let k = 0.16;
    shape(&[(0.0, -1.0), (k, -k), (1.0, 0.0), (k, k), (0.0, 1.0), (-k, k), (-1.0, 0.0), (-k, -k)])
        .into_iter().collect()
}

fn mix(a: Rgb, b: Rgb, f: f32) -> Rgb {
    [0, 1, 2].map(|i| (a[i] as f32 * (1.0 - f) + b[i] as f32 * f) as u8)
}

fn paint(c: Rgb, a: f32) -> Paint<'static> { solid(c[0], c[1], c[2], a) }

/// Gambar bentuk dengan dua lapis pendar. `size` = piksel per satuan bentuk.
fn glowing(pm: &mut Pixmap, paths: &[Path], (x, y): P, size: f32, rot: f32, c: Rgb, alpha: f32, d: f32) {
    if size <= 0.05 || alpha <= 0.01 { return; }
    let ts = Transform::from_scale(size, size).post_concat(Transform::from_rotate(rot)).post_translate(x, y);
    for (width, a) in [(7.0, 0.14), (3.0, 0.32)] {
        // lebar garis ikut diskalakan, jadi dibagi ukuran
        let stroke = Stroke { width: width * d / size, line_join: LineJoin::Round, ..Default::default() };
        let glow = paint(c, a * alpha);
        for path in paths { pm.stroke_path(path, &glow, &stroke, ts, None); }
    }
    let core = paint(mix(c, WHITE, 0.45), alpha);
    for path in paths { pm.fill_path(path, &core, FillRule::Winding, ts, None); }
}

/// Not selalu tegak, dengan pendar tambahan yang lebih lebar dan terang.
fn radiant(pm: &mut Pixmap, paths: &[Path], (x, y): P, size: f32, c: Rgb, alpha: f32, d: f32) {
    if size <= 0.05 || alpha <= 0.01 { return; }
    let ts = Transform::from_scale(size, size).post_translate(x, y);
    for (width, a) in [(16.0, 0.08), (11.0, 0.15), (6.0, 0.30)] {
        let stroke = Stroke { width: width * d / size, line_join: LineJoin::Round, line_cap: LineCap::Round, ..Default::default() };
        let glow = paint(c, a * alpha);
        for path in paths { pm.stroke_path(path, &glow, &stroke, ts, None); }
    }
    glowing(pm, paths, (x, y), size, 0.0, c, alpha, d);
}

/// Titik spiral: u 0..1 dari dalam ke luar, `offset` = geser menjauhi pusat.
fn spiral((cx, cy): P, u: f32, spin: f32, offset: f32, d: f32) -> P {
    let r = INNER * d * (OUTER / INNER).powf(u) + offset;
    let a = u * TURNS * TAU + spin;
    (cx + r * a.cos(), cy + r * a.sin())
}

/// Jarak antar garis paranada, melebar ke luar.
fn line_gap(u: f32, d: f32) -> f32 { (INNER * (OUTER / INNER).powf(u) * 0.036).max(1.8) * d }

/// 1 di pangkal, memudar sampai 0 di ujung. `t` = 0..1 sepanjang garis.
fn taper(t: f32) -> f32 {
    let k = ((t - 0.45) / 0.55).clamp(0.0, 1.0);
    1.0 - k * k * (3.0 - 2.0 * k)
}

/// Skala tongkat saat muncul (sedikit memantul).
fn pop_in(age: f32) -> f32 {
    let k = (age / 240.0).clamp(0.0, 1.0);
    1.0 + 2.2 * (k - 1.0).powi(3) + 1.2 * (k - 1.0).powi(2)
}

impl Melody {
    pub fn new(d: f32, seed: u32) -> Self {
        Melody {
            d, rng: Rng(seed | 1), now: 0.0, real: 0.0,
            root: load(include_bytes!("../assets/melodi_root.png")),
            body: load(include_bytes!("../assets/melodi_body.png")),
            wing_l: load(include_bytes!("../assets/melodi_wing_l.png")),
            wing_r: load(include_bytes!("../assets/melodi_wing_r.png")),
            emblem: [
                load(include_bytes!("../assets/melodi_tap_base.png")),
                load(include_bytes!("../assets/melodi_tap_chain_l.png")),
                load(include_bytes!("../assets/melodi_tap_chain_r.png")),
                load(include_bytes!("../assets/melodi_tap_star_r.png")),
                load(include_bytes!("../assets/melodi_tap_star_s.png")),
            ],
            feathers: [
                load(include_bytes!("../assets/melodi_feather_0.png")),
                load(include_bytes!("../assets/melodi_feather_1.png")),
                load(include_bytes!("../assets/melodi_feather_2.png")),
                load(include_bytes!("../assets/melodi_feather_3.png")),
            ],
            notes: note_shapes(), star: star_shape(), piano: Piano::default(), song: Song::new(), step: 0,
            ears: Spectrum::new(d), level: [0.0; BANDS], usual: [0.0; BANDS],
            pressed: false, holding: false, moved: false, down_at: 0.0, start: (0.0, 0.0),
            head: None, shown_at: None, released_at: None, dropped: (0.0, 0.0),
            trail: VecDeque::new(), rest: (0.0, 0.0), moved_at: None, spiral_from: 0.0, spiral_vis: 0.0, staff_from: 0.0, parts: vec![], lean: (0.0, 0.0), aim: (0.0, 0.0), last: (0.0, 0.0), ribbon: None,
        }
    }

    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    /// Lepas perangkat suara bila trail lain yang dipilih.
    /// Suara sistem ditangkap hanya selagi trail ini dipilih.
    pub fn listen(&mut self, on: bool, dt: f32) {
        if !on { self.piano.close(); self.song.close(); }
        self.ears.listen(on, dt);
    }

    /// Kembali ke awal lagu / nada pertama.
    pub fn reset_tune(&mut self) { self.step = 0; self.song.rewind(); }

    pub fn clear(&mut self) {
        self.song.set_playing(false);
        (self.pressed, self.holding) = (false, false);
        (self.head, self.shown_at, self.released_at) = (None, None, None);
        self.parts.clear();
        self.trail.clear();
        self.moved_at = None;
        self.ribbon = None;
        (self.level, self.usual) = ([0.0; BANDS], [0.0; BANDS]);
    }

    /// Dipanggil selama tombol kiri ditahan; first = baru ditekan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        self.pressed = true;
        if first || !self.holding {
            (self.down_at, self.start) = (self.real, (x, y));
            (self.moved, self.holding) = (false, true);
            (self.shown_at, self.released_at) = (None, None);
            (self.rest, self.moved_at) = ((x, y), None);
            self.trail.clear();
            if self.song.loaded() { self.song.ready() } else { self.piano.ready() }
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
        self.song.set_playing(held); // lagu mengikuti lamanya tombol ditekan
        if self.holding && !held {
            self.holding = false;
            if !self.moved && self.shown_at.is_none() && self.real - self.down_at < HOLD_MS {
                self.tap(self.start);
                self.head = None;
            } else {
                self.released_at = Some(now);
            }
        }
        self.parts.retain(|q| now - q.born < life(q.kind));
        if let Some(born) = self.parts.iter().find(|q| matches!(q.kind, Kind::Emblem)).map(|q| q.born) {
            if let Some(ribbon) = self.ribbon.as_mut() { ribbon.step(now - born); }
        }
        if self.released_at.is_some_and(|t| now - t >= FADE_MS) {
            (self.head, self.shown_at, self.released_at) = (None, None, None);
            self.trail.clear();
        }
        while self.trail.front().is_some_and(|q| now - q.1 > TRAIL_MS) { self.trail.pop_front(); }

        let Some(head) = self.head else { return };
        // naik cepat, turun pelan, supaya hentakan terlihat jelas tanpa bergetar
        for (i, heard) in self.ears.levels().into_iter().enumerate() {
            let speed = if heard > self.level[i] { 40.0 } else { 9.0 };
            self.level[i] += (heard - self.level[i]) * (real_dt * speed).min(1.0);
            self.usual[i] += (heard - self.usual[i]) * (real_dt * 2.0).min(1.0);
        }
        // kenali geser: kursor menjauh dari titik acuan
        let mut before = None; // titik diam terakhir, pangkal jejak baru
        if self.holding && (head.0 - self.rest.0).hypot(head.1 - self.rest.1) > 14.0 * self.d {
            before = Some(self.rest);
            (self.rest, self.moved_at) = (head, Some(self.real));
        }
        let dragging = self.moved_at.is_some_and(|t| self.real - t < IDLE_MS);
        if self.shown_at.is_none() {
            if !self.holding || (!self.moved && self.real - self.down_at < HOLD_MS) { return; }
            self.shown_at = Some(now);
            self.dropped = self.start;
            (self.lean, self.aim, self.last) = ((0.0, 0.0), (0.0, 0.0), head);
            before = self.moved.then_some(self.start);
            self.staff_from = now;
            (self.spiral_from, self.spiral_vis) = (now + SPIRAL_DELAY, if dragging { 0.0 } else { 1.0 });
        }
        if self.holding {
            if dragging {
                if self.trail.is_empty() {
                    if let Some(p) = before { self.trail.push_back((p, now)); }
                }
                if self.trail.back().map_or(true, |q| (head.0 - q.0.0).hypot(head.1 - q.0.1) > 4.0 * self.d) {
                    self.trail.push_back((head, now));
                }
                self.spiral_vis = (self.spiral_vis - real_dt / SWAP_S).max(0.0);
            } else if self.spiral_vis < 1.0 {
                (self.staff_from, self.spiral_from, self.spiral_vis) = (now, now, 1.0); // muncul lagi saat diam
            }
        }
        // condong ke arah geseran terakhir, bertahan selama tombol ditahan
        let (dx, dy) = (head.0 - self.last.0, head.1 - self.last.1);
        let len = dx.hypot(dy);
        if len > 10.0 * self.d { // abaikan getaran kecil
            (self.aim, self.last) = ((dx / len, dy / len), head);
        }
        let k = (real_dt / 0.12).clamp(0.0, 1.0);
        self.lean.0 += (self.aim.0 - self.lean.0) * k;
        self.lean.1 += (self.aim.1 - self.lean.1) * k;
        if self.holding && (head.0 - self.dropped.0).hypot(head.1 - self.dropped.1) > 60.0 * self.d {
            self.dropped = head;
            self.shed(head);
        }
    }

    fn add(&mut self, kind: Kind, p: P, v: P, size: f32) {
        if self.parts.len() >= MAX_PARTS { self.parts.remove(0); }
        let phase = self.rng.r(0.0, TAU);
        let shape = ((self.rng.f() * 3.0) as usize).min(2);
        self.parts.push(Part { kind, p, v, size, phase, shape, born: self.now });
    }

    /// Kilauan yang menyebar dari sekitar `p`.
    fn sparks(&mut self, p: P, count: usize, spread: f32) {
        let d = self.d;
        for _ in 0..count {
            let (a, r) = (self.rng.r(0.0, TAU), self.rng.r(0.2, 1.0) * spread * d);
            let at = (p.0 + a.cos() * r, p.1 + a.sin() * r);
            let v = (a.cos() * 0.03 * d, a.sin() * 0.03 * d);
            let size = self.rng.r(3.0, 8.0) * d;
            self.add(Kind::Spark, at, v, size);
        }
    }

    /// Jatuhkan bulu (kadang juga not ungu) di dekat kursor.
    fn shed(&mut self, (x, y): P) {
        let d = self.d;
        let at = (x + self.rng.r(-45.0, 45.0) * d, y + self.rng.r(-20.0, 40.0) * d);
        let v = (self.rng.r(-0.04, 0.04) * d, self.rng.r(0.01, 0.05) * d);
        let size = self.rng.r(14.0, 24.0) * d;
        self.add(Kind::Feather, at, v, size);
        self.sparks(at, 2, 26.0);
        if self.rng.f() < 0.3 {
            let at = (x + self.rng.r(-55.0, 55.0) * d, y + self.rng.r(-30.0, 30.0) * d);
            let v = (self.rng.r(-0.05, 0.05) * d, self.rng.r(-0.06, 0.01) * d);
            let size = self.rng.r(3.5, 5.0) * d;
            self.add(Kind::Note, at, v, size);
        }
    }

    fn tap(&mut self, (x, y): P) {
        let d = self.d;
        if !self.song.loaded() {
            self.piano.play(TUNE[self.step]);
            self.step = (self.step + 1) % TUNE.len();
        }
        self.parts.retain(|q| !matches!(q.kind, Kind::Emblem)); // satu lambang saja saat klik beruntun
        self.ribbon = Some(Ribbon::new(d, &mut self.rng)); // pita baru untuk tiap klik
        self.add(Kind::Emblem, (x, y), (0.0, 0.0), EMBLEM_SIZE * d);
        let count = 2 + (self.rng.f() * 3.0) as usize;
        for i in 0..count {
            let spread = i as f32 - (count - 1) as f32 / 2.0;
            let at = (x + spread * 14.0 * d, y - 6.0 * d);
            let v = (spread * 0.05 * d, -self.rng.r(0.08, 0.16) * d);
            let size = self.rng.r(4.5, 6.5) * d;
            self.add(Kind::Gold, at, v, size);
        }
        self.sparks((x, y), 12, 44.0);
    }

    /// Titik-titik yang membatasi area gambar.
    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let (d, now) = (self.d, self.now);
        let reach = (OUTER + 30.0) * d;
        let wand = self.shown_at.and(self.head).into_iter()
            .flat_map(move |p| [(p.0 - reach, p.1 - reach), (p.0 + reach, p.1 + reach)]);
        let parts = self.parts.iter().map(move |q| position(q, now - q.born, d));
        let emblems = self.parts.iter().filter(|q| matches!(q.kind, Kind::Emblem)).flat_map(|q| {
            let r = q.size * 1.4; // termasuk pita yang menjuntai
            [(q.p.0 - r, q.p.1 - r), (q.p.0 + r, q.p.1 + r)]
        });
        let head = self.head.filter(|_| !self.trail.is_empty());
        wand.chain(parts).chain(emblems).chain(self.trail.iter().map(|q| q.0)).chain(head)
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        if let (Some(head), Some(_)) = (self.head, self.shown_at) {
            let fade = self.released_at.map_or(1.0, |t| (1.0 - (self.now - t) / FADE_MS).clamp(0.0, 1.0));
            let at = (head.0 - ox, head.1 - oy);
            self.draw_spiral(pm, at, self.now - self.spiral_from, fade * self.spiral_vis);
            self.draw_trail(pm, (ox, oy), fade);
            self.draw_staff(pm, at, self.now - self.staff_from, fade * self.spiral_vis); // hanya saat diam
        }
        self.draw_parts(pm, ox, oy);
    }

    fn draw_spiral(&self, pm: &mut Pixmap, c: P, age: f32, fade: f32) {
        if age <= 0.0 || fade <= 0.0 { return; }
        let (d, now) = (self.d, self.now);
        let k = (age / SPIRAL_GROW).clamp(0.0, 1.0);
        let grown = 1.0 - (1.0 - k).powi(3);
        let spin = -now / 2600.0;
        let id = Transform::identity();

        // lima garis paranada putih berpendar, transparan di ujungnya
        for n in 0..CHUNKS {
            let from = n as f32 / CHUNKS as f32;
            if from >= grown { break; }
            let to = ((n + 1) as f32 / CHUNKS as f32).min(grown);
            let alpha = fade * taper((from + to) / 2.0 / grown);
            if alpha <= 0.01 { continue; }
            let mut pb = PathBuilder::new();
            for line in -2..=2 {
                for s in 0..=STEPS {
                    let u = from + (to - from) * s as f32 / STEPS as f32;
                    let p = spiral(c, u, spin, line as f32 * line_gap(u, d), d);
                    if s == 0 { pb.move_to(p.0, p.1) } else { pb.line_to(p.0, p.1) }
                }
            }
            let Some(path) = pb.finish() else { continue };
            let stroke = |width: f32| Stroke { width: width * d, ..Default::default() };
            pm.stroke_path(&path, &paint(HALO, 0.09 * alpha), &stroke(8.0), id, None);
            pm.stroke_path(&path, &paint(HALO, 0.22 * alpha), &stroke(3.6), id, None);
            pm.stroke_path(&path, &paint(WHITE, 0.95 * alpha), &stroke(1.2), id, None);
        }

        // partikel kelap-kelip, tersebar di sekitar garis
        for i in 0..TWINKLES {
            let n = i as f32;
            let u = (n * 0.618_034).fract(); // sebaran merata tapi tidak berbaris
            if u > grown { continue; }
            let beat = (now / (150.0 + (i % 7) as f32 * 35.0) + n * 2.4).sin().max(0.0);
            let shine = beat * beat * beat;
            let offset = ((n * 0.381_97).fract() - 0.5) * 9.0 * line_gap(u, d);
            let p = spiral(c, u, spin, offset, d);
            let size = (3.0 + (i % 4) as f32 * 1.4) * d * (0.4 + 0.6 * shine);
            glowing(pm, &self.star, p, size, 0.0, HALO, fade * shine * taper(u / grown).max(0.25), d);
        }

        // not mengalir ke luar; naik turunnya hanya mengikuti irama suara sistem
        for i in 0..SPIRAL_NOTES {
            let u = (i as f32 / SPIRAL_NOTES as f32 + now / 22000.0).fract();
            if u > grown { continue; }
            let band = i * BANDS / SPIRAL_NOTES;
            let hit = self.hit(band);
            let gap = line_gap(u, d);
            let p = spiral(c, u, spin, hit * gap * JUMP, d);
            let edge = (u / 0.06).min((1.0 - u) / 0.08).clamp(0.0, 1.0);
            let size = gap * 0.95 * (1.0 + 0.35 * hit);
            radiant(pm, &self.notes[i % 3], p, size, WHITE, fade * edge * taper(u / grown).max(0.15), d);
        }
    }

    /// Level suara satu pita jadi kekuatan loncatan not, 0..1.
    fn hit(&self, band: usize) -> f32 {
        (self.level[band] * 0.45 + (self.level[band] - self.usual[band]).max(0.0) * 2.0).min(1.0)
    }

    /// Jejak dari kursor ke ekor, disampel tiap TRAIL_STEP lalu dihaluskan.
    fn spine(&self) -> Vec<P> {
        let d = self.d;
        let (Some(head), false) = (self.head, self.trail.is_empty()) else { return vec![] };
        let (step, max) = (TRAIL_STEP * d, TRAIL_MAX * d);
        let mut out = vec![head];
        let (mut from, mut walked, mut next) = (head, 0.0, step);
        for &(to, _) in self.trail.iter().rev() {
            let len = (to.0 - from.0).hypot(to.1 - from.1);
            while len > 0.0 && next <= walked + len && next <= max {
                let k = (next - walked) / len;
                out.push((from.0 + (to.0 - from.0) * k, from.1 + (to.1 - from.1) * k));
                next += step;
            }
            walked += len;
            from = to;
        }
        for _ in 0..4 { // belokan tajam dibulatkan supaya garis tidak saling menyilang
            let old = out.clone();
            for i in 1..old.len().saturating_sub(1) {
                out[i] = (old[i - 1].0 * 0.25 + old[i].0 * 0.5 + old[i + 1].0 * 0.25,
                          old[i - 1].1 * 0.25 + old[i].1 * 0.5 + old[i + 1].1 * 0.25);
            }
        }
        out
    }

    /// Garis melodi saat geser: paranada bergelombang di sepanjang jejak, dengan kilau dan not.
    fn draw_trail(&self, pm: &mut Pixmap, (ox, oy): P, fade: f32) {
        let spine = self.spine();
        if spine.len() < 3 || fade <= 0.0 { return; }
        let (d, now, n) = (self.d, self.now, spine.len());
        let total = (n - 1) as f32 * TRAIL_STEP * d;
        let ends = (total / (60.0 * d)).min(1.0); // jejak pendek muncul pelan
        let gap = TRAIL_GAP * d;
        // normal tiap titik; arahnya dijaga berurutan supaya garis tidak terpelintir
        let normal: Vec<P> = (0..n).map(|i| {
            let (a, b) = (spine[i.saturating_sub(2)], spine[(i + 2).min(n - 1)]);
            let len = (b.0 - a.0).hypot(b.1 - a.1).max(0.001);
            ((b.1 - a.1) / len, -(b.0 - a.0) / len)
        }).collect();
        // titik pada jarak `s` dari kursor, digeser `offset` tegak lurus jejak
        let at = |s: f32, offset: f32| -> (P, P) {
            let f = (s / (TRAIL_STEP * d)).clamp(0.0, (n - 1) as f32);
            let (i, k) = ((f as usize).min(n - 2), f - (f as usize).min(n - 2) as f32);
            let mix = |a: P, b: P| (a.0 + (b.0 - a.0) * k, a.1 + (b.1 - a.1) * k);
            let (p, m) = (mix(spine[i], spine[i + 1]), mix(normal[i], normal[i + 1]));
            // gelombang melodi, nol di kursor
            let wave = (s / (26.0 * d) - now / 170.0).sin() * 7.0 * d * (s / (90.0 * d)).min(1.0);
            let o = offset + wave;
            ((p.0 + m.0 * o - ox, p.1 + m.1 * o - oy), m)
        };
        let id = Transform::identity();

        let chunks = (n / 3).clamp(1, CHUNKS);
        for c in 0..chunks {
            let (from, to) = (c as f32 / chunks as f32, (c + 1) as f32 / chunks as f32);
            let soft = (0.3 + (from + to) / 2.0 * total / (60.0 * d)).min(1.0); // ujung di kursor lembut
            let alpha = fade * ends * soft * taper((from + to) / 2.0);
            if alpha <= 0.01 { continue; }
            let (a, b) = (from * total, to * total);
            let steps = ((b - a) / (TRAIL_STEP * d)).ceil().max(1.0) as usize;
            let mut pb = PathBuilder::new();
            for line in -2..=2 {
                for s in 0..=steps {
                    let p = at(a + (b - a) * s as f32 / steps as f32, line as f32 * gap).0;
                    if s == 0 { pb.move_to(p.0, p.1) } else { pb.line_to(p.0, p.1) }
                }
            }
            let Some(path) = pb.finish() else { continue };
            let stroke = |width: f32| Stroke { width: width * d, line_join: LineJoin::Round, ..Default::default() };
            pm.stroke_path(&path, &paint(HALO, 0.09 * alpha), &stroke(8.0), id, None);
            pm.stroke_path(&path, &paint(HALO, 0.22 * alpha), &stroke(3.6), id, None);
            pm.stroke_path(&path, &paint(WHITE, 0.95 * alpha), &stroke(1.2), id, None);
        }

        for i in 0..TWINKLES {
            let k = i as f32;
            let u = (k * 0.618_034).fract();
            let beat = (now / (150.0 + (i % 7) as f32 * 35.0) + k * 2.4).sin().max(0.0);
            let shine = beat * beat * beat;
            let p = at(u * total, ((k * 0.381_97).fract() - 0.5) * 9.0 * gap).0;
            let size = (3.0 + (i % 4) as f32 * 1.4) * d * (0.4 + 0.6 * shine);
            glowing(pm, &self.star, p, size, 0.0, HALO, fade * ends * shine * taper(u).max(0.25), d);
        }

        // not mengalir dari kursor ke ekor; loncatannya mengikuti suara seperti di spiral
        let space = NOTE_SPACE * d;
        let flow = now * NOTE_FLOW * d;
        let passed = (flow / space).floor() as i64;
        for slot in 0.. {
            let s = slot as f32 * space + flow % space;
            if s > total { break; }
            let id = slot as i64 - passed; // tetap milik not yang sama selama mengalir
            let hit = self.hit((id * 7).rem_euclid(BANDS as i64) as usize);
            let (_, m) = at(s, 0.0);
            let up = if m.1 > 0.0 { -1.0 } else { 1.0 }; // loncat ke atas layar
            let p = at(s, up * hit * gap * JUMP).0;
            let u = s / total;
            let edge = (s / (30.0 * d)).min((total - s) / (30.0 * d)).clamp(0.0, 1.0);
            let size = gap * 0.95 * (1.0 + 0.35 * hit);
            radiant(pm, &self.notes[id.rem_euclid(3) as usize], p, size, WHITE, fade * edge * taper(u).max(0.15), d);
        }
    }

    fn draw_staff(&self, pm: &mut Pixmap, (x, y): P, age: f32, fade: f32) {
        let d = self.d;
        let alpha = fade * (age / 120.0).clamp(0.0, 1.0);
        let scale = pop_in(age) * d * 280.0 / 696.0; // piksel layar per piksel gambar
        if alpha <= 0.0 || scale <= 0.0 { return; }
        let float = (self.now / 420.0).sin() * 3.0 * d;

        // pendar lembut di belakang tongkat
        let r = 90.0 * d;
        let at = Point::from_xy(x, y + float);
        let stop = |p: f32, a: f32| GradientStop::new(p, Color::from_rgba8(200, 150, 255, (a * alpha) as u8));
        if let (Some(shader), Some(disc)) = (
            RadialGradient::new(at, at, r, vec![stop(0.0, 170.0), stop(0.5, 80.0), stop(1.0, 0.0)], SpreadMode::Pad, Transform::identity()),
            PathBuilder::from_circle(at.x, at.y, r),
        ) {
            let glow = Paint { shader, anti_alias: true, ..Default::default() };
            pm.fill_path(&disc, &glow, FillRule::Winding, Transform::identity(), None);
        }

        // lapisan digabung dulu, supaya saat memudar tidak saling tembus
        let Some(mut staff) = Pixmap::new(self.body.width(), self.body.height()) else { return };
        let flap = 0.5 - 0.5 * (self.now * TAU / FLAP_MS).cos(); // 0 = terangkat, 1 = turun
        let smooth = PixmapPaint { quality: FilterQuality::Bilinear, ..Default::default() };
        let layers = [
            (&self.root, Transform::identity()),
            (&self.wing_l, Transform::from_rotate_at(-SWING_L * flap, PIVOT_L.0, PIVOT_L.1)),
            (&self.wing_r, Transform::from_rotate_at(SWING_R * flap, PIVOT_R.0, PIVOT_R.1)),
            (&self.body, Transform::identity()),
        ];
        for (layer, turn) in layers {
            staff.draw_pixmap(0, 0, layer.as_ref(), &smooth, turn, None);
        }
        // (194, 215) = tengah tongkat di dalam gambar
        let ts = Transform::from_scale(scale, scale).post_translate(x - 194.0 * scale, y - 215.0 * scale + float)
            .post_concat(Transform::from_rotate_at(self.lean.0 * ROLL, x, y + float)); // puncak ikut condong
        let p = PixmapPaint { opacity: alpha, ..smooth };
        let staff = tilted(staff, self.lean);
        pm.draw_pixmap(0, 0, staff.as_ref(), &p, ts, None);
    }

    /// Lambang klik: diam di tempat; hanya rantai dan bintang gantungnya yang bergoyang.
    fn draw_emblem(&self, pm: &mut Pixmap, (x, y): P, size: f32, t: f32) {
        let alpha = (t / 80.0).min((EMBLEM_MS - t) / 350.0).clamp(0.0, 1.0);
        let s = pop_in(t) * size / 512.0;
        if alpha <= 0.0 || s <= 0.0 { return; }
        let Some(mut whole) = Pixmap::new(512, 512) else { return };
        let smooth = PixmapPaint { quality: FilterQuality::Bilinear, ..Default::default() };
        let turns = [
            Transform::identity(),
            sway((166.25, 319.0), (243.75, 348.0), 0.2 * (t / 170.0).sin()),
            sway((308.75, 343.0), (360.0, 297.25), 0.2 * (t / 170.0 + 1.7).sin()),
            Transform::from_rotate_at(12.0 * (t / 200.0).sin(), 372.5, 283.0),
            Transform::from_rotate_at(12.0 * (t / 200.0 + 2.0).sin(), 303.75, 347.25),
        ];
        for (layer, turn) in self.emblem.iter().zip(turns) {
            whole.draw_pixmap(0, 0, layer.as_ref(), &smooth, turn, None);
        }
        // pita digambar dulu supaya berada di belakang lambang; selalu menjuntai dari bawah lingkaran
        if let Some(ribbon) = &self.ribbon { ribbon.draw(pm, (x, y + 90.0 * s), pop_in(t), alpha); }
        // (271, 246) = pusat lingkaran pada gambar
        let ts = Transform::from_scale(s, s).post_translate(x - 271.0 * s, y - 246.0 * s)
            .post_concat(Transform::from_rotate_at(EMBLEM_TILT, x, y));
        pm.draw_pixmap(0, 0, whole.as_ref(), &PixmapPaint { opacity: alpha, ..smooth }, ts, None);
    }

    /// Bulu bergambar: bentuk dipilih acak per bulu, dan sedikit berputar pipih saat melayang.
    fn draw_feather(&self, pm: &mut Pixmap, q: &Part, (x, y): P, turn: f32, t: f32, alpha: f32) {
        if alpha <= 0.01 { return; }
        let img = &self.feathers[((q.phase / TAU * 4.0) as usize).min(3)];
        let half = img.width() as f32 / 2.0;
        let k = q.size * 1.28 / half;
        let flat = 0.7 + 0.3 * (t / 170.0 + q.phase * 3.0).cos();
        let ts = Transform::from_translate(-half, -half)
            .post_scale(k * flat, k)
            .post_concat(Transform::from_rotate(turn))
            .post_translate(x, y);
        let paint = PixmapPaint { opacity: alpha.min(1.0), quality: FilterQuality::Bilinear, ..Default::default() };
        pm.draw_pixmap(0, 0, img.as_ref(), &paint, ts, None);
    }

    fn draw_parts(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let d = self.d;
        for q in &self.parts {
            let t = self.now - q.born;
            let k = (t / life(q.kind)).clamp(0.0, 1.0);
            let (x, y) = position(q, t, d);
            let p = (x - ox, y - oy);
            let fade = 1.0 - k * k * k;
            match q.kind {
                Kind::Emblem => self.draw_emblem(pm, p, q.size, t),
                Kind::Gold => {
                    let size = q.size * pop_in(t * 1.5);
                    radiant(pm, &self.notes[q.shape], p, size, WHITE, fade, d);
                }
                Kind::Note => {
                    radiant(pm, &self.notes[q.shape], p, q.size, PURPLE, fade, d);
                }
                Kind::Feather => {
                    let swing = (t / 260.0 + q.phase).cos() * 45.0 + if q.phase > PI { 40.0 } else { -40.0 };
                    let alpha = fade * (t / 100.0).min(1.0);
                    self.draw_feather(pm, q, p, swing, t, alpha);
                }
                Kind::Spark => {
                    let twinkle = (t / 55.0 + q.phase).sin().abs();
                    glowing(pm, &self.star, p, q.size * (0.35 + 0.65 * twinkle), 0.0, WHITE, fade, d);
                }
            }
        }
    }
}
