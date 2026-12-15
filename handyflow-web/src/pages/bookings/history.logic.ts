// src/pages/bookings/history.logic.ts
// A client's earlier bookings, found with the list search (email, or the last nine digits of the phone so 082… and +27 82… match).

export interface HistoryBooking {
  id: string; bookingDate: string; startTime: string; status: string
  serviceName?: string; clientEmail?: string | null; clientPhone?: string | null
}

const digits = (s: string | null | undefined) => (s ?? "").replace(/\D/g, "")
export const phoneKey = (s: string | null | undefined) => { const d = digits(s); return d.length >= 9 ? d.slice(-9) : "" }

/** What to search for: the email when there is one, otherwise the phone's last nine digits. Null when neither is usable. */
export function historyKey(b: { clientEmail?: string | null; clientPhone?: string | null }): string | null {
  const e = (b.clientEmail ?? "").trim()
  if (e) return e
  return phoneKey(b.clientPhone) || null
}

/** The same person's other bookings, newest first. The search is a loose text match, so each result is checked again. */
export function earlier(current: HistoryBooking, found: HistoryBooking[]): HistoryBooking[] {
  const email = (current.clientEmail ?? "").trim().toLowerCase()
  const phone = phoneKey(current.clientPhone)
  return found
    .filter(x => x.id !== current.id)
    .filter(x => (email && (x.clientEmail ?? "").trim().toLowerCase() === email) || (phone && phoneKey(x.clientPhone) === phone))
    .sort((a, b) => (b.bookingDate + b.startTime).localeCompare(a.bookingDate + a.startTime))
}

export interface Tally { visits: number; noShows: number; cancelled: number; open: number }

export function tally(list: Array<{ status: string }>): Tally {
  const t = { visits: 0, noShows: 0, cancelled: 0, open: 0 }
  for (const x of list) {
    if (x.status === "COMPLETED") t.visits++
    else if (x.status === "NO_SHOW") t.noShows++
    else if (x.status === "CANCELLED") t.cancelled++
    else t.open++
  }
  return t
}

export function summary(t: Tally): string {
  const parts: string[] = []
  if (t.visits) parts.push(`${t.visits} visit${t.visits === 1 ? "" : "s"}`)
  if (t.noShows) parts.push(`${t.noShows} no-show${t.noShows === 1 ? "" : "s"}`)
  if (t.cancelled) parts.push(`${t.cancelled} cancelled`)
  if (t.open) parts.push(`${t.open} coming up or under way`)
  return parts.length ? parts.join(", ") : "No other bookings."
}
