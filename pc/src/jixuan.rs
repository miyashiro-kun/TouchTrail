//! Ji Xuan: burung hitam berurat emas yang mengepak (satu gambar, ditekuk lewat kode) saat digeser, diselimuti aura asap hitam
//! dan pendar emas tipis pada uratnya. Saat digeser, kertas jimat hitam berjatuhan di belakangnya. Tidak bergantung pada Windows.
//! Tahan diam: pusaran hitam emas dan jimat besar. Ketuk belum punya efek.
use crate::{kupu::{noise_map, sample, smooth, stretch}, mask::Rng};
use std::f32::consts::TAU;
use tiny_skia::*;

type P = (f32, f32);

const FLAP_MS: f32 = 1200.0; // satu kepakan pada kecepatan 1x
const COLS: usize = 32; // kisi penekuk sayap
const ROWS: usize = 20;
const HOLD_MS: f32 = 220.0;
const VORTEX: usize = 260; // sisi kanvas pusaran (piksel); diperbesar saat ditempel
const SPIN: f32 = 0.32;    // putaran pusaran per detik
const SUCK_MS: f32 = 800.0;
const EMERGE_MS: f32 = 1600.0;
const FADE_MS: f32 = 450.0;
const WINGSPAN: f32 = 240.0; // lebar burung di layar (dp)
/// Ukuran satu frame, dan titik tengah badan di dalamnya.
const FW: u32 = 480;
const FH: u32 = 460;
const PIVOT: P = (240.0, 185.0);
const SPAN_SRC: f32 = 444.0; // bentang sayap di gambar
const DROP_GAP: f32 = 130.0; // jarak geser antar kertas (dp)
const MAX_PAPERS: f32 = 14.0;
const PAPER_H: f32 = 32.0; // tinggi kertas di layar (dp), kira-kira sebesar kepala burung
const PAPER_SRC: f32 = 112.0; // tinggi kertas di tiap sel 80x150

struct Paper { p: P, v: P, born: f32, life: f32, size: f32, angle: f32, spin: f32, phase: f32, lean: f32 } // lean = arah ekor angin (derajat)

pub struct JiXuan {
    d: f32,
    now: f32, // milidetik, ikut pengaturan panjang dan fade
    pub amount: f32,
    pub speed: f32,
    bird: Pixmap,
    auras: Vec<Pixmap>, // 4 frame lidah api
    gold: Pixmap,
    flapped: Pixmap, // burung yang sudah ditekuk untuk frame ini
    cycle: f32,      // fase kepakan 0..1
    hold_at: Option<f32>, // kapan tombol ditekan; None = pusaran batal
    hold_age: f32,   // ms sejak pusaran muncul; < 0 = tidak ada
    hold_fade: f32,
    spawn_in: f32,
    sucked: Vec<(f32, f32, f32)>, // sudut, ukuran, umur
    big: Pixmap,
    noise: Vec<f32>, // derau untuk pusaran api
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
    rng: Rng,
    dropped: P, // posisi kertas terakhir dijatuhkan
    papers: Vec<Paper>,
    talisman: Vec<Pixmap>, // 16 pose lengkungan
    glow: Vec<Pixmap>,
    wind: Vec<Pixmap>, // 16 frame pusaran angin emas
}

/// Potong lembar berisi `cols` x `rows` gambar.
fn frames(bytes: &[u8], cols: u32, rows: u32) -> Vec<Pixmap> {
    let img = image::load_from_memory(bytes).expect("webp jixuan rusak").to_rgba8();
    let (w, h) = (img.width() / cols, img.height() / rows);
    (0..cols * rows).map(|i| {
        let mut pm = Pixmap::new(w, h).expect("ukuran webp jixuan salah");
        for (n, d) in pm.data_mut().chunks_exact_mut(4).enumerate() {
            let s = img.get_pixel(i % cols * w + n as u32 % w, i / cols * h + n as u32 / w);
            let a = s[3] as u32;
            for c in 0..3 { d[c] = ((s[c] as u32 * a + 127) / 255) as u8; } // premultiplied
            d[3] = s[3];
        }
        pm
    }).collect()
}

