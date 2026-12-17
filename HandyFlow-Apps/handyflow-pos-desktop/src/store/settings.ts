import { create } from 'zustand'
import { OFFLINE_OFF, type OfflineSettings } from '../lib/offline'
import type { PaperMm } from '../lib/slip'

export interface TillSettings {
  /** The HandyFlow server, e.g. https://app.example.co.za */
  serverUrl: string
  tenantSlug: string
  /** Which till this device is, when the business runs several tills. Blank otherwise. */
  tillId: string
  printMode: 'escpos' | 'system' | 'none'
  /** COM3, LPT1 or \\localhost\ShareName (see src-tauri/src/raw.rs). */
  printerTarget: string
  paper: PaperMm
  /** Open the cash drawer with the slip of a cash sale. */
  drawerOnCash: boolean
  drawerPin: 0 | 1
  offline: OfflineSettings
  /** Lock the screen after this many idle minutes. 0 = never. */
  lockAfterMinutes: number
  /** Full screen, no right-click menu. */
  kiosk: boolean
}

export const DEFAULT_SETTINGS: TillSettings = {
  serverUrl: 'http://localhost:8080', tenantSlug: '', tillId: '', printMode: 'system', printerTarget: '', paper: 80,
  drawerOnCash: false, drawerPin: 0, offline: OFFLINE_OFF, lockAfterMinutes: 10, kiosk: false,
}

const KEY = 'hf-pos.settings'

export function loadSettings(): TillSettings {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) ?? '{}')
    return { ...DEFAULT_SETTINGS, ...raw, offline: { ...OFFLINE_OFF, ...(raw.offline ?? {}) } }
  } catch { return DEFAULT_SETTINGS }
}

interface Store { settings: TillSettings; save: (s: Partial<TillSettings>) => void }

export const useSettings = create<Store>((set, get) => ({
  settings: loadSettings(),
  save: (patch) => {
    const next = { ...get().settings, ...patch }
    try { localStorage.setItem(KEY, JSON.stringify(next)) } catch { /* storage full or blocked: keep the in-memory copy */ }
    set({ settings: next })
  },
}))
