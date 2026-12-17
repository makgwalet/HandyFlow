/** Helpers for the management screens. Days are the till's own local day, so "today" does not slip near midnight. */

export const isoDay = (d: Date): string => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

export function defaultRange(today: Date = new Date()): { from: string; to: string } {
  return { from: isoDay(new Date(today.getFullYear(), today.getMonth(), today.getDate() - 6)), to: isoDay(today) }
}

/** Why the range cannot be asked for, or null. Mirrors the server's 366-day limit. */
export function rangeProblem(from: string, to: string): string | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to)) return 'Choose a from and a to date'
  if (to < from) return 'The to date is before the from date'
  if (Math.round((Date.parse(to) - Date.parse(from)) / 86400000) + 1 > 366) return 'Choose at most 366 days at a time'
  return null
}

export interface StockRow { id: string; itemName: string; sku?: string | null; barcode?: string | null; qtyOnHand: number | null; availableQty?: number | null; reorderLevel?: number | null; sellingPrice?: number | null; lowStock?: boolean }

/** Rows matching the typed text on name, SKU or barcode (case-insensitive). Blank text keeps everything. */
export function filterStock(rows: StockRow[], text: string): StockRow[] {
  const t = text.trim().toLowerCase()
  if (!t) return rows
  return rows.filter((r) => [r.itemName, r.sku, r.barcode].some((v) => (v ?? '').toLowerCase().includes(t)))
}

/** How short an item is against its reorder level (0 when not short or no level set). */
export function shortBy(r: StockRow): number {
  if (r.reorderLevel == null || r.qtyOnHand == null) return 0
  return Math.max(0, r.reorderLevel - r.qtyOnHand)
}

/** Low items first, the most short at the top. */
export const lowestFirst = (rows: StockRow[]): StockRow[] => [...rows].sort((a, b) => shortBy(b) - shortBy(a) || a.itemName.localeCompare(b.itemName))
