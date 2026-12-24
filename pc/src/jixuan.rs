//! Ji Xuan: burung hitam berurat emas yang mengepak saat digeser, diselimuti aura asap hitam
//! dan pendar emas tipis pada uratnya. Saat digeser, kertas jimat hitam berjatuhan di belakangnya. Tidak bergantung pada Windows.
//! Ketuk dan tahan diam belum punya efek.
use crate::mask::Rng;
use std::f32::consts::TAU;
use tiny_skia::*;

type P = (f32, f32);

/// Urutan kepakan: (frame di lembar, mulai 0; lama tampil dalam ms).
/// Frame 4, 5, 8, 12 tidak dipakai: gerak sayapnya mundur, melompat, atau kembar.
const FLAP: [(usize, f32); 8] = [
    (0, 95.0), (1, 75.0), (2, 70.0), (5, 75.0), (6, 80.0), // turun
    (8, 100.0), (9, 75.0), (10, 85.0), // naik
];
const FADE_MS: f32 = 450.0;
const WINGSPAN: f32 = 240.0; // lebar burung di layar (dp)
/// Ukuran satu frame, dan titik tengah badan di dalamnya.
const FW: u32 = 480;
const FH: u32 = 460;
const PIVOT: P = (240.0, 185.0);
const SPAN_SRC: f32 = 440.0; // bentang sayap di gambar
const DROP_GAP: f32 = 48.0; // jarak geser antar kertas (dp)
const MAX_PAPERS: usize = 40;
const PAPER_H: f32 = 32.0; // tinggi kertas di layar (dp), kira-kira sebesar kepala burung
const PAPER_SRC: f32 = 112.0; // tinggi kertas di tiap sel 80x150

struct Paper { p: P, v: P, born: f32, life: f32, size: f32, angle: f32, spin: f32, phase: f32, lean: f32 } // lean = arah ekor angin (derajat)

pub struct JiXuan {
    d: f32,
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
            bird: frames(include_bytes!("../assets/jixuan_bird.webp"), 4, 3),
            aura: frames(include_bytes!("../assets/jixuan_aura.webp"), 4, 3),
            gold: frames(include_bytes!("../assets/jixuan_gold.webp"), 4, 3),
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
    }

    /// Dipanggil selama tombol kiri ditahan; first = baru ditekan.
    pub fn drag(&mut self, x: f32, y: f32, first: bool) {
        self.pressed = true;
        if first || !self.holding {
            self.holding = true;
            self.start = (x, y);
            (self.shown_at, self.released_at) = (None, None);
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
        if self.released_at.is_some_and(|t| now - t >= FADE_MS) {
            (self.shown_at, self.released_at) = (None, None);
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
        let gap = DROP_GAP * self.d;
        for _ in 0..24 {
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
                born: self.now, life: r.r(1700.0, 2500.0), size: r.r(0.65, 1.05),
                angle: r.r(-35.0, 35.0), spin: r.r(-120.0, 120.0), phase: r.r(0.0, TAU),
            };
            paper.lean = paper.v.1.atan2(paper.v.0).to_degrees();
            if self.papers.len() >= MAX_PAPERS { self.papers.remove(0); }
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
        let bird = self.shown_at.into_iter().flat_map(move |_| [(x - r, y - r), (x + r, y + r)]);
        let r = 90.0 * self.d;
        bird.chain(self.papers.iter().flat_map(move |q| {
            let (x, y) = self.drift(q);
            [(x - r, y - r), (x + r, y + r)]
        }))
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        self.draw_papers(pm, ox, oy); // di belakang burung
        let Some(shown) = self.shown_at else { return };
        let fade = self.released_at.map_or(1.0, |t| (1.0 - (self.now - t) / FADE_MS).clamp(0.0, 1.0));
        let alpha = fade * ((self.now - shown) / 140.0).clamp(0.0, 1.0);
        if alpha <= 0.0 { return; }
        let head = (self.head.0 - ox, self.head.1 - oy);
        let mut t = self.now % FLAP.iter().map(|f| f.1).sum::<f32>();
        let frame = FLAP.iter().find(|f| { let now = t < f.1; t -= f.1; now }).map_or(0, |f| f.0);
        let s = WINGSPAN * self.d / SPAN_SRC;
        let wave = |ms: f32| (self.now / ms * TAU).sin();

        // aura: asap pekat menempel badan, lalu lapisan tipis yang mengembang dan bergoyang
        let sway = 3.0 * wave(900.0) * self.d;
        self.sprite(pm, &self.aura[frame], (head.0 + sway, head.1), s * (1.07 + 0.03 * wave(700.0)), 2.0, 0.5 * alpha);
        self.sprite(pm, &self.aura[frame], head, s * (1.0 + 0.02 * wave(520.0)), 2.0, alpha);
        self.sprite(pm, &self.bird[frame], head, s, 1.0, alpha);
        // urat emas berdenyut pelan
        self.sprite(pm, &self.gold[frame], head, s, 2.0, alpha * (0.5 + 0.2 * wave(1100.0)));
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
}
