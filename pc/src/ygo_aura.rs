//! Aura atribut kartu (port YugiohAura.kt). Posisi partikel dihitung dari umur kartu.
use crate::mask::solid;
use std::f32::consts::{PI, TAU};
use tiny_skia::*;

const GLOW: [u32; 10] = [0, 0x8E3DFF, 0xFFF3A0, 0xC98A3D, 0x2E9BFF, 0xFF5A1F, 0x4DFF9E, 0xFFC928, 0x18C9A8, 0xE83E9C];
const DOT: [u32; 10] = [0, 0xB060FF, 0xFFFBE0, 0xD2A064, 0x8FD6FF, 0xFF9A2E, 0xB8FFD8, 0xFFE066, 0x6CFFDC, 0xFF80C8];

pub fn paint(rgb: u32, a: f32) -> Paint<'static> {
    solid((rgb >> 16) as u8, (rgb >> 8) as u8, rgb as u8, a)
}

pub fn color(rgb: u32, a: f32) -> Color {
    Color::from_rgba8((rgb >> 16) as u8, (rgb >> 8) as u8, rgb as u8, (a.clamp(0.0, 1.0) * 255.0) as u8)
}

pub fn poly(points: &[(f32, f32)]) -> Option<Path> {
    let mut pb = PathBuilder::new();
    for (i, p) in points.iter().enumerate() {
        if i == 0 { pb.move_to(p.0, p.1) } else { pb.line_to(p.0, p.1) }
    }
    pb.close();
    pb.finish()
}

fn spikes(n: usize, inner: f32) -> Option<Path> {
    let points: Vec<_> = (0..n * 2).map(|v| {
        let t = -PI / 2.0 + v as f32 * PI / n as f32;
        let r = if v % 2 == 0 { 1.0 } else { inner };
        (t.cos() * r, t.sin() * r)
    }).collect();
    poly(&points)
}

/// Lidah api / tetes air: ujung runcing di atas, bulat di bawah.
fn teardrop(lean: f32) -> Option<Path> {
    let mut pb = PathBuilder::new();
    pb.move_to(lean, -1.6);
    pb.cubic_to(0.2, -0.8, 0.85, -0.35, 0.85, 0.2);
    pb.cubic_to(0.85, 1.3, -0.85, 1.3, -0.85, 0.2);
    pb.cubic_to(-0.85, -0.35, -0.25, -0.85, lean, -1.6);
    pb.close();
    pb.finish()
}

fn shape(pm: &mut Pixmap, path: &Option<Path>, x: f32, y: f32, size: f32, deg: f32, p: &Paint) {
    let Some(path) = path else { return };
    let ts = Transform::from_scale(size.max(0.1), size.max(0.1))
        .post_concat(Transform::from_rotate(deg)).post_translate(x, y);
    pm.fill_path(path, p, FillRule::Winding, ts, None);
}

/// Pendar radial berbentuk elips.
fn glow(pm: &mut Pixmap, rgb: u32, a: f32, ts: Transform) {
    let zero = Point::from_xy(0.0, 0.0);
    let stops = vec![
        GradientStop::new(0.0, color(rgb, 0.69 * a)),
        GradientStop::new(0.65, color(rgb, 0.44 * a)),
        GradientStop::new(1.0, color(rgb, 0.0)),
    ];
    let Some(shader) = RadialGradient::new(zero, zero, 1.0, stops, SpreadMode::Pad, Transform::identity()) else { return };
    if let Some(circle) = PathBuilder::from_circle(0.0, 0.0, 1.0) {
        let p = Paint { shader, ..Default::default() };
        pm.fill_path(&circle, &p, FillRule::Winding, ts, None);
    }
}

fn stroke(pm: &mut Pixmap, points: &[(f32, f32)], width: f32, p: &Paint) {
    let mut pb = PathBuilder::new();
    for (i, q) in points.iter().enumerate() {
        if i == 0 { pb.move_to(q.0, q.1) } else { pb.line_to(q.0, q.1) }
    }
    if let Some(path) = pb.finish() {
        let s = Stroke { width, line_cap: LineCap::Round, ..Default::default() };
        pm.stroke_path(&path, p, &s, Transform::identity(), None);
    }
}

