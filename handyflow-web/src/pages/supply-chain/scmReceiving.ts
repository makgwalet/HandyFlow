// SC-2: the numbers behind the Receive goods screen. Pure, so it is tested without a browser.

export interface ReceivableLine { id: string; itemName: string; qtyOrdered: number; qtyReceived: number }
export interface ReceiveRow { poLineId: string; itemName: string; ordered: number; received: number; outstanding: number; receiving: string; rejected: string; reason: string }

export const outstandingOf = (l: ReceivableLine) => Math.max(0, Math.round((l.qtyOrdered - l.qtyReceived) * 1000) / 1000)

/** One row per line still to come, pre-filled with everything outstanding. */
export function rowsFor(lines: ReceivableLine[]): ReceiveRow[] {
  return lines.filter((l) => outstandingOf(l) > 0).map((l) => ({
    poLineId: l.id, itemName: l.itemName, ordered: l.qtyOrdered, received: l.qtyReceived, outstanding: outstandingOf(l),
    receiving: String(outstandingOf(l)), rejected: "", reason: "",
  }))
}

const num = (s: string) => (s.trim() === "" ? 0 : Number(s))

/** What is wrong with the rows, or null. Mirrors the server so the clerk is told before posting. */
export function problem(rows: ReceiveRow[]): string | null {
  let any = false
  for (const r of rows) {
    const got = num(r.receiving), rej = num(r.rejected)
    if (!Number.isFinite(got) || !Number.isFinite(rej) || got < 0 || rej < 0) return `${r.itemName}: quantities cannot be negative`
    if (got === 0) { if (rej > 0) return `${r.itemName}: you cannot reject goods that were not received`; continue }
    any = true
    if (rej > got) return `${r.itemName}: rejected is more than received`
    if (rej > 0 && r.reason.trim() === "") return `${r.itemName}: say why the goods were rejected`
    if (got - rej > r.outstanding + 1e-9) return `${r.itemName}: only ${r.outstanding} still to come`
  }
  return any ? null : "Enter a quantity for at least one line"
}

/** The body for POST /goods-receipts/{id}/post. Lines with nothing received are left out. */
export function postBody(rows: ReceiveRow[]) {
  return rows.filter((r) => num(r.receiving) > 0).map((r) => ({
    poLineId: r.poLineId, qtyReceived: num(r.receiving), qtyRejected: num(r.rejected) || 0,
    rejectionReason: num(r.rejected) > 0 ? r.reason.trim() : null,
  }))
}
