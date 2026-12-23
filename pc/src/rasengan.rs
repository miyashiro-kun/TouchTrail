//! Rasengan (port RasenganTrail dari Trails.kt).
use crate::{mask::Rng, ygo_aura::{color, paint, poly}};
use std::f32::consts::{PI, TAU};
use tiny_skia::*;

type P = (f32, f32);
const WIN: f32 = 0.56;          // umur jejak pita (detik)
const FADE: f32 = 0.45;
const INNER_SPIN: f32 = 5.0;
const CHARGE_AT: f32 = 2.0;     // angin mulai tersedot
const MORPH_AT: f32 = 4.2;      // muncul shuriken
const ENT_PRE: f32 = 0.35;
const ENT_GROW: f32 = 0.85;
const WHITE: u32 = 0xFFFFFF;

struct Node { x: f32, y: f32, age: f32, start: bool }
struct Spark { x: f32, y: f32, vx: f32, vy: f32, life: f32, age: f32, r: f32, white: bool }
struct Streak { lat: f32, kappa: f32, span: f32, speed: f32, off: f32, tone: usize, w: f32, roll: f32, pitch: f32 }
struct Wind { phi: f32, u: f32, rate: f32, w: f32, len: f32 }
struct Enter { phi: f32, delay: f32, w: f32, len: f32 }

pub struct Rasengan {
    d: f32, rad: f32, rng: Rng,
    nodes: Vec<Node>, sparks: Vec<Spark>, streaks: Vec<Streak>, winds: Vec<Wind>, enter: Vec<Enter>,
    arcs: [[f32; 4]; 7], // jari-jari, sudut, kecepatan, bentang
    pressed: bool, fresh: bool, idle: f32,
    target: P, head: P, dir: P, spd: f32, acc: f32,
    clock: f32, born: f32, hold: f32, charge: f32, morph: f32, spin_sh: f32, spin_phase: f32, ball_k: f32, ball_a: f32,
    star_body: Option<Path>, star_full: Option<Path>,
}

fn line(pm: &mut Pixmap, a: P, b: P, width: f32, p: &Paint) {
    let mut pb = PathBuilder::new();
    pb.move_to(a.0, a.1);
    pb.line_to(b.0, b.1);
    if let Some(path) = pb.finish() {
        let s = Stroke { width, line_cap: LineCap::Round, ..Default::default() };
        pm.stroke_path(&path, p, &s, Transform::identity(), None);
    }
}

fn ring(pm: &mut Pixmap, c: P, r: f32, width: f32, p: &Paint) {
    if let Some(path) = PathBuilder::from_circle(c.0, c.1, r.max(0.5)) {
        let s = Stroke { width, ..Default::default() };
        pm.stroke_path(&path, p, &s, Transform::identity(), None);
    }
}

/// Lingkaran bergradasi radial; stops = (posisi, warna, alpha).
fn radial(pm: &mut Pixmap, c: P, r: f32, k: f32, stops: &[(f32, u32, f32)]) {
    let r = r.max(0.5);
    let center = Point::from_xy(c.0, c.1);
    let stops = stops.iter().map(|s| GradientStop::new(s.0, color(s.1, s.2 * k))).collect();
    let Some(shader) = RadialGradient::new(center, center, r, stops, SpreadMode::Pad, Transform::identity()) else { return };
    if let Some(path) = PathBuilder::from_circle(c.0, c.1, r) {
        pm.fill_path(&path, &Paint { shader, ..Default::default() }, FillRule::Winding, Transform::identity(), None);
    }
}

fn halo(pm: &mut Pixmap, c: P, r: f32, k: f32) {
    radial(pm, c, r, k, &[(0.0, 0x9FD8F5, 0.38), (0.4, 0x9FD8F5, 0.38), (0.48, 0xA8DDF8, 0.44),
        (0.64, 0x7FC0F0, 0.19), (0.84, 0x6BB0EC, 0.07), (1.0, 0x6BB0EC, 0.0)]);
}

fn core(pm: &mut Pixmap, c: P, r: f32, k: f32) {
    radial(pm, c, r, k, &[(0.0, WHITE, 1.0), (0.35, 0xE8F8FF, 0.69), (1.0, 0xBFE6FF, 0.0)]);
}

fn mix(a: u32, b: u32, t: f32) -> u32 {
    let ch = |s: u32| {
        let (x, y) = (((a >> s) & 255) as f32, ((b >> s) & 255) as f32);
        ((x + (y - x) * t) as u32) << s
    };
    ch(16) | ch(8) | ch(0)
}

