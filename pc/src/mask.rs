//! Aeon Aha: port dari MaskTrail.kt. Tidak bergantung pada Windows.
use std::f32::consts::TAU;
use tiny_skia::*;

const SIDE: usize = 4;
const MESH_Y: usize = 4;
const THICK: f32 = 0.0715;
const LAYERS: usize = 5;
const BEND: f32 = 0.28;
const RIBBON_CHANCE: f32 = 0.45;
const RIBBON_POINTS: usize = 18;
const RIBBON_SEG: f32 = 10.0;

const CREASES: [[f32; 4]; 7] = [
    [-0.101, -0.327, 0.517, 0.982], [-0.018, -0.52, -0.006, 0.991], [0.067, -0.327, -0.528, 0.982],
    [-0.041, -0.358, 0.799, 0.982], [0.018, -0.355, -0.817, 0.991], [-0.026, -0.315, 0.825, 0.982],
    [0.0, -0.315, -0.838, 0.982],
];
const PNG: [&[u8]; 7] = [
    include_bytes!("../assets/mask_0.png"), include_bytes!("../assets/mask_1.png"),
    include_bytes!("../assets/mask_2.png"), include_bytes!("../assets/mask_3.png"),
    include_bytes!("../assets/mask_4.png"), include_bytes!("../assets/mask_5.png"),
    include_bytes!("../assets/mask_6.png"),
];

type P = (f32, f32);
pub struct Rng(pub u32);
impl Rng {
    pub fn f(&mut self) -> f32 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 17;
        self.0 ^= self.0 << 5;
        (self.0 >> 8) as f32 / 16_777_216.0
    }
    pub fn r(&mut self, a: f32, b: f32) -> f32 { a + self.f() * (b - a) }
    pub fn sign(&mut self) -> f32 { if self.f() < 0.5 { -1.0 } else { 1.0 } }
}

struct Tex { front: Pixmap, back: Pixmap, side: Pixmap }

fn tint(src: &Pixmap, c: [f32; 3], a: f32) -> Pixmap {
    let mut out = src.clone();
    for p in out.data_mut().chunks_exact_mut(4) {
        for i in 0..3 {
            p[i] = (p[i] as f32 * (1.0 - a) + c[i] * a * p[3] as f32 / 255.0) as u8;
        }
    }
    out
}

struct Mask { x: f32, y: f32, vx: f32, vy: f32, id: usize, w: f32, h: f32, rot0: f32, rot_v: f32, flip: f32, life: f32, age: f32 }
struct Confetti { x: f32, y: f32, vx: f32, vy: f32, w: f32, h: f32, red: bool, rot: f32, rot_v: f32, flip: f32, phase: f32, life: f32, age: f32 }
struct Ribbon { p: [P; RIBBON_POINTS], vx: f32, vy: f32, width: f32, phase: f32, life: f32, age: f32 }
struct Piece { c: P, v: P, rel: [P; 3], tex: [P; 3], ang: f32, om: f32, flip: f32, life: f32, age: f32, id: usize }

pub struct Masks {
    d: f32,
    rng: Rng,
    tex: Vec<Tex>,
    masks: Vec<Mask>,
    confetti: Vec<Confetti>,
    ribbons: Vec<Ribbon>,
    pieces: Vec<Piece>,
    last: P,
    acc: f32,
    gap: f32,
    next: usize,
}

fn crease_u(id: usize, v: f32) -> f32 {
    let k = CREASES[id];
    (k[0] + (k[2] - k[0]) * (v - k[1]) / (k[3] - k[1])).clamp(-0.9, 0.9)
}

fn flip_of(m: &Mask) -> f32 {
    let phi = m.flip * TAU * m.age / m.life;
    phi - 0.55 * phi.sin()
}

