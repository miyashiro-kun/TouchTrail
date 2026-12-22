//! Daftar trail dan tiga trail orisinal: Naga Giok, Lubang Hitam, Kaca Retak.
use crate::{mask::Rng, ygo_aura::{paint, poly}};
use std::f32::consts::TAU;
use tiny_skia::*;

pub const YUGIOH: usize = 1;
pub const RASENGAN: usize = 2;
pub const SPECTRUM: usize = 6;
const DRAGON: usize = 3;
const HOLE: usize = 4;
const CRACK: usize = 5;

/// Nama dan warna aksen.
pub const LIST: [(&str, [u8; 3]); 7] = [
    ("Aeon Aha", [224, 32, 44]),
    ("Yu-Gi-Oh!", [201, 166, 107]),
    ("Rasengan", [95, 180, 255]),
    ("Naga Giok", [60, 210, 140]),
    ("Lubang Hitam", [170, 100, 255]),
    ("Kaca Retak", [210, 235, 255]),
    ("Circular Audio Spectrum", [0, 230, 200]),
];

type P = (f32, f32);
const SEGMENTS: usize = 34;

struct Orbit { r: f32, a: f32, speed: f32, size: f32 }
struct Crack { c: P, lines: Vec<Vec<P>>, age: f32 }
struct Shard { p: [P; 3], c: P, v: P, ang: f32, om: f32, age: f32 }
struct Burst { c: P, age: f32 }

pub struct Fx {
    d: f32, rng: Rng, time: f32, pressed: bool, last: P, acc: f32,
    target: P, body: Vec<P>, dragon_fade: f32,
    hole: Option<P>, grow: f32, orbits: Vec<Orbit>, bursts: Vec<Burst>,
    cracks: Vec<Crack>, shards: Vec<Shard>,
}

fn disc(pm: &mut Pixmap, c: P, r: f32, p: &Paint) {
    if let Some(path) = PathBuilder::from_circle(c.0, c.1, r.max(0.5)) {
        pm.fill_path(&path, p, FillRule::Winding, Transform::identity(), None);
    }
}

fn polyline(pm: &mut Pixmap, pts: &[P], width: f32, p: &Paint) {
    let mut pb = PathBuilder::new();
    for (i, q) in pts.iter().enumerate() {
        if i == 0 { pb.move_to(q.0, q.1) } else { pb.line_to(q.0, q.1) }
    }
    if let Some(path) = pb.finish() {
        let s = Stroke { width: width.max(0.3), line_cap: LineCap::Round, line_join: LineJoin::Round, ..Default::default() };
        pm.stroke_path(&path, p, &s, Transform::identity(), None);
    }
}

fn triangle(pm: &mut Pixmap, pts: [P; 3], p: &Paint) {
    if let Some(path) = poly(&pts) {
        pm.fill_path(&path, p, FillRule::Winding, Transform::identity(), None);
    }
}

impl Fx {
    pub fn new(d: f32, seed: u32) -> Self {
        Fx {
            d, rng: Rng(seed | 1), time: 0.0, pressed: false, last: (0.0, 0.0), acc: 0.0,
            target: (0.0, 0.0), body: vec![], dragon_fade: 0.0,
            hole: None, grow: 0.0, orbits: vec![], bursts: vec![], cracks: vec![], shards: vec![],
        }
    }

    pub fn clear(&mut self) {
        self.body.clear();
        self.hole = None;
        self.orbits.clear();
        self.bursts.clear();
        self.cracks.clear();
        self.shards.clear();
    }

    pub fn drag(&mut self, kind: usize, x: f32, y: f32, first: bool) {
        let moved = if first { 0.0 } else { (x - self.last.0).hypot(y - self.last.1) };
        self.last = (x, y);
        self.pressed = true;
        match kind {
            DRAGON => {
                self.target = (x, y);
                if first || self.body.is_empty() { self.body = vec![(x, y); SEGMENTS]; }
                self.dragon_fade = 1.0;
            }
            HOLE => {
                if first { self.grow = 0.0; }
                self.hole = Some((x, y));
            }
            CRACK => {
                self.acc += moved;
                if first || self.acc > 90.0 * self.d {
                    self.acc = 0.0;
                    self.crack((x, y));
                }
            }
            _ => {}
        }
    }