/// Pita dari titik (posisi, lebar, alpha, warna 0..1): selubung transparan lalu inti.
fn strip(pm: &mut Pixmap, pts: &[(P, f32, f32, f32)], al: f32) {
    let n = pts.len();
    let normals: Vec<P> = (0..n).map(|j| {
        let (a, b) = (pts[j.saturating_sub(1)].0, pts[(j + 1).min(n - 1)].0);
        let (x, y) = (b.0 - a.0, b.1 - a.1);
        let l = x.hypot(y).max(0.001);
        (-y / l, x / l)
    }).collect();
    for (f, la, from, to) in [(1.9, 0.22, 0x3D9BFF, 0x8FD0FF), (0.6, 0.75, 0x9FDBFF, WHITE)] {
        for j in 0..n.saturating_sub(1) {
            let (a, b) = (pts[j], pts[j + 1]);
            let am = (a.2 + b.2) * 0.5 * al * la;
            if am <= 0.01 { continue; }
            let side = |q: (P, f32, f32, f32), m: P, s: f32| ((q.0).0 + m.0 * q.1 * f * s, (q.0).1 + m.1 * q.1 * f * s);
            let quad = [side(a, normals[j], 1.0), side(b, normals[j + 1], 1.0), side(b, normals[j + 1], -1.0), side(a, normals[j], -1.0)];
            if let Some(path) = poly(&quad) {
                pm.fill_path(&path, &paint(mix(from, to, (a.3 + b.3) * 0.5), am), FillRule::Winding, Transform::identity(), None);
            }
        }
    }
}

/// Goresan angin yang menyusur spiral dari jauh ke pusat.
fn spiral(pm: &mut Pixmap, c: P, phi: f32, rh: f32, lc: f32, r_max: f32, width: f32, al: f32) {
    let pts: Vec<_> = (0..9).map(|j| {
        let t = j as f32 / 8.0;
        let r = rh + lc * t;
        let th = phi + 0.7 * (r_max / r).ln();
        let w = width * (1.0 - t).powf(0.8) * (0.25 + t * 5.0).min(1.0);
        ((c.0 + th.cos() * r, c.1 + th.sin() * r), w, 1.0 - t * 0.8, 1.0 - t)
    }).collect();
    strip(pm, &pts, al);
}

/// Bintang shuriken: 4 ujung runcing dengan tepi cekung, berpusat di (0, 0).
fn star(rad: f32, hole: bool) -> Option<Path> {
    let (tip, valley) = (rad * 2.75, rad * 1.42);
    let at = |r: f32, a: f32| (r * a.cos(), r * a.sin());
    let mut pb = PathBuilder::new();
    pb.move_to(tip, 0.0);
    for k in 0..4 {
        let ta = k as f32 * PI / 2.0;
        let (a, v, b) = (at(tip, ta), at(valley, ta + PI / 4.0 + 0.12), at(tip, ta + PI / 2.0));
        for (from, to, bend) in [(a, v, 0.16), (v, b, 0.34)] {
            let m = ((from.0 + to.0) / 2.0, (from.1 + to.1) / 2.0);
            let ml = m.0.hypot(m.1).max(0.001);
            let len = (to.0 - from.0).hypot(to.1 - from.1);
            pb.quad_to(m.0 - m.0 / ml * bend * len, m.1 - m.1 / ml * bend * len, to.0, to.1);
        }
    }
    pb.close();
    if hole { pb.push_circle(0.0, 0.0, rad * 1.13); }
    pb.finish()
}

impl Rasengan {
    pub fn set_scale(&mut self, d: f32) {
        self.d = d;
        self.rad = 21.0 * d;
        (self.star_body, self.star_full) = (star(self.rad, true), star(self.rad, false));
    }

