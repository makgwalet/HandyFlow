import { useEffect, useMemo, useRef, useState } from "react"
import { CalendarPlus } from "lucide-react"
import { EmptyState, StatusBadge } from "./agencyUi"
import { blockPosition, closureOn, fromMinutes, gridRange, isoWeekday, slotFromOffset, toMinutes, windowFor, type OpenWindow } from "./grid.logic"
import { timeOf } from "./diary.logic"
import type { BookAgencyBooking, BookAgencyResource, Closure, WeeklyHours } from "../../types/bookingAgency.types"

const HH = 64 // pixels per hour, also set in the css as --hh

interface Column { id: string; name: string; role: string | null; win: OpenWindow | null; closure: Closure | null }

interface GridProps {
  date: string
  isToday: boolean
  resources: BookAgencyResource[]
  hours: Record<string, WeeklyHours>
  bookings: BookAgencyBooking[]
  closures: Closure[]
  onOpen: (b: BookAgencyBooking) => void
  onSlot: (resourceId: string, time: string) => void
  onNotice: (message: string) => void
}

function nowMinutes(): number {
  const n = new Date()
  return n.getHours() * 60 + n.getMinutes()
}

/** Why a click at this time on this column cannot start a booking, or null when it can. */
function problemAt(col: Column, minutes: number, isPast: boolean): string | null {
  if (isPast) return "That time has already passed."
  if (col.closure) return `${col.name} is closed${col.closure.reason ? `: ${col.closure.reason}` : ""}.`
  if (!col.win) return `${col.name} is not working on this day.`
  if (minutes < col.win.open || minutes >= col.win.close) return `${col.name} works ${fromMinutes(col.win.open)} to ${fromMinutes(col.win.close)}.`
  if (col.win.breakStart !== null && col.win.breakEnd !== null && minutes >= col.win.breakStart && minutes < col.win.breakEnd) return `${col.name} is on a break then.`
  return null
}

