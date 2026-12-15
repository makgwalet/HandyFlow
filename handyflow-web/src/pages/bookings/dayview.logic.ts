// Pure layout rules for the day view (a column per person). No React, no network.

export interface DayBooking { id: string; staffId: string | null; startTime: string; endTime: string; durationMinutes: number; status: string }
export interface Person { id: string; name: string }
export interface Column { key: string; staffId: string | null; title: string }

export const PX_PER_MINUTE = 1
export const STEP = 30
export const NO_PERSON = "none"

export function toMinutes(t: string): number {
  const [h, m] = t.split(":").map(Number)
  return h * 60 + (m || 0)
}

export function fromMinutes(m: number): string {
  return `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`
}

/** Bookings that still hold a time (cancelled and no-show ones are shown by the list, not in the day's grid). */
export function live<T extends { status: string }>(bookings: T[]): T[] {
  return bookings.filter(b => b.status !== "CANCELLED" && b.status !== "NO_SHOW")
}

/** One column per active person, in the order given, plus "Not assigned" only when some booking has no person. */
export function columns(people: Person[], bookings: DayBooking[]): Column[] {
  const known = new Set(people.map(p => p.id))
  const cols: Column[] = people.map(p => ({ key: p.id, staffId: p.id, title: p.name }))
  const orphan = bookings.some(b => !b.staffId || !known.has(b.staffId))
  if (orphan || cols.length === 0) cols.push({ key: NO_PERSON, staffId: null, title: cols.length === 0 ? "Bookings" : "Not assigned" })
  return cols
}

export function columnOf(b: DayBooking, cols: Column[]): string {
  const hit = cols.find(c => c.staffId && c.staffId === b.staffId)
  return hit ? hit.key : NO_PERSON
}

/** The hours the grid shows: at least 07:00–19:00, widened to whole hours so every booking fits. */
export function range(bookings: DayBooking[], fromHour = 7, toHour = 19): { start: number; end: number } {
  let s = fromHour * 60, e = toHour * 60
  for (const b of bookings) {
    s = Math.min(s, Math.floor(toMinutes(b.startTime) / 60) * 60)
    const end = b.endTime === "00:00:00" || b.endTime === "00:00" ? 24 * 60 : toMinutes(b.endTime)
    e = Math.max(e, Math.ceil(end / 60) * 60)
  }
  return { start: s, end: Math.min(e, 24 * 60) }
}

/** Pixel position and size of a booking in a grid that starts at {@code rangeStart} minutes. A booking is always at least 24px tall. */
export function box(b: DayBooking, rangeStart: number, rangeEnd: number): { top: number; height: number } {
  const start = toMinutes(b.startTime)
  const rawEnd = b.endTime === "00:00:00" || b.endTime === "00:00" ? 24 * 60 : toMinutes(b.endTime)
  const end = rawEnd > start ? rawEnd : start + (b.durationMinutes || STEP)
  const top = (start - rangeStart) * PX_PER_MINUTE
  const height = Math.max(24, (Math.min(end, rangeEnd) - start) * PX_PER_MINUTE)
  return { top, height }
}

/** Side-by-side lanes for bookings that overlap inside one column (old data or an unassigned column can overlap). */
export function lanes(bookings: DayBooking[]): Map<string, { lane: number; of: number }> {
  const sorted = [...bookings].sort((a, b) => toMinutes(a.startTime) - toMinutes(b.startTime))
  const result = new Map<string, { lane: number; of: number }>()
  let group: DayBooking[] = []
  let groupEnd = -1
  const flush = () => {
    if (group.length === 0) return
    const laneEnds: number[] = []
    const placed: [DayBooking, number][] = []
    for (const b of group) {
      const s = toMinutes(b.startTime)
      let lane = laneEnds.findIndex(e => e <= s)
      if (lane === -1) { lane = laneEnds.length; laneEnds.push(0) }
      laneEnds[lane] = b.endTime <= b.startTime ? s + STEP : toMinutes(b.endTime)
      placed.push([b, lane])
    }
    for (const [b, lane] of placed) result.set(b.id, { lane, of: laneEnds.length })
    group = []
  }
  for (const b of sorted) {
    const s = toMinutes(b.startTime)
    const e = b.endTime <= b.startTime ? s + STEP : toMinutes(b.endTime)
    if (group.length && s >= groupEnd) { flush(); groupEnd = -1 }
    group.push(b)
    groupEnd = Math.max(groupEnd, e)
  }
  flush()
  return result
}

/** The start time under a click: y pixels from the top of the column, rounded down to the grid step. Clamped to the grid. */
export function timeAtY(y: number, rangeStart: number, rangeEnd: number): string {
  const raw = rangeStart + Math.floor(Math.max(0, y) / PX_PER_MINUTE / STEP) * STEP
  return fromMinutes(Math.min(raw, rangeEnd - STEP))
}

/** The address a click on an empty slot goes to. The Bookings screen opens the new-booking form with these filled in. */
export function newBookingLink(date: string, staffId: string | null, time: string): string {
  const q = new URLSearchParams({ newDate: date, newTime: time })
  if (staffId) q.set("newStaff", staffId)
  return `/bookings/bookings?${q.toString()}`
}

/** Reads those values back. Returns null unless a valid date is present (a link typed by hand must not break the form). */
export function readNewBooking(params: URLSearchParams): { date: string; staffId: string; time: string } | null {
  const date = params.get("newDate") ?? ""
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return null
  const time = params.get("newTime") ?? ""
  const staffId = params.get("newStaff") ?? ""
  return { date, staffId: /^[0-9a-f-]{36}$/i.test(staffId) ? staffId : "", time: /^\d{2}:\d{2}$/.test(time) ? time : "" }
}

/** The address of the printable day sheet: everyone, or one person when a staff id is given. */
export function sheetUrl(date: string, staffId: string | null): string {
  return `/api/v1/bookings/day-sheet.pdf?date=${encodeURIComponent(date)}` + (staffId ? `&staffId=${encodeURIComponent(staffId)}` : "")
}

/** "Day sheet 2026-12-15.pdf", or "Day sheet 2026-12-15 Nomsa.pdf" for one person. Characters a file name cannot hold are dropped. */
export function sheetFileName(date: string, personName: string | null): string {
  const who = (personName ?? "").replace(/[^\p{L}\p{N} .-]/gu, "").trim()
  return `Day sheet ${date}${who ? " " + who : ""}.pdf`
}

/** Only waiting or confirmed bookings can be dragged, and only inside a real person's column (a move keeps the person). */
export function canDrag(status: string, columnKey: string): boolean {
  return (status === "PENDING" || status === "CONFIRMED") && columnKey !== NO_PERSON
}

/**
 * Where a dragged booking starts when dropped: the pointer's y in the column, less where it was grabbed on the booking, rounded to the
 * grid step and kept inside the grid so the whole booking still fits. Returns null when it cannot fit before the end of the grid.
 */
export function dropStart(y: number, grabOffsetPx: number, durationMinutes: number, rangeStart: number, rangeEnd: number): string | null {
  if (durationMinutes <= 0 || rangeStart + durationMinutes > rangeEnd) return null
  const raw = rangeStart + Math.round((y - grabOffsetPx) / PX_PER_MINUTE / STEP) * STEP
  const latest = Math.floor((rangeEnd - durationMinutes - rangeStart) / STEP) * STEP + rangeStart
  return fromMinutes(Math.max(rangeStart, Math.min(raw, latest)))
}

export function moveQuestion(name: string, from: string, to: string): string {
  return `Move ${name || "this booking"} from ${from.substring(0, 5)} to ${to.substring(0, 5)}?`
}