    pub fn new(d: f32, seed: u32) -> Self {
        let mut r = Rng(seed | 1);
        let rad = 21.0 * d;
        let streaks = (0..32).map(|i| {
            let lat = r.r(-0.85, 0.85);
            let dir = r.sign();
            // sebagian berputar melingkar searah/berlawanan jarum jam
            let pitch = if i % 3 == 0 { if lat >= 0.0 { r.r(1.05, 1.4) } else { -r.r(1.05, 1.4) } } else { r.r(-0.3, 0.3) };
            Streak {
                lat, kappa: r.sign() * r.r(0.12, 0.52), span: r.r(0.9, 2.0), speed: dir * r.r(1.8, 5.0) * INNER_SPIN,
                off: r.r(0.0, TAU), tone: if i % 5 == 0 { 2 } else { i % 2 }, w: r.r(1.0, 2.3), roll: r.r(0.0, PI), pitch,
            }
        }).collect();
        let winds = (0..24).map(|_| Wind { phi: r.r(0.0, TAU), u: r.f(), rate: r.r(0.65, 1.15), w: r.r(2.0, 3.6), len: r.r(2.2, 4.0) }).collect();
        let enter = (0..22).map(|_| Enter { phi: r.r(0.0, TAU), delay: r.r(0.0, 0.45), w: r.r(1.6, 3.2), len: r.r(2.0, 4.0) }).collect();
        let arcs = std::array::from_fn(|_| [r.r(3.2, 4.5), r.r(0.0, TAU), r.r(1.4, 3.0), r.r(0.9, 1.6)]);
        Rasengan {
            d, rad, rng: r, nodes: vec![], sparks: vec![], streaks, winds, enter, arcs,
            pressed: false, fresh: false, idle: 1e9,
            target: (0.0, 0.0), head: (0.0, 0.0), dir: (1.0, 0.0), spd: 0.0, acc: 0.0,
            clock: 0.0, born: 0.0, hold: 0.0, charge: 0.0, morph: 0.0, spin_sh: 0.0, spin_phase: 0.0, ball_k: 0.0, ball_a: 0.0,
            star_body: star(rad, true), star_full: star(rad, false),
        }
    }

    pub fn clear(&mut self) {
        self.nodes.clear();
        self.sparks.clear();
        self.idle = 1e9;
        self.pressed = false;
    }

