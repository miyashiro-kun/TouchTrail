//! Suara piano sederhana yang disintesis langsung, tanpa file audio.
use cpal::{traits::{DeviceTrait, HostTrait, StreamTrait}, FromSample, SizedSample};
use std::{f32::consts::TAU, sync::{atomic::{AtomicBool, Ordering::SeqCst}, Arc, Mutex}};

const LENGTH: f32 = 2.0; // detik
const MAX_VOICES: usize = 10;

struct Voice { freq: f32, n: u32 }
type Voices = Arc<Mutex<Vec<Voice>>>;

struct Output {
    _stream: cpal::Stream,
    voices: Voices,
    failed: Arc<AtomicBool>,
    device: String,
}

#[derive(Default)]
pub struct Piano { out: Option<Output> }

/// Satu sampel nada: beberapa harmonik, yang tinggi lebih cepat hilang.
fn tone(freq: f32, t: f32, rate: f32) -> f32 {
    const AMP: [f32; 6] = [1.0, 0.45, 0.25, 0.12, 0.07, 0.04];
    let mut sum = 0.0;
    for (i, a) in AMP.iter().enumerate() {
        let k = (i + 1) as f32;
        let f = freq * k * (1.0 + 0.0004 * k * k).sqrt(); // senar piano agak inharmonis
        if f > rate * 0.45 { break; }
        let env = (-t * (1.6 + 1.3 * i as f32)).exp();
        // dua senar yang sedikit beda nada memberi rasa piano
        sum += a * env * 0.5 * ((TAU * f * t).sin() + (TAU * f * 1.0015 * t).sin());
    }
    let attack = (t / 0.004).min(1.0);
    let release = ((LENGTH - t) / 0.15).clamp(0.0, 1.0);
    sum * attack * release
}

fn stream<T: SizedSample + FromSample<f32>>(dev: &cpal::Device, cfg: &cpal::StreamConfig, voices: Voices, failed: Arc<AtomicBool>) -> Option<cpal::Stream> {
    let channels = cfg.channels.max(1) as usize;
    let rate = cfg.sample_rate.0 as f32;
    dev.build_output_stream(cfg, move |out: &mut [T], _: &cpal::OutputCallbackInfo| {
        let mut list = voices.lock().ok();
        for frame in out.chunks_mut(channels) {
            let mut x = 0.0;
            if let Some(list) = list.as_mut() {
                for v in list.iter_mut() {
                    x += tone(v.freq, v.n as f32 / rate, rate);
                    v.n += 1;
                }
            }
            let x = x * 0.22;
            let s = <T as FromSample<f32>>::from_sample_(x / (1.0 + x.abs())); // tanpa pecah
            frame.fill(s);
        }
        if let Some(list) = list.as_mut() { list.retain(|v| (v.n as f32) < LENGTH * rate); }
    }, move |_| failed.store(true, SeqCst), None).ok()
}

fn open() -> Option<Output> {
    let dev = cpal::default_host().default_output_device()?;
    let supported = dev.default_output_config().ok()?;
    let cfg = supported.config();
    let voices: Voices = Arc::new(Mutex::new(Vec::with_capacity(MAX_VOICES + 1)));
    let failed = Arc::new(AtomicBool::new(false));
    let (v, f) = (voices.clone(), failed.clone());
    let stream = match supported.sample_format() {
        cpal::SampleFormat::F32 => stream::<f32>(&dev, &cfg, v, f),
        cpal::SampleFormat::I16 => stream::<i16>(&dev, &cfg, v, f),
        cpal::SampleFormat::I32 => stream::<i32>(&dev, &cfg, v, f),
        _ => None,
    }?;
    stream.play().ok()?;
    Some(Output { _stream: stream, voices, failed, device: dev.name().ok()? })
}

impl Piano {
    /// Buka perangkat suara, atau buka ulang bila perangkatnya diganti.
    pub fn ready(&mut self) {
        let name = cpal::default_host().default_output_device().and_then(|d| d.name().ok());
        let stale = match &self.out {
            Some(o) => o.failed.load(SeqCst) || name.as_deref() != Some(o.device.as_str()),
            None => true,
        };
        if stale { self.out = None; self.out = open(); }
    }

    pub fn play(&mut self, freq: f32) {
        self.ready();
        let Some(out) = &self.out else { return };
        let Ok(mut list) = out.voices.lock() else { return };
        if list.len() >= MAX_VOICES { list.remove(0); }
        list.push(Voice { freq, n: 0 });
    }

    pub fn close(&mut self) { self.out = None; }
}
