//! Yu-Gi-Oh! Card Trail (port YugiohTrail dari Trails.kt).
use crate::{mask::{triangle, Rng}, ygo_assets::{self, Assets, Face}, ygo_aura::{self, color, paint, poly, Aura}};
use std::f32::consts::TAU;
use tiny_skia::*;

type P = (f32, f32);
const MAX_CARDS: usize = 10;
// peluang Rare, Super, Ultra, Secret, Gold, Ghost, Starlight, Shatterfoil (sisanya Common)
const RARITY: [f32; 8] = [0.08, 0.08, 0.07, 0.05, 0.03, 0.02, 0.01, 0.01];

struct Card {
    x: f32, y: f32, vx: f32, vy: f32, w: f32, h: f32,
    rot0: f32, rot_v: f32, flip0: f32, flip_v: f32, tilt: f32, tilt_f: f32,
    life: f32, age: f32, rarity: usize, seed: f32, face: Option<Face>,
}
impl Card {
    fn flip(&self) -> f32 {
        let phi = self.flip0 + self.flip_v * self.age;
        phi - 0.55 * phi.sin()
    }
    fn rot(&self) -> f32 { self.rot0 + self.rot_v * self.age }
    fn element(&self) -> usize { self.face.as_ref().map_or(0, |f| f.element) }
    /// Titik (u, v) 0..1 pada kartu ke posisi layar, dengan flip 3D dan perspektif.
    fn project(&self, u: f32, v: f32, scale: f32) -> P {
        let th = self.flip();
        let mir = if th.cos() > 0.0 { 1.0 } else { -1.0 }; // punggung tidak terbalik
        let (x0, y0) = ((u - 0.5) * self.w * mir, (v - 0.5) * self.h);
        let tilt = (self.tilt * (self.tilt_f * self.age).sin()).to_radians();
        let (x, z) = (x0 * th.cos(), -x0 * th.sin());
        let y = y0 * tilt.cos() - z * tilt.sin();
        let z = y0 * tilt.sin() + z * tilt.cos();
        let k = self.h * 3.4 / (self.h * 3.4 - z) * scale;
        let (s, c) = self.rot().to_radians().sin_cos();
        (self.x + (x * c - y * s) * k, self.y + (x * s + y * c) * k)
    }
}

struct Spark { x: f32, y: f32, vx: f32, vy: f32, life: f32, age: f32, size: f32, rgb: u32 }
struct Piece { c: P, v: P, rel: [P; 3], tex: [P; 3], ang: f32, om: f32, life: f32 }
struct Shatter { img: Pixmap, pieces: Vec<Piece>, age: f32, max: f32 }

pub struct Ygo {
    d: f32, rng: Rng, assets: Option<Assets>, back: Option<Pixmap>,
    cards: Vec<Card>, sparks: Vec<Spark>, shatters: Vec<Shatter>,
    last: P, dir: P, acc: f32, gap: f32,
}

fn rect(pm: &mut Pixmap, x: f32, y: f32, w: f32, h: f32, p: &Paint) {
    if let Some(r) = Rect::from_xywh(x, y, w, h) {
        pm.fill_rect(r, p, Transform::identity(), None);
    }
}

/// Pita kilau miring di area r = (x, y, w, h); pos -0.85..0.85.
fn sheen(pm: &mut Pixmap, r: [f32; 4], pos: f32, deg: f32, cols: &[u32], a: f32) {
    let [x, y, w, h] = r;
    let (s, c) = deg.to_radians().sin_cos();
    let (cx, cy) = (x + w / 2.0 + c * pos * w, y + h / 2.0 + s * pos * w);
    let (bx, by) = (c * w * 0.3, s * w * 0.3);
    let n = cols.len() + 1;
    let stops = (0..=n).map(|i| {
        let edge = i == 0 || i == n;
        let rgb = cols[i.saturating_sub(1).min(cols.len() - 1)];
        GradientStop::new(i as f32 / n as f32, color(rgb, if edge { 0.0 } else { 0.75 * a }))
    }).collect();
    if let Some(shader) = LinearGradient::new(
        Point::from_xy(cx - bx, cy - by), Point::from_xy(cx + bx, cy + by),
        stops, SpreadMode::Pad, Transform::identity(),
    ) {
        rect(pm, x, y, w, h, &Paint { shader, ..Default::default() });
    }
}

