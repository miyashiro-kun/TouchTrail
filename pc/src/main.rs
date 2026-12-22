#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod mask;

use std::{mem::{size_of, zeroed}, ptr::{null, null_mut}, thread, time::{Duration, Instant}};
use tiny_skia::Pixmap;
use windows_sys::Win32::{
    Foundation::{HWND, POINT, SIZE},
    Graphics::{Dwm::DwmFlush, Gdi::*},
    System::LibraryLoader::GetModuleHandleW,
    UI::{HiDpi::*, Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
};

fn down(key: u16) -> bool {
    unsafe { GetAsyncKeyState(key as i32) < 0 }
}

/// Menampilkan isi pixmap sebagai jendela transparan di posisi (x, y).
unsafe fn present(hwnd: HWND, pm: &Pixmap, x: i32, y: i32) {
    let (w, h) = (pm.width() as i32, pm.height() as i32);
    let screen = GetDC(null_mut());
    let mem = CreateCompatibleDC(screen);

    let mut info: BITMAPINFO = zeroed();
    info.bmiHeader.biSize = size_of::<BITMAPINFOHEADER>() as u32;
    info.bmiHeader.biWidth = w;
    info.bmiHeader.biHeight = -h; // baris dari atas ke bawah
    info.bmiHeader.biPlanes = 1;
    info.bmiHeader.biBitCount = 32;
    info.bmiHeader.biCompression = BI_RGB;

    let mut bits = null_mut();
    let bmp = CreateDIBSection(screen, &info, DIB_RGB_COLORS, &mut bits, null_mut(), 0);
    if !bmp.is_null() {
        let dst = std::slice::from_raw_parts_mut(bits as *mut u8, pm.data().len());
        // tiny-skia: RGBA, Windows: BGRA (sama-sama premultiplied)
        for (d, s) in dst.chunks_exact_mut(4).zip(pm.data().chunks_exact(4)) {
            d.copy_from_slice(&[s[2], s[1], s[0], s[3]]);
        }
        let old = SelectObject(mem, bmp);
        let pos = POINT { x, y };
        let size = SIZE { cx: w, cy: h };
        let src = POINT { x: 0, y: 0 };
        let blend = BLENDFUNCTION {
            BlendOp: AC_SRC_OVER as u8,
            BlendFlags: 0,
            SourceConstantAlpha: 255,
            AlphaFormat: AC_SRC_ALPHA as u8,
        };
        UpdateLayeredWindow(hwnd, screen, &pos, &size, mem, &src, 0, &blend, ULW_ALPHA);
        SelectObject(mem, old);
        DeleteObject(bmp);
    }
    DeleteDC(mem);
    ReleaseDC(null_mut(), screen);
}

fn main() {
    unsafe {
        SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let instance = GetModuleHandleW(null());
        let class: Vec<u16> = "TouchTrail\0".encode_utf16().collect();
        let mut wc: WNDCLASSW = zeroed();
        wc.lpfnWndProc = Some(DefWindowProcW);
        wc.hInstance = instance;
        wc.lpszClassName = class.as_ptr();
        RegisterClassW(&wc);

        let hwnd = CreateWindowExW(
            WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE,
            class.as_ptr(), class.as_ptr(), WS_POPUP,
            0, 0, 1, 1, null_mut(), null_mut(), instance, null(),
        );
        if hwnd.is_null() { return; }

        let seed = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|t| t.subsec_nanos())
            .unwrap_or(1);
        let mut trail = mask::Masks::new(GetDpiForSystem() as f32 / 96.0, seed);
        let mut last = Instant::now();
        let mut was_down = false;
        let mut visible = false;

        loop {
            let mut msg: MSG = zeroed();
            while PeekMessageW(&mut msg, null_mut(), 0, 0, PM_REMOVE) != 0 {
                DispatchMessageW(&msg);
            }
            // Ctrl + Alt + Q untuk keluar
            if down(VK_CONTROL) && down(VK_MENU) && down(b'Q' as u16) { break; }

            let dt = last.elapsed().as_secs_f32().min(0.05);
            last = Instant::now();
            trail.update(dt);

            let mut p = POINT { x: 0, y: 0 };
            if GetCursorPos(&mut p) != 0 {
                let is_down = down(VK_LBUTTON);
                if is_down { trail.drag(p.x as f32, p.y as f32, !was_down); }
                was_down = is_down;
            }

            match trail.bounds() {
                Some((x, y, w, h)) => {
                    if let Some(mut pm) = Pixmap::new(w, h) {
                        trail.draw(&mut pm, x as f32, y as f32);
                        present(hwnd, &pm, x, y);
                        if !visible {
                            ShowWindow(hwnd, SW_SHOWNOACTIVATE);
                            visible = true;
                        }
                    }
                    DwmFlush(); // ikuti refresh rate layar
                }
                None => {
                    if visible {
                        ShowWindow(hwnd, SW_HIDE);
                        visible = false;
                    }
                    thread::sleep(Duration::from_millis(8));
                }
            }
        }
    }
}
