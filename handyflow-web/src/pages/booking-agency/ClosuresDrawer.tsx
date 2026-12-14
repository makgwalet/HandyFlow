import { useCallback, useEffect, useState } from "react"
import { Trash2 } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Field, Sheet, Skeleton, errorText, fmtD } from "./agencyUi"
import { localDate } from "./bookingAgency.logic"
import type { BookAgencyClient, BookAgencyResource, Closure } from "../../types/bookingAgency.types"

/** Days the business or one person is not available: public holidays, leave, maintenance. Nothing can be booked on them. */
export function ClosuresDrawer({ client, resources, onClose, onChanged }: { client: BookAgencyClient; resources: BookAgencyResource[]; onClose: () => void; onChanged: () => void }) {
  const today = localDate(new Date())
  const [closures, setClosures] = useState<Closure[] | null>(null)
  const [from, setFrom] = useState(today)
  const [to, setTo] = useState(today)
  const [who, setWho] = useState("")
  const [reason, setReason] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const load = useCallback(() => {
    bookingAgencyApi.getClosures(client.id, today).then(setClosures).catch(e => { setClosures([]); setError(errorText(e, "Could not load the closures")) })
  }, [client.id, today])
  useEffect(load, [load])

  const add = async () => {
    if (to < from) { setError("The last day cannot be before the first day."); return }
    setSaving(true); setError("")
    try {
      await bookingAgencyApi.addClosure(client.id, { resourceId: who || null, dateFrom: from, dateTo: to, reason: reason.trim() || undefined })
      setReason(""); load(); onChanged()
    } catch (e) { setError(errorText(e, "Could not add the closure")) }
    finally { setSaving(false) }
  }

  const remove = async (c: Closure) => {
    if (!window.confirm(`Remove this closure (${c.resourceName ?? "whole business"}, ${fmtD(c.dateFrom)})?`)) return
    try { await bookingAgencyApi.deleteClosure(client.id, c.id); load(); onChanged() }
    catch (e) { setError(errorText(e, "Could not remove the closure")) }
  }

  return (
    <Sheet title="Days off and holidays" subtitle={client.tradingName} onClose={onClose} footer={<Button onClick={onClose}>Done</Button>}>
      {error && <Alert>{error}</Alert>}
      <div className="ba-card ba-card-pad" style={{ marginBottom: 18 }}>
        <div className="ba-h2" style={{ marginBottom: 10 }}>Add a closure</div>
        <Field label="Who">
          <select className="ba-select" value={who} onChange={e => setWho(e.target.value)}>
            <option value="">Whole business</option>
            {resources.filter(r => r.active).map(r => <option key={r.id} value={r.id}>{r.name}</option>)}
          </select>
        </Field>
        <div className="ba-fields">
          <Field label="From"><input className="ba-input" type="date" value={from} onChange={e => { setFrom(e.target.value); if (to < e.target.value) setTo(e.target.value) }} /></Field>
          <Field label="To"><input className="ba-input" type="date" value={to} min={from} onChange={e => setTo(e.target.value)} /></Field>
        </div>
        <Field label="Reason (optional)"><input className="ba-input" value={reason} maxLength={200} placeholder="e.g. Public holiday" onChange={e => setReason(e.target.value)} /></Field>
        <Button variant="primary" busy={saving} onClick={add}>Add closure</Button>
      </div>

      <div className="ba-h2" style={{ marginBottom: 8 }}>Coming up</div>
      {!closures ? <Skeleton rows={2} height={40} /> : closures.length === 0 ? <p className="ba-muted">No closures in the diary.</p> : (
        <ul style={{ listStyle: "none", margin: 0, padding: 0 }}>
          {closures.map(c => (
            <li key={c.id} className="ba-row-flex" style={{ padding: "10px 0", borderBottom: "1px solid var(--hf-border)" }}>
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontWeight: 700 }}>{c.resourceName ?? "Whole business"}</div>
                <div className="ba-li-sub">{fmtD(c.dateFrom)}{c.dateTo !== c.dateFrom ? ` to ${fmtD(c.dateTo)}` : ""}{c.reason ? `, ${c.reason}` : ""}</div>
              </div>
              <Button variant="ghost" size="sm" icon aria-label="Remove closure" onClick={() => remove(c)}><Trash2 size={15} /></Button>
            </li>
          ))}
        </ul>
      )}
    </Sheet>
  )
}
