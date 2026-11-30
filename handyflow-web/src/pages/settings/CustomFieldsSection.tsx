// src/pages/settings/CustomFieldsSection.tsx
//
// Extra fields a company adds to its quotes and invoices (a cost centre, a site code, a delivery date). Shown on the document's page; a field
// marked "Print" is also printed in the notes of the PDF.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { readFields, type CustomField } from "../invoicing/documentExtras.logic"

const URL = "/api/v1/invoicing/custom-fields"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const input: React.CSSProperties = { padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-muted)", color: "var(--hf-text)", border: "1px solid var(--hf-border)" }
const TYPE_LABEL = { TEXT: "Text", NUMBER: "Number", DATE: "Date" } as const

export function fieldFormError(label: string): string | null {
  if (!label.trim()) return "The field needs a name."
  return label.trim().length > 60 ? "The field name can be at most 60 characters." : null
}

function Group({ appliesTo, title }: { appliesTo: "INVOICE" | "QUOTE"; title: string }) {
  const qc = useQueryClient()
  const [label, setLabel] = useState("")
  const [type, setType] = useState<CustomField["type"]>("TEXT")
  const [required, setRequired] = useState(false)
  const [print, setPrint] = useState(false)
  const [err, setErr] = useState("")
  const key = ["custom-fields", appliesTo]
  const { data = [] } = useQuery<CustomField[]>({
    queryKey: key, staleTime: 15_000,
    queryFn: async () => { const r = await apiClient.get(URL, { params: { appliesTo, all: true } }); return readFields(r.data?.data ?? r.data) },
  })
  const add = useMutation({
    mutationFn: () => apiClient.post(URL, { appliesTo, label: label.trim(), type, required, print }),
    onSuccess: () => { setLabel(""); setRequired(false); setPrint(false); setErr(""); qc.invalidateQueries({ queryKey: key }) },
    onError: e => setErr(apiMsg(e, "Could not add the field")),
  })
  const edit = useMutation({
    mutationFn: (f: CustomField) => apiClient.put(`${URL}/${f.id}`, { label: f.label, required: f.required, print: f.print, active: f.active }),
    onSuccess: () => { setErr(""); qc.invalidateQueries({ queryKey: key }) }, onError: e => setErr(apiMsg(e, "Could not save the field")),
  })
  const submit = () => { const m = fieldFormError(label); if (m) setErr(m); else { setErr(""); add.mutate() } }
  return (
    <div style={{ marginBottom: 18 }}>
      <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 8 }}>{title}</div>
      {data.map(f => (
        <div key={f.id} style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap", fontSize: 13, marginBottom: 6, opacity: f.active ? 1 : 0.55 }}>
          <span style={{ minWidth: 160 }}>{f.label} <span style={{ color: "var(--hf-text-faint)" }}>({TYPE_LABEL[f.type]})</span></span>
          <label><input type="checkbox" checked={f.required} onChange={e => edit.mutate({ ...f, required: e.target.checked })} aria-label={`${f.label} required`} /> Required</label>
          <label><input type="checkbox" checked={f.print} onChange={e => edit.mutate({ ...f, print: e.target.checked })} aria-label={`${f.label} print`} /> Print</label>
          <button style={ghost} onClick={() => edit.mutate({ ...f, active: !f.active })}>{f.active ? "Switch off" : "Switch on"}</button>
        </div>
      ))}
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        <input aria-label={`New ${appliesTo.toLowerCase()} field name`} placeholder="Field name" maxLength={60} value={label} onChange={e => setLabel(e.target.value)} style={{ ...input, width: 200 }} />
        <select aria-label={`New ${appliesTo.toLowerCase()} field type`} value={type} onChange={e => setType(e.target.value as CustomField["type"])} style={input}>
          <option value="TEXT">Text</option><option value="NUMBER">Number</option><option value="DATE">Date</option>
        </select>
        <label style={{ fontSize: 13 }}><input type="checkbox" checked={required} onChange={e => setRequired(e.target.checked)} /> Required</label>
        <label style={{ fontSize: 13 }}><input type="checkbox" checked={print} onChange={e => setPrint(e.target.checked)} /> Print</label>
        <button style={btn} onClick={submit} disabled={add.isPending}>Add field</button>
      </div>
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginTop: 8 }}>{err}</div>}
    </div>
  )
}

export default function CustomFieldsSection() {
  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>
        Extra fields for your quotes and invoices, filled in on the document's page. A required field must have a value whenever the details are saved. A field marked Print is added to the notes on the PDF.
        A field's type cannot change once it exists; switch it off to stop using it (values already saved are kept).
      </div>
      <Group appliesTo="INVOICE" title="Invoice fields" />
      <Group appliesTo="QUOTE" title="Quote fields" />
    </div>
  )
}