fn frac(v: f32) -> f32 { v - v.floor() }
fn rand(seed: f32, i: i32) -> f32 { frac((seed * 91.7 + i as f32 * 12.9898).sin() * 43758.547) }

pub struct Aura { pub elem: usize, pub x: f32, pub y: f32, pub w: f32, pub h: f32, pub rot: f32, pub squeeze: f32, pub age: f32, pub seed: f32, pub a: f32 }

pub fn draw(pm: &mut Pixmap, d: f32, k: &Aura) {
    let (elem, age, seed, a) = (k.elem, k.age, k.seed, k.a);
    if elem == 0 || elem >= GLOW.len() || a <= 0.01 { return; }
    let pulse = 1.0 + 0.04 * (age * 3.0 + seed * TAU).sin();
    let ts = Transform::from_scale(k.w * 0.86 * (0.55 + 0.45 * k.squeeze) * pulse, k.h * 0.73 * pulse)
        .post_concat(Transform::from_rotate(k.rot)).post_translate(k.x, k.y);
    glow(pm, GLOW[elem], a * 0.75, ts);

    let (rx, ry, rgb) = (k.w * 0.68, k.h * 0.6, DOT[elem]);
    let (star, sparkle, flame, stone) = (spikes(5, 0.44), spikes(4, 0.16), teardrop(0.15), spikes(3, 0.85));
    let drop = teardrop(0.0);
    let halo = |pm: &mut Pixmap, x: f32, y: f32, r: f32, al: f32| {
        glow(pm, GLOW[elem], al, Transform::from_scale(r.max(0.1), r.max(0.1)).post_translate(x, y));
    };
    for i in 0..5 {
        let (r1, r2) = (rand(seed, i), rand(seed, i + 20));
        let p = frac(age * (0.5 + 0.3 * r1) + r2);
        let fade = a * (p * PI).sin().max(0.0);
        let t = r1 * TAU + age * 1.6;
        let side = if i % 2 == 0 { 1.0 } else { -1.0 };
        let side_x = k.x + side * rx * (0.85 + 0.3 * r2);
        let size = (3.6 + 2.4 * r2) * d;
        let orbit = (k.x + t.cos() * rx * 1.08, k.y + t.sin() * ry * 0.95);
        match elem {
            6 => { // angin: hembusan dan daun
                let x = k.x + t.cos() * rx * 1.1;
                let y = k.y + t.sin() * ry * 0.45 + (r2 - 0.5) * ry * 1.4;
                let s = size * 1.7;
                let mut pb = PathBuilder::new();
                pb.move_to(x - 1.8 * s, y + 0.25 * s);
                pb.cubic_to(x - 0.8 * s, y - 0.75 * s, x + 0.8 * s, y - 0.85 * s, x + 1.8 * s, y + 0.1 * s);
                pb.cubic_to(x + 0.7 * s, y - 0.4 * s, x - 0.7 * s, y - 0.35 * s, x - 1.8 * s, y + 0.25 * s);
                if let Some(path) = pb.finish() {
                    pm.fill_path(&path, &paint(rgb, 0.75 * a), FillRule::Winding, Transform::identity(), None);
                }
                if i % 2 == 0 {
                    shape(pm, &sparkle, x - rx * 0.5, y + (age * 5.0).sin() * 4.0 * d, size, t * 140.0, &paint(0x6FD66F, a));
                }
            }
            5 => { // api tiga lapis
                let x = side_x + (age * 7.0 + i as f32).sin() * 2.5 * d;
                let y = k.y + ry * (0.85 - 1.6 * p);
                let s = size * 1.25 * (1.0 - 0.55 * p);
                let lean = (age * 9.0 + i as f32 * 2.0).sin() * 12.0;
                halo(pm, x, y, s * 2.2, 0.7 * fade);
                shape(pm, &flame, x, y, s, lean, &paint(0xF0421C, 0.95 * fade));
                shape(pm, &flame, x, y + s * 0.25, s * 0.68, lean, &paint(0xFF9A1F, fade));
                shape(pm, &flame, x, y + s * 0.45, s * 0.36, lean, &paint(0xFFF3A0, fade));
            }
            4 => { // tetes air jatuh
                let x = side_x + (age * 3.0 + i as f32).sin() * 3.0 * d;
                let y = k.y + ry * (-0.9 + 1.8 * p * (0.4 + 0.6 * p));
                let tilt = (age * 3.0 + i as f32).sin() * 14.0;
                shape(pm, &drop, x, y, size, tilt, &paint(0x2E9BFF, 0.75 * fade));
                shape(pm, &drop, x, y + size * 0.15, size * 0.66, tilt, &paint(rgb, 0.7 * fade));
                shape(pm, &sparkle, x - size * 0.3, y, size * 0.4, 0.0, &paint(0xFFFFFF, fade));
            }
            3 => { // batu mengorbit
                let x = k.x + (t * 0.6).cos() * rx * 1.08;
                let y = k.y + (t * 0.6).sin() * ry * 0.95;
                shape(pm, &stone, x, y, size, t * 60.0, &paint(0x9A6B3C, a));
                shape(pm, &stone, x - size * 0.2, y - size * 0.2, size * 0.55, t * 60.0, &paint(0xD9AE74, a));
                shape(pm, &stone, x - (t * 0.6 + 1.0).cos() * size * 1.6, y + size * 0.7, size * 0.22, t * 90.0, &paint(rgb, 0.8 * a));
            }
            1 => { // asap gelap berekor
                for j in (0..4).rev() {
                    let q = p - j as f32 * 0.05;
                    let m = 1.35 - 0.55 * q;
                    let x = k.x + (t + q * 2.6).cos() * rx * m;
                    let y = k.y + (t + q * 2.6).sin() * ry * m;
                    halo(pm, x, y, size * (1.9 - 0.3 * j as f32), fade * (1.0 - 0.22 * j as f32));
                    if j == 0 { shape(pm, &sparkle, x, y, size * 0.8, t * 90.0, &paint(0xE6C8FF, fade)); }
                }
            }
            8 => { // heksagram Spell
                let (x, y) = orbit;
                halo(pm, x, y, size * 2.0, 0.8 * a);
                for tri in 0..2 {
                    let pts: Vec<_> = (0..4).map(|v| {
                        let u = age * 2.0 + v as f32 * TAU / 3.0 + tri as f32 * PI / 3.0;
                        (x + u.cos() * size, y + u.sin() * size)
                    }).collect();
                    stroke(pm, &pts, 0.9 * d, &paint(rgb, a));
                }
                shape(pm, &sparkle, x, y, size * 0.55, 0.0, &paint(0xFFFFFF, a));
            }
            9 => { // petir Trap yang berkedip
                let step = (age * 12.0) as i32;
                if rand(seed, step + i * 31) <= 0.3 { continue; }
                let ang = i as f32 * TAU / 5.0 + r1 + (rand(seed, step + i) - 0.5) * 0.5;
                let (ux, uy) = (ang.cos(), ang.sin());
                let (x, y) = (k.x + ux * rx * 0.75, k.y + uy * ry * 0.75);
                let pts: Vec<_> = (0..6).map(|v| {
                    let along = size * 4.0 * v as f32 / 5.0;
                    let off = if v == 0 { 0.0 } else { (rand(seed, step * 13 + i * 101 + v) - 0.5) * size * 1.8 };
                    (x + ux * along - uy * off, y + uy * along + ux * off)
                }).collect();
                halo(pm, x, y, size * 1.8, 0.8 * a);
                stroke(pm, &pts, 3.6 * d, &paint(rgb, 0.4 * a));
                stroke(pm, &pts, d, &paint(0xFFFFFF, a));
            }
            _ => { // Light: kerlip; Divine: bintang lima sudut
                let y = k.y + (r1 * 2.0 - 1.0) * ry - p * 8.0 * d;
                let s = size * 1.7 * (p * PI).sin().max(0.0);
                halo(pm, side_x, y, s * 1.5, 0.85 * fade);
                let (path, deg) = if elem == 7 { (&star, age * 60.0 + i as f32 * 30.0) } else { (&sparkle, 0.0) };
                shape(pm, path, side_x, y, s, deg, &paint(rgb, fade));
                shape(pm, path, side_x, y, s * 0.5, deg, &paint(0xFFFFFF, fade));
            }
        }
    }
}