    /// Dipanggil tiap frame selama tombol kiri ditahan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        if first {
            (self.born, self.hold, self.charge, self.morph, self.spin_phase) = (0.0, 0.0, 0.0, 0.0, 0.0);
            (self.ball_k, self.ball_a, self.spd) = (0.0, 0.0, 0.0);
            self.head = (x, y);
            self.fresh = true;
        }
        self.target = (x, y);
        self.pressed = true;
        self.idle = 0.0;
        let moved = self.nodes.last().map_or(true, |n| (x - n.x).hypot(y - n.y) >= 2.5 * self.d);
        if (self.fresh || moved) && self.nodes.len() < 140 {
            self.nodes.push(Node { x, y, age: 0.0, start: self.fresh });
            self.fresh = false;
        }
    }

    fn alpha(&self) -> f32 { (1.0 - self.idle / FADE).clamp(0.0, 1.0) }

    pub fn update(&mut self, dt: f32) {
        let d = self.d;
        for n in &mut self.nodes { n.age += dt; }
        self.nodes.retain(|n| n.age < WIN);
        self.clock += dt;
        let held = std::mem::take(&mut self.pressed);
        if !held { self.idle += dt; }

        if self.alpha() > 0.0 {
            self.born += dt;
            if held { self.hold += dt; }
            let bs = ((self.born - ENT_PRE) / ENT_GROW).clamp(0.0, 1.0);
            self.ball_k = if self.born < ENT_PRE { 0.0 } else { 0.1 + 0.9 * (1.0 - (1.0 - bs).powi(3)) };
            self.ball_a = (bs * 4.0).min(1.0);
            self.spin_phase += dt * (0.06 + 0.94 * bs * bs);
            self.charge = ((self.hold - CHARGE_AT) / 0.8).clamp(0.0, 1.0);
            self.morph = ((self.hold - MORPH_AT) / 0.5).clamp(0.0, 1.0);
            if self.morph > 0.0 { self.spin_sh += dt * (15.0 + 7.0 * self.morph); }
            if self.charge > 0.0 {
                let sp = 1.0 + 0.8 * self.morph;
                for w in &mut self.winds {
                    if w.u < 1.0 {
                        w.u += w.rate * dt * sp;
                    } else if held {
                        (w.phi, w.u, w.rate) = (self.rng.r(0.0, TAU), 0.0, self.rng.r(0.65, 1.15));
                    }
                }
            }
            let (mx, my) = (self.target.0 - self.head.0, self.target.1 - self.head.1);
            let mv = mx.hypot(my);
            if dt > 0.0 { self.spd += (mv / dt / d - self.spd) * (dt * 6.0).min(1.0); }
            if mv > 0.5 * d {
                let b = (dt * 8.0).min(1.0);
                let v = (self.dir.0 + (mx / mv - self.dir.0) * b, self.dir.1 + (my / mv - self.dir.1) * b);
                let l = v.0.hypot(v.1);
                if l > 0.001 { self.dir = (v.0 / l, v.1 / l); }
            }
            self.head = self.target;
            if held && self.ball_k > 0.6 { self.spawn(dt); }
        }

        let drag = (1.0 - 1.1 * dt).max(0.0);
        for s in &mut self.sparks {
            s.age += dt;
            (s.vx, s.vy) = (s.vx * drag, s.vy * drag);
            s.x += s.vx * dt;
            s.y += s.vy * dt;
        }
        self.sparks.retain(|s| s.age < s.life);
    }

    /// Percikan chakra terhempas ke belakang.
    fn spawn(&mut self, dt: f32) {
        self.acc += dt * (34.0 + 30.0 * self.morph);
        let (d, m, r) = (self.d, self.morph, &mut self.rng);
        while self.acc >= 1.0 {
            self.acc -= 1.0;
            if self.sparks.len() >= 110 { break; }
            let ang = r.r(0.0, TAU);
            let rr = self.rad * r.r(1.0, 1.55 + 1.2 * m);
            let back = (r.r(24.0, 84.0) + self.spd.min(1500.0) * 0.06) * d * (1.0 + 0.8 * m);
            let tang = r.r(-20.0, 20.0) * d;
            let (s, c) = ang.sin_cos();
            self.sparks.push(Spark {
                x: self.head.0 + c * rr, y: self.head.1 + s * rr,
                vx: -self.dir.0 * back - s * tang + c * 8.0 * d,
                vy: -self.dir.1 * back + c * tang + s * 8.0 * d - r.r(0.0, 6.0) * d,
                life: r.r(0.38, 1.0), age: 0.0, r: r.r(0.8, 2.3) * d * (1.0 + 0.7 * m), white: r.f() < 0.25,
            });
        }
    }

    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let reach = self.rad * if self.charge > 0.0 { 7.0 } else if self.born < 1.4 { 4.0 } else { 2.0 };
        let (x, y) = self.head;
        let head = (self.alpha() > 0.0).then_some([(x - reach, y - reach), (x + reach, y + reach)]);
        head.into_iter().flatten()
            .chain(self.nodes.iter().map(|n| (n.x, n.y)))
            .chain(self.sparks.iter().map(|s| (s.x, s.y)))
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let a = self.alpha();
        let mut start = 0;
        for i in 1..=self.nodes.len() {
            if i == self.nodes.len() || self.nodes[i].start {
                self.ribbon(pm, &self.nodes[start..i], ox, oy);
                start = i;
            }
        }
        for s in &self.sparks {
            let p = s.age / s.life;
            let al = (s.age / 0.08).min(1.0) * (1.0 - p);
            let r = s.r * (1.0 - 0.4 * p);
            let c = (s.x - ox, s.y - oy);
            for (rgb, al, r) in [(0x7FC0F0, 0.22 * al, r * 2.8), (if s.white { WHITE } else { 0xBFE6FF }, al, r)] {
                if let Some(path) = PathBuilder::from_circle(c.0, c.1, r.max(0.5)) {
                    pm.fill_path(&path, &paint(rgb, al), FillRule::Winding, Transform::identity(), None);
                }
            }
        }
        if a <= 0.0 { return; }
        let c = (self.head.0 - ox, self.head.1 - oy);
        if self.born < ENT_PRE + ENT_GROW + 0.2 { self.entrance(pm, c, a); }
        self.ball(pm, c, a);
    }

    fn entrance(&self, pm: &mut Pixmap, c: P, a: f32) {
        let (r_max, r_end) = (self.rad * 6.5, self.rad * 0.35);
        for e in &self.enter {
            let u = ((self.born - e.delay) / 0.7).clamp(0.0, 1.0);
            if u <= 0.0 || u >= 1.0 { continue; }
            let rh = r_max - (r_max - r_end) * u.powf(1.5);
            let lc = (self.rad * e.len).min(r_max - rh);
            if lc < self.rad * 0.2 { continue; }
            let env = (u * 6.0).min(1.0) * ((1.0 - u) * 5.0).min(1.0);
            spiral(pm, c, e.phi + self.born * 2.2, rh, lc, r_max, e.w * self.d, a * env * 0.95);
        }
    }

    /// Pita cahaya meruncing dengan garis arus dan untaian heliks. `nodes` urut lama ke baru.
    fn ribbon(&self, pm: &mut Pixmap, nodes: &[Node], ox: f32, oy: f32) {
        let m = nodes.len();
        if m < 3 { return; }
        let d = self.d;
        let raw: Vec<(P, f32)> = nodes.iter().rev().map(|n| ((n.x - ox, n.y - oy), 1.0 - n.age / WIN)).collect();
        let s: Vec<P> = (0..m).map(|j| {
            if j == 0 || j == m - 1 { return raw[j].0; }
            let (a, b, c) = (raw[j - 1].0, raw[j].0, raw[j + 1].0);
            (a.0 * 0.25 + b.0 * 0.5 + c.0 * 0.25, a.1 * 0.25 + b.1 * 0.5 + c.1 * 0.25)
        }).collect();
        let normal: Vec<P> = (0..m).map(|j| {
            let (a, b) = (s[j.saturating_sub(1)], s[(j + 1).min(m - 1)]);
            let (x, y) = (b.0 - a.0, b.1 - a.1);
            let l = x.hypot(y).max(0.001);
            (-y / l, x / l)
        }).collect();
        let k: Vec<f32> = raw.iter().map(|q| q.1.max(0.0)).collect();
        let hw: Vec<f32> = k.iter().map(|k| self.rad * 0.92 * (0.25 + 0.75 * self.ball_k) * (0.1 + 0.9 * k.powf(0.9))).collect();
        let at = |j: usize, f: f32| (s[j].0 + normal[j].0 * hw[j] * f, s[j].1 + normal[j].1 * hw[j] * f);
        let nb = (m - 1).min(14);
        for b in 0..nb {
            let (i0, i1) = (b * (m - 1) / nb, (b + 1) * (m - 1) / nb);
            let al = k[(i0 + i1) / 2].powf(0.75);
            for (f, la, rgb) in [(1.9, 0.12, 0x4F96EA), (1.0, 0.3, 0x86C6FF), (0.52, 0.34, 0xCFEEFF), (0.2, 0.55, WHITE)] {
                let pts: Vec<P> = (i0..=i1).map(|j| at(j, f)).chain((i0..=i1).rev().map(|j| at(j, -f))).collect();
                if let Some(path) = poly(&pts) {
                    pm.fill_path(&path, &paint(rgb, la * al), FillRule::Winding, Transform::identity(), None);
                }
            }
        }
        for f in [-0.6, 0.0, 0.6] {
            for j in 1..m {
                line(pm, at(j - 1, f), at(j, f), 1.1 * d, &paint(0xE6F6FF, 0.3 * k[j].powf(0.9)));
            }
        }
        for q in 0..3 {
            let (mut dist, mut prev) = (0.0, s[0]);
            for j in 0..m {
                if j > 0 { dist += (s[j].0 - s[j - 1].0).hypot(s[j].1 - s[j - 1].1); }
                let off = (dist / (7.0 * d) - self.clock * 9.0 + q as f32 * 2.094).sin() * 0.78;
                let p = at(j, off);
                if j > 0 {
                    line(pm, prev, p, 1.5 * d, &paint(if q == 1 { WHITE } else { 0xCFEEFF }, 0.62 * k[j].powf(0.8)));
                }
                prev = p;
            }
        }
    }

    fn shuriken(&self, pm: &mut Pixmap, c: P, sc: f32, a: f32) {
        let (m, rad, d) = (self.morph, self.rad * sc, self.d * sc);
        let u = m - 1.0;
        let pop = 1.0 + 2.70158 * u * u * u + 1.70158 * u * u;
        let sa = a * (m * 2.5).min(1.0);
        if m < 1.0 {
            ring(pm, c, rad * (1.0 + 5.0 * m), 2.0 * d, &paint(0xDFF4FF, 0.6 * (1.0 - m) * a));
        }
        for i in 0..4 {
            let ph = (self.clock * 0.7 + i as f32 * 0.25).fract();
            ring(pm, c, rad * (1.5 + 3.8 * ph), (2.2 - 1.2 * ph) * d, &paint(0x8FD0FF, 0.34 * (1.0 - ph) * sa));
        }
        halo(pm, c, rad * 2.3 * 1.5 * pop, 0.55 * sa);
        core(pm, c, rad * 2.25 * pop, 0.45 * sa);
        let mut fill = |path: &Option<Path>, scale: f32, angle: f32, rgb: u32, al: f32| {
            let Some(path) = path else { return };
            let ts = Transform::from_scale(sc * pop * scale, sc * pop * scale)
                .post_concat(Transform::from_rotate(angle.to_degrees()))
                .post_translate(c.0, c.1);
            pm.fill_path(path, &paint(rgb, al), FillRule::EvenOdd, ts, None);
        };
        for (g, ga) in [(3.0, 0.055), (2.0, 0.12), (1.0, 0.23)] {
            fill(&self.star_body, 1.0, self.spin_sh - g * 0.26, 0xBFE6FF, ga * sa);
        }
        for (scale, rgb, al) in [(1.45, 0x3D9BFF, 0.07), (1.3, 0x5FB4FF, 0.1), (1.17, 0x8FD0FF, 0.15), (1.07, 0xB8E4FF, 0.24)] {
            fill(&self.star_full, scale, self.spin_sh, rgb, al * sa);
        }
        for (scale, rgb, al) in [(1.0, 0xCDEBFF, 0.85), (0.82, 0xE6F6FF, 0.55), (0.64, WHITE, 0.8)] {
            fill(&self.star_body, scale, self.spin_sh, rgb, al * sa);
        }
    }

    /// Bola di titik sentuh: pijar, sinar, cincin bergerigi, badan biru berpusar, inti putih.
    fn ball(&self, pm: &mut Pixmap, c: P, a0: f32) {
        if self.ball_k <= 0.001 || self.ball_a <= 0.001 { return; }
        let a = a0 * self.ball_a;
        let sc = (0.85 + 0.15 * a) * self.ball_k;
        let (rad, d) = (self.rad * sc, self.d * sc);
        let (clock, charge, morph) = (self.clock, self.charge, self.morph);
        let pulse = 0.9 + (0.1 + 0.12 * charge) * (clock * (9.0 + 8.0 * charge)).sin();
        let polar = |r: f32, ang: f32| (c.0 + ang.cos() * r, c.1 + ang.sin() * r);

        halo(pm, c, rad * 2.3 * (1.0 + 0.35 * charge + 0.45 * morph), a * (0.85 + 0.15 * pulse));
        for q in 0..4 {
            let ang = clock * 0.35 + 0.7 + q as f32 * PI / 2.0;
            let reach = rad * if q % 2 == 0 { 3.4 } else { 2.6 } * (0.85 + 0.15 * (clock * 5.0 + q as f32).sin()) * (1.0 + 0.6 * morph);
            for st in 0..3 {
                let e = rad * 1.1 + (reach - rad * 1.1) * (1.0 - st as f32 / 3.0);
                line(pm, polar(rad * 1.1, ang), polar(e, ang), 1.6 * d, &paint(0xDFF4FF, 0.12 * a));
            }
        }
        for i in 0..72 {
            let f = i as f32;
            let ang = f * TAU / 72.0 + clock * 0.25;
            let n = 0.5 + 0.5 * (f * 2.7 + clock * 3.0 + (f * 1.3).sin() * 2.0).sin();
            let r0 = rad * 1.3;
            line(pm, polar(r0, ang), polar(r0 + rad * (0.1 + 0.22 * n), ang), 1.3 * d,
                &paint(0xCDEBFF, (0.12 + 0.38 * n) * a * (1.0 - 0.5 * morph)));
        }
        let gk = (0.8 + 0.2 * pulse) * (1.0 + 0.35 * charge + 0.25 * morph);
        radial(pm, c, rad * 2.0, (a * gk).min(1.0), &[(0.0, 0x9FD8F5, 0.0), (0.46, 0x9FD8F5, 0.0),
            (0.52, 0xBFE8FF, 0.75), (0.64, 0x5FB4FF, 0.44), (0.82, 0x3D9BFF, 0.16), (1.0, 0x3D9BFF, 0.0)]);

        if morph > 0.0 { self.shuriken(pm, c, sc, a); }
        // angin tersedot saat ditahan
        if charge > 0.0 {
            let (r_max, r_end) = (rad * 7.0 * (1.0 + 0.35 * morph), rad * 0.95);
            for w in self.winds.iter().take(14 + (8.0 * morph) as usize) {
                if w.u >= 1.0 { continue; }
                let rh = r_max - (r_max - r_end) * w.u.powf(1.7);
                let lc = (rad * w.len * (1.0 + 0.5 * morph)).min(r_max - rh);
                let env = (w.u * 6.0).min(1.0) * ((rh - r_end) / (rad * 1.1)).clamp(0.0, 1.0);
                if lc < rad * 0.2 || env <= 0.01 { continue; }
                spiral(pm, c, w.phi + clock * 0.5, rh, lc, r_max, w.w * d * (1.0 + 0.9 * morph), a * charge * env * 0.9);
            }
        }
        if morph > 0.0 {
            for arc in &self.arcs {
                let pts: Vec<_> = (0..8).map(|j| {
                    let t = j as f32 / 7.0;
                    let env = (t * PI).sin().max(0.0);
                    (polar(rad * arc[0], arc[1] + clock * arc[2] + arc[3] * t), 3.2 * d * env, env, 0.6)
                }).collect();
                strip(pm, &pts, a * morph * 0.9);
            }
        }

        radial(pm, c, rad, a, &[(0.0, 0xF4FCFF, 1.0), (0.3, 0xB5DEFF, 1.0), (0.7, 0x78B8F5, 1.0), (0.93, 0x4F94E4, 1.0), (1.0, 0x8CC4FF, 1.0)]);
        let (ts, tc) = (-0.45 + 0.15 * (clock * 1.7).sin()).sin_cos();
        for st in &self.streaks {
            let (sp, cp) = st.pitch.sin_cos();
            let (sr, cr) = st.roll.sin_cos();
            let mut prev = (0.0, 0.0, 0.0);
            for k in 0..8 {
                let u = k as f32 / 7.0;
                let lam = (st.off + self.spin_phase * st.speed) % TAU + st.span * u;
                let phi = (st.lat + st.kappa * (u - 0.5) * st.span).clamp(-1.25, 1.25);
                let (xs, ys, zs) = (phi.cos() * lam.sin(), phi.sin(), phi.cos() * lam.cos());
                let y1 = ys * cp - zs * sp;
                let z = ys * sp + zs * cp;
                let (xl, yl) = (xs * cr - y1 * sr, xs * sr + y1 * cr);
                let p = (c.0 + (xl * tc - yl * ts) * rad * 0.97, c.1 + (xl * ts + yl * tc) * rad * 0.97);
                if k > 0 {
                    let depth: f32 = (z + prev.2) * 0.5;
                    let vis = if depth > 0.0 { 0.35 + 0.65 * depth } else { 0.1 };
                    let env = ((u - 0.07) * PI).sin().max(0.0);
                    let width = st.w * d * (0.6 + 0.4 * depth.max(0.0));
                    let (rgb, strong) = [(WHITE, 0.85), (0xD6F0FF, 0.85), (0x3E86E0, 0.45)][st.tone];
                    line(pm, (prev.0, prev.1), p, width * 3.2, &paint(0x9FD8FF, 0.16 * vis * env * a));
                    line(pm, (prev.0, prev.1), p, width, &paint(rgb, vis * env * strong * a));
                }
                prev = (p.0, p.1, z);
            }
        }
        radial(pm, c, rad, a * (0.55 + 0.25 * pulse + 0.2 * charge), &[(0.0, WHITE, 0.88), (0.45, 0xCFF0FF, 0.5), (1.0, 0x9FD8F5, 0.0)]);
        core(pm, c, rad * 0.75 * pulse, a);
        radial(pm, c, rad, a * (0.8 + 0.2 * pulse), &[(0.0, WHITE, 0.0), (0.55, WHITE, 0.0), (0.85, 0xCFEEFF, 0.33), (1.0, WHITE, 0.69)]);
        ring(pm, c, rad, 1.6 * d, &paint(0xE8F6FF, 0.4 * a));
        ring(pm, c, rad + 2.0 * d, 4.0 * d, &paint(0xA8DDF8, 0.14 * a));
        if morph > 0.0 {
            let mk = a * morph;
            ring(pm, c, rad * 1.08, rad * 0.34, &paint(0xBFE6FF, 0.22 * mk));
            ring(pm, c, rad * 1.06, rad * 0.16, &paint(0xE6F6FF, 0.55 * mk));
            ring(pm, c, rad, 2.4 * d, &paint(WHITE, 0.95 * mk));
        }
    }
}
