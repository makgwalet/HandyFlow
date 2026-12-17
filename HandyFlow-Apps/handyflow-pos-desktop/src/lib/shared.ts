import { SaleQueue, localKV, type KV } from './queue'
import { DATA_KEYS, DiskKV, type Backend, type OpenReport } from './diskkv'

/**
 * The till's data store. It starts on the browser's storage (so tests and the plain browser work) and, inside the Tauri app,
 * `initStorage()` switches it to the data file on disk before the screens are drawn.
 */
let current: KV = localKV
let disk: DiskKV | null = null

export const kv: KV = { get: (k) => current.get(k), set: (k, v) => current.set(k, v) }
export const queue = new SaleQueue(kv)

export interface StorageStatus { mode: 'disk' | 'browser'; report: OpenReport | null; unsaved: boolean }
export const storageStatus = (): StorageStatus => ({ mode: disk ? 'disk' : 'browser', report: disk?.report ?? null, unsaved: disk?.unsaved ?? false })

/** Waits until what has been set is safely saved. Resolves at once on browser storage. Rejects when it could not be saved. */
export const flushStorage = async (): Promise<void> => { if (disk) await disk.flush() }

const inTauri = (): boolean => typeof window !== 'undefined' && '__TAURI_IPC__' in window

async function tauriBackend(): Promise<Backend> {
  const { invoke } = await import('@tauri-apps/api/tauri')
  return {
    read: (which) => invoke<string | null>('store_read', { which }),
    write: (contents) => invoke<void>('store_write', { contents }),
    setAside: () => invoke<void>('store_set_aside'),
  }
}

/** Call once before the first screen. In the app, a data file that cannot be opened stops start-up with a clear error: selling into a store that cannot save would lose sales. */
export async function initStorage(backend?: Backend): Promise<void> {
  const b = backend ?? (inTauri() ? await tauriBackend() : null)
  if (!b) return
  const d = await DiskKV.open(b, { keys: DATA_KEYS, get: (k) => localKV.get(k), remove: (k) => { try { localStorage.removeItem(k) } catch { /* ignore */ } } })
  disk = d; current = d
}
