// src/pages/warehousing/manualAllocationLogic.ts
//
// Checks for choosing stock by hand, mirroring the server's rules so a person sees the problem before sending. The server still decides:
// these only save a round trip. Quantities are handled in thousandths (the server allows 3 decimals) to avoid rounding drift.

export interface AllocOption {
  inventoryId: string; lotId: string | null; lotNumber: string | null; expiryDate: string | null; lotBlocked: boolean; locationId: string | null
  locationCode: string; status: string; availableForLine: number; heldByLine: number; blockedBecause: string | null
}

export const MIN_REASON = 5
export const MAX_REASON = 300

const thousandths = (n: number) => Math.round(n * 1000)

export function parseQty(text: string | undefined): number | null {
  if (text == null || text.trim() === '') return null
  const n = Number(text.replace(',', '.'))
  if (!Number.isFinite(n) || n <= 0) return null
  if (Math.abs(n * 1000 - Math.round(n * 1000)) > 1e-6) return null
  return n
}

/** Starting values: what the line holds now, per position. */
export function startingQuantities(options: AllocOption[]): Record<string, string> {
  const out: Record<string, string> = {}
  for (const o of options) if (o.heldByLine > 0) out[o.inventoryId] = String(o.heldByLine)
  return out
}

export function chosenTotal(options: AllocOption[], qty: Record<string, string>): number {
  let t = 0
  for (const o of options) { const n = parseQty(qty[o.inventoryId]); if (n != null) t += thousandths(n) }
  return t / 1000
}

/** The first thing wrong with the choice, or null when it can be sent. */
export function allocationProblem(options: AllocOption[], qty: Record<string, string>, required: number): string | null {
  let any = false
  for (const o of options) {
    const text = qty[o.inventoryId]
    if (text == null || text.trim() === '') continue
    const n = parseQty(text)
    if (n == null) return `${o.locationCode}: enter a quantity above zero with at most 3 decimals.`
    if (o.blockedBecause) return `${o.locationCode} cannot be used.`
    if (thousandths(n) > thousandths(o.availableForLine)) return `${o.locationCode} has only ${o.availableForLine} free.`
    any = true
  }
  if (!any) return 'Choose at least one position.'
  const total = chosenTotal(options, qty)
  if (thousandths(total) !== thousandths(required)) return `You have chosen ${total} but the line must ship ${required}.`
  return null
}

export function reasonProblem(reason: string): string | null {
  const n = reason.trim().length
  if (n < MIN_REASON) return `Give a reason (at least ${MIN_REASON} characters).`
  if (n > MAX_REASON) return `The reason can be at most ${MAX_REASON} characters.`
  return null
}

export function requestBody(options: AllocOption[], qty: Record<string, string>, reason: string) {
  const pieces = options.flatMap(o => { const n = parseQty(qty[o.inventoryId]); return n == null ? [] : [{ inventoryId: o.inventoryId, qty: n }] })
  return { pieces, reason: reason.trim() }
}

const WHY: Record<string, string> = {
  MANUAL_NOT_AVAILABLE: 'not in AVAILABLE status', MANUAL_LOT_BLOCKED: 'lot is blocked', MANUAL_LOT_EXPIRED: 'lot has expired',
  MANUAL_SHELF_LIFE: 'too little shelf life left', MANUAL_INSUFFICIENT: 'nothing free',
}
export const whyBlocked = (code: string | null): string | null => (code == null ? null : (WHY[code] ?? 'cannot be used'))
