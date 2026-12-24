//! Ji Xuan: burung hitam berurat emas yang mengepak saat digeser, dengan aura hitam,
//! pendar emas, dan jejak panjang seperti sapuan tinta sumi. Tidak bergantung pada Windows.
//! Ketuk dan tahan diam belum punya efek.
use crate::{lv999::upscale2, mask::{solid, Rng}};
use std::{collections::VecDeque, f32::consts::TAU};
use tiny_skia::*;

type P = (f32, f32);

const FRAMES: usize = 6;
const FRAME_MS: f32 = 85.0;
const TRAIL_MS: f32 = 1100.0;
const FADE_MS: f32 = 450.0;
const MAX_NODES: usize = 420;
const WINGSPAN: f32 = 240.0; // lebar burung di layar (dp)
/// Ukuran satu frame, dan titik tengah badan di dalamnya.
const FW: u32 = 600;
const FH: u32 = 540;
const PIVOT: P = (300.0, 242.0);
const SPAN_SRC: f32 = 440.0; // bentang sayap di gambar
const INK: [u8; 3] = [8, 6, 10];
const GOLD: [u8; 3] = [255, 190, 55];
const LIGHT_GOLD: [u8; 3] = [255, 232, 150];

struct Node { p: P, t: f32, s: f32 } // s = panjang jejak sampai titik ini
struct Drop { p: P, v: P, r: f32, born: f32, life: f32, gold: bool }

pub struct JiXuan {
    d: f32,
    rng: Rng,
    now: f32, // milidetik, ikut pengaturan panjang dan fade
    bird: Vec<Pixmap>,
    aura: Vec<Pixmap>,
    gold: Vec<Pixmap>,
    pressed: bool,
    holding: bool,
    start: P,
    head: P,
    shown_at: Option<f32>,
    released_at: Option<f32>,
    heading: f32, // derajat: 0 = atas, 90 = kanan
    target: f32,
    anchor: P,
    moved_at: f32,
    trail: VecDeque<Node>,
    drops: Vec<Drop>,
}

/// Potong lembar 3x2 menjadi 6 frame.
fn frames(bytes: &[u8]) -> Vec<Pixmap> {
    let img = image::load_from_memory(bytes).expect("webp jixuan rusak").to_rgba8();
    let (w, h) = (img.width() / 3, img.height() / 2);
    (0..FRAMES as u32).map(|i| {
        let mut pm = Pixmap::new(w, h).expect("ukuran webp jixuan salah");
        for (n, d) in pm.data_mut().chunks_exact_mut(4).enumerate() {
            let s = img.get_pixel(i % 3 * w + n as u32 % w, i / 3 * h + n as u32 / w);
            let a = s[3] as u32;
            for c in 0..3 { d[c] = ((s[c] as u32 * a + 127) / 255) as u8; } // premultiplied
            d[3] = s[3];
        }
        pm
    }).collect()
}

/// Acak halus yang tetap untuk posisi yang sama, supaya serat kuas tidak berkedip.
fn grain(s: f32, k: f32) -> f32 {
    0.6 * (s * 0.043 + k * 2.3).sin() + 0.4 * (s * 0.117 + k * 5.1).sin()
}

/// Garis lewat titik-titik; titik None memutus garis.
fn stroke(pm: &mut Pixmap, pts: impl Iterator<Item = Option<P>>, width: f32, [r, g, b]: [u8; 3], a: f32) {
    let mut pb = PathBuilder::new();
    let mut down = false;
    for q in pts {
        match q {
            Some(q) if down => pb.line_to(q.0, q.1),
            Some(q) => { pb.move_to(q.0, q.1); down = true; }
            None => down = false,
        }
    }
    let Some(path) = pb.finish() else { return };
    let line = Stroke { width: width.max(0.4), line_cap: LineCap::Round, line_join: LineJoin::Round, ..Default::default() };
    pm.stroke_path(&path, &solid(r, g, b, a), &line, Transform::identity(), None);
}

impl JiXuan {
    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    pub fn new(d: f32, seed: u32) -> Self {
        JiXuan {
            d, rng: Rng(seed | 1), now: 0.0,
            bird: frames(include_bytes!("../assets/jixuan_bird.webp")),
            aura: frames(include_bytes!("../assets/jixuan_aura.webp")),
            gold: frames(include_bytes!("../assets/jixuan_gold.webp")),
            pressed: false, holding: false, start: (0.0, 0.0), head: (0.0, 0.0),
            shown_at: None, released_at: None, heading: 0.0, target: 0.0,
            anchor: (0.0, 0.0), moved_at: 0.0, trail: VecDeque::new(), drops: vec![],
        }
    }

