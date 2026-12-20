// SC-6: checks and request bodies for moving and adjusting stock. The server checks the same things again.
export type StockMode = "TRANSFER" | "UP" | "DOWN" | "WASTE"

export const MODE_LABEL: Record<StockMode, string> = {
  TRANSFER: "Move to another location", UP: "Add stock (found, correction)", DOWN: "Remove stock (lost, correction)", WASTE: "Write off (damaged, expired)",
}

export interface StockForm { mode: StockMode; itemId: string; fromId: string; toId: string; qty: string; reason: string }

export function stockProblem(f: StockForm, onHand: number, reserved: number): string | null {
  if (!f.itemId) return "Choose the item"
  if (!f.fromId) return f.mode === "TRANSFER" ? "Choose where the stock is coming from" : "Choose the location"
  if (f.mode === "TRANSFER") {
    if (!f.toId) return "Choose where the stock is going to"
    if (f.toId === f.fromId) return "The stock is already at that location"
  }
  const q = Number(f.qty)
  if (!f.qty.trim() || !Number.isFinite(q) || q <= 0) return "The quantity must be more than zero"
  if (q > 1_000_000) return "The quantity is too large"
  if (/\.\d{4,}$/.test(f.qty.trim())) return "The quantity can have at most three decimals"
  if (f.reason.trim().length < 3) return "Give a reason, at least 3 characters"
  if (f.mode === "TRANSFER" && q > onHand - reserved) return `Only ${onHand - reserved} is available to move from that location`
  if ((f.mode === "DOWN" || f.mode === "WASTE") && q > onHand) return `Only ${onHand} is on hand`
  return null
}

export function stockRequest(f: StockForm) {
  return { catalogueItemId: f.itemId, fromLocationId: f.fromId, toLocationId: f.mode === "TRANSFER" ? f.toId : null, kind: f.mode === "TRANSFER" ? null : f.mode, qty: Number(f.qty), reason: f.reason.trim() }
}

export const stockUrl = (mode: StockMode) => (mode === "TRANSFER" ? "/api/v1/supply-chain/stock/transfers" : "/api/v1/supply-chain/stock/adjustments")
