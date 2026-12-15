import { useEffect, useMemo, useRef, useState } from "react"
import { blockPosition, fromMinutes, gridRange, shortDay, dayOfMonth, slotFromOffset, toMinutes } from "./grid.logic"
import { timeOf } from "./diary.logic"
import { dayWindow, layoutLanes, resourceAt, weekProblem, weekWindows } from "./week.logic"
import type { BookAgencyBooking, BookAgencyResource, Closure, WeeklyHours } from "../../types/bookingAgency.types"

const HH = 64 // pixels per hour, also set in the css as --hh

interface Props {
  week: string[]
  today: string
  resources: BookAgencyResource[]
  hours: Record<string, WeeklyHours>
  bookings: BookAgencyBooking[]
  closures: Closure[]
  /** One person, or null for everyone. */
  personId: string | null
  onOpen: (b: BookAgencyBooking) => void
  onSlot: (resourceId: string, date: string, time: string) => void
  onNotice: (message: string) => void
  onDay: (date: string) => void
}

function nowMinutes(): number {
  const n = new Date()
  return n.getHours() * 60 + n.getMinutes()
}

/** The week as a time grid: a column per day. With "everyone" bookings of different people that overlap sit side by side. */
export function WeekGrid({ week, today, resources, hours, bookings, closures, personId, onOpen, onSlot, onNotice, onDay }: Props) {
  const wrapRef = useRef<HTMLDivElement>(null)
  const [hover, setHover] = useState<{ date: string; minutes: number } | null>(null)
  const [now, setNow] = useState(nowMinutes())
  const weekHasToday = week.includes(today)

  useEffect(() => {
    if (!weekHasToday) return
    const t = window.setInterval(() => setNow(nowMinutes()), 60000)
    return () => window.clearInterval(t)
  }, [weekHasToday])

  const shown = useMemo(() => bookings.filter(b => !personId || b.resourceId === personId), [bookings, personId])
  const days = useMemo(() => week.map(date => ({
    date,
    win: dayWindow(resources, hours, closures, date, personId),
    placed: layoutLanes(shown.filter(b => b.startDatetime.slice(0, 10) === date)),
  })), [week, resources, hours, closures, personId, shown])

  const { startHour, endHour } = useMemo(() => gridRange(weekWindows(resources, hours, closures, week, personId), shown), [resources, hours, closures, week, personId, shown])
  const rows = endHour - startHour
  const bodyHeight = rows * HH
  const who = personId ? `${resources.find(r => r.id === personId)?.name ?? "This person is"}` : "Everyone is"
  const whoText = personId ? `${who} is` : who

  useEffect(() => {
    const el = wrapRef.current
    if (!el) return
    const first = shown.length ? Math.min(...shown.map(b => toMinutes(timeOf(b.startDatetime)))) : NaN
    const target = weekHasToday ? now - 60 : Number.isFinite(first) ? first - 30 : startHour * 60
    el.scrollTop = Math.max(0, ((target - startHour * 60) / 60) * HH)
    // Only when the week or the visible range changes, not on every minute tick.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [week[0], personId, startHour, endHour])

  const isPastAt = (date: string, minutes: number) => date < today || (date === today && minutes < now - 5)
  const pointerMinutes = (e: React.MouseEvent<HTMLDivElement>) => {
    const rect = e.currentTarget.getBoundingClientRect()
    return toMinutes(slotFromOffset(((e.clientY - rect.top) / HH) * 60, startHour))
  }

  return (
    <div className="ba-gridwrap" ref={wrapRef}>
      <div className="ba-grid" style={{ gridTemplateColumns: `56px repeat(7, minmax(120px, 1fr))` }}>
        <div className="ba-grid-corner" />
        {days.map(d => (
          <button key={d.date} type="button" className="ba-grid-head" style={{ textAlign: "left", cursor: "pointer", border: "none", borderBottom: "1px solid var(--hf-border)", font: "inherit" }}
            aria-label={`Open ${d.date}`} data-today={d.date === today} onClick={() => onDay(d.date)}>
            {shortDay(d.date)} {dayOfMonth(d.date)}
            <small>{d.win.closure ? "Closed" : d.win.win ? `${fromMinutes(d.win.win.open)} to ${fromMinutes(d.win.win.close)}` : "Day off"}</small>
          </button>
        ))}

        <div className="ba-axis" style={{ height: bodyHeight }}>
          {Array.from({ length: rows }, (_, i) => <div key={i} className="ba-axis-h">{fromMinutes((startHour + i) * 60)}</div>)}
        </div>

        {days.map(d => {
          const top0 = startHour * 60
          const w = d.win.win
          const offBefore = w ? Math.max(0, w.open - top0) : 0
          const offAfter = w ? Math.max(0, endHour * 60 - w.close) : 0
          const hoverHere = hover && hover.date === d.date ? hover : null
          const hoverOk = hoverHere ? weekProblem(d.win, hoverHere.minutes, isPastAt(d.date, hoverHere.minutes), whoText) === null : false
          return (
            <div key={d.date} className="ba-col" style={{ height: bodyHeight }} data-date={d.date}
              onMouseMove={e => { const m = pointerMinutes(e); if (!hover || hover.date !== d.date || hover.minutes !== m) setHover({ date: d.date, minutes: m }) }}
              onMouseLeave={() => setHover(null)}
              onClick={e => {
                const m = pointerMinutes(e)
                const why = weekProblem(d.win, m, isPastAt(d.date, m), whoText)
                if (why) { onNotice(why); return }
                const dayBookings = shown.filter(b => b.startDatetime.slice(0, 10) === d.date)
                const id = resourceAt(resources, hours, closures, d.date, m, personId, dayBookings)
                if (!id) onNotice("Nobody is working then."); else onSlot(id, d.date, fromMinutes(m))
              }}>
              {(!w || d.win.closure) && (
                <div className={`ba-off${d.win.closure ? " ba-closed" : ""}`} style={{ top: 0, height: bodyHeight }}>
                  <div className="ba-off-label">{d.win.closure ? `Closed${d.win.closure.reason ? `: ${d.win.closure.reason}` : ""}` : "Day off"}</div>
                </div>
              )}
              {w && !d.win.closure && (
                <>
                  {offBefore > 0 && <div className="ba-off" style={{ top: 0, height: (offBefore / 60) * HH }} />}
                  {offAfter > 0 && <div className="ba-off" style={{ top: ((w.close - top0) / 60) * HH, height: (offAfter / 60) * HH }} />}
                  {w.breakStart !== null && w.breakEnd !== null && (
                    <div className="ba-off" style={{ top: ((w.breakStart - top0) / 60) * HH, height: ((w.breakEnd - w.breakStart) / 60) * HH }}>
                      <div className="ba-off-label">Break</div>
                    </div>
                  )}
                </>
              )}
              {hoverHere && hoverOk && <div className="ba-ghost" style={{ top: ((hoverHere.minutes - top0) / 60) * HH }}>{fromMinutes(hoverHere.minutes)}</div>}
              {d.placed.map(({ booking: b, lane, lanes }) => {
                const pos = blockPosition(b, startHour)
                const px = (pos.height / 60) * HH
                return (
                  <button key={b.id} type="button" className={`ba-block ba-s-${b.status}`}
                    style={{ top: (pos.top / 60) * HH, height: px, left: `calc(${(lane / lanes) * 100}% + 2px)`, right: "auto", width: `calc(${100 / lanes}% - 4px)` }}
                    aria-label={`${timeOf(b.startDatetime)} ${b.customerName}, ${b.offeringName}, ${b.resourceName}, ${b.status}`}
                    onClick={e => { e.stopPropagation(); onOpen(b) }}>
                    <b>{timeOf(b.startDatetime)} {b.customerName}</b>
                    {px >= 46 ? <span>{b.offeringName}{!personId ? `, ${b.resourceName}` : ""}</span> : null}
                  </button>
                )
              })}
              {d.date === today && now >= top0 && now <= endHour * 60 && <div className="ba-now" style={{ top: ((now - top0) / 60) * HH }} />}
            </div>
          )
        })}
      </div>
    </div>
  )
}
