import { useState } from "react"
import { Plus, Scissors } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, EmptyState, Field, Sheet, Skeleton, StatusBadge, errorText } from "./agencyUi"
import { durationLabel, rand } from "./grid.logic"
import type { ClientData } from "./useClientData"
import type { BookAgencyClient, BookAgencyOffering } from "../../types/bookingAgency.types"
import { useAgencyAccess } from "./access"

const DURATIONS = [15, 30, 45, 60, 90, 120]

/** What customers can book: name, length, time to reset between customers, price. */
export function ServicesTab({ client, data, onChanged }: { client: BookAgencyClient; data: ClientData; onChanged: (message: string) => void }) {
  const { canSetup } = useAgencyAccess()
  const [editing, setEditing] = useState<BookAgencyOffering | "new" | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [error, setError] = useState("")

  const deactivate = async (o: BookAgencyOffering) => {
    if (!window.confirm(`Stop offering "${o.name}"? Existing bookings stay as they are.`)) return
    setBusyId(o.id); setError("")
    try { await bookingAgencyApi.deactivateOffering(o.id); onChanged(`${o.name} deactivated`) }
    catch (e) { setError(errorText(e, "Could not deactivate the service")) } finally { setBusyId(null) }
  }

  const sorted = [...data.offerings].sort((a, b) => Number(b.active) - Number(a.active) || a.name.localeCompare(b.name))

  return (
    <div>
      <div className="ba-bar">
        <div><div className="ba-h2">Services</div><div className="ba-sub">What customers of {client.tradingName} can book.</div></div>
        <div className="ba-spacer" />
        {canSetup && <Button variant="primary" onClick={() => setEditing("new")}><Plus size={15} />Add service</Button>}
      </div>
      {error && <Alert>{error}</Alert>}
      {data.loading ? <Skeleton rows={3} /> : sorted.length === 0 ? (
        <div className="ba-card"><EmptyState icon={<Scissors size={32} />} title="No services yet" text="Add what this business sells by the appointment, such as a haircut (30 min) or a consultation (45 min)."
          action={canSetup ? <Button variant="primary" onClick={() => setEditing("new")}><Plus size={15} />Add the first service</Button> : undefined} /></div>
      ) : (
        <div className="ba-list">
          <div className="ba-list-head ba-cols-services"><span>Service</span><span>Length</span><span>Reset time</span><span className="ba-num">Price</span><span /></div>
          {sorted.map(o => (
            <div key={o.id} className="ba-li ba-cols-services" style={{ opacity: o.active ? 1 : 0.55 }}>
              <div><div className="ba-li-title">{o.name}</div>{!o.active && <StatusBadge status="INACTIVE" />}</div>
              <div>{durationLabel(o.durationMinutes)}</div>
              <div>{o.bufferMinutes ? durationLabel(o.bufferMinutes) : "None"}</div>
              <div className="ba-num">{o.price != null ? rand(o.price) : "-"}</div>
              <div className="ba-row-flex" style={{ justifyContent: "flex-end" }}>
                {canSetup && o.active && <Button size="sm" onClick={() => setEditing(o)}>Edit</Button>}
                {canSetup && o.active && <Button size="sm" variant="danger" busy={busyId === o.id} onClick={() => deactivate(o)}>Deactivate</Button>}
              </div>
            </div>
          ))}
        </div>
      )}
      {editing && (
        <ServiceDialog clientId={client.id} offering={editing === "new" ? null : editing} onClose={() => setEditing(null)}
          onSaved={m => { setEditing(null); onChanged(m) }} />
      )}
    </div>
  )
}

function ServiceDialog({ clientId, offering, onClose, onSaved }: { clientId: string; offering: BookAgencyOffering | null; onClose: () => void; onSaved: (message: string) => void }) {
  const [name, setName] = useState(offering?.name ?? "")
  const [duration, setDuration] = useState(String(offering?.durationMinutes ?? 30))
  const [buffer, setBuffer] = useState(String(offering?.bufferMinutes ?? 0))
  const [price, setPrice] = useState(offering?.price != null ? String(offering.price) : "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const d = Number(duration)
  const b = Number(buffer)
  const p = price.trim() === "" ? undefined : Number(price.replace(",", "."))
  const problem = !name.trim() ? "Give the service a name."
    : !Number.isInteger(d) || d < 5 ? "The length must be at least 5 minutes."
    : !Number.isInteger(b) || b < 0 ? "The reset time must be 0 or more minutes."
    : p !== undefined && (!Number.isFinite(p) || p < 0) ? "The price must be 0 or more."
    : ""

  const save = async () => {
    if (problem) { setError(problem); return }
    setSaving(true); setError("")
    try {
      const body = { name: name.trim(), durationMinutes: d, bufferMinutes: b, price: p }
      if (offering) await bookingAgencyApi.updateOffering(offering.id, body)
      else await bookingAgencyApi.createOffering({ ...body, clientId })
      onSaved(offering ? "Service saved" : "Service added")
    } catch (e) { setError(errorText(e, "Could not save the service")) } finally { setSaving(false) }
  }

  return (
    <Sheet variant="dialog" title={offering ? "Edit service" : "Add service"} onClose={onClose}
      footer={<><Button onClick={onClose}>Cancel</Button><Button variant="primary" busy={saving} onClick={save}>{offering ? "Save changes" : "Add service"}</Button></>}>
      {error && <Alert>{error}</Alert>}
      <Field label="Name"><input className="ba-input" value={name} placeholder="e.g. Haircut" onChange={e => setName(e.target.value)} /></Field>
      <div className="ba-label" style={{ marginBottom: 6 }}>How long does it take?</div>
      <div className="ba-chips" style={{ marginBottom: 10 }}>
        {DURATIONS.map(m => <button key={m} type="button" className="ba-chip" aria-pressed={d === m} onClick={() => setDuration(String(m))}>{durationLabel(m)}</button>)}
      </div>
      <div className="ba-fields">
        <Field label="Length (minutes)"><input className="ba-input" type="number" min={5} step={5} value={duration} onChange={e => setDuration(e.target.value)} /></Field>
        <Field label="Reset time (minutes)" hint="Kept free after each customer, for cleaning up."><input className="ba-input" type="number" min={0} step={5} value={buffer} onChange={e => setBuffer(e.target.value)} /></Field>
      </div>
      <Field label="Price in rand (optional)"><input className="ba-input" inputMode="decimal" value={price} onChange={e => setPrice(e.target.value)} /></Field>
    </Sheet>
  )
}
