// The Dispatches and Receipts lists load only the latest 200 records, so their tiles take totals from the server, which counts every record.
export type DispatchSummary = { month: string; count: number; reversedCount: number; litres: number; uniqueRecipients: number }
export type ReceiptSummary = { count: number; reversedCount: number; litres: number; cost: number }

const num = (v: any) => (v == null || !Number.isFinite(Number(v)) ? null : Number(v))

/** Other tests answer every URL with generic data; accept only a real summary. */
export function asDispatchSummary(raw: any): DispatchSummary | null {
  const count = num(raw?.count), reversedCount = num(raw?.reversedCount), litres = num(raw?.litres), uniqueRecipients = num(raw?.uniqueRecipients)
  if (typeof raw?.month !== "string" || count == null || reversedCount == null || litres == null || uniqueRecipients == null) return null
  return { month: raw.month, count, reversedCount, litres, uniqueRecipients }
}

export function asReceiptSummary(raw: any): ReceiptSummary | null {
  const count = num(raw?.count), reversedCount = num(raw?.reversedCount), litres = num(raw?.litres), cost = num(raw?.cost)
  if (count == null || reversedCount == null || litres == null || cost == null) return null
  return { count, reversedCount, litres, cost }
}

/** The month (yyyy-MM) an instant falls in, in South African time, the same month the server counts. */
export function saMonth(iso: string | null | undefined): string {
  if (!iso) return ""
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ""
  const p = new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Johannesburg", year: "numeric", month: "2-digit" }).formatToParts(d)
  return `${p.find(x => x.type === "year")?.value}-${p.find(x => x.type === "month")?.value}`
}

export const currentSaMonth = () => saMonth(new Date().toISOString())

/** Said when the list shows fewer records than exist, so a short list is never mistaken for the whole. Null when nothing is missing. */
export function truncationNote(shown: number, total: number, what: string): string | null {
  return total > shown ? `Showing the latest ${shown.toLocaleString()} of ${total.toLocaleString()} ${what}. The totals above count all ${total.toLocaleString()}.` : null
}
