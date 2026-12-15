import { localIso } from "../bookings-public/publicBooking.logic"

export interface ReportRow { name: string; booked: number; completed: number; noShow: number; noShowPercent: number | null; revenue: number; bookedHours: number; revenuePerHour: number | null }
export interface ReportTotals {
  total: number; pending: number; confirmed: number; inProgress: number; completed: number; cancelled: number; noShow: number
  noShowPercent: number | null; cancelledPercent: number | null; revenue: number; lostToNoShows: number; averageSale: number | null
}
export interface BookingReport {
  from: string; to: string; totals: ReportTotals; byService: ReportRow[]; byPerson: ReportRow[]
  bySource: { source: string; total: number; cancelled: number }[]
  byWeekday: { key: number; count: number }[]; byHour: { key: number; count: number }[]
  busiestWeekday: number | null; busiestHour: number | null
}

export interface Preset { id: string; label: string; from: string; to: string }

/** The quick ranges, by the business's local day. */
export function presets(today: Date): Preset[] {
  const y = today.getFullYear(), m = today.getMonth()
  const daysAgo = (n: number) => { const d = new Date(today); d.setDate(d.getDate() - n); return localIso(d) }
  return [
    { id: "month", label: "This month", from: localIso(new Date(y, m, 1)), to: localIso(new Date(y, m + 1, 0)) },
    { id: "last-month", label: "Last month", from: localIso(new Date(y, m - 1, 1)), to: localIso(new Date(y, m, 0)) },
    { id: "30", label: "Last 30 days", from: daysAgo(29), to: localIso(today) },
    { id: "90", label: "Last 90 days", from: daysAgo(89), to: localIso(today) },
  ]
}

/** The same checks as the server, in the same words. Null when the range can be reported on. */
export function rangeError(from: string, to: string): string | null {
  if (!from || !to) return "Choose the first and last day."
  if (to < from) return "The last day cannot be before the first day."
  const days = Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86400000) + 1
  if (days > 366) return "Choose at most one year at a time."
  return null
}

export const pct = (n: number | null | undefined) => (n == null ? "–" : `${n.toLocaleString("en-ZA", { maximumFractionDigits: 1 })}%`)
export const rand = (n: number | null | undefined) => (n == null ? "–" : `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`)

const DAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
export const weekdayName = (isoDow: number) => DAYS[isoDow - 1] ?? ""
export const hourLabel = (h: number) => `${String(h).padStart(2, "0")}:00`

/** Width of a bar as a whole percentage of the largest; empty for zero. */
export function barPercent(count: number, max: number): number {
  if (count <= 0 || max <= 0) return 0
  return Math.max(3, Math.round((count / max) * 100))
}

/** One plain sentence that tells the owner what stands out. Empty when there is nothing to say. */
export function headline(r: BookingReport): string {
  const t = r.totals
  if (t.total === 0) return ""
  const parts: string[] = []
  parts.push(`${t.completed} appointment${t.completed === 1 ? "" : "s"} done, ${rand(t.revenue)} earned`)
  if (t.noShow > 0) parts.push(`${t.noShow} no-show${t.noShow === 1 ? "" : "s"} (${pct(t.noShowPercent)}) cost ${rand(t.lostToNoShows)}`)
  if (r.busiestWeekday != null) parts.push(`busiest day ${weekdayName(r.busiestWeekday)}`)
  return parts.join(", ") + "."
}

export const sourceLabel = (s: string) => (s === "ONLINE" ? "Online booking page" : s === "STAFF" ? "Entered by staff" : s)
