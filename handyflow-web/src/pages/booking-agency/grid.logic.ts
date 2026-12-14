// Pure helpers for the booking agency diary grid, booking list, booking flow and setup checklist.
// No React and no network, so every rule here can be tested on its own.
import type { Availability, BookAgencyBooking, BookAgencyInvoice, Closure, DayHours, WeeklyHours } from '../../types/bookingAgency.types'

/** 'HH:mm' to minutes after midnight. '' or bad input gives NaN. */
export function toMinutes(t: string | null | undefined): number {
  if (!t) return NaN
  const [h, m] = t.slice(0, 5).split(':').map(Number)
  return h * 60 + m
}

export function fromMinutes(min: number): string {
  const h = Math.floor(min / 60)
  const m = min % 60
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`
}

/** ISO weekday of a yyyy-mm-dd date: Monday 1 to Sunday 7. */
export function isoWeekday(date: string): number {
  const [y, m, d] = date.split('-').map(Number)
  return new Date(y, m - 1, d).getDay() || 7
}

/** The seven dates (Monday first) of the week that holds the date. */
export function weekOf(date: string): string[] {
  const [y, m, d] = date.split('-').map(Number)
  const start = new Date(y, m - 1, d - (isoWeekday(date) - 1))
  return Array.from({ length: 7 }, (_, i) => {
    const x = new Date(start.getFullYear(), start.getMonth(), start.getDate() + i)
    return `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`
  })
}

/** 'Mon', 'Tue' ... for a date. */
export function shortDay(date: string): string {
  const [y, m, d] = date.split('-').map(Number)
  return new Date(y, m - 1, d).toLocaleDateString('en-ZA', { weekday: 'short' })
}

/** '15' for 2026-12-15. */
export function dayOfMonth(date: string): string {
  return String(Number(date.slice(8, 10)))
}

/** Friendly label: Today, Tomorrow, Yesterday, or 'Tue 15 Dec'. */
export function friendlyDate(date: string, today: string): string {
  const [y, m, d] = date.split('-').map(Number)
  const t = today.split('-').map(Number)
  const diff = Math.round((new Date(y, m - 1, d).getTime() - new Date(t[0], t[1] - 1, t[2]).getTime()) / 86400000)
  if (diff === 0) return 'Today'
  if (diff === 1) return 'Tomorrow'
  if (diff === -1) return 'Yesterday'
  return new Date(y, m - 1, d).toLocaleDateString('en-ZA', { weekday: 'short', day: 'numeric', month: 'short' })
}

export interface OpenWindow { open: number; close: number; breakStart: number | null; breakEnd: number | null }

/** The hours a resource works on a weekday, in minutes, or null for a day off. A resource with no custom weekly hours uses its single start/end time every day. */
export function windowFor(weekly: WeeklyHours | undefined, fallbackStart: string | null, fallbackEnd: string | null, weekday: number): OpenWindow | null {
  if (weekly && weekly.custom) {
    const d: DayHours | undefined = weekly.days.find(x => x.weekday === weekday)
    if (!d) return null
    const bs = toMinutes(d.breakStart)
    const be = toMinutes(d.breakEnd)
    return { open: toMinutes(d.openTime), close: toMinutes(d.closeTime), breakStart: Number.isNaN(bs) ? null : bs, breakEnd: Number.isNaN(be) ? null : be }
  }
  const o = toMinutes(fallbackStart)
  const c = toMinutes(fallbackEnd)
  if (Number.isNaN(o) || Number.isNaN(c)) return null
  return { open: o, close: c, breakStart: null, breakEnd: null }
}

/** The hours the grid shows: whole hours that cover every resource's opening window and every booking, 07:00 to 19:00 when nothing says otherwise. */
export function gridRange(windows: (OpenWindow | null)[], bookings: { startDatetime: string; endDatetime: string }[]): { startHour: number; endHour: number } {
  let lo = Infinity
  let hi = -Infinity
  for (const w of windows) { if (w) { lo = Math.min(lo, w.open); hi = Math.max(hi, w.close) } }
  for (const b of bookings) {
    lo = Math.min(lo, toMinutes(b.startDatetime.slice(11, 16)))
    hi = Math.max(hi, toMinutes(b.endDatetime.slice(11, 16)))
  }
  if (!Number.isFinite(lo) || !Number.isFinite(hi)) return { startHour: 7, endHour: 19 }
  const startHour = Math.max(0, Math.floor(lo / 60))
  const endHour = Math.min(24, Math.max(startHour + 1, Math.ceil(hi / 60)))
  return { startHour, endHour }
}

/** Position of a booking in the grid, in minutes from the first row. Bookings that cross midnight are cut at the end of the day. */
export function blockPosition(b: { startDatetime: string; endDatetime: string }, startHour: number): { top: number; height: number } {
  const s = toMinutes(b.startDatetime.slice(11, 16))
  const sameDay = b.endDatetime.slice(0, 10) === b.startDatetime.slice(0, 10)
  const e = sameDay ? toMinutes(b.endDatetime.slice(11, 16)) : 24 * 60
  return { top: s - startHour * 60, height: Math.max(15, e - s) }
}

/** Where a click on the grid landed, as 'HH:mm' on a 15 minute step. offsetMinutes counts from the first row. */
export function slotFromOffset(offsetMinutes: number, startHour: number, step = 15): string {
  const total = startHour * 60 + Math.floor(Math.max(0, offsetMinutes) / step) * step
  return fromMinutes(Math.min(total, 24 * 60 - step))
}

/** Bookings of one day. Cancelled ones are left out unless asked for. */
export function bookingsOn(bookings: BookAgencyBooking[], date: string, includeCancelled: boolean): BookAgencyBooking[] {
  return bookings.filter(b => b.startDatetime.slice(0, 10) === date && (includeCancelled || b.status !== 'CANCELLED'))
}

/** How many live (not cancelled) bookings each date has. */
export function countsByDate(bookings: BookAgencyBooking[]): Record<string, number> {
  const out: Record<string, number> = {}
  for (const b of bookings) {
    if (b.status === 'CANCELLED') continue
    const d = b.startDatetime.slice(0, 10)
    out[d] = (out[d] ?? 0) + 1
  }
  return out
}

export interface DaySummary { total: number; confirmed: number; waiting: number; asked: number; completed: number; noShow: number; next: BookAgencyBooking | null }

/** One line of facts about a day. `nowTime` is 'HH:mm' and only matters when the day is today. */
export function daySummary(dayBookings: BookAgencyBooking[], isToday: boolean, nowTime: string): DaySummary {
  const live = dayBookings.filter(b => b.status !== 'CANCELLED')
  const upcoming = live
    .filter(b => (b.status === 'CONFIRMED' || b.status === 'PENDING') && (!isToday || b.endDatetime.slice(11, 16) >= nowTime))
    .sort((a, b) => a.startDatetime.localeCompare(b.startDatetime))
  return {
    total: live.length,
    confirmed: live.filter(b => b.status === 'CONFIRMED').length,
    waiting: live.filter(b => b.status === 'PENDING').length,
    asked: live.filter(b => !!b.changeRequestType).length,
    completed: live.filter(b => b.status === 'COMPLETED').length,
    noShow: live.filter(b => b.status === 'NO_SHOW').length,
    next: upcoming[0] ?? null,
  }
}

/** The closure, if any, that covers a date for a resource (or for the whole business). */
export function closureOn(closures: Closure[], date: string, resourceId: string | null): Closure | null {
  return closures.find(c => c.dateFrom <= date && c.dateTo >= date && (c.resourceId === null || c.resourceId === resourceId)) ?? null
}

export type PartOfDay = 'Morning' | 'Afternoon' | 'Evening'

export function partOfDay(time: string): PartOfDay {
  const m = toMinutes(time)
  if (m < 12 * 60) return 'Morning'
  if (m < 17 * 60) return 'Afternoon'
  return 'Evening'
}

export interface TimeOption { time: string; resourceIds: string[] }

/** Free start times for the choice of staff. With no resource picked ('anyone') a time is offered when at least one resource is free, and lists every resource that is. */
export function timeOptions(a: Availability | null, resourceId: string | null): TimeOption[] {
  if (!a) return []
  const map = new Map<string, string[]>()
  for (const r of a.resources) {
    if (resourceId && r.resourceId !== resourceId) continue
    for (const s of r.starts) {
      const t = s.slice(0, 5)
      map.set(t, [...(map.get(t) ?? []), r.resourceId])
    }
  }
  return [...map.entries()].map(([time, resourceIds]) => ({ time, resourceIds })).sort((x, y) => x.time.localeCompare(y.time))
}

export function groupByPartOfDay(options: TimeOption[]): { part: PartOfDay; options: TimeOption[] }[] {
  const parts: PartOfDay[] = ['Morning', 'Afternoon', 'Evening']
  return parts.map(part => ({ part, options: options.filter(o => partOfDay(o.time) === part) })).filter(g => g.options.length > 0)
}

/** Which of the resources to book when "anyone" is chosen: the one with the fewest bookings that day, so the load spreads. Ties go to the first. */
export function pickLeastBusy(resourceIds: string[], dayBookings: BookAgencyBooking[]): string {
  let best = resourceIds[0]
  let bestCount = Infinity
  for (const id of resourceIds) {
    const n = dayBookings.filter(b => b.resourceId === id && b.status !== 'CANCELLED').length
    if (n < bestCount) { best = id; bestCount = n }
  }
  return best
}

export type BookingFilter = 'upcoming' | 'today' | 'done' | 'cancelled' | 'all'

/** Search and filter for the bookings list. Search looks at the customer name, phone, email, booking number and service. */
export function filterBookings(list: BookAgencyBooking[], filter: BookingFilter, query: string, today: string): BookAgencyBooking[] {
  const q = query.trim().toLowerCase()
  const out = list.filter(b => {
    const day = b.startDatetime.slice(0, 10)
    const okFilter =
      filter === 'all' ? true
      : filter === 'today' ? day === today && b.status !== 'CANCELLED'
      : filter === 'upcoming' ? (b.status === 'CONFIRMED' || b.status === 'PENDING') && day >= today
      : filter === 'done' ? b.status === 'COMPLETED' || b.status === 'NO_SHOW'
      : b.status === 'CANCELLED'
    if (!okFilter) return false
    if (!q) return true
    return [b.customerName, b.customerPhone, b.customerEmail, b.bookingNumber, b.offeringName].some(v => (v ?? '').toLowerCase().includes(q))
  })
  const asc = filter === 'upcoming' || filter === 'today'
  return out.sort((a, b) => (asc ? a.startDatetime.localeCompare(b.startDatetime) : b.startDatetime.localeCompare(a.startDatetime)))
}

export function filterCounts(list: BookAgencyBooking[], today: string): Record<BookingFilter, number> {
  const c = (f: BookingFilter) => filterBookings(list, f, '', today).length
  return { upcoming: c('upcoming'), today: c('today'), done: c('done'), cancelled: c('cancelled'), all: list.length }
}

export interface PastCustomer { name: string; phone: string; email: string; visits: number }

/** Customers seen before, matched by name or phone, most visits first. A returning customer is filled in with one click. */
export function pastCustomers(list: BookAgencyBooking[], query: string, limit = 5): PastCustomer[] {
  const q = query.trim().toLowerCase()
  if (q.length < 2) return []
  const map = new Map<string, PastCustomer>()
  for (const b of list) {
    if (b.status === 'CANCELLED') continue
    const key = (b.customerPhone ?? '').replace(/\s+/g, '') || b.customerName.toLowerCase()
    const hit = map.get(key)
    if (hit) { hit.visits += 1; if (!hit.email && b.customerEmail) hit.email = b.customerEmail }
    else map.set(key, { name: b.customerName, phone: b.customerPhone ?? '', email: b.customerEmail ?? '', visits: 1 })
  }
  return [...map.values()]
    .filter(c => c.name.toLowerCase().includes(q) || c.phone.replace(/\s+/g, '').includes(q.replace(/\s+/g, '')))
    .sort((a, b) => b.visits - a.visits || a.name.localeCompare(b.name))
    .slice(0, limit)
}

export interface SetupStep { id: 'service' | 'staff' | 'hours'; label: string; done: boolean; hint: string }

/** What a client still needs before the first booking can be taken. The first two are required; the third is optional because new staff start with one set of hours every day. */
export function setupSteps(hasServices: boolean, hasResources: boolean, hasHours: boolean): SetupStep[] {
  return [
    { id: 'service', label: 'Add a service', done: hasServices, hint: 'What customers book, how long it takes, what it costs.' },
    { id: 'staff', label: 'Add staff or a resource', done: hasResources, hint: 'The person, chair or room that gets booked.' },
    { id: 'hours', label: 'Fine-tune working hours (optional)', done: hasHours, hint: 'Days off, breaks and different hours on different days.' },
  ]
}

export interface InvoiceTotals { outstanding: number; overdue: number; paidThisYear: number; openCount: number }

/** Money owed and paid for the billing header. Draft invoices have not been sent and voided ones are cancelled, so neither is counted as owed. */
export function invoiceTotals(list: BookAgencyInvoice[], year: number): InvoiceTotals {
  let outstanding = 0, overdue = 0, paid = 0, openCount = 0
  for (const i of list) {
    if (i.status === 'DRAFT' || i.status === 'VOID') continue
    if (i.balance > 0) { outstanding += i.balance; openCount += 1; if (i.status === 'OVERDUE') overdue += i.balance }
    if (i.amountPaid > 0 && (i.paidAt ?? i.invoiceDate).startsWith(String(year))) paid += i.amountPaid
  }
  return { outstanding, overdue, paidThisYear: paid, openCount }
}

export function rand(n: number): string {
  return `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** '1 h 30 min', '45 min'. */
export function durationLabel(min: number): string {
  if (min < 60) return `${min} min`
  const h = Math.floor(min / 60)
  const m = min % 60
  return m ? `${h} h ${m} min` : `${h} h`
}

/** One line for a resource's weekly hours: 'Mon-Fri 08:00-17:00', 'Mon-Fri 08:00-17:00, Sat 08:00-13:00', or 'No hours set'. */
export function hoursSummary(weekly: WeeklyHours | undefined, fallbackStart: string | null, fallbackEnd: string | null): string {
  const names = ['', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']
  const rows: { weekday: number; text: string }[] = []
  for (let d = 1; d <= 7; d++) {
    const w = windowFor(weekly, fallbackStart, fallbackEnd, d)
    if (w) rows.push({ weekday: d, text: `${fromMinutes(w.open)}-${fromMinutes(w.close)}` })
  }
  if (rows.length === 0) return 'No hours set'
  const parts: string[] = []
  let i = 0
  while (i < rows.length) {
    let j = i
    while (j + 1 < rows.length && rows[j + 1].weekday === rows[j].weekday + 1 && rows[j + 1].text === rows[i].text) j++
    const range = j === i ? names[rows[i].weekday] : j === i + 1 ? `${names[rows[i].weekday]}, ${names[rows[j].weekday]}` : `${names[rows[i].weekday]}-${names[rows[j].weekday]}`
    parts.push(`${range} ${rows[i].text}`)
    i = j + 1
  }
  return parts.join(', ')
}
