import { useEffect, useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Sheet, Skeleton, errorText } from "./agencyUi"
import { WEEKDAYS, rowsFromServer, weekError, weekPayload, type DayRow } from "./diary.logic"
import type { BookAgencyResource } from "../../types/bookingAgency.types"

/** Opening hours of one person or resource for each day, with an optional break. A day left closed is a day off. */
export function HoursModal({ resource, onClose, onSaved }: { resource: BookAgencyResource; onClose: () => void; onSaved: () => void }) {
  const [rows, setRows] = useState<DayRow[] | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => {
    bookingAgencyApi.getWeeklyHours(resource.id)
      .then(h => setRows(rowsFromServer(h.days, h.custom, resource.workingHoursStart, resource.workingHoursEnd)))
      .catch(e => setError(errorText(e, "Could not load the hours")))
  }, [resource.id, resource.workingHoursStart, resource.workingHoursEnd])

  const change = (weekday: number, patch: Partial<DayRow>) => setRows(prev => prev && prev.map(r => (r.weekday === weekday ? { ...r, ...patch } : r)))

  /** Copies one day's times to the other days in the list (all open days of the working week, or all seven). */
  const copyFrom = (weekday: number, targets: number[]) => setRows(prev => {
    const src = prev?.find(r => r.weekday === weekday)
    if (!prev || !src) return prev
    return prev.map(r => (targets.includes(r.weekday) && r.weekday !== weekday ? { ...r, open: true, openTime: src.openTime, closeTime: src.closeTime, breakStart: src.breakStart, breakEnd: src.breakEnd } : r))
  })

  const save = async () => {
    if (!rows) return
    const problem = weekError(rows)
    if (problem) { setError(problem); return }
    setSaving(true); setError("")
    try { await bookingAgencyApi.setWeeklyHours(resource.id, weekPayload(rows)); onSaved() }
    catch (e) { setError(errorText(e, "Could not save the hours")) }
    finally { setSaving(false) }
  }

  const footer = (
    <>
      <Button onClick={onClose}>Cancel</Button>
      <Button variant="primary" busy={saving} disabled={!rows} onClick={save}>Save hours</Button>
    </>
  )

  return (
    <Sheet variant="dialog" wide title="Working hours" subtitle={resource.name} onClose={onClose} footer={footer}>
      {error && <Alert>{error}</Alert>}
      {!rows ? <Skeleton rows={7} height={34} /> : (
        <>
          <div className="ba-row-flex" style={{ marginBottom: 10 }}>
            <Button size="sm" onClick={() => copyFrom(1, [1, 2, 3, 4, 5])}>Copy Monday to Tue-Fri</Button>
            <Button size="sm" onClick={() => copyFrom(1, [1, 2, 3, 4, 5, 6, 7])}>Copy Monday to every day</Button>
          </div>
          <table className="ba-hours">
            <thead><tr><th>Day</th><th>Open</th><th>From</th><th>To</th><th>Break from</th><th>Break to</th></tr></thead>
            <tbody>
              {rows.map(r => {
                const name = WEEKDAYS.find(w => w[0] === r.weekday)?.[1] ?? ""
                return (
                  <tr key={r.weekday} data-off={!r.open}>
                    <td style={{ fontWeight: 700 }}>{name}</td>
                    <td><input type="checkbox" checked={r.open} aria-label={`${name} open`} onChange={e => change(r.weekday, { open: e.target.checked })} /></td>
                    <td><input className="ba-input" type="time" value={r.openTime} disabled={!r.open} aria-label={`${name} opens`} onChange={e => change(r.weekday, { openTime: e.target.value })} /></td>
                    <td><input className="ba-input" type="time" value={r.closeTime} disabled={!r.open} aria-label={`${name} closes`} onChange={e => change(r.weekday, { closeTime: e.target.value })} /></td>
                    <td><input className="ba-input" type="time" value={r.breakStart} disabled={!r.open} aria-label={`${name} break starts`} onChange={e => change(r.weekday, { breakStart: e.target.value })} /></td>
                    <td><input className="ba-input" type="time" value={r.breakEnd} disabled={!r.open} aria-label={`${name} break ends`} onChange={e => change(r.weekday, { breakEnd: e.target.value })} /></td>
                  </tr>
                )
              })}
            </tbody>
          </table>
          <p className="ba-hint" style={{ marginTop: 10 }}>Bookings can only be made inside these hours and not in the break. Public holidays and leave go under "Days off" on the Diary.</p>
        </>
      )}
    </Sheet>
  )
}
