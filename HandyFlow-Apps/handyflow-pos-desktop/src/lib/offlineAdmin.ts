import type { OfflineServerSettings } from '../api/pos'

/** The settings form as typed: every field is text, blank meaning "not set". */
export interface OfflineForm { enabled: boolean; maxSaleValue: string; maxTotalValue: string; maxSales: string; maxSnapshotAgeHours: string; priceTolerancePct: string; maxClockSkewMinutes: string }

export const formFrom = (s: OfflineServerSettings): OfflineForm => ({
  enabled: s.enabled, maxSaleValue: s.maxSaleValue?.toString() ?? '', maxTotalValue: s.maxTotalValue?.toString() ?? '', maxSales: s.maxSales?.toString() ?? '',
  maxSnapshotAgeHours: s.maxSnapshotAgeHours?.toString() ?? '', priceTolerancePct: s.priceTolerancePct?.toString() ?? '', maxClockSkewMinutes: s.maxClockSkewMinutes?.toString() ?? '',
})

/** Text to a number: blank is null, anything that is not a plain number is NaN (a problem, never silently null). */
const num = (t: string): number | null => { const x = t.trim().replace(',', '.'); return x === '' ? null : /^\d+(\.\d+)?$/.test(x) ? Number(x) : NaN }

/** Mirrors the server's checks so a mistake is caught before it is sent. The server still decides. No numbers are suggested here. */
export function offlineFormProblem(f: OfflineForm): string | null {
  const v = { sale: num(f.maxSaleValue), total: num(f.maxTotalValue), n: num(f.maxSales), age: num(f.maxSnapshotAgeHours), tol: num(f.priceTolerancePct), skew: num(f.maxClockSkewMinutes) }
  if (Object.values(v).some((x) => Number.isNaN(x))) return 'Use plain numbers only (for example 500 or 2.5).'
  if (v.sale != null && v.sale <= 0) return 'The most one offline sale may be worth must be above zero.'
  if (v.total != null && v.total <= 0) return 'The most a till may hold unsent must be above zero.'
  if (v.n != null && (v.n < 1 || !Number.isInteger(v.n))) return 'The most unsent sales a till may hold must be a whole number, at least 1.'
  if (v.age != null && (v.age < 1 || !Number.isInteger(v.age))) return 'How old the prices may be must be a whole number of hours, at least 1.'
  if (v.skew != null && (v.skew < 1 || !Number.isInteger(v.skew))) return 'The clock difference allowed must be a whole number of minutes, at least 1.'
  if (v.tol != null && (v.tol < 0 || v.tol > 100)) return 'The price difference allowed must be between 0 and 100 percent.'
  if (v.sale != null && v.total != null && v.sale > v.total) return 'One sale cannot be allowed to be worth more than the whole amount a till may hold.'
  if (f.enabled && (v.sale == null || v.total == null || v.n == null || v.age == null)) return 'Offline selling cannot be switched on until all four limits are set.'
  return null
}

export function toSettingsBody(f: OfflineForm): Omit<OfflineServerSettings, 'ready'> {
  return { enabled: f.enabled, maxSaleValue: num(f.maxSaleValue), maxTotalValue: num(f.maxTotalValue), maxSales: num(f.maxSales), maxSnapshotAgeHours: num(f.maxSnapshotAgeHours),
    priceTolerancePct: num(f.priceTolerancePct), maxClockSkewMinutes: num(f.maxClockSkewMinutes) }
}

/** A short note is required to dismiss an exception: 1 to 300 characters. */
export function dismissProblem(note: string): string | null {
  const n = note.trim()
  if (!n) return 'Say what was done about this sale.'
  return n.length > 300 ? 'Keep the note to 300 characters.' : null
}
export function revokeProblem(reason: string): string | null {
  const n = reason.trim()
  if (!n) return 'Give a reason for stopping this till.'
  return n.length > 200 ? 'Keep the reason to 200 characters.' : null
}

export interface HeldSaleLine { name: string; qty: number; unitPrice: number }
/** The items of a held sale, read defensively from what the server kept. Anything unreadable gives an empty list. */
export function payloadLines(payload: string | null): HeldSaleLine[] {
  if (!payload) return []
  try {
    const p = JSON.parse(payload)
    return Array.isArray(p?.items) ? p.items.map((i: Record<string, unknown>) => ({ name: String(i.itemName ?? ''), qty: Number(i.qty), unitPrice: Number(i.unitPrice) })).filter((l: HeldSaleLine) => Number.isFinite(l.qty) && Number.isFinite(l.unitPrice)) : []
  } catch { return [] }
}
export const payloadTotal = (lines: HeldSaleLine[]): number => Math.round(lines.reduce((a, l) => a + l.qty * l.unitPrice, 0) * 100) / 100

/** What an exception row is, in plain words. */
export function exceptionKind(e: { result: string; stockNote: string | null }): string {
  if (e.result === 'ACCEPTED' && e.stockNote) return 'Saved, stock was short'
  return e.result === 'EXCEPTION' ? 'Held, not saved' : 'Refused'
}

/** Posting a held sale needs a note of 1 to 300 characters saying why it is right to post it. */
export function postProblem(note: string): string | null {
  const n = note.trim()
  if (!n) return 'Say why this sale is right to post.'
  return n.length > 300 ? 'Keep the note to 300 characters.' : null
}