/** The day as a time grid: one column per person or resource, bookings drawn where they happen. A click on free space starts a booking at that time. */
export function DiaryGrid({ date, isToday, resources, hours, bookings, closures, onOpen, onSlot, onNotice }: GridProps) {
  const weekday = isoWeekday(date)
  const wrapRef = useRef<HTMLDivElement>(null)
  const [hover, setHover] = useState<{ id: string; minutes: number } | null>(null)
  const [now, setNow] = useState(nowMinutes())

  useEffect(() => {
    if (!isToday) return
    const t = window.setInterval(() => setNow(nowMinutes()), 60000)
    return () => window.clearInterval(t)
  }, [isToday])

  const columns: Column[] = useMemo(() => {
    const cols: Column[] = resources.map(r => ({ id: r.id, name: r.name, role: r.roleDescription, win: windowFor(hours[r.id], r.workingHoursStart, r.workingHoursEnd, weekday), closure: closureOn(closures, date, r.id) }))
    for (const b of bookings) {
      if (!cols.some(c => c.id === b.resourceId)) cols.push({ id: b.resourceId, name: b.resourceName, role: "No longer active", win: null, closure: closureOn(closures, date, b.resourceId) })
    }
    return cols
  }, [resources, hours, bookings, closures, date, weekday])

  const { startHour, endHour } = useMemo(() => gridRange(columns.map(c => c.win), bookings), [columns, bookings])
  const rows = endHour - startHour
  const bodyHeight = rows * HH

  // Bring the interesting part into view: the current time, else the first booking, else opening time.
  useEffect(() => {
    const el = wrapRef.current
    if (!el) return
    const firstBooking = bookings.length ? Math.min(...bookings.map(b => toMinutes(timeOf(b.startDatetime)))) : NaN
    const firstOpen = Math.min(...columns.map(c => c.win?.open ?? Infinity))
    const target = isToday ? now - 60 : Number.isFinite(firstBooking) ? firstBooking - 30 : Number.isFinite(firstOpen) ? firstOpen : startHour * 60
    el.scrollTop = Math.max(0, ((target - startHour * 60) / 60) * HH)
    // Only when the day or the visible range changes, not on every minute tick.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [date, startHour, endHour])

  if (columns.length === 0) {
    return <EmptyState icon={<CalendarPlus size={32} />} title="No staff or resources yet" text="Add the people, chairs or rooms that can be booked, then the diary appears here." />
  }

  const isPastAt = (minutes: number) => date < localToday() || (isToday && minutes < now - 5)

  const pointerMinutes = (e: React.MouseEvent<HTMLDivElement>) => {
    const rect = e.currentTarget.getBoundingClientRect()
    return toMinutes(slotFromOffset(((e.clientY - rect.top) / HH) * 60, startHour))
  }

  return (
    <div className="ba-gridwrap" ref={wrapRef}>
      <div className="ba-grid" style={{ gridTemplateColumns: `56px repeat(${columns.length}, minmax(180px, 1fr))` }}>
        <div className="ba-grid-corner" />
        {columns.map(c => (
          <div key={c.id} className="ba-grid-head">
            {c.name}
            <small>{c.closure ? "Closed" : c.win ? `${fromMinutes(c.win.open)} to ${fromMinutes(c.win.close)}` : "Day off"}{c.role && !c.closure ? `, ${c.role}` : ""}</small>
          </div>
        ))}

        <div className="ba-axis" style={{ height: bodyHeight }}>
          {Array.from({ length: rows }, (_, i) => <div key={i} className="ba-axis-h">{fromMinutes((startHour + i) * 60)}</div>)}
        </div>

        {columns.map(c => {
          const own = bookings.filter(b => b.resourceId === c.id)
          const top0 = startHour * 60
          const offBefore = c.win ? Math.max(0, c.win.open - top0) : 0
          const offAfter = c.win ? Math.max(0, endHour * 60 - c.win.close) : 0
          const ghostProblem = hover && hover.id === c.id ? problemAt(c, hover.minutes, isPastAt(hover.minutes)) : "x"
          return (
            <div key={c.id} className="ba-col" style={{ height: bodyHeight }}
              onMouseMove={e => { const m = pointerMinutes(e); if (!hover || hover.id !== c.id || hover.minutes !== m) setHover({ id: c.id, minutes: m }) }}
              onMouseLeave={() => setHover(null)}
              onClick={e => {
                const m = pointerMinutes(e)
                const why = problemAt(c, m, isPastAt(m))
                if (why) onNotice(why); else onSlot(c.id, fromMinutes(m))
              }}>
              {(!c.win || c.closure) && (
                <div className={`ba-off${c.closure ? " ba-closed" : ""}`} style={{ top: 0, height: bodyHeight }}>
                  <div className="ba-off-label">{c.closure ? `Closed${c.closure.reason ? `: ${c.closure.reason}` : ""}` : "Day off"}</div>
                </div>
              )}
              {c.win && !c.closure && (
                <>
                  {offBefore > 0 && <div className="ba-off" style={{ top: 0, height: (offBefore / 60) * HH }} />}
                  {offAfter > 0 && <div className="ba-off" style={{ top: ((c.win.close - top0) / 60) * HH, height: (offAfter / 60) * HH }} />}
                  {c.win.breakStart !== null && c.win.breakEnd !== null && (
                    <div className="ba-off" style={{ top: ((c.win.breakStart - top0) / 60) * HH, height: ((c.win.breakEnd - c.win.breakStart) / 60) * HH }}>
                      <div className="ba-off-label">Break</div>
                    </div>
                  )}
                </>
              )}
              {hover && hover.id === c.id && ghostProblem === null && (
                <div className="ba-ghost" style={{ top: ((hover.minutes - top0) / 60) * HH }}>{fromMinutes(hover.minutes)} New booking</div>
              )}
              {own.map(b => {
                const pos = blockPosition(b, startHour)
                const px = (pos.height / 60) * HH
                const tall = px >= 46
                return (
                  <button key={b.id} type="button" className={`ba-block ba-s-${b.status}`} style={{ top: (pos.top / 60) * HH, height: px }}
                    aria-label={`${timeOf(b.startDatetime)} ${b.customerName}, ${b.offeringName}, ${b.status}`}
                    onClick={e => { e.stopPropagation(); onOpen(b) }}>
                    <b>{timeOf(b.startDatetime)} {b.customerName}</b>
                    {tall ? <span>{b.offeringName}{b.customerPhone ? `, ${b.customerPhone}` : ""}</span> : null}
                  </button>
                )
              })}
              {isToday && now >= top0 && now <= endHour * 60 && <div className="ba-now" style={{ top: ((now - top0) / 60) * HH }} />}
            </div>
          )
        })}
      </div>
    </div>
  )
}

function localToday(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`
}

/** The same day as a plain list in time order: easier to read on a phone, and for a quick scan. */
export function DiaryAgenda({ bookings, onOpen }: { bookings: BookAgencyBooking[]; onOpen: (b: BookAgencyBooking) => void }) {
  const sorted = [...bookings].sort((a, b) => a.startDatetime.localeCompare(b.startDatetime))
  if (sorted.length === 0) return <EmptyState icon={<CalendarPlus size={32} />} title="Nothing booked" text="Use New booking to add the first one for this day." />
  return (
    <div className="ba-agenda">
      {sorted.map(b => (
        <button key={b.id} type="button" className={`ba-agenda-item ba-s-${b.status}`} onClick={() => onOpen(b)}>
          <div className="ba-agenda-time">{timeOf(b.startDatetime)}<small>{timeOf(b.endDatetime)}</small></div>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontWeight: 700 }}>{b.customerName}</div>
            <div className="ba-li-sub" style={{ opacity: 1 }}>{b.offeringName} with {b.resourceName}</div>
          </div>
          <StatusBadge status={b.status} />
        </button>
      ))}
    </div>
  )
}
