/**
 * A USB barcode scanner types the code like a keyboard, very fast, then presses Enter. Typing by hand is slower, so a code is taken as a scan
 * only when its keys arrive close together. Feed every keydown; a finished scan comes back from the Enter key.
 */
export interface ScanOptions { maxGapMs: number; minLength: number }
export const DEFAULT_SCAN: ScanOptions = { maxGapMs: 60, minLength: 4 }

export class ScanDetector {
  private buf = ''
  private last = 0
  constructor(private readonly opt: ScanOptions = DEFAULT_SCAN) {}

  /** Returns the scanned code when this key completes one, otherwise null. */
  key(key: string, now: number): string | null {
    if (key === 'Enter') {
      const code = this.buf
      this.buf = ''
      return code.length >= this.opt.minLength ? code : null
    }
    if (key.length !== 1) return null
    if (this.buf && now - this.last > this.opt.maxGapMs) this.buf = ''
    this.buf += key
    this.last = now
    return null
  }

  reset(): void { this.buf = '' }
}
