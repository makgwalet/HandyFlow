//! Writing raw bytes to a receipt printer.
//!
//! A target is one of:
//!   * a serial or parallel port:    COM3, LPT1
//!   * a shared Windows printer:     \\localhost\ReceiptPrinter   (share the USB printer under that name)
//! Nothing else is accepted, so a typo can never write over an ordinary file.

use std::fs::OpenOptions;
use std::io::Write;

/// The path to open for a target, or an error that says what is accepted.
pub fn path_for(target: &str) -> Result<String, String> {
    let t = target.trim();
    let upper = t.to_ascii_uppercase();
    let is_port = |prefix: &str| {
        upper.strip_prefix(prefix).map_or(false, |n| !n.is_empty() && n.len() <= 3 && n.chars().all(|c| c.is_ascii_digit()))
    };
    if is_port("COM") || is_port("LPT") {
        // COM ports above 9 need the device-namespace form.
        return Ok(format!(r"\\.\{}", upper));
    }
    if let Some(rest) = t.strip_prefix(r"\\") {
        let mut parts = rest.split('\\');
        let host = parts.next().unwrap_or("");
        let share = parts.next().unwrap_or("");
        let ok_part = |s: &str| !s.is_empty() && !s.starts_with('.') && s.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_' || c == ' ' || c == '.');
        if ok_part(host) && ok_part(share) && parts.next().is_none() {
            return Ok(format!(r"\\{}\{}", host, share));
        }
    }
    Err(r"Printer target must be a port such as COM3 or LPT1, or a shared printer such as \\localhost\ReceiptPrinter".to_string())
}

pub fn send(target: &str, bytes: &[u8]) -> Result<(), String> {
    if bytes.is_empty() {
        return Err("Nothing to print".to_string());
    }
    if bytes.len() > 256 * 1024 {
        return Err("That is too much to send to a printer in one go".to_string());
    }
    let path = path_for(target)?;
    let mut f = OpenOptions::new().write(true).open(&path).map_err(|e| format!("Could not open {}: {}", path, e))?;
    f.write_all(bytes).map_err(|e| format!("Could not write to {}: {}", path, e))?;
    f.flush().map_err(|e| format!("Could not finish writing to {}: {}", path, e))
}

#[cfg(test)]
mod tests {
    use super::path_for;

    #[test]
    fn ports_and_shares_are_accepted() {
        assert_eq!(path_for("com3").unwrap(), r"\\.\COM3");
        assert_eq!(path_for(" LPT1 ").unwrap(), r"\\.\LPT1");
        assert_eq!(path_for(r"\\localhost\ReceiptPrinter").unwrap(), r"\\localhost\ReceiptPrinter");
    }

    #[test]
    fn anything_else_is_refused() {
        for bad in ["", "C:\\Users\\me\\file.txt", "/etc/passwd", "COM", "COM1234", r"\\host", r"\\host\share\extra", r"\\..\x\y", r"\\..\x", r"\\.\COM1", "receipt.txt"] {
            assert!(path_for(bad).is_err(), "{} should be refused", bad);
        }
    }
}
