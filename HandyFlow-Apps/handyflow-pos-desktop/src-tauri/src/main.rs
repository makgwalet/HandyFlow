// HandyFlow POS shell. Two small commands for the receipt printer and cash drawer; everything else is the web app.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod raw;
mod store;

fn data_dir(app: &tauri::AppHandle) -> Result<std::path::PathBuf, String> {
    app.path_resolver().app_data_dir().ok_or_else(|| "No data folder for this app".to_string())
}

/// The till's data file text ("main" or "bak"), or nothing when it does not exist.
#[tauri::command]
fn store_read(app: tauri::AppHandle, which: String) -> Result<Option<String>, String> {
    store::read(&data_dir(&app)?, &which)
}

/// Replaces the till's data file, keeping the previous one as a backup.
#[tauri::command]
fn store_write(app: tauri::AppHandle, contents: String) -> Result<(), String> {
    store::write(&data_dir(&app)?, &contents)
}

/// Moves an unreadable data file aside so the backup is not overwritten.
#[tauri::command]
fn store_set_aside(app: tauri::AppHandle) -> Result<(), String> {
    store::set_aside(&data_dir(&app)?)
}

/// Sends raw bytes (ESC/POS) to a printer port or shared printer. See raw.rs for the accepted targets.
#[tauri::command]
fn print_raw(target: String, bytes: Vec<u8>) -> Result<(), String> {
    raw::send(&target, &bytes)
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![print_raw, store_read, store_write, store_set_aside])
        .run(tauri::generate_context!())
        .expect("error while running the HandyFlow POS app");
}
