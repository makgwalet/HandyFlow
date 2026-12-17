// HandyFlow POS shell. Two small commands for the receipt printer and cash drawer; everything else is the web app.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod raw;

/// Sends raw bytes (ESC/POS) to a printer port or shared printer. See raw.rs for the accepted targets.
#[tauri::command]
fn print_raw(target: String, bytes: Vec<u8>) -> Result<(), String> {
    raw::send(&target, &bytes)
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![print_raw])
        .run(tauri::generate_context!())
        .expect("error while running the HandyFlow POS app");
}
