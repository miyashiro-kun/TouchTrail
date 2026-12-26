//! Lagu dari file milik pengguna: berbunyi selama tombol kiri ditahan (bukan klik singkat), jeda saat dilepas,
//! lalu lanjut dari posisi terakhir pada tekan berikutnya. Klik singkat memakai piano.
//! Bawaan: assets/robin.mp3. Bisa diganti dengan robin.mp3 (atau .m4a .wav .flac .ogg)
//! di samping exe atau di %APPDATA%\TouchTrail.
use cpal::{traits::{DeviceTrait, HostTrait, StreamTrait}, FromSample, SizedSample};
use std::{fs::File, io::Cursor, path::{Path, PathBuf}, sync::{atomic::{AtomicBool, Ordering::SeqCst}, Arc, Mutex, OnceLock}, thread};
use symphonia::core::{audio::SampleBuffer, codecs::CODEC_TYPE_NULL, errors::Error, io::{MediaSource, MediaSourceStream}, probe::Hint};

const FADE: f32 = 0.008; // detik; mulus saat mulai dan jeda, tanpa bunyi "klik"

struct Clip { data: Vec<[f32; 2]>, rate: f32 }

#[derive(Default)]
struct State { pos: f64, gain: f32, playing: bool }

struct Output {
    _stream: cpal::Stream,
    failed: Arc<AtomicBool>,
    device: String,
}

pub struct Song {
    clip: Arc<OnceLock<Option<Arc<Clip>>>>, // dibaca di thread lain supaya tidak tersendat
    state: Arc<Mutex<State>>, // posisi tetap tersimpan walau perangkat ditutup
    out: Option<Output>,
}

fn find() -> Option<PathBuf> {
    let beside = std::env::current_exe().ok().and_then(|p| Some(p.parent()?.to_path_buf()));
    let data = std::env::var_os("APPDATA").map(|p| PathBuf::from(p).join("TouchTrail"));
    for dir in [beside, data].into_iter().flatten() {
        for ext in ["mp3", "m4a", "wav", "flac", "ogg"] {
            let path = dir.join(format!("robin.{ext}"));
            if path.is_file() { return Some(path); }
        }
    }
    None
}

const BUILTIN: &[u8] = include_bytes!("../assets/robin.mp3");

fn decode(path: &Path) -> Option<Clip> {
    read(Box::new(File::open(path).ok()?), path.extension().and_then(|e| e.to_str()))
}

fn builtin() -> Option<Clip> { read(Box::new(Cursor::new(BUILTIN)), Some("mp3")) }

fn read(input: Box<dyn MediaSource>, ext: Option<&str>) -> Option<Clip> {
    let source = MediaSourceStream::new(input, Default::default());
    let mut hint = Hint::new();
    if let Some(ext) = ext { hint.with_extension(ext); }
    let mut format = symphonia::default::get_probe()
        .format(&hint, source, &Default::default(), &Default::default()).ok()?.format;
    let track = format.tracks().iter().find(|t| t.codec_params.codec != CODEC_TYPE_NULL)?;
    let id = track.id;
    let mut decoder = symphonia::default::get_codecs().make(&track.codec_params, &Default::default()).ok()?;
    let (mut data, mut rate) = (Vec::new(), 0.0);
    while let Ok(packet) = format.next_packet() {
        if packet.track_id() != id { continue; }
        let audio = match decoder.decode(&packet) {
            Ok(audio) => audio,
            Err(Error::DecodeError(_)) => continue, // paket rusak dilewati
            Err(_) => break,
        };
        let spec = *audio.spec();
        rate = spec.rate as f32;
        let channels = spec.channels.count().max(1);
        let mut buf = SampleBuffer::<f32>::new(audio.capacity() as u64, spec);
        buf.copy_interleaved_ref(audio);
        data.extend(buf.samples().chunks_exact(channels).map(|f| [f[0], f[1.min(channels - 1)]]));
    }
    (!data.is_empty() && rate > 0.0).then_some(Clip { data, rate })
}

