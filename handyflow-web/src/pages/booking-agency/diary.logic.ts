// Pure helpers for the booking agency diary screens: weekly hours form, dates, grouping bookings by resource.
import type { DayHours } from '../../types/bookingAgency.types'

export const WEEKDAYS: [number, string][] = [[1, 'Monday'], [2, 'Tuesday'], [3, 'Wednesday'], [4, 'Thursday'], [5, 'Friday'], [6, 'Saturday'], [7, 'Sunday']]

/** One line of the weekly hours form. Times are 'HH:mm'; an empty break means no break. */
export interface DayRow { weekday: number; open: boolean; openTime: string; closeTime: string; breakStart: string; breakEnd: string }

/** '09:00:00' or '09:00' to '09:00'. */
export function hhmm(t: string | null | undefined): string {
  if (!t) return ''
  return t.length >= 5 ? t.slice(0, 5) : t
}

/** The form for a resource: its saved weekly hours, or, when it has none, its single start/end time on every day. */
export function rowsFromServer(days: DayHours[], customised: boolean, fallbackStart: string | null, fallbackEnd: string | null): DayRow[] {
  return WEEKDAYS.map(([weekday]) => {
    const d = days.find(x => x.weekday === weekday)
    if (customised) {
      return d ? { weekday, open: true, openTime: hhmm(d.openTime), closeTime: hhmm(d.closeTime), breakStart: hhmm(d.breakStart), breakEnd: hhmm(d.breakEnd) }
               : { weekday, open: false, openTime: '09:00', closeTime: '17:00', breakStart: '', breakEnd: '' }
    }
    return { weekday, open: true, openTime: hhmm(fallbackStart) || '09:00', closeTime: hhmm(fallbackEnd) || '17:00', breakStart: '', breakEnd: '' }
  })
}

/** An error message for the form, or null when it can be saved. */
export function weekError(rows: DayRow[]): string | null {
  for (const r of rows) {
    if (!r.open) continue
    const name = WEEKDAYS.find(w => w[0] === r.weekday)?.[1] ?? 'Day'
    if (!r.openTime || !r.closeTime) return `${name}: enter opening and closing time`
    if (r.openTime >= r.closeTime) return `${name}: opening time must be before closing time`
    const hasBreak = !!r.breakStart || !!r.breakEnd
    if (hasBreak) {
      if (!r.breakStart || !r.breakEnd) return `${name}: enter both the start and the end of the break`
      if (r.breakStart >= r.breakEnd) return `${name}: the break must start before it ends`
      if (r.breakStart < r.openTime || r.breakEnd > r.closeTime) return `${name}: the break must be inside the opening hours`
    }
  }
  if (!rows.some(r => r.open)) return 'Open on at least one day (or use "Same hours every day")'
  return null
}

/** What is sent to the server: only the open days. */
export function weekPayload(rows: DayRow[]): DayHours[] {
  return rows.filter(r => r.open).map(r => ({
    weekday: r.weekday, openTime: r.openTime, closeTime: r.closeTime,
    breakStart: r.breakStart || null, breakEnd: r.breakEnd || null,
  }))
}

/** A date and an 'HH:mm' time as the text the server reads: 2026-12-15T09:30:00 (no time zone; it is the client's own clock). */
export function combine(date: string, time: string): string {
  return `${date}T${hhmm(time)}:00`
}

/** yyyy-mm-dd moved by some days, in the local calendar. */
export function shiftDate(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number)
  const dt = new Date(y, m - 1, d + days)
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, '0')}-${String(dt.getDate()).padStart(2, '0')}`
}

/** 'Tuesday 15 December 2026' */
export function longDate(date: string): string {
  const [y, m, d] = date.split('-').map(Number)
  return new Date(y, m - 1, d).toLocaleDateString('en-ZA', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })
}

export interface DiaryBooking { id: string; resourceId: string; resourceName: string; startDatetime: string; status: string }

/** Bookings of one day grouped by resource, resources in the order given, each group earliest first. Cancelled bookings go last. */
export function groupByResource<T extends DiaryBooking>(bookings: T[], resources: { id: string; name: string }[]): { resourceId: string; name: string; bookings: T[] }[] {
  const groups = resources.map(r => ({ resourceId: r.id, name: r.name, bookings: [] as T[] }))
  const known = new Set(resources.map(r => r.id))
  for (const b of bookings) {
    let g = groups.find(x => x.resourceId === b.resourceId)
    if (!g && !known.has(b.resourceId)) { g = { resourceId: b.resourceId, name: b.resourceName, bookings: [] }; groups.push(g) }
    g?.bookings.push(b)
  }
  const rank = (s: string) => (s === 'CANCELLED' ? 1 : 0)
  groups.forEach(g => g.bookings.sort((a, b) => rank(a.status) - rank(b.status) || a.startDatetime.localeCompare(b.startDatetime)))
  return groups
}

/** 'HH:mm' of a server date-time such as 2026-12-15T09:30:00. */
export function timeOf(dt: string): string {
  return dt.length >= 16 ? dt.slice(11, 16) : dt
}

export const QUICK_CANCEL_REASONS = ['Customer cancelled', 'Customer did not answer', 'Staff unavailable', 'Business closed', 'Booked by mistake']
