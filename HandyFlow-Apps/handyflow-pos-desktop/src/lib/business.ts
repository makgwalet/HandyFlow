import type { KV } from './queue'

export interface BusinessHeader { name: string; address: string | null; phone: string | null; vatNumber: string | null }
const KEY = 'hf-pos.business'

/** Kept from the last online slip, so an offline slip can carry the same heading. */
export function saveBusiness(kv: KV, b: BusinessHeader): void { kv.set(KEY, JSON.stringify(b)) }
export function loadBusiness(kv: KV): BusinessHeader {
  try { const v = JSON.parse(kv.get(KEY) ?? 'null'); if (v && typeof v.name === 'string') return v } catch { /* fall through */ }
  return { name: 'Receipt', address: null, phone: null, vatNumber: null }
}
