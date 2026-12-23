//! Ikon system tray beserta menunya.
use crate::input::{self, Ev, ENABLED, MENU_OPEN, OBS};
use std::{mem::{size_of, zeroed}, ptr::{null, null_mut}, sync::atomic::{AtomicU32, Ordering::SeqCst}};
use windows_sys::Win32::{
    Foundation::{HWND, LPARAM, LRESULT, POINT, WPARAM},
    System::LibraryLoader::GetModuleHandleW,
    UI::{Shell::*, WindowsAndMessaging::*},
};

const WM_TRAY: u32 = WM_APP + 1;
static TASKBAR_CREATED: AtomicU32 = AtomicU32::new(0);

fn wide(s: &str) -> Vec<u16> { s.encode_utf16().chain([0]).collect() }

unsafe fn notify(hwnd: HWND, action: u32) {
    let mut n: NOTIFYICONDATAW = zeroed();
    n.cbSize = size_of::<NOTIFYICONDATAW>() as u32;
    n.hWnd = hwnd;
    n.uID = 1;
    n.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
    n.uCallbackMessage = WM_TRAY;
    n.hIcon = LoadIconW(GetModuleHandleW(null()), 1 as *const u16);
    let tip = if ENABLED.load(SeqCst) { "TouchTrail: aktif" } else { "TouchTrail: mati" };
    for (d, s) in n.szTip.iter_mut().zip(wide(tip)) { *d = s; }
    Shell_NotifyIconW(action, &n);
}

pub unsafe fn toggle(hwnd: HWND) {
    ENABLED.fetch_xor(true, SeqCst);
    notify(hwnd, NIM_MODIFY);
}

unsafe fn show_menu(hwnd: HWND) {
    let menu = CreatePopupMenu();
    let check = if ENABLED.load(SeqCst) { MF_CHECKED } else { 0 };
    AppendMenuW(menu, MF_STRING, 4, wide("Buka TouchTrail").as_ptr());
    AppendMenuW(menu, MF_STRING | check, 1, wide("Trail aktif").as_ptr());
    AppendMenuW(menu, MF_STRING, 2, wide("Pilih trail...").as_ptr());
    let obs = if OBS.load(SeqCst) { MF_CHECKED } else { 0 };
    AppendMenuW(menu, MF_STRING | obs, 5, wide("Mode OBS").as_ptr());
    AppendMenuW(menu, MF_SEPARATOR, 0, null());
    AppendMenuW(menu, MF_STRING, 3, wide("Keluar").as_ptr());
    let mut p = POINT { x: 0, y: 0 };
    GetCursorPos(&mut p);
    SetForegroundWindow(hwnd); // agar menu tertutup saat klik di luar
    let id = TrackPopupMenu(menu, TPM_RETURNCMD | TPM_RIGHTBUTTON, p.x, p.y, 0, hwnd, null());
    DestroyMenu(menu);
    match id {
        1 => toggle(hwnd),
        2 => {
            if !ENABLED.load(SeqCst) { toggle(hwnd); }
            MENU_OPEN.store(true, SeqCst);
            input::push(Ev::Open(p.x, p.y));
        }
        3 => PostQuitMessage(0),
        4 => crate::ui::show(),
        5 => { OBS.fetch_xor(true, SeqCst); }
        _ => {}
    }
}

unsafe extern "system" fn proc(hwnd: HWND, msg: u32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
    if msg == WM_TRAY {
        match lparam as u32 {
            WM_LBUTTONUP => crate::ui::show(),
            WM_RBUTTONUP => show_menu(hwnd),
            _ => {}
        }
        return 0;
    }
    // Explorer restart: pasang ulang ikon
    if msg == TASKBAR_CREATED.load(SeqCst) && msg != 0 {
        notify(hwnd, NIM_ADD);
    }
    DefWindowProcW(hwnd, msg, wparam, lparam)
}

pub unsafe fn create() -> HWND {
    let instance = GetModuleHandleW(null());
    let class = wide("TouchTrailTray");
    let mut wc: WNDCLASSW = zeroed();
    wc.lpfnWndProc = Some(proc);
    wc.hInstance = instance;
    wc.lpszClassName = class.as_ptr();
    RegisterClassW(&wc);
    let hwnd = CreateWindowExW(
        WS_EX_TOOLWINDOW, class.as_ptr(), class.as_ptr(), WS_POPUP,
        0, 0, 0, 0, null_mut(), null_mut(), instance, null(),
    );
    TASKBAR_CREATED.store(RegisterWindowMessageW(wide("TaskbarCreated").as_ptr()), SeqCst);
    notify(hwnd, NIM_ADD);
    hwnd
}

pub unsafe fn remove(hwnd: HWND) {
    notify(hwnd, NIM_DELETE);
}
