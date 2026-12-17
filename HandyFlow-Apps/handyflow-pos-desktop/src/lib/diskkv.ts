import type { KV } from './queue'
import { newId } from './id'

/** Where the data file lives. In the app this is the Tauri shell (see src-tauri/src/store.rs); tests use a fake. */
export interface Backend {
  read(which: 'main' | 'bak'): Promise<string | null>
  write(contents: string): Promise<void>
  setAside(): Promise<void>
}

/** Keys that hold till data and move from the browser's storage to the data file. Settings stay where they are. */
export const DATA_KEYS = ['hf-pos.queue', 'hf-pos.queue-log', 'hf-pos.slip-counter', 'hf-pos.business', 'hf-pos.held', 'hf-pos.prices', 'hf-pos.device-id', 'hf-pos.offline-server', 'hf-pos.shift']

function parse(text: string | null): Record<string, string> | null {
  if (text == null) return null
  try {
    const v = JSON.parse(text)
    if (!v || typeof v !== 'object' || Array.isArray(v)) return null
    const out: Record<string, string> = {}
    for (const [k, x] of Object.entries(v)) { if (typeof x !== 'string') return null; out[k] = x }
    return out
  } catch { return null }
}

export interface OpenReport { source: 'new' | 'main' | 'backup'; migrated: number; setAside: boolean }

/**
 * Reads are from memory, so the till code stays simple and quick. Every change is written to the data file in the background, one write at a time;
 * `flush()` waits until everything so far is safely on disk and says so if it could not be.
 */
export class DiskKV implements KV {
  private readonly m = new Map<string, string>()
  private dirty = false
  private running: Promise<void> | null = null
  private failure: string | null = null
  report: OpenReport = { source: 'new', migrated: 0, setAside: false }

  private constructor(private readonly backend: Backend) {}

  static async open(backend: Backend, legacy?: { keys: string[]; get: (k: string) => string | null; remove: (k: string) => void }): Promise<DiskKV> {
    const d = new DiskKV(backend)
    const main = await backend.read('main')
    let data = parse(main)
    if (data) d.report.source = 'main'
    else {
      if (main != null) { await backend.setAside(); d.report.setAside = true } // keep the unreadable file; never write over the backup
      const bak = parse(await backend.read('bak'))
      if (bak) { data = bak; d.report.source = 'backup'; d.dirty = true }
    }
    for (const [k, v] of Object.entries(data ?? {})) d.m.set(k, v)

    // First run on the disk file: bring the old browser-stored data across, check it reads back, only then remove the old copy.
    if (d.report.source === 'new' && legacy) {
      const moved: string[] = []
      for (const k of legacy.keys) { const v = legacy.get(k); if (v != null) { d.m.set(k, v); moved.push(k) } }
      if (moved.length) {
        d.dirty = true
        await d.flush()
        const back = parse(await backend.read('main'))
        if (back && moved.every((k) => back[k] === d.m.get(k))) { moved.forEach((k) => legacy.remove(k)); d.report.migrated = moved.length }
      }
    }
    if (d.dirty) await d.flush().catch(() => { /* reported on the next flush */ })
    return d
  }

  get(k: string): string | null { return this.m.get(k) ?? null }
  set(k: string, v: string): void { this.m.set(k, v); this.dirty = true; void this.kick() }

  private kick(): Promise<void> {
    if (this.running) return this.running
    if (!this.dirty) return Promise.resolve()
    this.running = (async () => {
      try {
        while (this.dirty) {
          this.dirty = false
          try { await this.backend.write(JSON.stringify(Object.fromEntries(this.m))); this.failure = null }
          catch (e) { this.dirty = true; this.failure = e instanceof Error ? e.message : String(e); return }
        }
      } finally { this.running = null }
    })()
    return this.running
  }

  /** Resolves when everything set so far is on disk; rejects when it could not be saved. */
  async flush(): Promise<void> {
    await this.kick()
    while (this.running) await this.running
    if (this.failure) throw new Error(this.failure)
  }

  /** The last save failed and has not been retried successfully yet. */
  get unsaved(): boolean { return this.dirty || this.failure != null }
}

/** This till's own id, made once and kept with the data. Not a secret; it tells tills apart. */
export function deviceId(kv: KV): string {
  const k = 'hf-pos.device-id'
  const have = kv.get(k)
  if (have) return have
  const id = `till-${newId().replace(/-/g, '').slice(0, 16)}`
  kv.set(k, id)
  return id
}