impl JiXuan {
    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    pub fn new(d: f32, seed: u32) -> Self {
        JiXuan {
            d, now: (seed % 1000) as f32, // fase kepakan awal
            amount: 1.0, speed: 1.0,
            bird: frames(include_bytes!("../assets/jixuan_bird.webp"), 1, 1).remove(0),
            auras: frames(include_bytes!("../assets/jixuan_aura.webp"), 2, 2),
            gold: frames(include_bytes!("../assets/jixuan_gold.webp"), 1, 1).remove(0),
            flapped: Pixmap::new(FW, FH).unwrap(),
            cycle: 0.0, hold_at: None, hold_age: -1.0, hold_fade: 1.0, spawn_in: 0.0, sucked: Vec::new(),
            noise: noise_map(&mut Rng(seed.rotate_left(7) | 1)),
            big: frames(include_bytes!("../assets/jixuan_talisman_big.webp"), 1, 1).remove(0),
            pressed: false, holding: false, start: (0.0, 0.0), head: (0.0, 0.0),
            shown_at: None, released_at: None, heading: 0.0, target: 0.0,
            anchor: (0.0, 0.0), moved_at: 0.0,
            rng: Rng(seed | 1), dropped: (0.0, 0.0), papers: Vec::new(),
            talisman: frames(include_bytes!("../assets/jixuan_talisman.webp"), 8, 2),
            glow: frames(include_bytes!("../assets/jixuan_talisman_aura.webp"), 8, 2),
            wind: frames(include_bytes!("../assets/jixuan_wind.webp"), 4, 4),
        }
    }

    pub fn clear(&mut self) {
        (self.pressed, self.holding) = (false, false);
        (self.shown_at, self.released_at) = (None, None);
        self.papers.clear();
        (self.hold_at, self.hold_age) = (None, -1.0);
        self.sucked.clear();
    }

