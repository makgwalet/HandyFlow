// src/pages/bookings-public/publicBooking.logic.ts
//
// The small decisions behind the public booking page, kept out of the screens so they can be tested. Dates are the visitor's own
// calendar days written as YYYY-MM-DD (never converted through UTC, which would show the wrong day late in the evening).

export interface PublicService { id: string; name: string; description?: string | null; durationMinutes: number; price?: number | null; staffIds: string[] }
export interface PublicStaff { id: string; name: string }

export const ANYONE = "ANYONE"

/** A visitor's calendar day as YYYY-MM-DD. */
export function localIso(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, "0")
  const day = String(d.getDate()).padStart(2, "0")
  return `${d.getFullYear()}-${m}-${day}`
}

export function parseIso(iso: string): Date {
  const [y, m, d] = iso.split("-").map(Number)
  return new Date(y, m - 1, d)
}

const SHORT = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
const LONG_DAY = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"]
const LONG_MONTH = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

/** The next {@code count} days starting today, for the day picker. */
export function upcomingDays(from: Date, count: number): { iso: string; weekday: string; label: string }[] {
  const out: { iso: string; weekday: string; label: string }[] = []
  for (let i = 0; i < count; i++) {
    const d = new Date(from.getFullYear(), from.getMonth(), from.getDate() + i)
    out.push({ iso: localIso(d), weekday: i === 0 ? "Today" : SHORT[d.getDay()], label: `${d.getDate()} ${MONTHS[d.getMonth()]}` })
  }
  return out
}

/** "Tuesday 15 December 2026" */
export function longDate(iso: string): string {
  const d = parseIso(iso)
  return `${LONG_DAY[d.getDay()]} ${d.getDate()} ${LONG_MONTH[d.getMonth()]} ${d.getFullYear()}`
}

/** "09:00:00" -> "09:00" */
export function hm(t: string): string {
  return (t ?? "").slice(0, 5)
}

/** The people who can do a service. A service with no list falls back to everyone. */
export function staffFor(service: PublicService | undefined, staff: PublicStaff[]): PublicStaff[] {
  if (!service) return []
  const ids = new Set(service.staffIds ?? [])
  return ids.size === 0 ? staff : staff.filter(s => ids.has(s.id))
}

/** The same checks the server makes, so the visitor is told before they press the button. Returns null when fine. */
export function detailsError(d: { name: string; email: string; phone: string; consent: boolean }): string | null {
  if (!d.name.trim()) return "Please enter your name."
  if (d.name.trim().length > 120) return "That name is too long."
  const email = d.email.trim()
  if (!/^[^\s@<>"',;]+@[^\s@<>"',;]+\.[^\s@<>"',;]{2,}$/.test(email)) return "Please enter a valid email address so we can send your confirmation."
  if (d.phone.trim() && !/^[0-9+()\-\s]{7,20}$/.test(d.phone.trim())) return "That phone number does not look right."
  if (!d.consent) return "Please tick the box to agree that we may use your details for this booking."
  return null
}

export function showPrice(price?: number | null): boolean {
  return typeof price === "number" && price > 0
}

export function durationText(minutes: number): string {
  if (minutes < 60) return `${minutes} min`
  const h = Math.floor(minutes / 60), m = minutes % 60
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

export function statusText(status: string): string {
  switch (status) {
    case "PENDING": return "Waiting for confirmation"
    case "CONFIRMED": return "Confirmed"
    case "CANCELLED": return "Cancelled"
    case "COMPLETED": return "Done"
    case "NO_SHOW": return "Missed"
    case "IN_PROGRESS": return "Under way"
    default: return status
  }
}

/** The server's own words when it refused; a plain line when it could not be reached at all. */
export function failureText(err: unknown, fallback: string): string {
  const e = err as { response?: { status?: number; data?: { message?: string; error?: { message?: string } } } }
  if (e?.response?.status === 429) return "Too many tries just now. Please wait a little and try again."
  const m = e?.response?.data?.message ?? e?.response?.data?.error?.message
  return typeof m === "string" && m.trim() ? m : fallback
}
