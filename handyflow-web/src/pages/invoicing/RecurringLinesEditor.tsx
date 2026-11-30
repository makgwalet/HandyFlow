// src/pages/invoicing/RecurringLinesEditor.tsx
//
// The lines each invoice of a schedule carries, editable in place: change the wording, quantity or price of a line,
// remove one (a schedule keeps at least one), or add one. VAT is worked out by the server from the company's VAT status.
import { useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import type { LineItem } from "./billing.logic"
import { lineChanged, lineError, lineFrom, toLinePayload, type LineForm } from "./recurringEdit.logic"
import { apiMessage } from "./queries"
import { Btn, Notice, fieldStyle, panel, sectionTitle } from "./ui"

const EMPTY: LineForm = { description: "", unit: "each", quantity: "1", unitPrice: "" }

function Row({ line, base, onChanged, onError, lastOne }: { line: LineItem; base: string; onChanged: () => void; onError: (m: string) => void; lastOne: boolean }) {
  const [f, setF] = useState<LineForm>(() => lineFrom(line))
  const save = useMutation({
    mutationFn: () => apiClient.put(`${base}/line-items/${line.id}`, toLinePayload(f)),
    onSuccess: () => { onError(""); onChanged() }, onError: (e: unknown) => onError(apiMessage(e, "The line could not be changed.")),
  })
  const remove = useMutation({
    mutationFn: () => apiClient.delete(`${base}/line-items/${line.id}`),
    onSuccess: () => { onError(""); onChanged() }, onError: (e: unknown) => onError(apiMessage(e, "The line could not be removed.")),
  })
  const submit = () => { const m = lineError(f); if (m) onError(m); else save.mutate() }
  const name = line.description
  return (
    <div style={{ display: "grid", gridTemplateColumns: "minmax(0,1fr) 70px 70px 110px auto", gap: 8, alignItems: "center" }}>
      <input value={f.description} aria-label={`Description: ${name}`} onChange={e => setF({ ...f, description: e.target.value })} style={fieldStyle} />
      <input value={f.unit} aria-label={`Unit: ${name}`} onChange={e => setF({ ...f, unit: e.target.value })} style={fieldStyle} />
      <input type="number" min="0" step="any" value={f.quantity} aria-label={`Quantity: ${name}`} onChange={e => setF({ ...f, quantity: e.target.value })} style={fieldStyle} />
      <input type="number" min="0" step="0.01" value={f.unitPrice} aria-label={`Price: ${name}`} onChange={e => setF({ ...f, unitPrice: e.target.value })} style={fieldStyle} />
      <span style={{ display: "inline-flex", gap: 6 }}>
        <Btn small variant="primary" disabled={!lineChanged(f, line) || save.isPending} onClick={submit} aria-label={`Save line: ${name}`}>Save</Btn>
        <Btn small disabled={lastOne || remove.isPending} onClick={() => remove.mutate()} aria-label={`Remove line: ${name}`}>Remove</Btn>
      </span>
    </div>
  )
}

export default function RecurringLinesEditor({ scheduleId, lines, onChanged, onClose }: { scheduleId: string; lines: LineItem[]; onChanged: () => void; onClose: () => void }) {
  const base = `/api/v1/invoicing/recurring-schedules/${scheduleId}`
  const [msg, setMsg] = useState("")
  const [add, setAdd] = useState<LineForm>(EMPTY)
  const addLine = useMutation({
    mutationFn: () => apiClient.post(`${base}/line-items`, toLinePayload(add)),
    onSuccess: () => { setMsg(""); setAdd(EMPTY); onChanged() }, onError: (e: unknown) => setMsg(apiMessage(e, "The line could not be added.")),
  })
  const submitAdd = () => { const m = lineError(add); if (m) setMsg(m); else addLine.mutate() }
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Edit lines">
      <p style={sectionTitle}>Edit the lines on each invoice</p>
      <div style={{ fontSize: 12.5, color: "var(--hf-text-muted)", marginBottom: 10 }}>Description, unit, quantity and price (excluding VAT). Changes apply to invoices made from now on.</div>
      <div style={{ display: "grid", gap: 8 }}>
        {lines.map(l => <Row key={`${l.id}-${l.description}-${l.quantity}-${l.unitPrice}`} line={l} base={base} onChanged={onChanged} onError={setMsg} lastOne={lines.length <= 1} />)}
      </div>
      <p style={{ ...sectionTitle, marginTop: 16 }}>Add a line</p>
      <div style={{ display: "grid", gridTemplateColumns: "minmax(0,1fr) 70px 70px 110px auto", gap: 8, alignItems: "center" }}>
        <input value={add.description} placeholder="Description" aria-label="New line description" onChange={e => setAdd({ ...add, description: e.target.value })} style={fieldStyle} />
        <input value={add.unit} aria-label="New line unit" onChange={e => setAdd({ ...add, unit: e.target.value })} style={fieldStyle} />
        <input type="number" min="0" step="any" value={add.quantity} aria-label="New line quantity" onChange={e => setAdd({ ...add, quantity: e.target.value })} style={fieldStyle} />
        <input type="number" min="0" step="0.01" value={add.unitPrice} placeholder="Price" aria-label="New line price" onChange={e => setAdd({ ...add, unitPrice: e.target.value })} style={fieldStyle} />
        <Btn small onClick={submitAdd} disabled={addLine.isPending}>Add line</Btn>
      </div>
      {msg && <div style={{ marginTop: 10 }}><Notice tone="bad">{msg}</Notice></div>}
      <div style={{ marginTop: 12 }}><Btn small onClick={onClose}>Done</Btn></div>
    </section>
  )
}
