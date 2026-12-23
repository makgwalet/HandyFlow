// src/pages/warehousing/palletsLogic.ts
//
// The pallet count on an inbound shipment (0965). Checks only save a round trip; the server decides.

export const MAX_PALLETS = 9999

/** A whole number from 0 to 9999, or null. */
export function parsePallets(text: string | undefined): number | null {
  if (text == null || !/^\d{1,4}$/.test(text.trim())) return null
  const n = Number(text.trim())
  return n <= MAX_PALLETS ? n : null
}

export function palletsProblem(text: string): string | null {
  return parsePallets(text) == null ? `Enter a whole number of pallets from 0 to ${MAX_PALLETS}.` : null
}

/** What the person is told about the count, given what the server says. */
export function palletsNote(count: number | null, charged: boolean): string {
  if (charged) return "A pallet charge has been written for this shipment, so the count is fixed."
  if (count == null) return "Not recorded. Pallets are only charged when a count is recorded and the client has a pallet price."
  return "Charged per pallet when the shipment is fully received, if the client has a pallet price."
}

/**
 * The count to record along with a receipt (0967): only when the person typed one, it is valid, and the shipment has no count yet
 * and no pallet charge. An existing count is never overwritten from the receipt form.
 */
export function palletsToRecord(text: string, current: number | null, charged: boolean): number | null {
  if (charged || current != null) return null
  return parsePallets(text)
}

/** The problem with the optional box: empty is fine. */
export function palletsBoxProblem(text: string): string | null {
  return text.trim() === "" ? null : palletsProblem(text)
}
