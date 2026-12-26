import { useCallback, useEffect, useMemo, useState } from "react"
import { CalendarOff, CalendarRange, ChevronLeft, ChevronRight, LayoutList, Rows3 } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Chip, Skeleton, errorText } from "./agencyUi"
import { DiaryAgenda, DiaryGrid } from "./DiaryGrid"
import { WeekGrid } from "./WeekGrid"
import { ClosuresDrawer } from "./ClosuresDrawer"
import { bookingsOn, countsByDate, dayOfMonth, daySummary, friendlyDate, shortDay, weekOf } from "./grid.logic"
import { longDate, shiftDate, timeOf } from "./diary.logic"
import { localDate } from "./bookingAgency.logic"
import type { ClientData } from "./useClientData"
import type { NewBookingPrefill } from "./NewBookingDrawer"
import type { BookAgencyBooking, BookAgencyClient, Closure } from "../../types/bookingAgency.types"
import { useAgencyAccess } from "./access"

interface Props {
  client: BookAgencyClient
  data: ClientData
  /** Goes up by one after any change elsewhere (a booking made, moved, cancelled), so the diary reloads. */
  version: number
  date: string
  onDate: (d: string) => void
  onOpen: (b: BookAgencyBooking) => void
  onNew: (prefill: NewBookingPrefill) => void
  onNotice: (message: string) => void
}

