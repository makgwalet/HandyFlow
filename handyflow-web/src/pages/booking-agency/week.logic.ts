// src/pages/booking-agency/week.logic.ts
//
// The week view of the diary: seven day columns, optionally for one person. Pure, so every rule can be tested on its own.
import { closureOn, isoWeekday, pickLeastBusy, toMinutes, windowFor, type OpenWindow } from "./grid.logic"
import type { BookAgencyBooking, BookAgencyResource, Closure, WeeklyHours } from "../../types/bookingAgency.types"

export interface Placed { booking: BookAgencyBooking; lane: number; lanes: number }

const startMin = (b: BookAgencyBooking) => toMinutes(b.startDatetime.slice(11, 16))
const endMin = (b: BookAgencyBooking) => (b.endDatetime.slice(0, 10) === b.startDatetime.slice(0, 10) ? toMinutes(b.endDatetime.slice(11, 16)) : 24 * 60)

/**
 * Puts a day's bookings side by side when they overlap (two people booked at 10:00). A booking that overlaps nothing takes the full width.
 * Bookings that touch (one ends when the next starts) do not overlap. Overlapping chains share the same number of lanes so their widths match.
 */
export function layoutLanes(bookings: BookAgencyBooking[]): Placed[] {
  const sorted = [...bookings].sort((a, b) => startMin(a) - startMin(b) || endMin(b) - endMin(a))
  const out: Placed[] = []
  let cluster: { booking: BookAgencyBooking; lane: number }[] = []
  let clusterEnd = -1
  let laneEnds: number[] = []

  const flush = () => {
    const lanes = Math.max(1, laneEnds.length)
    for (const c of cluster) out.push({ booking: c.booking, lane: c.lane, lanes })
    cluster = []; laneEnds = []; clusterEnd = -1
  }

  for (const b of sorted) {
    const s = startMin(b)
    const e = Math.max(endMin(b), s + 15) // a short booking is still drawn 15 minutes tall, so it takes that space
    if (cluster.length > 0 && s >= clusterEnd) flush()
    let lane = laneEnds.findIndex(end => end <= s)
    if (lane === -1) { lane = laneEnds.length; laneEnds.push(e) } else laneEnds[lane] = e
    cluster.push({ booking: b, lane })
    clusterEnd = Math.max(clusterEnd, e)
  }
  if (cluster.length > 0) flush()
  return out
}

export interface DayWindow { win: OpenWindow | null; closure: Closure | null }

/**
 * When the diary is open on a date. For one person it is their own hours, break and days off. For everyone it is the stretch from the
 * earliest opening to the latest closing of whoever is working that day (no break shown); it is closed only when the whole business is, or
 * when every person is.
 */
export function dayWindow(resources: BookAgencyResource[], hours: Record<string, WeeklyHours>, closures: Closure[], date: string, personId: string | null): DayWindow {
  const weekday = isoWeekday(date)
  const whole = closureOn(closures, date, null)
  const people = personId ? resources.filter(r => r.id === personId) : resources
  const windows: OpenWindow[] = []
  let personClosure: Closure | null = null
  for (const r of people) {
    const c = closureOn(closures, date, r.id)
    if (c) { personClosure = personClosure ?? c; continue }
    const w = windowFor(hours[r.id], r.workingHoursStart, r.workingHoursEnd, weekday)
    if (w) windows.push(w)
  }
  if (whole) return { win: null, closure: whole }
  if (windows.length === 0) return { win: null, closure: people.length > 0 && personClosure ? personClosure : null }
  if (personId) return { win: windows[0], closure: null }
  return { win: { open: Math.min(...windows.map(w => w.open)), close: Math.max(...windows.map(w => w.close)), breakStart: null, breakEnd: null }, closure: null }
}

/** The windows to size the grid from: every day of the week. */
export function weekWindows(resources: BookAgencyResource[], hours: Record<string, WeeklyHours>, closures: Closure[], week: string[], personId: string | null): (OpenWindow | null)[] {
  return week.map(d => dayWindow(resources, hours, closures, d, personId).win)
}

/** Why a click here cannot start a booking, or null. {@code minutes} counts from midnight. */
export function weekProblem(day: DayWindow, minutes: number, isPast: boolean, who: string): string | null {
  if (isPast) return "That time has already passed."
  if (day.closure) return `${who} closed${day.closure.reason ? `: ${day.closure.reason}` : ""}.`
  if (!day.win) return `${who} not working on this day.`
  if (minutes < day.win.open || minutes >= day.win.close) return `Open ${fmt(day.win.open)} to ${fmt(day.win.close)} on this day.`
  if (day.win.breakStart !== null && day.win.breakEnd !== null && minutes >= day.win.breakStart && minutes < day.win.breakEnd) return "That is a break."
  return null
}

function fmt(min: number): string { return `${String(Math.floor(min / 60)).padStart(2, "0")}:${String(min % 60).padStart(2, "0")}` }

/**
 * Who to book when a free spot is clicked. With a person chosen it is that person. With "everyone" it is, among the people working
 * at that time (not closed, not on a break), the one with the fewest bookings that day. Null when nobody is.
 */
export function resourceAt(resources: BookAgencyResource[], hours: Record<string, WeeklyHours>, closures: Closure[], date: string, minutes: number,
                           personId: string | null, dayBookings: BookAgencyBooking[]): string | null {
  const weekday = isoWeekday(date)
  const free = resources.filter(r => {
    if (personId && r.id !== personId) return false
    if (closureOn(closures, date, r.id)) return false
    const w = windowFor(hours[r.id], r.workingHoursStart, r.workingHoursEnd, weekday)
    if (!w || minutes < w.open || minutes >= w.close) return false
    if (w.breakStart !== null && w.breakEnd !== null && minutes >= w.breakStart && minutes < w.breakEnd) return false
    return true
  })
  if (free.length === 0) return null
  return pickLeastBusy(free.map(r => r.id), dayBookings)
}