    /// Dipanggil selama tombol kiri ditahan; first = baru ditekan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        self.pressed = true;
        if first || !self.holding {
            self.holding = true;
            self.start = (x, y);
            (self.shown_at, self.released_at) = (None, None);
            (self.hold_at, self.hold_age, self.hold_fade) = (Some(self.now), -1.0, 1.0);
            self.spawn_in = 0.0;
            self.sucked.clear();
        }
        self.head = (x, y);
        if (x - self.start.0).hypot(y - self.start.1) > 14.0 * self.d { self.hold_at = None; }
    }

    pub fn update(&mut self, dt: f32) {
        self.now += dt * 1000.0;
        let now = self.now;
        let held = std::mem::take(&mut self.pressed);
        if self.holding && !held {
            self.holding = false;
            self.released_at = self.shown_at.map(|_| now);
            self.hold_at = None;
            if self.shown_at.is_none() && self.hold_age >= 0.0 { self.released_at = Some(now); }
        }
        if self.released_at.is_some_and(|t| now - t >= FADE_MS) {
            (self.shown_at, self.released_at) = (None, None);
            self.hold_age = -1.0;
        }
        self.papers.retain(|q| now - q.born < q.life);
        // ekor angin berbelok bertahap ke arah hanyutan (tanpa goyangan gust), maksimal 90 derajat/detik
        for q in &mut self.papers {
            let t = (now - q.born) / 1000.0;
            let slow = (-2.5 * t).exp();
            let vx = q.v.0 * slow + 52.0 * t * self.d;
            let vy = q.v.1 * slow + (32.0 * t + 14.0) * self.d;
            let diff = (vy.atan2(vx).to_degrees() - q.lean).rem_euclid(360.0);
            let diff = if diff > 180.0 { diff - 360.0 } else { diff };
            q.lean += (diff * (dt / 0.35).min(1.0)).clamp(-90.0 * dt, 90.0 * dt);
        }
        self.update_hold(dt);
        if self.shown_at.is_some() {
            self.cycle = (self.cycle + dt * 1000.0 * self.speed / FLAP_MS).fract();
            self.flap();
        }
        if !self.holding { return; }

        // baru muncul setelah benar-benar digeser
        if self.shown_at.is_none() {
            if (self.head.0 - self.start.0).hypot(self.head.1 - self.start.1) <= 14.0 * self.d { return; }
            self.shown_at = Some(now);
            self.target = (self.head.0 - self.start.0).atan2(self.start.1 - self.head.1).to_degrees();
            (self.heading, self.anchor, self.moved_at) = (self.target, self.head, now);
            self.dropped = self.start;
        }
        self.steer(dt * 1000.0);
        self.shed();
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

    /// Jatuhkan kertas berjarak rata di sepanjang geseran, juga saat geserannya cepat.
    fn shed(&mut self) {
        let gap = DROP_GAP * self.d / self.amount;
        for _ in 0..12 {
            let (dx, dy) = (self.head.0 - self.dropped.0, self.head.1 - self.dropped.1);
            let len = dx.hypot(dy);
            if len < gap { return; }
            self.dropped = (self.dropped.0 + dx / len * gap, self.dropped.1 + dy / len * gap);
            let d = self.d;
            // tersentak berlawanan arah geseran
            let (bx, by) = (-dx / len * 110.0, -dy / len * 110.0);
            let r = &mut self.rng;
            let mut paper = Paper {
                lean: 0.0,
                p: (self.dropped.0 + r.r(-12.0, 12.0) * d, self.dropped.1 + r.r(-12.0, 12.0) * d),
                v: ((bx + r.r(-70.0, 70.0)) * d, (by + r.r(-70.0, 50.0)) * d), // piksel per detik
                born: self.now, life: r.r(1200.0, 1800.0), size: r.r(0.65, 1.05),
                angle: r.r(-35.0, 35.0), spin: r.r(-120.0, 120.0), phase: r.r(0.0, TAU),
            };
            paper.lean = paper.v.1.atan2(paper.v.0).to_degrees();
            if self.papers.len() >= ((MAX_PAPERS * self.amount) as usize).max(3) { self.papers.remove(0); }
            self.papers.push(paper);
        }
    }

    /// Letak kertas: sentakan awal yang cepat teredam, lalu terbawa angin, naik turun, dan jatuh pelan.
    fn drift(&self, q: &Paper) -> P {
        let t = (self.now - q.born) / 1000.0;
        let push = (1.0 - (-2.5 * t).exp()) / 2.5;
        let gust = (t * 2.7 + q.phase).sin() * 14.0 + (t * 5.3 + q.phase * 2.0).sin() * 5.0;
        let lift = (t * 3.9 + q.phase * 1.7).sin() * 10.0;
        (q.p.0 + q.v.0 * push + (26.0 * t * t + gust) * self.d, q.p.1 + q.v.1 * push + (16.0 * t * t + 14.0 * t + lift) * self.d)
    }

    fn draw_papers(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        for q in &self.papers {
            let age = self.now - q.born;
            let t = age / 1000.0;
            let alpha = (age / 100.0).min((q.life - age) / 600.0).clamp(0.0, 1.0);
            let (x, y) = self.drift(q);
            let turn = q.angle + q.spin * t + (t * 3.3 + q.phase).sin() * 35.0;
            let flip = 0.75 + 0.25 * (t * 4.2 + q.phase).cos().abs();
            // pose lengkungan bergulir terus, jadi kertasnya mengibas
            let pose = (t * 17.0 + q.phase / TAU * 16.0) as usize % self.talisman.len();
            let s = PAPER_H * self.d * q.size / PAPER_SRC;
            let ts = Transform::from_translate(x - ox, y - oy)
                .pre_concat(Transform::from_rotate(turn))
                .pre_scale(s * flip, s)
                .pre_translate(-40.0, -75.0);
            let flicker = 0.8 + 0.2 * (self.now / 90.0 + q.phase).sin();
            // angin emas: ekornya selalu berlawanan dengan arah terbang kertas
            let gale = 0.56 * self.d * q.size;
            let wind = Transform::from_translate(x - ox, y - oy)
                .pre_concat(Transform::from_rotate(q.lean))
                .pre_scale(0.55 * gale, 0.85 * gale) // ekor dibuat pendek
                .pre_translate(-140.0, -50.0);
            let paint = PixmapPaint { opacity: alpha, quality: FilterQuality::Bilinear, ..Default::default() };
            let step = (t * 20.0 + q.phase * 3.0) as usize % self.wind.len();
            pm.draw_pixmap(0, 0, self.wind[step].as_ref(), &paint, wind, None);
            // aura digambar 1,5x lebih luas dari kertasnya
            let halo = ts.pre_translate(40.0, 75.0).pre_scale(1.5, 1.5).pre_translate(-40.0, -75.0);
            for (img, a, ts) in [(&self.glow[pose], 0.55 * alpha * flicker, halo), (&self.talisman[pose], alpha, ts)] {
                let paint = PixmapPaint { opacity: a, quality: FilterQuality::Bilinear, ..Default::default() };
                pm.draw_pixmap(0, 0, img.as_ref(), &paint, ts, None);
            }
        }
    }

    /// Titik-titik yang membatasi area gambar.
    pub fn points(&self) -> impl Iterator<Item = P> + '_ {
        let (x, y) = self.head;
        let r = 210.0 * self.d; // cukup untuk sayap dan aura di segala arah hadap
        let start = self.start;
        let hold = (self.hold_age >= 0.0).then_some(()).into_iter().flat_map(move |_| [(start.0 - r, start.1 - r), (start.0 + r, start.1 + r)]);
        let bird = self.shown_at.into_iter().flat_map(move |_| [(x - r, y - r), (x + r, y + r)]);
        let r = 90.0 * self.d;
        bird.chain(hold).chain(self.papers.iter().flat_map(move |q| {
            let (x, y) = self.drift(q);
            [(x - r, y - r), (x + r, y + r)]
        }))
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        self.draw_papers(pm, ox, oy); // di belakang burung
        let fade = self.released_at.map_or(1.0, |t| (1.0 - (self.now - t) / FADE_MS).clamp(0.0, 1.0));
        self.draw_hold(pm, ox, oy, fade);
        let Some(shown) = self.shown_at else { return };
        let alpha = fade * ((self.now - shown) / 140.0).clamp(0.0, 1.0);
        if alpha <= 0.0 { return; }
        let s = WINGSPAN * self.d / SPAN_SRC;
        let ts = Transform::from_translate(self.head.0 - ox, self.head.1 - oy)
            .pre_concat(Transform::from_rotate(self.heading))
            .pre_scale(s, s)
            .pre_translate(-PIVOT.0, -PIVOT.1);
        blit(pm, &self.flapped, alpha, ts);
    }

    /// Susun aura, burung, dan urat emas jadi satu gambar, lalu tekuk sekali lewat kisi segitiga.
    fn flap(&mut self) {
        let wave = |ms: f32| (self.now / ms * TAU).sin();
        let mut flat = Pixmap::new(FW, FH).unwrap();
        let one = Transform::identity(); // aura dan emas sudah 480x460
        let frame = (self.now / 90.0) as usize % 4; // lidah api berganti tiap 90 ms
        blit(&mut flat, &self.auras[(frame + 2) % 4], 0.5, Transform::from_translate(3.0 * wave(900.0), 0.0));
        blit(&mut flat, &self.auras[frame], 1.0, one);
        blit(&mut flat, &self.bird, 1.0, Transform::from_scale(0.5, 0.5));
        blit(&mut flat, &self.gold, 0.5 + 0.2 * wave(1100.0), one);

        let mut p = self.cycle * TAU;
        p += 0.35 * p.sin(); // turun lebih cepat daripada naik
        let (up, late) = (p.sin(), (p - 0.9).sin());
        let (root, tip) = (-0.36 + 0.66 * up, -0.25 + 0.45 * late);
        let bend = |(x, y): P| -> P {
            let dx = x - 240.0;
            let side = if dx < 0.0 { -1.0 } else { 1.0 };
            let tail = ((y - 205.0) / 40.0).clamp(0.0, 1.0) * ((80.0 - dx.abs()) / 40.0).clamp(0.0, 1.0);
            let (ax, ay) = (dx.abs() - 22.0, 165.0 - y);
            let a = (root + tip * (ax / 200.0).clamp(0.0, 1.0)) * (ax / 55.0).clamp(0.0, 1.0) * (1.0 - tail);
            let (sin, cos) = a.sin_cos();
            let v = ((y - 215.0) / 110.0).clamp(0.0, 1.0) * tail;
            let nx = if ax > 0.0 { 240.0 + side * (22.0 + ax * cos - ay * sin) } else { x };
            let ny = if ax > 0.0 { 165.0 - (ax * sin + ay * cos) } else { y };
            (nx + 8.0 * (p - 2.0).sin() * v * v, ny + 9.0 * up)
        };
        self.flapped.fill(Color::TRANSPARENT);
        let (cw, ch) = (FW as f32 / COLS as f32, FH as f32 / ROWS as f32);
        for row in 0..ROWS {
            for col in 0..COLS {
                let (x, y) = (col as f32 * cw, row as f32 * ch);
                let q = [(x, y), (x + cw, y), (x + cw, y + ch), (x, y + ch)];
                let d = q.map(&bend);
                for [a, b, c] in [[0, 1, 3], [1, 2, 3]] {
                    triangle(&flat, &mut self.flapped, [q[a], q[b], q[c]], [d[a], d[b], d[c]]);
                }
            }
        }
    }

    fn update_hold(&mut self, dt: f32) {
        if self.hold_age < 0.0 {
            if self.shown_at.is_some() || !self.hold_at.is_some_and(|t| self.now - t >= HOLD_MS) { return; }
            self.hold_age = 0.0;
        }
        let ms = dt * 1000.0;
        self.hold_age += ms;
        if self.shown_at.is_some() {
            self.hold_fade = (self.hold_fade - ms / 250.0).max(0.0);
            if self.hold_fade == 0.0 { self.hold_age = -1.0; return; }
        }
        self.spawn_in -= ms;
        if self.holding && self.spawn_in <= 0.0 && self.hold_age < EMERGE_MS - SUCK_MS / 2.0 {
            self.spawn_in = 220.0 / self.amount;
            self.sucked.push((self.rng.r(0.0, TAU), self.rng.r(0.8, 1.2), 0.0));
        }
        for q in &mut self.sucked { q.2 += ms; }
        self.sucked.retain(|q| q.2 < SUCK_MS);
    }

    /// Pusaran hitam emas yang menyedot jimat, lalu satu jimat besar beraura.
    fn draw_hold(&self, pm: &mut Pixmap, ox: f32, oy: f32, fade: f32) {
        if self.hold_age < 0.0 { return; }
        let alpha = fade * self.hold_fade * (self.hold_age / 250.0).min(1.0);
        if alpha <= 0.0 { return; }
        let d = self.d;
        let (cx, cy) = (self.start.0 - ox, self.start.1 - oy);
        let born = ((self.hold_age - EMERGE_MS) / 400.0).clamp(0.0, 1.0);
        // pusaran api hitam emas, muncul membesar lalu sedikit mengecil saat jimat besar lahir
        let t = self.hold_age / 1000.0;
        if let Some(fire) = vortex(&self.noise, t) {
            let grow = 0.6 + 0.4 * smooth(self.hold_age / 350.0);
            let side = 420.0 * d * grow * (1.0 - 0.12 * born);
            stretch(pm, &fire, cx - side / 2.0, cy - side / 2.0, side, alpha, false);
        }
        for &(angle, size, age) in &self.sucked {
            let f = age / SUCK_MS;
            let r = 130.0 * d * (1.0 - f * f);
            let a = angle + f * 4.5;
            let s = 56.0 * d * size * (1.0 - 0.9 * f) / 150.0;
            let ts = Transform::from_translate(cx + a.cos() * r, cy + a.sin() * r)
                .pre_concat(Transform::from_rotate(a.to_degrees() + 20.0))
                .pre_scale(s, s)
                .pre_translate(-40.0, -75.0);
            blit(pm, &self.talisman[0], alpha * (f * 6.0).min(1.0), ts);
        }
        if born <= 0.0 { return; }
        let pop = 1.0 - (1.0 - born) * (1.0 - born) + 0.15 * (born * 3.1416).sin();
        let base = Transform::from_translate(cx, cy + (t * 3.0).sin() * 4.0 * d).pre_scale(pop * d, pop * d);
        for k in 0..8usize {
            let side = if k % 2 == 0 { -1.0 } else { 1.0 };
            let ts = base
                .pre_translate(side * 30.0, 70.0 - (k / 2) as f32 * 42.0)
                .pre_concat(Transform::from_rotate(90.0 + side * 14.0))
                .pre_scale(0.55, 0.6)
                .pre_translate(-140.0, -50.0);
            blit(pm, &self.wind[((t * 20.0) as usize + k * 3) % self.wind.len()], alpha * born, ts);
        }
        let ts = base.pre_translate(-36.0, -92.0).pre_scale(72.0 / self.big.width() as f32, 184.0 / self.big.height() as f32);
        blit(pm, &self.big, alpha * born, ts);
    }
}