/// Isi buffer keluaran. Posisi hanya maju selagi berbunyi; di ujung lagu kembali ke awal.
fn fill<T: SizedSample + FromSample<f32>>(out: &mut [T], channels: usize, rate: f32, clip: &Clip, s: &mut State) {
    let (len, advance, ramp) = (clip.data.len(), (clip.rate / rate) as f64, 1.0 / (FADE * rate));
    for frame in out.chunks_mut(channels) {
        s.gain = if s.playing { (s.gain + ramp).min(1.0) } else { (s.gain - ramp).max(0.0) };
        let mut x = [0.0; 2];
        if s.gain > 0.0 {
            let (i, k) = (s.pos as usize % len, s.pos.fract() as f32);
            let (a, b) = (clip.data[i], clip.data[(i + 1) % len]);
            x = [0, 1].map(|c| (a[c] + (b[c] - a[c]) * k) * s.gain);
            s.pos = (s.pos + advance) % len as f64;
        }
        if channels == 1 {
            frame.fill(<T as FromSample<f32>>::from_sample_((x[0] + x[1]) / 2.0));
        } else {
            for (c, v) in frame.iter_mut().enumerate() {
                *v = <T as FromSample<f32>>::from_sample_(if c < 2 { x[c] } else { 0.0 });
            }
        }
    }
}

fn stream<T: SizedSample + FromSample<f32>>(dev: &cpal::Device, cfg: &cpal::StreamConfig, clip: Arc<Clip>, state: Arc<Mutex<State>>, failed: Arc<AtomicBool>) -> Option<cpal::Stream> {
    let channels = cfg.channels.max(1) as usize;
    let rate = cfg.sample_rate.0 as f32;
    dev.build_output_stream(cfg, move |out: &mut [T], _: &cpal::OutputCallbackInfo| {
        match state.lock() {
            Ok(mut s) => fill(out, channels, rate, &clip, &mut s),
            Err(_) => out.fill(<T as FromSample<f32>>::from_sample_(0.0)),
        }
    }, move |_| failed.store(true, SeqCst), None).ok()
}

fn open(clip: Arc<Clip>, state: Arc<Mutex<State>>) -> Option<Output> {
    let dev = cpal::default_host().default_output_device()?;
    let supported = dev.default_output_config().ok()?;
    let cfg = supported.config();
    let failed = Arc::new(AtomicBool::new(false));
    let f = failed.clone();
    let stream = match supported.sample_format() {
        cpal::SampleFormat::F32 => stream::<f32>(&dev, &cfg, clip, state, f),
        cpal::SampleFormat::I16 => stream::<i16>(&dev, &cfg, clip, state, f),
        cpal::SampleFormat::I32 => stream::<i32>(&dev, &cfg, clip, state, f),
        _ => None,
    }?;
    stream.play().ok()?;
    Some(Output { _stream: stream, failed, device: dev.name().ok()? })
}

impl Song {
    pub fn new() -> Self {
        let clip = Arc::new(OnceLock::new());
        let slot = clip.clone();
        thread::spawn(move || { let _ = slot.set(find().and_then(|p| decode(&p)).or_else(builtin).map(Arc::new)); });
        Song { clip, state: Default::default(), out: None }
    }

    fn clip(&self) -> Option<Arc<Clip>> { self.clip.get().cloned().flatten() }

    /// Buka perangkat suara, atau buka ulang bila perangkatnya diganti.
    pub fn ready(&mut self) {
        let Some(clip) = self.clip() else { return };
        let name = cpal::default_host().default_output_device().and_then(|d| d.name().ok());
        let stale = match &self.out {
            Some(o) => o.failed.load(SeqCst) || name.as_deref() != Some(o.device.as_str()),
            None => true,
        };
        if stale { self.out = None; self.out = open(clip, self.state.clone()); }
    }

    pub fn set_playing(&mut self, on: bool) {
        if let Ok(mut s) = self.state.lock() { s.playing = on; }
    }

    /// Kembali ke awal lagu.
    pub fn rewind(&mut self) {
        if let Ok(mut s) = self.state.lock() { s.pos = 0.0; }
    }

    pub fn close(&mut self) {
        self.out = None;
        if let Ok(mut s) = self.state.lock() { (s.playing, s.gain) = (false, 0.0); }
    }
}