    pub fn clear(&mut self) {
        (self.pressed, self.holding) = (false, false);
        (self.shown_at, self.released_at) = (None, None);
        self.trail.clear();
        self.drops.clear();
    }

    /// Dipanggil selama tombol kiri ditahan; first = baru ditekan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        self.pressed = true;
        if first || !self.holding {
            self.holding = true;
            self.start = (x, y);
            (self.shown_at, self.released_at) = (None, None);
            self.trail.clear();
        }
        self.head = (x, y);
    }

    pub fn update(&mut self, dt: f32) {
        self.now += dt * 1000.0;
        let now = self.now;
        let held = std::mem::take(&mut self.pressed);
        if self.holding && !held {
            self.holding = false;
            self.released_at = self.shown_at.map(|_| now);
        }
        while self.trail.front().is_some_and(|n| now - n.t > TRAIL_MS) { self.trail.pop_front(); }
        self.drops.retain(|q| now - q.born < q.life);
        if self.released_at.is_some_and(|t| now - t >= FADE_MS) {
            (self.shown_at, self.released_at) = (None, None);
        }
        if !self.holding { return; }

        // baru muncul setelah benar-benar digeser
        if self.shown_at.is_none() {
            if (self.head.0 - self.start.0).hypot(self.head.1 - self.start.1) <= 14.0 * self.d { return; }
            self.shown_at = Some(now);
            self.target = (self.head.0 - self.start.0).atan2(self.start.1 - self.head.1).to_degrees();
            (self.heading, self.anchor, self.moved_at) = (self.target, self.head, now);
            self.trail.push_back(Node { p: self.start, t: now, s: 0.0 });
        }
        self.steer(dt * 1000.0);
        self.extend();
    }

    /// Arahkan burung ke arah geseran; diam sebentar = kembali tegak.
    fn steer(&mut self, dt_ms: f32) {
        let (dx, dy) = (self.head.0 - self.anchor.0, self.head.1 - self.anchor.1);
        if dx.hypot(dy) > 10.0 * self.d {
            self.target = dx.atan2(-dy).to_degrees();
            (self.anchor, self.moved_at) = (self.head, self.now);
        } else if self.now - self.moved_at > 350.0 {
            self.target = 0.0;
        }
        let diff = ((self.target - self.heading) % 360.0 + 540.0) % 360.0 - 180.0; // putaran terpendek
        self.heading = (self.heading + diff * (dt_ms / 110.0).clamp(0.0, 1.0)) % 360.0;
    }

    /// Tambah jejak sampai kursor, dengan titik berjarak rata, dan cipratan tinta.
    fn extend(&mut self) {
        let (from, mut s) = self.trail.back().map_or((self.head, 0.0), |n| (n.p, n.s));
        let (dx, dy) = (self.head.0 - from.0, self.head.1 - from.1);
        let len = dx.hypot(dy);
        let gap = 7.0 * self.d;
        if len < gap { return; }
        let steps = ((len / gap) as usize).min(120);
        let (nx, ny) = (-dy / len, dx / len);
        for i in 1..=steps {
            let k = i as f32 / steps as f32;
            let p = (from.0 + dx * k, from.1 + dy * k);
            s += len / steps as f32;
            self.trail.push_back(Node { p, t: self.now, s });
            let r = &mut self.rng;
            if r.f() < 0.22 && self.drops.len() < 160 {
                let gold = r.f() < 0.55;
                let side = r.r(-34.0, 34.0) * self.d;
                self.drops.push(Drop {
                    p: (p.0 + nx * side, p.1 + ny * side),
                    v: (nx * side * 0.9 + r.r(-12.0, 12.0) * self.d, ny * side * 0.9 + r.r(-12.0, 12.0) * self.d),
                    r: r.r(0.8, if gold { 2.2 } else { 4.0 }) * self.d,
                    born: self.now, life: r.r(450.0, 1000.0), gold,
                });
            }
        }
        while self.trail.len() > MAX_NODES { self.trail.pop_front(); }
    }

    /// Titik-titik yang membatasi area gambar.
    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let around = |p: P, r: f32| [(p.0 - r, p.1 - r), (p.0 + r, p.1 + r)];
        let d = self.d;
        let bird = self.shown_at.into_iter().flat_map(move |_| around(self.head, 200.0 * d));
        let trail = self.trail.iter().flat_map(move |n| around(n.p, 30.0 * d));
        let drops = self.drops.iter().flat_map(move |q| around(q.p, 60.0 * d));
        bird.chain(trail).chain(drops)
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        if self.shown_at.is_none() && self.trail.is_empty() && self.drops.is_empty() { return; }
        let fade = self.released_at.map_or(1.0, |t| (1.0 - (self.now - t) / FADE_MS).clamp(0.0, 1.0));
        let alpha = self.shown_at.map_or(0.0, |t| fade * ((self.now - t) / 140.0).clamp(0.0, 1.0));
        let head = (self.head.0 - ox, self.head.1 - oy);
        // kepakan: frame 1 sampai 6 berulang
        let frame = (self.now / FRAME_MS) as usize % FRAMES;
        let s = WINGSPAN * self.d / SPAN_SRC;

        // pendar emas lembut, cukup setengah resolusi
        if let Some(mut layer) = Pixmap::new(pm.width() / 2 + 1, pm.height() / 2 + 1) {
            self.draw_glow(&mut layer, ox, oy);
            if alpha > 0.0 {
                let pulse = 0.85 + 0.15 * (self.now / 160.0).sin();
                self.sprite(&mut layer, &self.gold[frame], (head.0 / 2.0, head.1 / 2.0), s / 2.0, 2.0, alpha * pulse);
            }
            upscale2(pm, &layer);
        }
        self.draw_ink(pm, ox, oy);
        self.draw_drops(pm, ox, oy);
        if alpha > 0.0 {
            // aura hitam: napas pelan di sekitar sayap, ditambah dua bayangan tertinggal
            for (back, a) in [(2usize, 0.14), (1, 0.28), (0, 0.95)] {
                let Some(n) = self.trail.len().checked_sub(1 + back * 5) else { continue };
                let at = if back == 0 { head } else { (self.trail[n].p.0 - ox, self.trail[n].p.1 - oy) };
                let f = (frame + FRAMES - back) % FRAMES;
                let breathe = 1.0 + 0.04 * (self.now / 120.0 + back as f32).sin();
                self.sprite(pm, &self.aura[f], at, s * breathe, 2.0, a * alpha);
            }
            self.sprite(pm, &self.bird[frame], head, s, 1.0, alpha);
        }
    }

    /// Gambar satu frame, berpusat di badan; `half` = 2 untuk gambar yang disimpan setengah ukuran.
    fn sprite(&self, pm: &mut Pixmap, src: &Pixmap, (x, y): P, s: f32, half: f32, alpha: f32) {
        debug_assert!(src.width() * half as u32 == FW && src.height() * half as u32 == FH);
        let ts = Transform::from_translate(x, y)
            .pre_concat(Transform::from_rotate(self.heading))
            .pre_scale(s, s)
            .pre_translate(-PIVOT.0, -PIVOT.1)
            .pre_scale(half, half);
        let paint = PixmapPaint { opacity: alpha.clamp(0.0, 1.0), quality: FilterQuality::Bilinear, ..Default::default() };
        pm.draw_pixmap(0, 0, src.as_ref(), &paint, ts, None);
    }

    /// Titik jejak (dihaluskan) beserta kesegarannya: 1 = baru, 0 = habis.
    fn path(&self, ox: f32, oy: f32) -> Vec<(P, f32, f32)> {
        let mut out: Vec<(P, f32, f32)> = self.trail.iter()
            .map(|n| ((n.p.0 - ox, n.p.1 - oy), (1.0 - (self.now - n.t) / TRAIL_MS).clamp(0.0, 1.0), n.s))
            .collect();
        for _ in 0..3 {
            for i in 1..out.len().saturating_sub(1) {
                let (a, b, c) = (out[i - 1].0, out[i].0, out[i + 1].0);
                out[i].0 = ((a.0 + 2.0 * b.0 + c.0) / 4.0, (a.1 + 2.0 * b.1 + c.1) / 4.0);
            }
        }
        out
    }

    fn draw_glow(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let pts = self.path(ox, oy);
        for chunk in chunks(&pts) {
            let q = chunk[chunk.len() / 2].1;
            for (width, a) in [(78.0, 0.07), (54.0, 0.12), (36.0, 0.18)] {
                let line = chunk.iter().map(|n| Some((n.0 .0 / 2.0, n.0 .1 / 2.0)));
                stroke(pm, line, width * (0.25 + 0.75 * q) * self.d / 2.0, GOLD, a * q.sqrt());
            }
        }
    }

    /// Sapuan kuas: badan tinta pekat, serat kering di tepi, dan beberapa serat emas.
    fn draw_ink(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let d = self.d;
        let pts = self.path(ox, oy);
        if pts.len() < 2 { return; }
        // normal tiap titik
        let normal: Vec<P> = (0..pts.len()).map(|i| {
            let (a, b) = (pts[i.saturating_sub(1)].0, pts[(i + 1).min(pts.len() - 1)].0);
            let (x, y) = (b.0 - a.0, b.1 - a.1);
            let l = x.hypot(y).max(0.001);
            (-y / l, x / l)
        }).collect();
        // (letak melintang, tebal, warna, seberapa cepat mengering)
        const STRANDS: [(f32, f32, [u8; 3], f32); 11] = [
            (0.0, 24.0, INK, 0.0), (-0.45, 13.0, INK, 0.1), (0.5, 11.0, INK, 0.15),
            (-0.9, 3.0, INK, 0.45), (0.95, 2.4, INK, 0.5), (-1.3, 1.4, INK, 0.65), (1.35, 1.2, INK, 0.7),
            (-0.62, 2.6, GOLD, 0.25), (0.28, 1.8, LIGHT_GOLD, 0.35), (0.76, 2.2, GOLD, 0.4), (-1.1, 1.0, LIGHT_GOLD, 0.55),
        ];
        for (k, &(across, width, color, dry)) in STRANDS.iter().enumerate() {
            let k_f = k as f32;
            let mut base = 0;
            for chunk in chunks(&pts) {
                let q = chunk[chunk.len() / 2].1;
                let line = chunk.iter().enumerate().map(|(i, &(p, q, s))| {
                    let s = s / d;
                    // makin tua makin banyak bagian serat yang putus
                    if grain(s * 1.7, k_f + 11.0) > 1.0 - dry * (1.6 - q) { return None; }
                    let off = (across * 21.0 * (0.3 + 0.7 * q) + grain(s, k_f) * (2.0 + 5.0 * (1.0 - q))) * d;
                    let n = normal[base + i];
                    Some((p.0 + n.0 * off, p.1 + n.1 * off))
                });
                let swell = 1.0 + 0.22 * grain(chunk[0].2 / d * 0.6, k_f);
                stroke(pm, line, width * (0.12 + 0.88 * q) * swell * d, color, (q * 1.8).min(1.0) * 0.93);
                base += chunk.len() - 1;
            }
        }
    }

    fn draw_drops(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        for q in &self.drops {
            let t = self.now - q.born;
            let life = (1.0 - t / q.life).clamp(0.0, 1.0);
            let ease = 1.0 - life * life;
            let c = (q.p.0 + q.v.0 * ease - ox, q.p.1 + q.v.1 * ease - oy);
            let dot = |pm: &mut Pixmap, r: f32, [red, g, b]: [u8; 3], a: f32| {
                if let Some(path) = PathBuilder::from_circle(c.0, c.1, r.max(0.4)) {
                    pm.fill_path(&path, &solid(red, g, b, a), FillRule::Winding, Transform::identity(), None);
                }
            };
            if q.gold {
                let twinkle = 0.7 + 0.3 * (t / 70.0 + q.born % TAU).sin();
                dot(pm, q.r * 3.0, GOLD, 0.22 * life * twinkle);
                dot(pm, q.r, LIGHT_GOLD, life * twinkle);
            } else {
                dot(pm, q.r * (0.5 + 0.5 * life), INK, 0.85 * life);
            }
        }
    }
}

/// Bagi jejak jadi potongan pendek (saling menyambung) agar tebal dan pudarnya bertahap.
fn chunks<T>(pts: &[T]) -> impl Iterator<Item = &[T]> {
    let size = (pts.len() / 14).max(4);
    (0..pts.len().saturating_sub(1)).step_by(size).map(move |a| &pts[a..(a + size + 1).min(pts.len())])
}
