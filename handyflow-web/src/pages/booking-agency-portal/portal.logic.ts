import type { PortalActivity, PortalBooking, PortalInvoice } from "../../types/bookingAgencyPortal.types"

export const pad = (n: number) => String(n).padStart(2, "0")
/** yyyy-MM-dd in the person's own calendar (not UTC, which can be the wrong day in South Africa). */
export const ymd = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
export const ym = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}`

export function shiftDay(date: string, by: number): string {
  const [y, m, d] = date.split("-").map(Number)
  return ymd(new Date(y, m - 1, d + by))
}

export function shiftMonth(month: string, by: number): string {
  const [y, m] = month.split("-").map(Number)
  return ym(new Date(y, m - 1 + by, 1))
}

const DAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]

export function dayLabel(date: string, today: string): string {
  if (date === today) return "Today"
  if (date === shiftDay(today, 1)) return "Tomorrow"
  if (date === shiftDay(today, -1)) return "Yesterday"
  const [y, m, d] = date.split("-").map(Number)
  return new Date(y, m - 1, d).toLocaleDateString("en-ZA", { weekday: "long", day: "numeric", month: "long" })
}

export function monthLabel(month: string): string {
  const [y, m] = month.split("-").map(Number)
  return new Date(y, m - 1, 1).toLocaleDateString("en-ZA", { month: "long", year: "numeric" })
}

/** "10:00 to 10:30" from the two wall-clock strings the server sends. */
export function timeRange(b: Pick<PortalBooking, "startDatetime" | "endDatetime">): string {
  return `${b.startDatetime.slice(11, 16)} to ${b.endDatetime.slice(11, 16)}`
}

/** Bookings of one day in time order, cancelled ones last so the working day reads first. */
export function dayBookings(all: PortalBooking[], date: string): PortalBooking[] {
  return all.filter(b => b.startDatetime.startsWith(date))
    .sort((a, b) => Number(a.status === "CANCELLED") - Number(b.status === "CANCELLED") || a.startDatetime.localeCompare(b.startDatetime))
}

/** What the client owes now: sent invoices with a balance. Voided and draft ones never count. */
export function owing(invoices: PortalInvoice[]): number {
  return invoices.filter(i => i.status !== "VOID" && i.status !== "DRAFT" && i.balance > 0).reduce((s, i) => s + i.balance, 0)
}

export function daysLate(dueDate: string, today: string): number {
  const [a, b, c] = dueDate.split("-").map(Number)
  const [x, y, z] = today.split("-").map(Number)
  return Math.round((Date.UTC(x, y - 1, z) - Date.UTC(a, b - 1, c)) / 86_400_000)
}

export function busiestDay(a: PortalActivity): string | null {
  const max = Math.max(...a.byWeekday)
  return max > 0 ? DAYS[a.byWeekday.indexOf(max)] : null
}

export function hourLabel(h: number | null): string {
  return h == null ? "-" : `${pad(h)}:00 to ${pad(h + 1 === 24 ? 0 : h + 1)}:00`
}
