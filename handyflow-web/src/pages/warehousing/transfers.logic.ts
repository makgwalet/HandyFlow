// Transfer orders between warehouses (server patch 0972). Pure helpers; the server checks everything again.
import { parseQty } from "./receiving"

export type TransferStatus = "DRAFT" | "IN_TRANSIT" | "RECEIVED" | "CANCELLED"

export const TRANSFER_STATUS: Record<TransferStatus, { label: string; bg: string; fg: string }> = {
  DRAFT: { label: "Draft", bg: "var(--hf-surface-muted)", fg: "var(--hf-text-muted)" },
  IN_TRANSIT: { label: "In transit", bg: "var(--hf-info-soft)", fg: "var(--hf-info-text)" },
  RECEIVED: { label: "Received", bg: "var(--hf-success-soft)", fg: "var(--hf-success-text-strong)" },
  CANCELLED: { label: "Cancelled", bg: "var(--hf-surface-muted)", fg: "var(--hf-text-muted)" },
}

/** One place the client has good stock, in the warehouse the stock would leave. */
export interface SendPosition { key: string; itemId: string; sku: string; description: string; lotId: string | null; lotNumber: string | null; locationId: string; locationCode: string; available: number }

export interface DraftLine { itemId: string; lotId: string | null; fromLocationId: string; qty: number }

/** The quantities typed per position become lines. Blank or zero rows are left out. Returns the first problem, if any. */
export function buildLines(positions: SendPosition[], typed: Record<string, string>): { lines: DraftLine[]; problem: string | null } {
  const lines: DraftLine[] = []
  for (const p of positions) {
    const raw = (typed[p.key] ?? "").trim()
    if (raw === "") continue
    const q = parseQty(raw)
    if (q == null || q < 0) return { lines: [], problem: `${p.sku} at ${p.locationCode}: enter a quantity as a number.` }
    if (q === 0) continue
    if (Math.abs(q * 1000 - Math.round(q * 1000)) > 1e-6) return { lines: [], problem: `${p.sku} at ${p.locationCode}: at most three decimals.` }
    if (q > p.available) return { lines: [], problem: `${p.sku} at ${p.locationCode}: only ${p.available} is available to send.` }
    lines.push({ itemId: p.itemId, lotId: p.lotId, fromLocationId: p.locationId, qty: q })
  }
  return { lines, problem: lines.length === 0 ? "Enter a quantity on at least one line." : null }
}

/** Null when the header can be saved. */
export function headerProblem(clientId: string, fromId: string, toId: string): string | null {
  if (!clientId) return "Choose a client."
  if (!fromId || !toId) return "Choose the warehouse the stock leaves and the one it goes to."
  if (fromId === toId) return "The two warehouses must be different."
  return null
}

/** What is still on its way on a line. */
export const onTheWay = (l: { qtySent: number; qtyReceived: number; qtyReturned: number }) => Math.round((l.qtySent - l.qtyReceived - l.qtyReturned) * 1000) / 1000

/** Null when a receipt or send-back of `qtyText` at `locationId` can be sent for a line with `left` still on the way. */
export function arriveProblem(qtyText: string, locationId: string, left: number): string | null {
  const q = parseQty(qtyText)
  if (q == null || q <= 0) return "Enter a quantity above zero."
  if (q > left) return `Only ${left} is still on its way.`
  if (!locationId) return "Choose a location."
  return null
}