/// Pusaran api hitam emas, sejenis dengan api jam Firefly tetapi penuh sampai ke tengah.
/// Jari-jari 1.0 = tepi kanvas. Seluruh pola berputar searah jarum jam.
fn vortex(map: &[f32], time: f32) -> Option<Pixmap> {
    let mut pm = Pixmap::new(VORTEX as u32, VORTEX as u32)?;
    let half = VORTEX as f32 / 2.0;
    let spin = time * SPIN; // putaran per detik
    for (i, px) in pm.data_mut().chunks_exact_mut(4).enumerate() {
        let x = ((i % VORTEX) as f32 + 0.5 - half) / half;
        let y = ((i / VORTEX) as f32 + 0.5 - half) / half;
        let r = x.hypot(y);
        if r >= 1.0 { continue; }
        let turn = y.atan2(x) / TAU - spin; // kelipatan 256 membuat sambungannya tidak terlihat
        // lidah api dipelintir menurut jari-jari dan menjalar ke luar
        let a = sample(map, (turn + r * 0.55) * 512.0, r * 150.0 - time * 55.0);
        let b = sample(map, (turn + r * 0.9) * 768.0, r * 230.0 - time * 90.0 + 90.0);
        // di dekat pusat koordinat sudut akan mengerucut, jadi dipakai pusaran pada bidang datar
        let (sin, cos) = ((turn + r * 0.8) * TAU).sin_cos();
        let core = sample(map, r * cos * 150.0 + 37.0, r * sin * 150.0 - time * 12.0);
        let blend = smooth((r - 0.08) / 0.4);
        let flame = core + (a * 0.65 + b * 0.35 - core) * blend;
        // tepi luar bergerigi; bagian dalam penuh tanpa lubang
        let reach = 0.68 + (flame - 0.5) * 0.9;
        let body = smooth((reach + 0.17 - r) / 0.3) * smooth((1.0 - r) / 0.1);
        let alpha = (body * (0.75 + 1.3 * smooth((flame - 0.3) / 0.4))).min(1.0).max(0.97 * smooth((0.62 - r) / 0.2));
        if alpha <= 0.004 { continue; }
        // hitam -> perunggu tua -> emas -> emas pucat di inti lidah
        let heat = smooth((flame - 0.41) / 0.3) * (1.0 - 0.3 * smooth((r - 0.7) / 0.3));
        let stops = [[8.0, 5.0, 1.0], [92.0, 54.0, 2.0], [238.0, 176.0, 38.0], [255.0, 240.0, 180.0]];
        let k = heat * 2.999;
        let (n, f) = (k as usize, k.fract());
        for c in 0..3 { px[c] = ((stops[n][c] + (stops[n + 1][c] - stops[n][c]) * f) * alpha) as u8; }
        px[3] = (alpha * 255.0) as u8;
    }
    Some(pm)
}

