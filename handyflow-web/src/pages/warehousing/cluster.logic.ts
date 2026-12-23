// Cluster picking on a released wave (server patch 0988). Pure helpers; the list itself comes from the server.
import { csvCell } from "./lotTraceCsv"

export interface ClusterTote { number: number; orderId: string; orderReference: string | null }
export interface ClusterToteTotal { tote: number; orderId: string; orderReference: string | null; stops: number; units: number; unitsDone: number }
export interface ClusterToteQty { tote: number; orderId: string; orderReference: string | null; taskId: string; qty: number; qtyDone: number; status: string }
export interface ClusterStop { stop: number; line: { sku: string; description: string | null; lotNumber: string | null; locationCode: string; qty: number; qtyDone: number }; totes: ClusterToteQty[] }
export interface Cluster { summary: { number: string; clientName: string }; totes: ClusterTote[]; toteTotals: ClusterToteTotal[]; stops: ClusterStop[] }

/** "Tote 3 · SO-10": what to write on the tote. */
export const toteLabel = (number: number, reference: string | null): string => `Tote ${number}${reference ? ` · ${reference}` : ""}`

/** A note after a quantity: a short pick or a finished one. */
export const statusMark = (status: string): string => (status === "SHORT" ? " (short)" : status === "DONE" ? " ✓" : "")

/** One row per stop per tote, for printing or a spreadsheet. Cells that a spreadsheet would read as a formula get a leading apostrophe. */
export function toteCsv(c: Cluster): string {
  const line = (cells: unknown[]) => cells.map(csvCell).join(",")
  const rows = [line(["Wave", c.summary.number, c.summary.clientName]), "", line(["Stop", "Location", "SKU", "Description", "Lot", "Tote", "Order", "Quantity", "Picked", "Status"])]
  for (const s of c.stops) for (const q of s.totes) rows.push(line([s.stop, s.line.locationCode, s.line.sku, s.line.description, s.line.lotNumber, q.tote, q.orderReference, q.qty, q.qtyDone, q.status]))
  rows.push("")
  rows.push(line(["Tote", "Order", "Stops", "Units", "Units picked"]))
  for (const t of c.toteTotals) rows.push(line([t.tote, t.orderReference, t.stops, t.units, t.unitsDone]))
  return rows.join("\n") + "\n"
}

/** totes-WVE00001-2026-12-23.csv */
export const toteFileName = (waveNumber: string, date: string): string => `totes-${waveNumber.replace(/[^a-z0-9]+/gi, "-").toLowerCase()}-${date}.csv`
