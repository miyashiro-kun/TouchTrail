//! Circular Audio Spectrum: cincin bar saat klik / tahan, dan bar visualizer di sepanjang seretan.
//! Bar mengikuti suara yang sedang diputar komputer (loopback WASAPI, hanya diolah di memori).
use crate::mask::solid;
use cpal::{traits::{DeviceTrait, HostTrait, StreamTrait}, FromSample, SizedSample};
use std::{collections::VecDeque, f32::consts::TAU, sync::{atomic::{AtomicBool, Ordering::SeqCst}, Arc, Mutex}, time::Instant};
use tiny_skia::*;

pub const BANDS: usize = 24;
const BARS: usize = BANDS * 2; // cincin dicerminkan kiri-kanan
const FFT: usize = 2048;
const TRAIL_LIFE: f32 = 0.55;
const BURST_LIFE: f32 = 0.6;

struct Samples { data: VecDeque<f32>, at: Instant }

struct Audio {
    _stream: cpal::Stream,
    samples: Arc<Mutex<Samples>>,
    failed: Arc<AtomicBool>,
    rate: f32,
    device: String,
}

fn output_name() -> Option<String> {
    cpal::default_host().default_output_device()?.name().ok()
}

fn stream<T: SizedSample>(dev: &cpal::Device, cfg: &cpal::StreamConfig, samples: Arc<Mutex<Samples>>, failed: Arc<AtomicBool>) -> Option<cpal::Stream>
where f32: FromSample<T> {
    let channels = cfg.channels.max(1) as usize;
    // input stream pada perangkat output = loopback di WASAPI
    dev.build_input_stream(cfg, move |input: &[T], _: &cpal::InputCallbackInfo| {
        let Ok(mut s) = samples.lock() else { return };
        for frame in input.chunks(channels) {
            let sum: f32 = frame.iter().map(|&v| <f32 as FromSample<T>>::from_sample_(v)).sum();
            s.data.push_back(sum / channels as f32);
        }
        while s.data.len() > FFT { s.data.pop_front(); }
        s.at = Instant::now();
    }, move |_| failed.store(true, SeqCst), None).ok()
}

impl Audio {
    fn open() -> Option<Audio> {
        let dev = cpal::default_host().default_output_device()?;
        let supported = dev.default_output_config().ok()?;
        let cfg = supported.config();
        let samples = Arc::new(Mutex::new(Samples { data: VecDeque::with_capacity(FFT * 2), at: Instant::now() }));
        let failed = Arc::new(AtomicBool::new(false));
        let (s, f) = (samples.clone(), failed.clone());
        let stream = match supported.sample_format() {
            cpal::SampleFormat::F32 => stream::<f32>(&dev, &cfg, s, f),
            cpal::SampleFormat::I16 => stream::<i16>(&dev, &cfg, s, f),
            cpal::SampleFormat::I32 => stream::<i32>(&dev, &cfg, s, f),
            _ => None,
        }?;
        stream.play().ok()?;
        Some(Audio { _stream: stream, samples, failed, rate: cfg.sample_rate.0 as f32, device: dev.name().ok()? })
    }

    /// Level 0..1 untuk tiap pita frekuensi (Goertzel, skala logaritmik 50 Hz - 12 kHz).
    fn bands(&self) -> [f32; BANDS] {
        let mut out = [0.0; BANDS];
        let buf: Vec<f32> = {
            let Ok(s) = self.samples.lock() else { return out };
            // loopback tidak mengirim data saat hening, jadi data lama dianggap diam
            if s.at.elapsed().as_millis() > 150 || s.data.len() < FFT { return out; }
            s.data.iter().enumerate()
                .map(|(i, v)| v * (0.5 - 0.5 * (TAU * i as f32 / FFT as f32).cos()))
                .collect()
        };
        for (b, level) in out.iter_mut().enumerate() {
            let hz = 50.0 * 240f32.powf(b as f32 / (BANDS - 1) as f32);
            let k = 2.0 * (TAU * hz / self.rate).cos();
            let (mut s1, mut s2) = (0.0f32, 0.0f32);
            for &x in &buf { (s1, s2) = (x + k * s1 - s2, s1); }
            let amp = (s1 * s1 + s2 * s2 - k * s1 * s2).max(0.0).sqrt() * 4.0 / FFT as f32;
            // nada tinggi aslinya lebih lemah, jadi diangkat sedikit
            let db = 20.0 * amp.max(1e-6).log10() + b as f32 * 0.8;
            *level = ((db + 54.0) / 46.0).clamp(0.0, 1.0);
        }
        out
    }
}