/** The day at a glance. Week strip on top, time grid below, click free space to book, click a booking for its panel. */
export function DiaryTab({ client, data, version, date, onDate, onOpen, onNew, onNotice }: Props) {
  const { canSetup } = useAgencyAccess()
  const today = localDate(new Date())
  const week = useMemo(() => weekOf(date), [date])
  const weekStart = week[0]
  const weekEnd = week[6]
  const [bookings, setBookings] = useState<BookAgencyBooking[]>([])
  const [closures, setClosures] = useState<Closure[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [view, setView] = useState<"grid" | "week" | "list">(() => (window.matchMedia?.("(max-width: 860px)").matches ? "list" : "grid"))
  const [showCancelled, setShowCancelled] = useState(false)
  const [closuresOpen, setClosuresOpen] = useState(false)
  const [person, setPerson] = useState<string>("")
  const [reloadKey, setReloadKey] = useState(0)

  const load = useCallback(() => {
    let live = true
    setError("")
    Promise.all([bookingAgencyApi.getDiary(client.id, weekStart, weekEnd), bookingAgencyApi.getClosures(client.id, weekStart)])
      .then(([b, c]) => { if (live) { setBookings(b); setClosures(c) } })
      .catch(e => { if (live) setError(errorText(e, "Could not load the diary")) })
      .finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [client.id, weekStart, weekEnd])
  useEffect(() => { setLoading(true) }, [client.id, weekStart])
  useEffect(load, [load, version, reloadKey])

  const activeResources = data.resources.filter(r => r.active)
  const dayAll = bookingsOn(bookings, date, true)
  const dayShown = bookingsOn(bookings, date, showCancelled)
  const counts = countsByDate(bookings)
  const isToday = date === today
  const summary = daySummary(dayAll, isToday, new Date().toTimeString().slice(0, 5))
  const cancelledCount = (view === "week" ? bookings : dayAll).filter(b => b.status === "CANCELLED").length

  return (
    <div>
      <div className="ba-bar">
        <Button icon aria-label={view === "week" ? "Previous week" : "Previous day"} onClick={() => onDate(shiftDate(date, view === "week" ? -7 : -1))}><ChevronLeft size={16} /></Button>
        <Button icon aria-label={view === "week" ? "Next week" : "Next day"} onClick={() => onDate(shiftDate(date, view === "week" ? 7 : 1))}><ChevronRight size={16} /></Button>
        <Button onClick={() => onDate(today)} disabled={view === "week" ? week.includes(today) : isToday}>{view === "week" ? "This week" : "Today"}</Button>
        <input className="ba-input" type="date" style={{ width: 150 }} aria-label="Go to a date" value={date} onChange={e => e.target.value && onDate(e.target.value)} />
        <div className="ba-spacer" />
        <div className="ba-row-flex" role="group" aria-label="View">
          <Chip pressed={view === "grid"} onClick={() => setView("grid")}><Rows3 size={14} />Day</Chip>
          <Chip pressed={view === "week"} onClick={() => setView("week")}><CalendarRange size={14} />Week</Chip>
          <Chip pressed={view === "list"} onClick={() => setView("list")}><LayoutList size={14} />List</Chip>
        </div>
        {view === "week" && activeResources.length > 1 && (
          <select className="ba-input" style={{ width: 170 }} aria-label="Whose week" value={person} onChange={e => setPerson(e.target.value)}>
            <option value="">Everyone</option>
            {activeResources.map(r => <option key={r.id} value={r.id}>{r.name}</option>)}
          </select>
        )}
        {canSetup && <Button onClick={() => setClosuresOpen(true)}><CalendarOff size={15} />Days off</Button>}
      </div>

      <div className="ba-weekstrip" role="group" aria-label="Week">
        {week.map(d => (
          <button key={d} type="button" className="ba-weekday" aria-pressed={d === date} data-today={d === today} onClick={() => onDate(d)}>
            <small>{shortDay(d)}</small><b>{dayOfMonth(d)}</b><i>{counts[d] ? `${counts[d]} booked` : "free"}</i>
          </button>
        ))}
      </div>

      <div className="ba-row-flex" style={{ marginBottom: 8 }}>
        <span className="ba-date-title">{view === "week" ? `${longDate(weekStart)} to ${longDate(weekEnd)}` : `${isToday ? "Today, " : ""}${longDate(date)}`}</span>
        {cancelledCount > 0 && <Chip pressed={showCancelled} onClick={() => setShowCancelled(v => !v)}>Show {cancelledCount} cancelled</Chip>}
      </div>
      {view !== "week" && <div className="ba-summary">
        {summary.total === 0 ? <span>Nothing booked {friendlyDate(date, today).toLowerCase()}.</span> : (
          <>
            <span><b>{summary.total}</b> {summary.total === 1 ? "booking" : "bookings"}</span>
            {summary.confirmed > 0 && <span><b>{summary.confirmed}</b> to come</span>}
            {summary.asked > 0 && <span><b>{summary.asked}</b> asked for a change</span>}
            {summary.waiting > 0 && <span><b>{summary.waiting}</b> waiting for the client</span>}
            {summary.completed > 0 && <span><b>{summary.completed}</b> done</span>}
            {summary.noShow > 0 && <span><b>{summary.noShow}</b> no-show</span>}
            {summary.next && <span>Next: <b>{timeOf(summary.next.startDatetime)} {summary.next.customerName}</b></span>}
          </>
        )}
      </div>}

      {error && <Alert>{error} <Button size="sm" onClick={() => setReloadKey(k => k + 1)}>Try again</Button></Alert>}
      {loading || data.loading ? <Skeleton rows={5} height={44} /> : view === "week" ? (
        <WeekGrid week={week} today={today} resources={activeResources} hours={data.hours} bookings={showCancelled ? bookings : bookings.filter(b => b.status !== "CANCELLED")} closures={closures}
          personId={person && activeResources.some(r => r.id === person) ? person : null} onOpen={onOpen} onNotice={onNotice}
          onSlot={(resourceId, d, time) => onNew({ date: d, resourceId, time })} onDay={d => { onDate(d); setView("grid") }} />
      ) : view === "grid" ? (
        <DiaryGrid date={date} isToday={isToday} resources={activeResources} hours={data.hours} bookings={dayShown} closures={closures}
          onOpen={onOpen} onSlot={(resourceId, time) => onNew({ date, resourceId, time })} onNotice={onNotice} />
      ) : (
        <DiaryAgenda bookings={dayShown} onOpen={onOpen} />
      )}

      {closuresOpen && <ClosuresDrawer client={client} resources={data.resources} onClose={() => setClosuresOpen(false)} onChanged={() => setReloadKey(k => k + 1)} />}
    </div>
  )
}