/// Titik (u, v) topeng terlipat, diputar th lalu diproyeksikan (relatif pusat topeng).
fn project(m: &Mask, th: f32, u: f32, v: f32, depth: f32) -> P {
    let (x0, y0) = (u * m.w / 2.0, v * m.h / 2.0);
    let z0 = m.w * 0.06 - (u - crease_u(m.id, v)).abs() * m.w / 2.0 * BEND - depth;
    let x = x0 * th.cos() + z0 * th.sin();
    let z1 = -x0 * th.sin() + z0 * th.cos();
    let tilt = 0.2 + 0.14 * (1.4 * m.age).sin();
    let y = y0 * tilt.cos() - z1 * tilt.sin();
    let z = y0 * tilt.sin() + z1 * tilt.cos();
    let persp = m.h * 3.4 / (m.h * 3.4 - z);
    (x * persp, y * persp)
}

fn rotate(p: P, a: f32) -> P { (p.0 * a.cos() - p.1 * a.sin(), p.0 * a.sin() + p.1 * a.cos()) }

/// Isi segitiga d dengan bagian tekstur s (pemetaan affine).
pub fn triangle(pm: &mut Pixmap, tex: &Pixmap, s: [P; 3], d: [P; 3], alpha: f32) {
    let sub = |a: P, b: P| (a.0 - b.0, a.1 - b.1);
    let (s1, s2, d1, d2) = (sub(s[1], s[0]), sub(s[2], s[0]), sub(d[1], d[0]), sub(d[2], d[0]));
    let det = s1.0 * s2.1 - s2.0 * s1.1;
    if det.abs() < 0.01 || (d1.0 * d2.1 - d2.0 * d1.1).abs() < 0.5 { return; }
    let a = (d1.0 * s2.1 - d2.0 * s1.1) / det;
    let c = (d2.0 * s1.0 - d1.0 * s2.0) / det;
    let b = (d1.1 * s2.1 - d2.1 * s1.1) / det;
    let e = (d2.1 * s1.0 - d1.1 * s2.0) / det;
    let ts = Transform::from_row(a, b, c, e, d[0].0 - a * s[0].0 - c * s[0].1, d[0].1 - b * s[0].0 - e * s[0].1);
    let mut pb = PathBuilder::new();
    pb.move_to(d[0].0, d[0].1);
    pb.line_to(d[1].0, d[1].1);
    pb.line_to(d[2].0, d[2].1);
    pb.close();
    let Some(path) = pb.finish() else { return };
    let mut paint = Paint::default();
    paint.anti_alias = false; // supaya tidak ada garis sambungan antar segitiga
    paint.shader = Pattern::new(tex.as_ref(), SpreadMode::Pad, FilterQuality::Bilinear, alpha, ts);
    pm.fill_path(&path, &paint, FillRule::Winding, Transform::identity(), None);
}

pub fn solid(r: u8, g: u8, b: u8, a: f32) -> Paint<'static> {
    let mut p = Paint::default();
    p.anti_alias = true;
    p.set_color_rgba8(r, g, b, (a.clamp(0.0, 1.0) * 255.0) as u8);
    p
}

impl Masks {
    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    pub fn new(d: f32, seed: u32) -> Self {
        let tex = PNG.iter().map(|b| {
            let front = Pixmap::decode_png(b).expect("png topeng rusak");
            let back = tint(&front, [0.0, 0.0, 0.0], 0.4);
            let side = tint(&front, [32.0, 8.0, 16.0], 0.5);
            Tex { front, back, side }
        }).collect();
        Masks {
            d, rng: Rng(seed | 1), tex, masks: vec![], confetti: vec![], ribbons: vec![], pieces: vec![],
            last: (0.0, 0.0), acc: 0.0, gap: 0.0, next: seed as usize % 7,
        }
    }

    pub fn clear(&mut self) {
        self.masks.clear();
        self.confetti.clear();
        self.ribbons.clear();
        self.pieces.clear();
    }