struct Ring { x: f32, y: f32, held: f32 }
struct Burst { x: f32, y: f32, r: f32, age: f32 }
struct Sample { x: f32, y: f32, nx: f32, ny: f32, band: usize, age: f32 }

pub struct Spectrum {
    d: f32,
    audio: Option<Audio>,
    check: f32, // hitung mundur pemeriksaan perangkat audio
    level: [f32; BANDS],
    time: f32,
    kick: f32, // hentakan saat klik, supaya tetap hidup tanpa musik
    ring: Option<Ring>,
    touched: bool,
    bursts: Vec<Burst>,
    trail: VecDeque<Sample>,
    last: (f32, f32),
    count: usize,
}

impl Spectrum {
    pub fn set_scale(&mut self, d: f32) { self.d = d; }

    /// Level suara sistem saat ini per pita, 0..1 (nol bila tidak sedang menangkap).
    pub fn levels(&self) -> [f32; BANDS] { self.audio.as_ref().map_or([0.0; BANDS], |a| a.bands()) }

    pub fn new(d: f32) -> Self {
        Spectrum { d, audio: None, check: 0.0, level: [0.0; BANDS], time: 0.0, kick: 0.0,
                   ring: None, touched: false, bursts: Vec::new(), trail: VecDeque::new(), last: (0.0, 0.0), count: 0 }
    }

    /// Tangkap audio hanya saat trail ini dipilih. Ikut pindah jika perangkat output diganti.
    pub fn listen(&mut self, on: bool, dt: f32) {
        if !on { self.audio = None; self.check = 0.0; return; }
        self.check -= dt;
        if self.check > 0.0 { return; }
        self.check = 2.0;
        let stale = match &self.audio {
            Some(a) => a.failed.load(SeqCst) || output_name().as_deref() != Some(a.device.as_str()),
            None => true,
        };
        if stale { self.audio = None; self.audio = Audio::open(); }
    }

    pub fn clear(&mut self) {
        self.ring = None;
        self.touched = false;
        self.bursts.clear();
        self.trail.clear();
    }

    fn radius(&self, held: f32) -> f32 {
        let grow = (held / 0.18).min(1.0);
        // membesar halus saat ditahan lama
        (16.0 + 10.0 * grow + 8.0 * (held / 2.0).min(1.0)) * self.d
    }

    pub fn drag(&mut self, x: f32, y: f32, start: bool) {
        self.touched = true;
        if start || self.ring.is_none() {
            self.ring = Some(Ring { x, y, held: 0.0 });
            self.bursts.push(Burst { x, y, r: 10.0 * self.d, age: 0.0 });
            self.kick = 1.0;
            self.last = (x, y);
            return;
        }
        if let Some(r) = &mut self.ring { (r.x, r.y) = (x, y); }
        // sampel trail berjarak tetap supaya rapat barnya tidak tergantung kecepatan mouse
        let step = 9.0 * self.d;
        let (dx, dy) = (x - self.last.0, y - self.last.1);
        let dist = (dx * dx + dy * dy).sqrt();
        if dist < step { return; }
        let n = (dist / step) as usize;
        let (ux, uy) = (dx / dist, dy / dist);
        let (ox, oy) = self.last;
        for i in n.saturating_sub(100) + 1..=n {
            let at = i as f32 * step;
            self.trail.push_back(Sample { x: ox + ux * at, y: oy + uy * at, nx: -uy, ny: ux, band: (self.count % BARS).min(BARS - 1 - self.count % BARS), age: 0.0 });
            self.count = self.count.wrapping_add(1);
        }
        self.last = (ox + ux * n as f32 * step, oy + uy * n as f32 * step);
        while self.trail.len() > 100 { self.trail.pop_front(); }
    }

