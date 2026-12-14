import { useEffect, useRef, useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Chip, Skeleton } from "./agencyUi"
import { friendlyDate, groupByPartOfDay, pickLeastBusy, timeOptions } from "./grid.logic"
import { shiftDate } from "./diary.logic"
import type { Availability, BookAgencyBooking, BookAgencyOffering, BookAgencyResource } from "../../types/bookingAgency.types"

export interface PickedTime { time: string; resourceId: string }

interface Props {
  /** A booking being moved: its own time counts as free. */
  ignoreBookingId?: string
  clientId: string
  offering: BookAgencyOffering | null
  date: string
  onDate: (d: string) => void
  today: string
  resources: BookAgencyResource[]
  staffId: string | null
  onStaff: (id: string | null) => void
  picked: PickedTime | null
  onPick: (p: PickedTime | null) => void
  /** A time and resource to select as soon as the free times load (from a click on the diary). */
  prefill?: PickedTime | null
}

/** Day, staff and free times of one service. Only times that fit hours, breaks, closures and other bookings are shown. */
export function SlotPicker({ clientId, offering, date, onDate, today, resources, staffId, onStaff, picked, onPick, prefill, ignoreBookingId }: Props) {
  const [availability, setAvailability] = useState<Availability | null>(null)
  const [dayBookings, setDayBookings] = useState<BookAgencyBooking[]>([])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState("")
  const [missed, setMissed] = useState("")
  const prefillUsed = useRef(false)
  const offeringId = offering?.id

  useEffect(() => {
    onPick(null)
    setAvailability(null)
    setError("")
    if (!offeringId || !date) return
    let live = true
    setLoading(true)
    Promise.all([bookingAgencyApi.getAvailability(clientId, offeringId, date, undefined, ignoreBookingId), bookingAgencyApi.getDiary(clientId, date, date)])
      .then(([a, d]) => {
        if (!live) return
        setAvailability(a)
        setDayBookings(d)
        if (prefill && !prefillUsed.current) {
          prefillUsed.current = true
          const hit = timeOptions(a, prefill.resourceId).find(o => o.time === prefill.time)
          if (hit) { onStaff(prefill.resourceId); onPick({ time: hit.time, resourceId: prefill.resourceId }) }
          else setMissed(`${prefill.time} is not free for this service. Pick another time.`)
        }
      })
      .catch((e: { response?: { data?: { message?: string } } }) => { if (live) setError(e.response?.data?.message ?? "Could not load free times") })
      .finally(() => { if (live) setLoading(false) })
    return () => { live = false }
    // onPick, onStaff and prefill are intentionally left out: a new array of free times is only wanted when the service, day or client changes.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [clientId, offeringId, date, ignoreBookingId])

  const options = timeOptions(availability, staffId)
  const groups = groupByPartOfDay(options)
  const names = new Map(resources.map(r => [r.id, r.name]))
  const tomorrow = shiftDate(today, 1)

  const choose = (time: string, resourceIds: string[]) => {
    setMissed("")
    onPick({ time, resourceId: staffId ?? pickLeastBusy(resourceIds, dayBookings) })
  }

  return (
    <div>
      <div className="ba-row-flex" style={{ marginBottom: 10 }}>
        <Chip pressed={date === today} onClick={() => onDate(today)}>Today</Chip>
        <Chip pressed={date === tomorrow} onClick={() => onDate(tomorrow)}>Tomorrow</Chip>
        <input type="date" className="ba-input" style={{ width: 150 }} value={date} min={today} aria-label="Pick a day"
          onChange={e => e.target.value && onDate(e.target.value)} />
        {date !== today && date !== tomorrow && <span className="ba-muted">{friendlyDate(date, today)}</span>}
      </div>

      {resources.length > 1 && (
        <div className="ba-chips" style={{ marginBottom: 10 }} role="group" aria-label="Who">
          <Chip pressed={staffId === null} onClick={() => onStaff(null)}>Anyone</Chip>
          {resources.map(r => <Chip key={r.id} pressed={staffId === r.id} onClick={() => onStaff(r.id)}>{r.name}</Chip>)}
        </div>
      )}

      {missed && <Alert tone="warning">{missed}</Alert>}
      {error && <Alert>{error}</Alert>}
      {!offering ? <div className="ba-hint">Choose a service first.</div>
        : loading ? <Skeleton rows={2} height={36} />
        : availability && groups.length === 0 ? (
          <div className="ba-summarybar">
            Nothing free {staffId ? `for ${names.get(staffId) ?? "this person"} ` : ""}on {friendlyDate(date, today)}.{" "}
            <Button size="sm" variant="secondary" onClick={() => onDate(shiftDate(date, 1))}>Try the next day</Button>
          </div>
        ) : groups.map(g => (
          <div key={g.part} className="ba-slotgroup">
            <div>{g.part}</div>
            <div className="ba-slots">
              {g.options.map(o => {
                const on = picked?.time === o.time && (staffId ? picked.resourceId === staffId : o.resourceIds.includes(picked.resourceId))
                return (
                  <button key={o.time} type="button" className="ba-slot" aria-pressed={on} onClick={() => choose(o.time, o.resourceIds)}
                    title={staffId ? undefined : `Free: ${o.resourceIds.map(id => names.get(id) ?? "").join(", ")}`}>
                    {o.time}
                  </button>
                )
              })}
            </div>
          </div>
        ))}
      {availability && offering && groups.length > 0 && (
        <div className="ba-hint">{offering.durationMinutes} min{offering.bufferMinutes ? ` plus ${offering.bufferMinutes} min to reset` : ""}. {staffId ? "" : "With Anyone, the least busy person is chosen."}</div>
      )}
    </div>
  )
}