    /// Dipanggil selama tombol kiri ditahan; first = baru ditekan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        if !first { self.acc += (x - self.last.0).hypot(y - self.last.1); }
        self.last = (x, y);
        if first || self.acc >= self.gap {
            self.acc = 0.0;
            self.gap = self.rng.r(90.0, 130.0) * self.d;
            self.spawn(x, y);
        }
    }

    fn spawn(&mut self, x: f32, y: f32) {
        if self.masks.len() >= 9 { return; }
        let id = self.next % 7;
        self.next += 1;
        let d = self.d;
        let tex = &self.tex[id].front;
        let h = self.rng.r(46.0, 58.0) * d;
        let w = h * tex.width() as f32 / tex.height() as f32;
        let (ang, sp) = (self.rng.r(0.0, TAU), self.rng.r(4.0, 12.0) * d);
        let m = Mask {
            x, y, vx: ang.cos() * sp, vy: ang.sin() * sp, id, w, h,
            rot0: self.rng.r(-20.0, 20.0).to_radians(),
            rot_v: (self.rng.sign() * self.rng.r(6.0, 22.0)).to_radians(),
            flip: self.rng.sign(), life: self.rng.r(2.8, 3.1), age: 0.0,
        };
        self.masks.push(m);
        self.pop(x, y, w, 18);
    }

    fn pop(&mut self, x: f32, y: f32, width: f32, n: usize) {
        let (d, r) = (self.d, &mut self.rng);
        for i in 0..n {
            if self.confetti.len() >= 180 { return; }
            let (a, v) = (r.r(0.0, TAU), r.r(70.0, 200.0) * d);
            self.confetti.push(Confetti {
                x: x + r.r(-0.2, 0.2) * width, y, vx: a.cos() * v, vy: a.sin() * v - 70.0 * d,
                w: r.r(3.0, 5.5) * d, h: r.r(5.0, 9.0) * d, red: i % 2 == 0,
                rot: r.r(0.0, TAU), rot_v: r.sign() * r.r(2.0, 8.0),
                flip: r.r(7.0, 16.0), phase: r.r(0.0, TAU), life: r.r(0.9, 1.5), age: 0.0,
            });
        }
    }

    fn pop_ribbons(&mut self, x: f32, y: f32) {
        let (d, r) = (self.d, &mut self.rng);
        if r.f() >= RIBBON_CHANCE { return; }
        for _ in 0..1 + (r.f() * 3.0) as usize {
            if self.ribbons.len() >= 8 { return; }
            let (a, v) = (r.r(0.0, TAU), r.r(260.0, 480.0) * d);
            self.ribbons.push(Ribbon {
                p: [(x, y); RIBBON_POINTS], vx: a.cos() * v, vy: a.sin() * v - 180.0 * d,
                width: r.r(4.0, 6.5) * d, phase: r.r(0.0, TAU), life: r.r(1.6, 2.4), age: 0.0,
            });
        }
    }

    fn shatter(&mut self, m: &Mask) {
        let (cols, rows) = if self.pieces.len() > 500 { (5, 7) } else { (7, 9) };
        let th = flip_of(m);
        let rot = m.rot0 + m.rot_v * m.age;
        let (tw, th_px) = (self.tex[m.id].front.width() as f32, self.tex[m.id].front.height() as f32);
        let d = self.d;
        for j in 0..rows {
            for i in 0..cols {
                let at = |a: usize, b: usize| (a as f32 / cols as f32, b as f32 / rows as f32);
                let world = |f: P| rotate(project(m, th, f.0 * 2.0 - 1.0, f.1 * 2.0 - 1.0, 0.0), rot);
                let mid = world(((i as f32 + 0.5) / cols as f32, (j as f32 + 0.5) / rows as f32));
                let dist = mid.0.hypot(mid.1).max(0.001);
                let sp = self.rng.r(60.0, 250.0) * d;
                let v = (
                    mid.0 / dist * sp + self.rng.r(-30.0, 30.0) * d,
                    mid.1 / dist * sp - self.rng.r(40.0, 130.0) * d,
                );
                let (om, life, flip) = (self.rng.r(-7.0, 7.0), self.rng.r(1.0, 1.8), self.rng.r(6.0, 15.0));
                let q = [at(i, j), at(i + 1, j), at(i + 1, j + 1), at(i, j + 1)];
                for t in [[0, 1, 2], [0, 2, 3]] {
                    let f = [q[t[0]], q[t[1]], q[t[2]]];
                    let rel = f.map(|p| { let w = world(p); (w.0 - mid.0, w.1 - mid.1) });
                    self.pieces.push(Piece {
                        c: (m.x + mid.0, m.y + mid.1), v, rel, tex: f.map(|p| (p.0 * tw, p.1 * th_px)),
                        ang: 0.0, om, flip, life, age: 0.0, id: m.id,
                    });
                }
            }
        }
        self.pop(m.x, m.y, m.w, 10);
        self.pop_ribbons(m.x, m.y);
    }

    pub fn update(&mut self, dt: f32) {
        let d = self.d;
        let drag = (1.0 - 3.0 * dt).max(0.0);
        for p in &mut self.confetti {
            p.age += dt;
            p.vx *= drag;
            p.vy = p.vy * drag + 260.0 * d * dt;
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.rot += p.rot_v * dt;
        }
        self.confetti.retain(|p| p.age < p.life);

        for p in &mut self.pieces {
            p.age += dt;
            p.v = (p.v.0 * drag, p.v.1 * drag + 260.0 * d * dt);
            p.c = (p.c.0 + p.v.0 * dt, p.c.1 + p.v.1 * dt);
            p.ang += p.om * dt;
        }
        self.pieces.retain(|p| p.age < p.life);

        let rdrag = (1.0 - 2.2 * dt).max(0.0);
        let seg = RIBBON_SEG * d;
        for r in &mut self.ribbons {
            r.age += dt;
            r.vx *= rdrag;
            r.vy = r.vy * rdrag + 300.0 * d * dt;
            r.p[0] = (r.p[0].0 + r.vx * dt, r.p[0].1 + r.vy * dt);
            for k in 1..RIBBON_POINTS {
                r.p[k].1 += 40.0 * d * dt;
                let (a, b) = (r.p[k - 1], r.p[k]);
                let len = (b.0 - a.0).hypot(b.1 - a.1);
                if len > seg {
                    r.p[k] = (a.0 + (b.0 - a.0) / len * seg, a.1 + (b.1 - a.1) / len * seg);
                }
            }
        }
        self.ribbons.retain(|r| r.age < r.life);

        for m in &mut self.masks {
            m.age += dt;
            m.x += m.vx * dt;
            m.y += m.vy * dt;
        }
        let mut i = 0;
        while i < self.masks.len() {
            if self.masks[i].age >= self.masks[i].life {
                let m = self.masks.remove(i);
                self.shatter(&m);
            } else {
                i += 1;
            }
        }
    }

    pub fn bounds(&self) -> Option<(i32, i32, u32, u32)> {
        let points = self.masks.iter().map(|m| (m.x, m.y))
            .chain(self.confetti.iter().map(|p| (p.x, p.y)))
            .chain(self.pieces.iter().map(|p| p.c))
            .chain(self.ribbons.iter().flat_map(|r| r.p.iter().copied()));
        let mut b: Option<(f32, f32, f32, f32)> = None;
        for (x, y) in points {
            let (l, t, r, bt) = b.unwrap_or((x, y, x, y));
            b = Some((l.min(x), t.min(y), r.max(x), bt.max(y)));
        }
        let pad = 70.0 * self.d;
        b.map(|(l, t, r, bt)| {
            let (l, t) = ((l - pad).floor(), (t - pad).floor());
            (l as i32, t as i32, (r + pad - l).min(8000.0) as u32, (bt + pad - t).min(8000.0) as u32)
        })
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let id = Transform::identity();
        for p in &self.confetti {
            let a = (1.0 - p.age / p.life) / 0.35;
            let flip = 0.2 + 0.8 * (p.age * p.flip + p.phase).sin().abs();
            let Some(rect) = Rect::from_xywh(-p.w / 2.0, -p.h / 2.0, p.w, p.h) else { continue };
            let paint = if p.red { solid(224, 32, 44, a) } else { solid(255, 255, 255, a) };
            let ts = Transform::from_scale(flip, 1.0)
                .post_concat(Transform::from_rotate(p.rot.to_degrees()))
                .post_translate(p.x - ox, p.y - oy);
            pm.fill_rect(rect, &paint, ts, None);
        }

        for r in &self.ribbons {
            let a = (1.0 - r.age / r.life) / 0.35;
            let mut prev = (r.p[0].0 - ox, r.p[0].1 - oy);
            for k in 1..RIBBON_POINTS {
                let (dx, dy) = (r.p[k].0 - r.p[k - 1].0, r.p[k].1 - r.p[k - 1].1);
                let len = dx.hypot(dy).max(0.001);
                let wave = (k as f32 * 0.9 - r.age * 11.0 + r.phase).sin() * 5.0 * self.d;
                let next = (r.p[k].0 - dy / len * wave - ox, r.p[k].1 + dx / len * wave - oy);
                let twist = (k as f32 * 0.55 - r.age * 7.0 + r.phase).cos();
                let paint = if twist > 0.0 { solid(224, 32, 44, a) } else { solid(156, 15, 26, a) };
                let stroke = Stroke { width: r.width * (0.35 + 0.65 * twist.abs()), line_cap: LineCap::Round, ..Default::default() };
                let mut pb = PathBuilder::new();
                pb.move_to(prev.0, prev.1);
                pb.line_to(next.0, next.1);
                if let Some(path) = pb.finish() {
                    pm.stroke_path(&path, &paint, &stroke, id, None);
                }
                prev = next;
            }
        }

        for m in &self.masks {
            let t = (m.age / 0.35).clamp(0.0, 1.0);
            let back = 1.70158;
            let sc = 1.0 + (back + 1.0) * (t - 1.0).powi(3) + back * (t - 1.0).powi(2);
            let alpha = (t * 1.4).min(1.0);
            if alpha <= 0.01 { continue; }
            let th = flip_of(m);
            let rot = m.rot0 + m.rot_v * m.age;
            let front = th.cos() > 0.0;
            let tex = &self.tex[m.id];
            let (tw, tht) = (tex.front.width() as f32, tex.front.height() as f32);
            for n in 0..=LAYERS {
                let depth = m.h * THICK * (if front { LAYERS - n } else { n }) as f32 / LAYERS as f32;
                let img = if n < LAYERS { &tex.side } else if front { &tex.front } else { &tex.back };
                let vert = |i: usize, j: usize| -> (P, P) {
                    let v = j as f32 * 2.0 / MESH_Y as f32 - 1.0;
                    let cu = crease_u(m.id, v);
                    let u = if i <= SIDE {
                        -1.0 + (cu + 1.0) * i as f32 / SIDE as f32
                    } else {
                        cu + (1.0 - cu) * (i - SIDE) as f32 / SIDE as f32
                    };
                    let q = project(m, th, u, v, depth);
                    let q = rotate((q.0 * sc, q.1 * sc), rot);
                    (((u + 1.0) / 2.0 * tw, (v + 1.0) / 2.0 * tht), (m.x + q.0 - ox, m.y + q.1 - oy))
                };
                for k in 0..2 * SIDE {
                    let i = if th.sin() < 0.0 { 2 * SIDE - 1 - k } else { k };
                    for j in 0..MESH_Y {
                        let (a, b, c, d) = (vert(i, j), vert(i + 1, j), vert(i + 1, j + 1), vert(i, j + 1));
                        triangle(pm, img, [a.0, b.0, c.0], [a.1, b.1, c.1], alpha);
                        triangle(pm, img, [a.0, c.0, d.0], [a.1, c.1, d.1], alpha);
                    }
                }
            }
        }

        for p in &self.pieces {
            let s = ((1.0 - p.age / p.life) / 0.35).clamp(0.0, 1.0);
            let flip = (p.age * p.flip).cos();
            let dst = p.rel.map(|r| {
                let q = rotate((r.0 * flip * s, r.1 * s), p.ang);
                (p.c.0 + q.0 - ox, p.c.1 + q.1 - oy)
            });
            triangle(pm, &self.tex[p.id].front, p.tex, dst, 1.0);
        }
    }
}