fn blit(dst: &mut Pixmap, src: &Pixmap, opacity: f32, ts: Transform) {
    let paint = PixmapPaint { opacity: opacity.clamp(0.0, 1.0), quality: FilterQuality::Bilinear, ..Default::default() };
    dst.draw_pixmap(0, 0, src.as_ref(), &paint, ts, None);
}

/// Petakan segitiga `s` di gambar sumber ke segitiga `d` di tujuan (piksel terdekat).
/// Piksel di tepi bersama diambil yang paling pekat, supaya tidak ada sambungan.
fn triangle(src: &Pixmap, dst: &mut Pixmap, s: [P; 3], d: [P; 3]) {
    let (w, h) = (src.width() as i32, src.height() as i32);
    let det = (d[1].1 - d[2].1) * (d[0].0 - d[2].0) + (d[2].0 - d[1].0) * (d[0].1 - d[2].1);
    if det.abs() < 1e-3 { return; }
    let lo = |a: f32, b: f32, c: f32| a.min(b).min(c).floor().max(0.0) as i32;
    let hi = |a: f32, b: f32, c: f32, n: i32| (a.max(b).max(c).ceil() as i32).min(n - 1);
    let from = src.data();
    let to = dst.data_mut();
    for y in lo(d[0].1, d[1].1, d[2].1)..=hi(d[0].1, d[1].1, d[2].1, h) {
        for x in lo(d[0].0, d[1].0, d[2].0)..=hi(d[0].0, d[1].0, d[2].0, w) {
            let (px, py) = (x as f32 + 0.5 - d[2].0, y as f32 + 0.5 - d[2].1);
            let a = ((d[1].1 - d[2].1) * px + (d[2].0 - d[1].0) * py) / det;
            let b = ((d[2].1 - d[0].1) * px + (d[0].0 - d[2].0) * py) / det;
            let c = 1.0 - a - b;
            if a < -0.002 || b < -0.002 || c < -0.002 { continue; }
            let sx = ((a * s[0].0 + b * s[1].0 + c * s[2].0) as i32).clamp(0, w - 1);
            let sy = ((a * s[0].1 + b * s[1].1 + c * s[2].1) as i32).clamp(0, h - 1);
            let (i, o) = (((sy * w + sx) * 4) as usize, ((y * w + x) * 4) as usize);
            if from[i + 3] > to[o + 3] { to[o..o + 4].copy_from_slice(&from[i..i + 4]); }
        }
    }
}
