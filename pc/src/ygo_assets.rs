//! Gambar kartu: diunduh di thread latar, disimpan di cache disk (port YugiohAssets.kt).
use crate::mask::Rng;
use image::GenericImageView;
use std::{fs, io::Read, path::{Path, PathBuf}, sync::mpsc::{sync_channel, Receiver, SyncSender}, thread, time::{Duration, SystemTime}};
use tiny_skia::{IntSize, Pixmap};

const BACK_URL: &str = "https://static.wikia.nocookie.net/yugioh/images/9/9f/Back-DOR-VG.png";
const API_URL: &str = "https://db.ygoprodeck.com/api/v7/cardinfo.php";
const LIST_MAX_AGE: Duration = Duration::from_secs(14 * 24 * 3600);
const CACHE_MAX: u64 = 48 * 1024 * 1024;
const ELEMENTS: [&str; 10] = ["", "DARK", "LIGHT", "EARTH", "WATER", "FIRE", "WIND", "DIVINE", "SPELL", "TRAP"];

pub struct Face { pub img: Pixmap, pub element: usize }

pub struct Assets { pub faces: Receiver<Face>, pub backs: Receiver<Pixmap> }

pub fn start(seed: u32) -> Assets {
    let (face_tx, faces) = sync_channel(8); // thread menunggu bila antrean penuh
    let (back_tx, backs) = sync_channel(1);
    thread::spawn(move || work(Rng(seed | 1), face_tx, back_tx));
    Assets { faces, backs }
}

fn get(url: &str, secs: u64) -> Option<Box<dyn Read + Send + Sync>> {
    let res = ureq::get(url).set("User-Agent", "TouchTrail-PC/0.4")
        .timeout(Duration::from_secs(secs)).call().ok()?;
    Some(res.into_reader())
}

/// Ambil dari cache; unduh bila belum ada.
fn cached(path: &Path, url: &str) -> Option<Vec<u8>> {
    if let Ok(data) = fs::read(path) {
        if !data.is_empty() { return Some(data); }
    }
    let mut data = vec![];
    get(url, 20)?.take(10_000_000).read_to_end(&mut data).ok()?;
    let _ = fs::write(path, &data);
    Some(data)
}

fn decode(data: &[u8], width: u32) -> Option<Pixmap> {
    let img = image::load_from_memory(data).ok()?;
    let height = (img.height() * width / img.width().max(1)).max(1);
    let mut raw = img.resize_exact(width, height, image::imageops::FilterType::Triangle).to_rgba8().into_raw();
    for p in raw.chunks_exact_mut(4) {
        for i in 0..3 { p[i] = (p[i] as u16 * p[3] as u16 / 255) as u8; }
    }
    Pixmap::from_vec(raw, IntSize::from_wh(width, height)?)
}

/// Daftar "url<TAB>elemen", diperbarui paling cepat tiap 14 hari.
fn list(dir: &Path) -> Vec<String> {
    let path = dir.join("cards.txt");
    let old: Vec<String> = fs::read_to_string(&path).unwrap_or_default().lines().map(String::from).collect();
    let fresh = fs::metadata(&path).and_then(|m| m.modified()).ok()
        .and_then(|t| t.elapsed().ok()).is_some_and(|age| age < LIST_MAX_AGE);
    if fresh && !old.is_empty() { return old; }
    match fetch_list() {
        Some(new) if !new.is_empty() => {
            let _ = fs::write(&path, new.join("\n"));
            new
        }
        _ => old,
    }
}

fn fetch_list() -> Option<Vec<String>> {
    let json: serde_json::Value = serde_json::from_reader(std::io::BufReader::new(get(API_URL, 90)?)).ok()?;
    let mut out = vec![];
    for card in json["data"].as_array()? {
        if card["name"].as_str().map(str::trim) == Some("???") { continue; }
        // Spell dan Trap tidak punya "attribute"
        let element = match card["frameType"].as_str() {
            Some("spell") => "SPELL",
            Some("trap") => "TRAP",
            _ => card["attribute"].as_str().unwrap_or(""),
        };
        for img in card["card_images"].as_array().into_iter().flatten() {
            if let Some(url) = img["image_url"].as_str() { out.push(format!("{url}\t{element}")); }
        }
    }
    Some(out)
}

fn trim(dir: &Path) {
    let Ok(entries) = fs::read_dir(dir) else { return };
    let mut files: Vec<(SystemTime, u64, PathBuf)> = entries.flatten()
        .filter(|e| e.file_name().to_string_lossy().starts_with("f_"))
        .filter_map(|e| { let m = e.metadata().ok()?; Some((m.modified().ok()?, m.len(), e.path())) })
        .collect();
    let mut total: u64 = files.iter().map(|f| f.1).sum();
    if total <= CACHE_MAX { return; }
    files.sort();
    for (_, len, path) in files {
        if total <= CACHE_MAX * 8 / 10 { break; }
        total -= len;
        let _ = fs::remove_file(path);
    }
}

fn work(mut rng: Rng, faces: SyncSender<Face>, backs: SyncSender<Pixmap>) {
    let base = std::env::var_os("LOCALAPPDATA").map(PathBuf::from).unwrap_or_else(std::env::temp_dir);
    let dir = base.join("TouchTrail").join("ygo");
    let _ = fs::create_dir_all(&dir);
    let (mut cards, mut have_back, mut fails, mut count) = (Vec::<String>::new(), false, 0, 0);
    loop {
        if !have_back {
            let path = dir.join("back.png");
            let data = cached(&path, BACK_URL).or_else(|| cached(&path, &format!("{BACK_URL}/revision/latest")));
            match data.and_then(|d| decode(&d, 128)) {
                Some(img) => have_back = backs.send(img).is_ok(),
                None => { let _ = fs::remove_file(path); }
            }
        }
        if cards.is_empty() { cards = list(&dir); }
        if cards.is_empty() {
            thread::sleep(Duration::from_secs(60)); // tanpa internet: coba lagi nanti
            continue;
        }
        let row = &cards[(rng.f() * cards.len() as f32) as usize % cards.len()];
        let (url, name) = row.split_once('\t').unwrap_or((row, ""));
        let element = ELEMENTS.iter().position(|e| e.eq_ignore_ascii_case(name.trim())).unwrap_or(0);
        let key: String = url.rsplit('/').next().unwrap_or("").chars()
            .filter(|c| c.is_ascii_alphanumeric() || *c == '.').collect();
        let path = dir.join(format!("f_{key}"));
        match cached(&path, url).and_then(|d| decode(&d, 128)) {
            Some(img) => {
                fails = 0;
                if faces.send(Face { img, element }).is_err() { return; }
                count += 1;
                if count % 25 == 0 { trim(&dir); }
            }
            None => {
                let _ = fs::remove_file(path);
                fails += 1;
                if fails >= 3 { fails = 0; thread::sleep(Duration::from_secs(60)); }
            }
        }
    }
}
