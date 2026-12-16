// Builds the refund lines sent to the server (phase 2D). A line is only marked DAMAGED when the cashier ticked it, so a
// refund with nothing ticked is sent exactly as it was before.

export interface RefundSourceLine { id: string; qty: number | string }
export interface RefundLineBody { transactionItemId: string; qtyReturned: number; disposition?: "DAMAGED" }

export function refundLinesBody(
  items: RefundSourceLine[] | undefined,
  qtyById: Record<string, string>,
  damagedById: Record<string, boolean>,
): RefundLineBody[] {
  return (items ?? []).map((li) => {
    const line: RefundLineBody = { transactionItemId: li.id, qtyReturned: Number(qtyById[li.id] ?? li.qty) }
    if (damagedById[li.id]) line.disposition = "DAMAGED"
    return line
  })
}

/** How many of the lines being refunded are marked damaged (a line returning none is not counted). */
export function damagedCount(items: RefundSourceLine[] | undefined, qtyById: Record<string, string>, damagedById: Record<string, boolean>): number {
  return (items ?? []).filter((li) => damagedById[li.id] && Number(qtyById[li.id] ?? li.qty) > 0).length
}