    fn crack(&mut self, c: P) {
        if self.cracks.len() >= 12 { return; }
        let (d, r) = (self.d, &mut self.rng);
        let spokes = 9;
        let turn = r.r(0.0, TAU);
        let mut lines: Vec<Vec<P>> = (0..spokes).map(|i| {
            let mut a = turn + i as f32 * TAU / spokes as f32 + r.r(-0.25, 0.25);
            let mut p = c;
            let mut line = vec![p];
            for _ in 0..4 {
                a += r.r(-0.3, 0.3);
                let step = r.r(9.0, 24.0) * d;
                p = (p.0 + a.cos() * step, p.1 + a.sin() * step);
                line.push(p);
            }
            line
        }).collect();
        // cincin jaring yang menghubungkan jari-jari
        for ring in [1, 2] {
            for i in 0..spokes {
                if r.f() < 0.8 { lines.push(vec![lines[i][ring], lines[(i + 1) % spokes][ring]]); }
            }
        }
        self.cracks.push(Crack { c, lines, age: 0.0 });
    }

    pub fn update(&mut self, dt: f32) {
        self.time += dt;
        let held = std::mem::take(&mut self.pressed);
        let d = self.d;

        // naga: kepala mengejar kursor, badan mengikuti sambil meliuk
        if !self.body.is_empty() {
            if !held { self.dragon_fade -= dt * 1.4; }
            let head = self.body[0];
            let k = (dt * 14.0).min(1.0);
            let next = if held {
                (head.0 + (self.target.0 - head.0) * k, head.1 + (self.target.1 - head.1) * k)
            } else {
                (head.0 + (self.time * 9.0).sin() * 120.0 * d * dt, head.1 - 420.0 * d * dt) // terbang pergi
            };
            self.body[0] = next;
            for i in 1..self.body.len() {
                let (a, b) = (self.body[i - 1], self.body[i]);
                let (x, y) = (b.0 - a.0, b.1 - a.1);
                let len = x.hypot(y).max(0.001);
                let gap = len.min(7.0 * d);
                let wave = (self.time * 8.0 - i as f32 * 0.5).sin() * 14.0 * d * dt;
                self.body[i] = (a.0 + x / len * gap - y / len * wave, a.1 + y / len * gap + x / len * wave);
            }
            if self.dragon_fade <= 0.0 { self.body.clear(); }
        }

        // lubang hitam: debu tersedot, lalu meledak saat dilepas
        if let Some(c) = self.hole {
            if held {
                self.grow = (self.grow + dt * 0.6).min(1.0);
                for _ in 0..2 {
                    if self.orbits.len() < 140 {
                        let r = &mut self.rng;
                        self.orbits.push(Orbit { r: r.r(60.0, 120.0) * d, a: r.r(0.0, TAU), speed: r.r(1.5, 3.0), size: r.r(1.0, 2.8) * d });
                    }
                }
            } else {
                self.bursts.push(Burst { c, age: 0.0 });
                self.hole = None;
                self.orbits.clear();
            }
        }
        for o in &mut self.orbits {
            let near = (60.0 * d / o.r.max(8.0 * d)).min(4.0);
            o.a += o.speed * (0.6 + near) * dt;
            o.r -= 45.0 * d * (0.4 + near) * dt;
        }
        self.orbits.retain(|o| o.r > 14.0 * d);
        for b in &mut self.bursts { b.age += dt; }
        self.bursts.retain(|b| b.age < 0.5);

        // retakan bertahan sebentar lalu rontok jadi serpihan
        for c in &mut self.cracks { c.age += dt; }
        let (old, keep): (Vec<Crack>, Vec<Crack>) = std::mem::take(&mut self.cracks).into_iter().partition(|c| c.age > 1.4);
        self.cracks = keep;
        for crack in old {
            for i in 0..9 {
                if self.shards.len() >= 180 { break; }
                let (a, b) = (&crack.lines[i], &crack.lines[(i + 1) % 9]);
                for (p, q, s) in [(crack.c, a[2], b[2]), (a[2], a[4], b[2])] {
                    let m = ((p.0 + q.0 + s.0) / 3.0, (p.1 + q.1 + s.1) / 3.0);
                    let r = &mut self.rng;
                    self.shards.push(Shard {
                        p: [p, q, s].map(|v| (v.0 - m.0, v.1 - m.1)), c: m,
                        v: (r.r(-60.0, 60.0) * d, r.r(-80.0, 20.0) * d), ang: 0.0, om: r.r(-6.0, 6.0), age: 0.0,
                    });
                }
            }
        }
        for s in &mut self.shards {
            s.age += dt;
            s.v.1 += 620.0 * d * dt;
            s.c = (s.c.0 + s.v.0 * dt, s.c.1 + s.v.1 * dt);
            s.ang += s.om * dt;
        }
        self.shards.retain(|s| s.age < 0.9);
    }

    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let around = |c: P, r: f32| [(c.0 - r, c.1 - r), (c.0 + r, c.1 + r)];
        let d = self.d;
        self.body.iter().copied()
            .chain(self.hole.into_iter().flat_map(move |c| around(c, 70.0 * d)))
            .chain(self.bursts.iter().flat_map(move |b| around(b.c, 130.0 * d)))
            .chain(self.cracks.iter().flat_map(|c| c.lines.iter().flatten().copied()))
            .chain(self.shards.iter().map(|s| s.c))
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let o = |p: P| (p.0 - ox, p.1 - oy);
        self.draw_cracks(pm, &o);
        self.draw_hole(pm, &o);
        self.draw_dragon(pm, &o);
    }

    fn draw_cracks(&self, pm: &mut Pixmap, o: &dyn Fn(P) -> P) {
        let d = self.d;
        for c in &self.cracks {
            let grow = (c.age / 0.12).min(1.0);
            for line in &c.lines {
                let center = o(c.c);
                let pts: Vec<P> = line.iter().map(|&p| {
                    let q = o(p);
                    (center.0 + (q.0 - center.0) * grow, center.1 + (q.1 - center.1) * grow)
                }).collect();
                let shadow: Vec<P> = pts.iter().map(|p| (p.0 + 1.5 * d, p.1 + 1.5 * d)).collect();
                polyline(pm, &shadow, 1.6 * d, &paint(0x102030, 0.55));
                polyline(pm, &pts, 1.3 * d, &paint(0xF0FAFF, 0.95));
            }
            disc(pm, o(c.c), 5.0 * d, &paint(0xFFFFFF, 0.7));
        }
        for s in &self.shards {
            let (sin, cos) = s.ang.sin_cos();
            let c = o(s.c);
            let pts = s.p.map(|p| (c.0 + p.0 * cos - p.1 * sin, c.1 + p.0 * sin + p.1 * cos));
            let a = (1.0 - s.age / 0.9).clamp(0.0, 1.0);
            triangle(pm, pts, &paint(0xCDEBFF, 0.3 * a));
            polyline(pm, &[pts[0], pts[1], pts[2], pts[0]], d, &paint(0xFFFFFF, a));
        }
    }

    fn draw_hole(&self, pm: &mut Pixmap, o: &dyn Fn(P) -> P) {
        let d = self.d;
        if let Some(c) = self.hole {
            let c = o(c);
            let size = (0.35 + 0.65 * self.grow) * d;
            for i in (1..=5).rev() {
                disc(pm, c, (16.0 + i as f32 * 8.0) * size, &paint(0x6A2CC8, 0.09));
            }
            for p in &self.orbits {
                let at = |a: f32| (c.0 + a.cos() * p.r, c.1 + a.sin() * p.r * 0.55);
                let hot = if p.r < 45.0 * d { 0xFFD9A0 } else { 0xB784FF };
                polyline(pm, &[at(p.a - 0.35), at(p.a - 0.17), at(p.a)], p.size, &paint(hot, 0.85));
            }
            disc(pm, c, 21.0 * size, &paint(0xFF9A3C, 0.9));
            disc(pm, c, 19.0 * size, &paint(0xFFF0D0, 1.0));
            disc(pm, c, 17.0 * size, &paint(0x000000, 1.0));
            // cakram akresi yang melintas di depan inti
            let front: Vec<P> = (0..=16).map(|i| {
                let a = i as f32 / 16.0 * TAU / 2.0;
                (c.0 + a.cos() * 36.0 * size, c.1 + a.sin() * 9.0 * size)
            }).collect();
            polyline(pm, &front, 6.0 * size, &paint(0xFF9A3C, 0.6));
            polyline(pm, &front, 2.0 * size, &paint(0xFFF0D0, 0.95));
        }
        for b in &self.bursts {
            let k = b.age / 0.5;
            let c = o(b.c);
            disc(pm, c, 30.0 * d * (1.0 - k), &paint(0xFFFFFF, 1.0 - k));
            let ring: Vec<P> = (0..=40).map(|i| {
                let a = i as f32 / 40.0 * TAU;
                (c.0 + a.cos() * 120.0 * d * k.sqrt(), c.1 + a.sin() * 120.0 * d * k.sqrt())
            }).collect();
            polyline(pm, &ring, 12.0 * d * (1.0 - k), &paint(0xB784FF, 1.0 - k));
        }
    }

    fn draw_dragon(&self, pm: &mut Pixmap, o: &dyn Fn(P) -> P) {
        let n = self.body.len();
        if n < 2 { return; }
        let (d, a) = (self.d, self.dragon_fade.clamp(0.0, 1.0));
        let pts: Vec<P> = self.body.iter().map(|&p| o(p)).collect();
        // arah ke depan dan normal pada ruas i
        let axes = |i: usize| {
            let (p, q) = (pts[i.saturating_sub(1)], pts[(i + 1).min(n - 1)]);
            let (x, y) = (p.0 - q.0, p.1 - q.1);
            let l = x.hypot(y);
            let f = if l < 0.5 { (0.0, -1.0) } else { (x / l, y / l) };
            (f, (-f.1, f.0))
        };
        let at = |i: usize, fwd: f32, side: f32| {
            let (f, s) = axes(i);
            (pts[i].0 + (f.0 * fwd + s.0 * side) * d, pts[i].1 + (f.1 * fwd + s.1 * side) * d)
        };
        for i in (1..n).rev() {
            let w = 13.0 * (1.0 - i as f32 / n as f32) + 2.0;
            if i % 3 == 0 {
                triangle(pm, [at(i, 6.0, w * 0.5), at(i, -5.0, w + 8.0), at(i, -5.0, w * 0.5)], &paint(0xF2C14E, a));
            }
            if i == 9 || i == 22 {
                for side in [-1.0, 1.0] {
                    polyline(pm, &[pts[i], at(i, -4.0, side * (w + 9.0)), at(i, 5.0, side * (w + 15.0))], 4.0 * d, &paint(0x1E9E6A, a));
                }
            }
            disc(pm, pts[i], w * d, &paint(0x14684A, a));
            disc(pm, pts[i], w * 0.78 * d, &paint(if i % 2 == 0 { 0x2FC98A } else { 0x27B57C }, a));
            disc(pm, pts[i], w * 0.3 * d, &paint(0xBFF5D0, 0.8 * a));
        }
        for side in [-1.0, 1.0] {
            // tanduk, kumis, mata
            polyline(pm, &[at(0, 0.0, side * 8.0), at(0, -12.0, side * 17.0), at(0, -27.0, side * 18.0)], 4.0 * d, &paint(0xF2C14E, a));
            let wag = (self.time * 7.0 + side).sin() * 6.0;
            polyline(pm, &[at(0, 17.0, side * 6.0), at(0, 14.0, side * 24.0 + wag), at(0, -10.0, side * 30.0 - wag)], 1.6 * d, &paint(0xFFF2C0, a));
        }
        triangle(pm, [at(0, 26.0, 0.0), at(0, -10.0, 17.0), at(0, -10.0, -17.0)], &paint(0x2FC98A, a));
        disc(pm, pts[0], 14.0 * d, &paint(0x2FC98A, a));
        disc(pm, at(0, 22.0, 0.0), 6.0 * d, &paint(0x45DDA0, a));
        for side in [-1.0, 1.0] {
            disc(pm, at(0, 5.0, side * 8.0), 4.5 * d, &paint(0xFFE066, a));
            disc(pm, at(0, 6.0, side * 8.0), 2.0 * d, &paint(0x200800, a));
        }
    }
}
