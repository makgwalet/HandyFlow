//! The till's own data file (unsent offline sales, slip counter, held sales, prices).
//! One file, replaced whole and safely: written to a temporary file, flushed to disk, then renamed over the old one,
//! with the previous good copy kept as a backup. A power cut leaves either the old file or the new one, never half of each.
//! This module knows nothing about the contents; the web side checks them.

use std::fs::{self, File};
use std::io::Write;
use std::path::{Path, PathBuf};

const MAIN: &str = "till-data.json";
const BAK: &str = "till-data.bak.json";
const TMP: &str = "till-data.tmp";
const BAD: &str = "till-data.unreadable.json";
/// More than this is not till data; refuse rather than fill the disk.
const MAX_BYTES: usize = 64 * 1024 * 1024;

fn file(dir: &Path, which: &str) -> Result<PathBuf, String> {
    match which {
        "main" => Ok(dir.join(MAIN)),
        "bak" => Ok(dir.join(BAK)),
        _ => Err("Unknown data file".to_string()),
    }
}

/// The text of the main or backup file, or None when it does not exist.
pub fn read(dir: &Path, which: &str) -> Result<Option<String>, String> {
    let p = file(dir, which)?;
    match fs::read_to_string(&p) {
        Ok(s) => Ok(Some(s)),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(None),
        Err(e) => Err(format!("Could not read the till's data file: {}", e)),
    }
}

/// Replaces the main file with `contents`. The file being replaced becomes the backup.
pub fn write(dir: &Path, contents: &str) -> Result<(), String> {
    if contents.len() > MAX_BYTES {
        return Err("The till's data is too large to save".to_string());
    }
    fs::create_dir_all(dir).map_err(|e| format!("Could not create the till's data folder: {}", e))?;
    let tmp = dir.join(TMP);
    {
        let mut f = File::create(&tmp).map_err(|e| format!("Could not start saving: {}", e))?;
        f.write_all(contents.as_bytes()).map_err(|e| format!("Could not save: {}", e))?;
        f.sync_all().map_err(|e| format!("Could not finish saving: {}", e))?;
    }
    let main = dir.join(MAIN);
    if main.exists() {
        // copy, not rename: if the next step fails the old main file is still in place
        fs::copy(&main, dir.join(BAK)).map_err(|e| format!("Could not keep a backup: {}", e))?;
    }
    fs::rename(&tmp, &main).map_err(|e| format!("Could not save: {}", e))
}

/// Moves an unreadable main file aside (kept, never deleted) so the backup is not overwritten by it.
pub fn set_aside(dir: &Path) -> Result<(), String> {
    let main = dir.join(MAIN);
    if !main.exists() {
        return Ok(());
    }
    fs::rename(&main, dir.join(BAD)).map_err(|e| format!("Could not set the unreadable file aside: {}", e))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tmpdir(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!("hf-pos-store-{}-{}", name, std::process::id()));
        let _ = fs::remove_dir_all(&d);
        d
    }

    #[test]
    fn nothing_there_reads_as_none() {
        let d = tmpdir("none");
        assert_eq!(read(&d, "main").unwrap(), None);
    }

    #[test]
    fn a_write_can_be_read_back_and_the_previous_copy_becomes_the_backup() {
        let d = tmpdir("rw");
        write(&d, "{\"a\":\"1\"}").unwrap();
        assert_eq!(read(&d, "main").unwrap().as_deref(), Some("{\"a\":\"1\"}"));
        assert_eq!(read(&d, "bak").unwrap(), None);
        write(&d, "{\"a\":\"2\"}").unwrap();
        assert_eq!(read(&d, "main").unwrap().as_deref(), Some("{\"a\":\"2\"}"));
        assert_eq!(read(&d, "bak").unwrap().as_deref(), Some("{\"a\":\"1\"}"));
        assert!(!d.join(TMP).exists());
    }

    #[test]
    fn an_unreadable_main_file_is_set_aside_not_deleted_and_the_backup_survives() {
        let d = tmpdir("aside");
        write(&d, "{\"a\":\"1\"}").unwrap();
        write(&d, "{\"a\":\"2\"}").unwrap();
        fs::write(d.join(MAIN), "{ broken").unwrap();
        set_aside(&d).unwrap();
        assert_eq!(read(&d, "main").unwrap(), None);
        assert_eq!(fs::read_to_string(d.join(BAD)).unwrap(), "{ broken");
        write(&d, "{\"a\":\"3\"}").unwrap();
        assert_eq!(read(&d, "bak").unwrap().as_deref(), Some("{\"a\":\"1\"}"));
    }

    #[test]
    fn only_the_two_known_files_can_be_named() {
        let d = tmpdir("name");
        for bad in ["", "../x", "main.json", "MAIN", "C:\\x"] {
            assert!(read(&d, bad).is_err(), "{} should be refused", bad);
        }
    }
}
