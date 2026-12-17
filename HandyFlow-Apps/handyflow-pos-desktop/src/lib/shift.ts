import type { KV } from './queue'

const KEY = 'hf-pos.shift'

/** The shift this till last knew to be open. Kept so an offline sale can say which shift it was made in. Null when none is open or none is known. */
export function saveShift(kv: KV, id: string | null): void { kv.set(KEY, JSON.stringify({ id })) }
export function loadShift(kv: KV): string | null {
  try { const v = JSON.parse(kv.get(KEY) ?? 'null'); return v && typeof v.id === 'string' && v.id ? v.id : null } catch { return null }
}