/// Garis diagonal halus berwarna (pola Secret/Starlight).
fn hatch(pm: &mut Pixmap, r: [f32; 4], slash: bool, hue: f32, a: f32) {
    let [x, y, w, h] = r;
    let Some(mut layer) = Pixmap::new(w.max(1.0) as u32, h.max(1.0) as u32) else { return };
    let ch = |o: f32| (190.0 + 65.0 * ((hue + o).to_radians()).cos()) as u32;
    let p = paint(ch(0.0) << 16 | ch(240.0) << 8 | ch(120.0), a);
    let stroke = Stroke { width: (w * 0.012).max(0.7), ..Default::default() };
    let mut t = -h;
    while t < w {
        let mut pb = PathBuilder::new();
        pb.move_to(t, if slash { h } else { 0.0 });
        pb.line_to(t + h, if slash { 0.0 } else { h });
        if let Some(path) = pb.finish() { layer.stroke_path(&path, &p, &stroke, Transform::identity(), None); }
        t += w * 0.08;
    }
    pm.draw_pixmap(x as i32, y as i32, layer.as_ref(), &PixmapPaint::default(), Transform::identity(), None);
}

fn foil(pm: &mut Pixmap, k: &Card, th: f32) {
    if k.rarity == 0 { return; }
    let (w, h) = (pm.width() as f32, pm.height() as f32);
    let all = [0.0, 0.0, w, h];
    let art = [w * 0.116, h * 0.181, w * 0.768, h * 0.526];
    let name = [w * 0.06, h * 0.03, w * 0.88, h * 0.075];
    let pos = -0.85 + (k.seed + k.age * 0.28 + th * 0.32).rem_euclid(1.0) * 1.7;
    let hue = k.seed * 360.0 + th * 60.0 + k.age * 90.0;
    let rainbow = [0xFF5A5A, 0xFFD84A, 0x4AFF8A, 0x4AD8FF, 0x8A5AFF, 0xFF5AE0];
    let (silver, gold) = ([0xFFFFFF], [0xFFE9A0]);
    let tint = |pm: &mut Pixmap, r: [f32; 4], rgb: u32, a: f32| rect(pm, r[0], r[1], r[2], r[3], &paint(rgb, a));
    match k.rarity {
        1 => { tint(pm, name, 0xFFFFFF, 0.16); sheen(pm, name, pos, -20.0, &silver, 1.0); }
        2 => sheen(pm, art, pos, -28.0, &rainbow, 0.9),
        3 => {
            tint(pm, name, 0xFFD36B, 0.3);
            sheen(pm, name, pos, -20.0, &gold, 1.0);
            sheen(pm, art, pos, -28.0, &rainbow, 1.0);
        }
        4 => {
            tint(pm, name, 0xFFFFFF, 0.16);
            sheen(pm, name, pos, -20.0, &silver, 1.0);
            hatch(pm, art, true, hue, 0.3);
            sheen(pm, art, pos, -28.0, &rainbow, 0.45);
        }
        5 => {
            tint(pm, name, 0xFFD36B, 0.3);
            let e = w * 0.035;
            for r in [[0.0, 0.0, w, e], [0.0, h - e, w, e], [0.0, 0.0, e, h], [w - e, 0.0, e, h]] {
                tint(pm, r, 0xE8B84A, 0.85);
            }
            sheen(pm, all, pos, -25.0, &gold, 1.0);
        }
        6 => {
            tint(pm, art, 0xFFFFFF, 0.34);
            sheen(pm, all, pos, -30.0, &silver, 1.0);
            sheen(pm, art, pos * 0.7, -30.0, &rainbow, 0.27);
        }
        7 => {
            hatch(pm, all, true, hue, 0.28);
            hatch(pm, all, false, hue + 120.0, 0.28);
            sheen(pm, all, pos, -28.0, &rainbow, 0.8);
        }
        _ => { // Shatterfoil: facet segitiga berkilau bergantian
            for q in 0..48 {
                let glint = (k.age * 2.2 + th * 1.5 + q as f32 * 2.4).sin();
                if glint < 0.05 { continue; }
                let (i, j) = ((q / 2 % 4) as f32, (q / 8) as f32);
                let (x, y, cw, ch) = (i * w / 4.0, j * h / 6.0, w / 4.0, h / 6.0);
                let third = if q % 2 == 0 { (x + cw, y) } else { (x, y + ch) };
                let first = if q % 2 == 0 { (x, y) } else { (x + cw, y + ch) };
                if let Some(path) = poly(&[first, third, if q % 2 == 0 { (x + cw, y + ch) } else { (x + cw, y) }]) {
                    pm.fill_path(&path, &paint(0xDDF3FF, 0.3 * glint), FillRule::Winding, Transform::identity(), None);
                }
            }
            sheen(pm, all, pos, -28.0, &rainbow, 0.55);
        }
    }
}

