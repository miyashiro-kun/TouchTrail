//! Hook mouse global (di thread sendiri agar kursor tidak tersendat).
use std::{mem::zeroed, ptr::null_mut, sync::{atomic::{AtomicBool, Ordering::SeqCst}, Mutex}, thread};
use windows_sys::Win32::{
    Foundation::{LPARAM, LRESULT, WPARAM},
    System::LibraryLoader::GetModuleHandleW,
    UI::{HiDpi::GetDpiForSystem, Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
};

pub enum Ev { Open(i32, i32), Press(i32), Release(i32, i32), Wheel(i32), Cancel, Toggle, Select(usize), Set(usize, f32), Reset, Commit, ResetTune }

pub static ENABLED: AtomicBool = AtomicBool::new(true);
pub static MENU_OPEN: AtomicBool = AtomicBool::new(false);
pub static OBS: AtomicBool = AtomicBool::new(false);

struct State { events: Vec<Ev>, gesture: Option<(i32, i32)>, swallowed: u8 }
static STATE: Mutex<State> = Mutex::new(State { events: Vec::new(), gesture: None, swallowed: 0 });

pub fn take() -> Vec<Ev> {
    std::mem::take(&mut STATE.lock().unwrap().events)
}

pub fn push(ev: Ev) {
    STATE.lock().unwrap().events.push(ev);
}

pub fn down(key: u16) -> bool {
    unsafe { GetAsyncKeyState(key as i32) < 0 }
}

/// true = event ditelan, tidak diteruskan ke aplikasi lain.
unsafe fn handle(msg: u32, m: &MSLLHOOKSTRUCT) -> bool {
    let mut s = STATE.lock().unwrap();
    let open = MENU_OPEN.load(SeqCst);
    let (x, y) = (m.pt.x, m.pt.y);
    match msg {
        WM_LBUTTONDOWN | WM_RBUTTONDOWN => {
            let left = msg == WM_LBUTTONDOWN;
            let bit = if left { 1 } else { 2 };
            if open {
                s.swallowed |= bit;
                s.events.push(if left { Ev::Press(y) } else { Ev::Cancel });
                return true;
            }
            // Alt + Z + klik kiri: urutan nada diulang dari awal; klik ditelan
            if left && ENABLED.load(SeqCst) && down(VK_MENU) && down(b'Z' as u16) {
                s.swallowed |= bit;
                s.events.push(Ev::ResetTune);
                return true;
            }
            // tombol kedua ditekan saat tombol pertama masih ditahan
            if ENABLED.load(SeqCst) && down(if left { VK_RBUTTON } else { VK_LBUTTON }) {
                s.swallowed |= bit;
                s.gesture = Some((x, y));
                return true;
            }
            false
        }
        WM_LBUTTONUP | WM_RBUTTONUP => {
            let bit = if msg == WM_LBUTTONUP { 1 } else { 2 };
            s.gesture = None;
            // hanya telan "lepas" jika "tekan"-nya juga ditelan
            if s.swallowed & bit == 0 { return false; }
            s.swallowed &= !bit;
            if bit == 1 && open { s.events.push(Ev::Release(x, y)); }
            true
        }
        WM_MOUSEWHEEL if open => {
            s.events.push(Ev::Wheel((m.mouseData >> 16) as i16 as i32));
            true
        }
        WM_MOUSEMOVE => {
            if let Some((ox, oy)) = s.gesture {
                let dy = y - oy;
                if dy as f32 > 80.0 * GetDpiForSystem() as f32 / 96.0 && dy > (x - ox).abs() {
                    s.gesture = None;
                    MENU_OPEN.store(true, SeqCst);
                    s.events.push(Ev::Open(x, y));
                }
            }
            false
        }
        _ => false,
    }
}

unsafe extern "system" fn hook(code: i32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
    if code >= 0 && handle(wparam as u32, &*(lparam as *const MSLLHOOKSTRUCT)) {
        return 1;
    }
    CallNextHookEx(null_mut(), code, wparam, lparam)
}

pub fn start() {
    thread::spawn(|| unsafe {
        if SetWindowsHookExW(WH_MOUSE_LL, Some(hook), GetModuleHandleW(std::ptr::null()), 0).is_null() {
            return;
        }
        let mut msg: MSG = zeroed();
        while GetMessageW(&mut msg, null_mut(), 0, 0) > 0 {}
    });
}