    pub fn update(&mut self, dt: f32) {
        self.time += dt;
        self.kick *= (-dt * 4.0).exp();
        // drag tidak dipanggil pada frame sebelumnya = tombol sudah dilepas
        if !std::mem::take(&mut self.touched) {
            if let Some(r) = self.ring.take() {
                self.bursts.push(Burst { x: r.x, y: r.y, r: self.radius(r.held), age: 0.0 });
                self.kick = self.kick.max((0.4 + r.held * 0.5).min(1.0));
            }
        }
        if let Some(r) = &mut self.ring { r.held += dt; }
        self.bursts.iter_mut().for_each(|b| b.age += dt);
        self.bursts.retain(|b| b.age < BURST_LIFE);
        self.trail.iter_mut().for_each(|s| s.age += dt);
        while self.trail.front().is_some_and(|s| s.age >= TRAIL_LIFE) { self.trail.pop_front(); }
        if self.ring.is_none() && self.bursts.is_empty() && self.trail.is_empty() { return; }

        let audio = self.audio.as_ref().map(|a| a.bands()).unwrap_or([0.0; BANDS]);
        for (i, v) in self.level.iter_mut().enumerate() {
            let p = i as f32;
            let idle = 0.14 + 0.08 * (self.time * 5.0 + p * 0.7).sin();
            let beat = self.kick * (0.35 + 0.35 * (self.time * 17.0 + p * 2.3).sin().abs());
            let goal = audio[i].max(idle + beat).min(1.0);
            // naik cepat, turun pelan
            let rate = if goal > *v { 30.0 } else { 9.0 };
            *v += (goal - *v) * (1.0 - (-dt * rate).exp());
        }
    }

    /// Titik untuk menghitung luas area gambar.
    pub fn points(&self) -> impl Iterator<Item = (f32, f32)> + '_ {
        let ring = self.ring.iter().map(|r| (r.x, r.y, self.radius(r.held)));
        let bursts = self.bursts.iter().map(|b| (b.x, b.y, b.r + 45.0 * self.d * b.age / BURST_LIFE));
        let circles = ring.chain(bursts).flat_map(move |(x, y, r)| {
            let e = (r + 45.0 * self.d - 68.0 * self.d).max(0.0); // bounds sudah memberi jarak 70
            [(x - e, y - e), (x + e, y + e)]
        });
        circles.chain(self.trail.iter().map(|s| (s.x, s.y)))
    }

    pub fn draw(&self, pm: &mut Pixmap, ox: f32, oy: f32) {
        let d = self.d;
        for s in &self.trail {
            let life = 1.0 - s.age / TRAIL_LIFE;
            let len = (3.0 + 24.0 * self.level[s.band]) * d * life;
            let (x, y) = (s.x - ox, s.y - oy);
            let c = color(s.band as f32 / BANDS as f32);
            line(pm, (x - s.nx * len, y - s.ny * len), (x + s.nx * len, y + s.ny * len), 4.0 * d, c, life);
        }
        if let Some(r) = &self.ring {
            let grow = (r.held / 0.18).min(1.0);
            self.circle(pm, r.x - ox, r.y - oy, self.radius(r.held), grow, grow, r.held * 0.7);
        }
        for b in &self.bursts {
            let t = b.age / BURST_LIFE;
            let e = 1.0 - (1.0 - t).powi(3);
            self.circle(pm, b.x - ox, b.y - oy, b.r + 45.0 * d * e, 1.0 - 0.6 * t, 1.0 - t, 0.0);
        }
    }

    /// Lingkaran dengan bar memancar keluar.
    fn circle(&self, pm: &mut Pixmap, x: f32, y: f32, r: f32, size: f32, alpha: f32, spin: f32) {
        let d = self.d;
        if let Some(path) = PathBuilder::from_circle(x, y, (r - 4.0 * d).max(1.0)) {
            let stroke = Stroke { width: 1.5 * d, ..Default::default() };
            pm.stroke_path(&path, &solid(255, 255, 255, 0.55 * alpha), &stroke, Transform::identity(), None);
        }
        for i in 0..BARS {
            let band = if i < BANDS { i } else { BARS - 1 - i };
            let a = i as f32 / BARS as f32 * TAU + spin - TAU / 4.0;
            let (sin, cos) = a.sin_cos();
            let len = (2.0 + 30.0 * self.level[band]) * d * size;
            line(pm, (x + cos * r, y + sin * r), (x + cos * (r + len), y + sin * (r + len)), 2.8 * d, color(band as f32 / BANDS as f32), alpha);
        }
    }
}

/// Gradasi toska (bass) ke ungu-merah muda (treble).
fn color(t: f32) -> [u8; 3] {
    let mix = |a: f32, b: f32| (a + (b - a) * t) as u8;
    [mix(0.0, 255.0), mix(230.0, 70.0), mix(200.0, 210.0)]
}

fn line(pm: &mut Pixmap, a: (f32, f32), b: (f32, f32), width: f32, c: [u8; 3], alpha: f32) {
    let mut p = PathBuilder::new();
    p.move_to(a.0, a.1);
    p.line_to(b.0, b.1);
    if let Some(path) = p.finish() {
        let stroke = Stroke { width, line_cap: LineCap::Round, ..Default::default() };
        pm.stroke_path(&path, &solid(c[0], c[1], c[2], alpha), &stroke, Transform::identity(), None);
    }
}