impl Ygo {
    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    pub fn new(d: f32, seed: u32) -> Self {
        Ygo {
            d, rng: Rng(seed | 1), assets: None, back: None, cards: vec![], sparks: vec![], shatters: vec![],
            last: (0.0, 0.0), dir: (0.0, -1.0), acc: 0.0, gap: 0.0,
        }
    }

    /// Mulai mengunduh; hanya terjadi bila trail ini dipakai.
    pub fn prepare(&mut self) {
        if self.assets.is_none() {
            self.assets = Some(ygo_assets::start(self.rng.0));
        }
    }

    pub fn clear(&mut self) {
        self.cards.clear();
        self.sparks.clear();
        self.shatters.clear();
    }

    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        self.prepare();
        let d = self.d;
        let (dx, dy) = (x - self.last.0, y - self.last.1);
        self.last = (x, y);
        if first {
            self.dir = (0.0, -1.0);
            self.acc = 0.0;
            self.gap = self.rng.r(80.0, 130.0) * d;
            self.spawn(x, y);
            return;
        }
        let s = dx.hypot(dy);
        if s > 0.5 * d {
            let v = (self.dir.0 * 0.6 + dx / s * 0.4, self.dir.1 * 0.6 + dy / s * 0.4);
            let l = v.0.hypot(v.1);
            if l > 0.001 { self.dir = (v.0 / l, v.1 / l); }
        }
        self.acc += s;
        if self.acc >= self.gap {
            self.acc = 0.0;
            self.gap = self.rng.r(95.0, 155.0) * d;
            self.spawn(x, y);
        }
    }

    fn spawn(&mut self, x: f32, y: f32) {
        if self.cards.len() >= MAX_CARDS { return; }
        let d = self.d;
        let r = &mut self.rng;
        let off = r.r(-20.0, 20.0) * d;
        let (px, py) = (x - self.dir.1 * off, y + self.dir.0 * off);
        let (ang, sp) = (r.r(0.0, TAU), r.r(4.0, 12.0) * d);
        let w = r.r(40.0, 60.0) * d;
        let life = r.r(2.9, 3.1);
        let mut roll = r.f() - 0.65;
        let mut rarity = 0;
        if roll >= 0.0 {
            rarity = 1;
            for (i, p) in RARITY.iter().enumerate() {
                roll -= p;
                if roll < 0.0 { rarity = i + 1; break; }
            }
        }
        let card = Card {
            x: px, y: py, vx: ang.cos() * sp, vy: ang.sin() * sp, w, h: w * 86.0 / 59.0,
            rot0: r.r(-35.0, 35.0), rot_v: r.sign() * r.r(10.0, 40.0),
            flip0: r.r(-0.4, 0.4), flip_v: r.sign() * TAU / life, // satu putaran penuh
            tilt: r.r(6.0, 16.0), tilt_f: r.r(0.8, 2.0),
            life, age: 0.0, rarity, seed: r.f(), face: None,
        };
        self.cards.push(card);
        self.burst(px, py, 7, 14.0, 54.0);
    }

    fn burst(&mut self, x: f32, y: f32, n: usize, v0: f32, v1: f32) {
        let (d, r) = (self.d, &mut self.rng);
        for i in 0..n {
            let (a, v) = (r.r(0.0, TAU), r.r(v0, v1) * d);
            self.sparks.push(Spark {
                x, y, vx: a.cos() * v, vy: a.sin() * v, life: r.r(0.5, 1.0), age: 0.0,
                size: r.r(1.6, 3.8) * d, rgb: [0xFFE9A8, 0xFFFFFF, 0x9FD8FF][i % 3],
            });
        }
    }

    /// Gambar satu sisi kartu (sudut membulat, foil, bayangan) sebagai tekstur.
    fn compose(&self, k: &Card) -> Pixmap {
        let (w, h) = (k.w.ceil().max(2.0), k.h.ceil().max(2.0));
        let mut pm = Pixmap::new(w as u32, h as u32).unwrap();
        let th = k.flip();
        let front = th.cos() > 0.0;
        let img = if front { k.face.as_ref().map(|f| &f.img) } else { self.back.as_ref() };
        let r = w * 0.05;
        let mut pb = PathBuilder::new();
        pb.move_to(r, 0.0);
        pb.line_to(w - r, 0.0);
        pb.quad_to(w, 0.0, w, r);
        pb.line_to(w, h - r);
        pb.quad_to(w, h, w - r, h);
        pb.line_to(r, h);
        pb.quad_to(0.0, h, 0.0, h - r);
        pb.line_to(0.0, r);
        pb.quad_to(0.0, 0.0, r, 0.0);
        pb.close();
        let Some(path) = pb.finish() else { return pm };
        let fill = match img {
            Some(img) => Paint {
                shader: Pattern::new(img.as_ref(), SpreadMode::Pad, FilterQuality::Bilinear, 1.0,
                    Transform::from_scale(w / img.width() as f32, h / img.height() as f32)),
                ..Default::default()
            },
            None => paint(if front { 0xC9A66B } else { 0x8E3B22 }, 1.0), // belum terunduh
        };
        pm.fill_path(&path, &fill, FillRule::Winding, Transform::identity(), None);
        if img.is_none() {
            rect(&mut pm, w * 0.1, h * 0.2, w * 0.8, h * 0.52, &paint(0x2B2F4A, 1.0));
        }
        if front { foil(&mut pm, k, th); }
        // makin miring makin gelap; hanya di area yang sudah terisi
        let mut shade = paint(0, (1.0 - th.cos().abs()) * 0.6);
        shade.blend_mode = BlendMode::SourceAtop;
        rect(&mut pm, 0.0, 0.0, w, h, &shade);
        pm
    }

    fn shatter(&mut self, k: &Card) {
        let img = self.compose(k);
        let (cols, rows) = if self.shatters.len() >= 4 { (6, 9) } else { (9, 13) };
        let r = &mut self.rng;
        let mut grid = vec![];
        for j in 0..=rows {
            for i in 0..=cols {
                let mut u = i as f32 / cols as f32;
                let mut v = j as f32 / rows as f32;
                if i > 0 && i < cols { u += r.r(-0.37, 0.37) / cols as f32; }
                if j > 0 && j < rows { v += r.r(-0.37, 0.37) / rows as f32; }
                grid.push((u, v));
            }
        }
        let hit = k.project(r.r(0.2, 0.8), r.r(0.2, 0.8), 1.0);
        let mut pieces = vec![];
        let mut max: f32 = 0.0;
        for j in 0..rows {
            for i in 0..cols {
                let a = j * (cols + 1) + i;
                let (b, c, e) = (a + 1, a + cols + 1, a + cols + 2);
                let tris = if r.f() < 0.5 { [[a, b, e], [a, e, c]] } else { [[a, b, c], [b, e, c]] };
                for t in tris {
                    let pts = t.map(|n| k.project(grid[n].0, grid[n].1, 1.0));
                    let m = ((pts[0].0 + pts[1].0 + pts[2].0) / 3.0, (pts[0].1 + pts[1].1 + pts[2].1) / 3.0);
                    let (dx, dy) = (m.0 - hit.0, m.1 - hit.1);
                    let dist = dx.hypot(dy).max(0.001);
                    let near = (1.0 - dist / (k.h * 1.1) * 0.55).clamp(0.3, 1.0);
                    let sp = r.r(50.0, 270.0) * self.d * near;
                    let life = r.r(0.8, 1.6);
                    max = max.max(life);
                    pieces.push(Piece {
                        c: m, v: (dx / dist * sp, dy / dist * sp),
                        rel: pts.map(|p| (p.0 - m.0, p.1 - m.1)),
                        tex: t.map(|n| (grid[n].0 * img.width() as f32, grid[n].1 * img.height() as f32)),
                        ang: 0.0, om: r.r(-10.0, 10.0), life,
                    });
                }
            }
        }
        self.shatters.push(Shatter { img, pieces, age: 0.0, max });
        self.burst(hit.0, hit.1, 14, 40.0, 150.0);
    }

    pub fn update(&mut self, dt: f32) {
        if let Some(a) = &self.assets {
            if self.back.is_none() { self.back = a.backs.try_recv().ok(); }
        }
        for mut k in std::mem::take(&mut self.cards) {
            k.age += dt;
            k.x += k.vx * dt;
            k.y += k.vy * dt;
            if k.face.is_none() && k.flip().cos() > 0.0 {
                k.face = self.assets.as_ref().and_then(|a| a.faces.try_recv().ok());
            }
            if k.age >= k.life { self.shatter(&k); } else { self.cards.push(k); }
        }
        let drag = (1.0 - 1.2 * dt).max(0.0);
        for s in &mut self.shatters {
            s.age += dt;
            for p in &mut s.pieces {
                p.v = (p.v.0 * drag, p.v.1 * drag);
                p.c = (p.c.0 + p.v.0 * dt, p.c.1 + p.v.1 * dt);
                p.ang += p.om * dt;
            }
        }
        self.shatters.retain(|s| s.age < s.max);
        for s in &mut self.sparks {
            s.age += dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
        }
        self.sparks.retain(|s| s.age < s.life);
    }

    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let r = 60.0 * self.d;
        self.cards.iter().flat_map(move |k| [(k.x - r, k.y - r), (k.x + r, k.y + r)])
            .chain(self.shatters.iter().flat_map(|s| s.pieces.iter().filter(move |p| s.age < p.life).map(|p| p.c)))
            .chain(self.sparks.iter().map(|s| (s.x, s.y)))
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let d = self.d;
        for k in &self.cards {
            // muncul: membesar cepat dengan sedikit melampaui
            let t = (k.age / 0.35).clamp(0.0, 1.0) - 1.0;
            let scale = 1.0 + 2.70158 * t * t * t + 1.70158 * t * t;
            let a = ((t + 1.0) * 1.4).min(1.0);
            if a <= 0.01 { continue; }
            let squeeze = k.flip().cos().abs();
            ygo_aura::draw(pm, d, &Aura {
                elem: k.element(), x: k.x - ox, y: k.y - oy, w: k.w * scale, h: k.h * scale,
                rot: k.rot(), squeeze, age: k.age, seed: k.seed, a,
            });
            if squeeze < 0.03 { continue; }
            let img = self.compose(k);
            let (tw, th) = (img.width() as f32, img.height() as f32);
            for j in 0..6 {
                for i in 0..4 {
                    let q = [(i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)].map(|(i, j)| {
                        let (u, v) = (i as f32 / 4.0, j as f32 / 6.0);
                        let p = k.project(u, v, scale);
                        ((u * tw, v * th), (p.0 - ox, p.1 - oy))
                    });
                    triangle(pm, &img, [q[0].0, q[1].0, q[2].0], [q[0].1, q[1].1, q[2].1], a);
                    triangle(pm, &img, [q[0].0, q[2].0, q[3].0], [q[0].1, q[2].1, q[3].1], a);
                }
            }
        }
        for s in &self.shatters {
            for p in &s.pieces {
                if s.age >= p.life { continue; }
                let size = (1.0 - s.age / p.life).powf(0.6);
                let (sin, cos) = p.ang.sin_cos();
                let dst = p.rel.map(|r| (
                    p.c.0 + (r.0 * cos - r.1 * sin) * size - ox,
                    p.c.1 + (r.0 * sin + r.1 * cos) * size - oy,
                ));
                triangle(pm, &s.img, p.tex, dst, 1.0);
            }
        }
        for s in &self.sparks {
            let p = 1.0 - s.age / s.life;
            let r = s.size * (0.4 + 0.6 * p) * 2.0;
            let (x, y) = (s.x - ox, s.y - oy);
            let line = paint(s.rgb, 0.8 * p);
            rect(pm, x - r, y - 0.5 * d, r * 2.0, d, &line);
            rect(pm, x - 0.5 * d, y - r, d, r * 2.0, &line);
        }
    }
}
