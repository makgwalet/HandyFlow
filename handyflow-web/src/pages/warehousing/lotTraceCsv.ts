// src/pages/warehousing/lotTraceCsv.ts
//
// The recall trace as a CSV file, built in the browser from what the trace screen already shows. One file, three sections
// (orders and customers, where the stock is now, every movement), each with its own header row. Cells that a spreadsheet would
// read as a formula (starting with = + - @ or a tab or return) get a leading apostrophe so a name typed into the system can never run as one.
import type { Trace } from "./WhseLotTrace"

export function csvCell(v: unknown): string {
  let t = v === null || v === undefined ? "" : String(v)
  if (/^[=+\-@\t\r]/.test(t) && !/^[+-]?\d+(\.\d+)?$/.test(t)) t = "'" + t
  return /[",\n\r]/.test(t) ? `"${t.replace(/"/g, '""')}"` : t
}

const line = (cells: unknown[]) => cells.map(csvCell).join(",")

export function lotTraceCsv(t: Trace): string {
  const rows: string[] = []
  rows.push(line(["Lot trace"]))
  rows.push(line(["Lot", t.lot.lotNumber]))
  rows.push(line(["SKU", t.lot.sku]))
  rows.push(line(["Description", t.lot.description]))
  rows.push(line(["Client", t.lot.clientName]))
  rows.push(line(["Expiry", t.lot.expiryDate]))
  rows.push(line(["Blocked", t.lot.blocked ? "yes" : "no"]))
  rows.push(line(["Block reason", t.lot.blockedReason]))
  rows.push(line(["Received", t.summary.received]))
  rows.push(line(["Returned in", t.summary.returnedIn]))
  rows.push(line(["Shipped", t.summary.shipped]))
  rows.push(line(["Other changes", t.summary.otherNet]))
  rows.push(line(["On hand now", t.summary.onHandNow]))
  rows.push(line(["Allocated now", t.summary.allocatedNow]))
  if (!t.summary.ledgerBalances) rows.push(line(["WARNING", "Movements do not add up to what is on hand"]))
  if (t.truncated) rows.push(line(["WARNING", "History was cut short; this file is not complete"]))
  rows.push("")
  rows.push(line(["Orders and customers"]))
  rows.push(line(["Order", "Customer", "Order status", "Shipped date", "Carrier", "Tracking", "Allocation", "Quantity", "Location"]))
  for (const o of t.orders) rows.push(line([o.orderReference ?? o.orderId, o.shipToName, o.orderStatus, o.shippedDate, o.carrier, o.trackingNumber, o.allocationStatus, o.qty, o.locationCode]))
  rows.push("")
  rows.push(line(["Where it is now"]))
  rows.push(line(["Location", "Status", "On hand", "Allocated"]))
  for (const p of t.positions) rows.push(line([p.locationCode, p.status, p.qtyOnHand, p.qtyAllocated]))
  rows.push("")
  rows.push(line(["Every movement"]))
  rows.push(line(["Date", "Type", "Change", "Status", "Reference", "Location"]))
  for (const m of t.movements) rows.push(line([m.at, m.type, m.qtyChange, m.status, m.referenceNumber, m.locationCode]))
  return rows.join("\r\n") + "\r\n"
}

export function downloadLotTraceCsv(t: Trace) {
  // A leading byte-order mark so Excel reads accented names correctly.
  const blob = new Blob(["\uFEFF" + lotTraceCsv(t)], { type: "text/csv;charset=utf-8" })
  const url = URL.createObjectURL(blob)
  const a = document.createElement("a")
  a.href = url
  a.download = `lot-trace-${t.lot.lotNumber.replace(/[^A-Za-z0-9._-]/g, "_")}.csv`
  document.body.appendChild(a); a.click(); a.remove()
  URL.revokeObjectURL(url)
}
