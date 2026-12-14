import { useState } from "react"
import { Clock, Plus, Users } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, EmptyState, Field, Sheet, Skeleton, StatusBadge, errorText } from "./agencyUi"
import { HoursModal } from "./HoursModal"
import { hoursSummary } from "./grid.logic"
import type { ClientData } from "./useClientData"
import type { BookAgencyClient, BookAgencyResource } from "../../types/bookingAgency.types"
import { useAgencyAccess } from "./access"

/** The people, chairs or rooms that get booked, with their weekly hours. */
export function StaffTab({ client, data, onChanged, hoursFor, onHoursClose }: {
  client: BookAgencyClient; data: ClientData; onChanged: (message: string) => void
  /** Set from outside (the setup checklist) to open the hours editor right away. */
  hoursFor: BookAgencyResource | null; onHoursClose: () => void
}) {
  const { canSetup } = useAgencyAccess()
  const [editing, setEditing] = useState<BookAgencyResource | "new" | null>(null)
  const [hours, setHours] = useState<BookAgencyResource | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [error, setError] = useState("")

  const toggle = async (r: BookAgencyResource) => {
    if (r.active && !window.confirm(`Take ${r.name} out of the diary? Their existing bookings stay.`)) return
    setBusyId(r.id); setError("")
    try {
      if (r.active) await bookingAgencyApi.deactivateResource(r.id); else await bookingAgencyApi.reactivateResource(r.id)
      onChanged(r.active ? `${r.name} deactivated` : `${r.name} is back in the diary`)
    } catch (e) { setError(errorText(e, "Could not change that")) } finally { setBusyId(null) }
  }

  const sorted = [...data.resources].sort((a, b) => Number(b.active) - Number(a.active) || a.name.localeCompare(b.name))
  const hoursTarget = hours ?? hoursFor

  return (
    <div>
      <div className="ba-bar">
        <div><div className="ba-h2">Staff and resources</div><div className="ba-sub">Each one gets a column in the diary.</div></div>
        <div className="ba-spacer" />
        {canSetup && <Button variant="primary" onClick={() => setEditing("new")}><Plus size={15} />Add staff or resource</Button>}
      </div>
      {error && <Alert>{error}</Alert>}
      {data.loading ? <Skeleton rows={3} /> : sorted.length === 0 ? (
        <div className="ba-card"><EmptyState icon={<Users size={32} />} title="No staff or resources yet" text="Add the stylist, therapist, chair or room that customers book. Each gets their own column in the diary."
          action={canSetup ? <Button variant="primary" onClick={() => setEditing("new")}><Plus size={15} />Add the first one</Button> : undefined} /></div>
      ) : (
        <div className="ba-list">
          <div className="ba-list-head ba-cols-staff"><span>Name</span><span>Working hours</span><span>Status</span><span /></div>
          {sorted.map(r => (
            <div key={r.id} className="ba-li ba-cols-staff" style={{ opacity: r.active ? 1 : 0.55 }}>
              <div><div className="ba-li-title">{r.name}</div><div className="ba-li-sub">{r.roleDescription || "No role set"}</div></div>
              <div>{r.active ? hoursSummary(data.hours[r.id], r.workingHoursStart, r.workingHoursEnd) : "-"}</div>
              <div><StatusBadge status={r.active ? "ACTIVE" : "INACTIVE"} /></div>
              <div className="ba-row-flex" style={{ justifyContent: "flex-end" }}>
                {canSetup && r.active && <Button size="sm" onClick={() => setHours(r)}><Clock size={13} />Hours</Button>}
                {canSetup && <Button size="sm" onClick={() => setEditing(r)}>Edit</Button>}
                {canSetup && <Button size="sm" variant={r.active ? "danger" : "secondary"} busy={busyId === r.id} onClick={() => toggle(r)}>{r.active ? "Deactivate" : "Reactivate"}</Button>}
              </div>
            </div>
          ))}
        </div>
      )}
      {editing && <ResourceDialog clientId={client.id} resource={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={m => { setEditing(null); onChanged(m) }} />}
      {hoursTarget && <HoursModal resource={hoursTarget} onClose={() => { setHours(null); onHoursClose() }} onSaved={() => { setHours(null); onHoursClose(); onChanged("Hours saved") }} />}
    </div>
  )
}

function ResourceDialog({ clientId, resource, onClose, onSaved }: { clientId: string; resource: BookAgencyResource | null; onClose: () => void; onSaved: (message: string) => void }) {
  const [name, setName] = useState(resource?.name ?? "")
  const [role, setRole] = useState(resource?.roleDescription ?? "")
  const [start, setStart] = useState(resource?.workingHoursStart?.slice(0, 5) ?? "09:00")
  const [end, setEnd] = useState(resource?.workingHoursEnd?.slice(0, 5) ?? "17:00")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const save = async () => {
    if (!name.trim()) { setError("Enter a name."); return }
    if (!start || !end || start >= end) { setError("The start time must be before the end time."); return }
    setSaving(true); setError("")
    try {
      const body = { name: name.trim(), roleDescription: role.trim(), workingHoursStart: `${start}:00`, workingHoursEnd: `${end}:00` }
      if (resource) await bookingAgencyApi.updateResource(resource.id, body)
      else await bookingAgencyApi.createResource({ ...body, clientId })
      onSaved(resource ? "Saved" : `${name.trim()} added`)
    } catch (e) { setError(errorText(e, "Could not save")) } finally { setSaving(false) }
  }

  return (
    <Sheet variant="dialog" title={resource ? "Edit staff or resource" : "Add staff or resource"} onClose={onClose}
      footer={<><Button onClick={onClose}>Cancel</Button><Button variant="primary" busy={saving} onClick={save}>{resource ? "Save changes" : "Add"}</Button></>}>
      {error && <Alert>{error}</Alert>}
      <Field label="Name"><input className="ba-input" value={name} placeholder="e.g. Nomsa, or Room 2" onChange={e => setName(e.target.value)} /></Field>
      <Field label="Role (optional)"><input className="ba-input" value={role} placeholder="e.g. Senior stylist" onChange={e => setRole(e.target.value)} /></Field>
      <div className="ba-fields">
        <Field label="Usual start"><input className="ba-input" type="time" value={start} onChange={e => setStart(e.target.value)} /></Field>
        <Field label="Usual end"><input className="ba-input" type="time" value={end} onChange={e => setEnd(e.target.value)} /></Field>
      </div>
      <p className="ba-hint">These times apply every day. Use "Hours" on the list to set different days, days off and breaks.</p>
    </Sheet>
  )
}
