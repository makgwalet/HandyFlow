// Stock recorded on pallet licence plates (server patch 0986). Pure helpers; the server checks everything again.

export interface StockRow { id: string; itemId: string; locationId: string; qtyOnHand: number; status: string }
export interface StockItem { id: string; sku: string; description: string }
export interface StockLoc { id: string; code: string; active: boolean }
export interface StockChoice { id: string; label: string; onHand: number }

/** A quantity typed in: more than zero, at most 3 decimals (a comma or a dot). Returns the number, or null. */
export function parseQty(text: string): number | null {
  const t = text.trim().replace(",", ".")
  if (!/^\d+(\.\d+)?$/.test(t)) return null
  const n = Number(t)
  return Number.isFinite(n) ? n : null
}

export function qtyProblem(text: string): string | null {
  const n = parseQty(text)
  if (n == null) return "The quantity must be a number."
  if (n <= 0) return "The quantity must be more than zero."
  if (Math.round(n * 1000) / 1000 !== n) return "The quantity can have at most 3 decimals."
  if (n > 999999999) return "The quantity is too large."
  return null
}

export function addProblem(inventoryId: string, qty: string): string | null {
  if (!inventoryId) return "Choose the stock."
  return qtyProblem(qty)
}

/**
 * Stock that may be put on a plate: on hand, at an active location of the plate's warehouse, and (once the plate holds stock)
 * at the same location as that stock. Sorted by SKU, then location.
 */
export function stockChoices(stock: StockRow[], items: StockItem[], locations: StockLoc[], plateLocationId: string | null): StockChoice[] {
  const item = new Map(items.map(i => [i.id, i]))
  const loc = new Map(locations.filter(l => l.active).map(l => [l.id, l.code]))
  return stock
    .filter(s => s.qtyOnHand > 0 && loc.has(s.locationId) && item.has(s.itemId) && (plateLocationId == null || s.locationId === plateLocationId))
    .map(s => ({ id: s.id, sku: item.get(s.itemId)!.sku, loc: loc.get(s.locationId)!, status: s.status, onHand: s.qtyOnHand, description: item.get(s.itemId)!.description }))
    .sort((a, b) => a.sku.localeCompare(b.sku) || a.loc.localeCompare(b.loc) || a.status.localeCompare(b.status))
    .map(r => ({ id: r.id, label: `${r.sku} · ${r.loc}${r.status === "AVAILABLE" ? "" : ` · ${r.status.toLowerCase()}`}`, onHand: r.onHand }))
}

/** Where a plate may be moved: an active location of its warehouse other than where it is now. Sorted by code. */
export function moveChoices(locations: StockLoc[], currentLocationId: string | null): StockLoc[] {
  return locations.filter(l => l.active && l.id !== currentLocationId).sort((a, b) => a.code.localeCompare(b.code))
}

export function moveProblem(toLocationId: string, lineCount: number): string | null {
  if (lineCount === 0) return "There is no stock on this plate to move."
  if (!toLocationId) return "Choose where the plate is going."
  return null
}

export const MOVE_NOTE = "Moves the plate and all the stock recorded on it to the new location, as a transfer in the stock record. If any of it cannot move, nothing moves."
