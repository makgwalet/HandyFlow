// src/pages/invoicing/RecurringEditDialog.tsx
//
// Change a running schedule's title, notes, end date, whether its invoices wait for review, and (for a walk-in client) their details.
// Invoices already created are not touched.
import { useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { detailsError, detailsFrom, toDetailsPayload } from "./recurringEdit.logic"
import { apiMessage } from "./queries"
import { Btn, Dialog, Field, Notice, fieldStyle } from "./ui"

export default function RecurringEditDialog({ schedule, onClose, onDone }: { schedule: any; onClose: () => void; onDone: () => void }) {
  const hasCustomer = !!schedule.customerId
  const [f, setF] = useState(() => detailsFrom(schedule))
  const [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/invoicing/recurring-schedules/${schedule.id}`, toDetailsPayload(f, hasCustomer)),
    onSuccess: () => { onDone(); onClose() },
    onError: (e: unknown) => setErr(apiMessage(e, "The schedule could not be changed.")),
  })
  const submit = () => { const m = detailsError(f, hasCustomer, schedule.startDate); if (m) setErr(m); else { setErr(""); save.mutate() } }
  return (
    <Dialog title="Edit schedule" onClose={onClose} subtitle="Changes apply to invoices made from now on. Invoices already created stay as they are."
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="primary" onClick={submit} disabled={save.isPending}>{save.isPending ? "Saving..." : "Save changes"}</Btn></>}>
      <Field label="Title">{id => <input id={id} value={f.title} maxLength={255} onChange={e => setF({ ...f, title: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Notes (optional)">{id => <input id={id} value={f.notes} onChange={e => setF({ ...f, notes: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Stop after (optional)">{id => <input id={id} type="date" value={f.endDate} onChange={e => setF({ ...f, endDate: e.target.value })} style={fieldStyle} />}</Field>
      {!schedule.variableHours && (
        <label style={{ display: "flex", alignItems: "flex-start", gap: 8, fontSize: 13, marginBottom: 14 }}>
          <input type="checkbox" aria-label="Review each invoice before it is issued" checked={f.review} onChange={e => setF({ ...f, review: e.target.checked })} style={{ marginTop: 3 }} />
          <span>Review each invoice before it is issued<br /><span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Each invoice is made as a draft and you are told it is ready. Nothing is issued or emailed until you do it.</span></span>
        </label>
      )}
      {!hasCustomer && (<>
        <Field label="Client name">{id => <input id={id} value={f.walkinName} onChange={e => setF({ ...f, walkinName: e.target.value })} style={fieldStyle} />}</Field>
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
          <Field label="Client email">{id => <input id={id} value={f.walkinEmail} onChange={e => setF({ ...f, walkinEmail: e.target.value })} style={fieldStyle} />}</Field>
          <Field label="Client phone">{id => <input id={id} value={f.walkinPhone} onChange={e => setF({ ...f, walkinPhone: e.target.value })} style={fieldStyle} />}</Field>
        </div>
      </>)}
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}
