// Usage metering helpers: month labels and plain-language bytes. Measures only; nothing is limited.
export interface UsageMonth {
  month: string; days: number; peakActiveClients: number; peakStaffUsers: number; peakPortalUsers: number; branches: number
  feeNotes: number; taxDocuments: number; docRequests: number; peakDocumentsStored: number; peakStorageBytes: number
}

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

/** "2026-11" -> "Nov 2026". Anything unexpected is returned as it came. */
export function monthLabel(m: string): string {
  const x = /^(\d{4})-(\d{2})$/.exec(m ?? "")
  if (!x) return m ?? ""
  const i = Number(x[2]) - 1
  return i >= 0 && i < 12 ? `${MONTHS[i]} ${x[1]}` : m
}

/** Decimal units, matching the server: 12.4 MB, 3.20 GB. */
export function bytesText(bytes: number | null | undefined): string {
  const b = bytes ?? 0
  if (b < 1000) return `${b} B`
  const u = ["KB", "MB", "GB", "TB"]
  let v = b, i = -1
  while (v >= 1000 && i < u.length - 1) { v /= 1000; i++ }
  return `${v >= 100 ? v.toFixed(0) : v >= 10 ? v.toFixed(1) : v.toFixed(2)} ${u[i]}`
}

/** Change from the previous month, as text; blank when there is nothing to compare. */
export function changeText(now: number, before: number | undefined): string {
  if (before === undefined) return ""
  const d = now - before
  return d === 0 ? "no change" : d > 0 ? `up ${d}` : `down ${-d}`
}
