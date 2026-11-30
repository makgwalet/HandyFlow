// src/pages/invoicing/DocumentExtras.tsx
//
// The company's custom fields for a quote or an invoice, and the files attached to it.
import { useEffect, useRef, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { fileError, readAttachments, readValues, sizeLabel, valuesError, valuesPayload, type AttachmentRow } from "./documentExtras.logic"
import { Btn, Notice, fieldStyle, panel, sectionTitle } from "./ui"

const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

export default function DocumentExtras({ kind, id, canEdit }: { kind: "invoices" | "quotes"; id: string; canEdit: boolean }) {
  const qc = useQueryClient()
  const base = `/api/v1/invoicing/${kind}/${id}`
  const [vals, setVals] = useState<Record<string, string>>({})
  const [err, setErr] = useState("")
  const [note, setNote] = useState("")
  const fileRef = useRef<HTMLInputElement>(null)

  const custom = useQuery({
    queryKey: ["custom-values", kind, id], staleTime: 15_000, retry: false,
    queryFn: async () => { const r = await apiClient.get(`${base}/custom-values`); return readValues(r.data?.data ?? r.data) },
  })
  const files = useQuery<AttachmentRow[]>({
    queryKey: ["attachments", kind, id], staleTime: 15_000, retry: false,
    queryFn: async () => { const r = await apiClient.get(`${base}/attachments`); return readAttachments(r.data?.data ?? r.data) },
  })
  useEffect(() => { if (custom.data) setVals(custom.data.values) }, [custom.data])

  const save = useMutation({
    mutationFn: () => apiClient.put(`${base}/custom-values`, { values: valuesPayload(custom.data!.fields, vals) }),
    onSuccess: () => { setErr(""); setNote("Saved."); qc.invalidateQueries({ queryKey: ["custom-values", kind, id] }) },
    onError: e => { setNote(""); setErr(apiMsg(e, "Could not save")) },
  })
  const upload = useMutation({
    mutationFn: (f: File) => { const fd = new FormData(); fd.append("file", f); return apiClient.post(`${base}/attachments`, fd, { headers: { "Content-Type": "multipart/form-data" } }) },
    onSuccess: () => { setErr(""); qc.invalidateQueries({ queryKey: ["attachments", kind, id] }) },
    onError: e => setErr(apiMsg(e, "Could not attach the file")),
  })
  const remove = useMutation({
    mutationFn: (a: string) => apiClient.delete(`${base}/attachments/${a}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["attachments", kind, id] }),
    onError: e => setErr(apiMsg(e, "Could not remove the file")),
  })

  const fields = custom.data?.fields ?? []
  const list = files.data ?? []
  const pick = (f: File | undefined) => {
    if (!f) return
    const m = fileError({ name: f.name, size: f.size }, list.length)
    if (m) { setErr(m); return }
    setErr(""); upload.mutate(f)
    if (fileRef.current) fileRef.current.value = ""
  }
  const download = async (a: AttachmentRow) => {
    try {
      const r = await apiClient.get(`${base}/attachments/${a.id}`, { responseType: "blob" })
      const url = URL.createObjectURL(r.data as Blob)
      const el = document.createElement("a"); el.href = url; el.download = a.fileName; el.click(); URL.revokeObjectURL(url)
    } catch (e) { setErr(apiMsg(e, "Could not download the file")) }
  }

  if (fields.length === 0 && list.length === 0 && !canEdit) return null
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Extra details">
      {fields.length > 0 && (
        <div style={{ marginBottom: 16 }}>
          <p style={sectionTitle}>Extra details</p>
          <div style={{ display: "grid", gap: 10 }}>
            {fields.map(f => (
              <label key={f.id} style={{ fontSize: 13 }}>{f.label}{f.required ? " *" : ""}
                <input aria-label={f.label} type={f.type === "DATE" ? "date" : "text"} inputMode={f.type === "NUMBER" ? "decimal" : undefined} disabled={!canEdit}
                  value={vals[f.id] ?? ""} onChange={e => { setNote(""); setVals(v => ({ ...v, [f.id]: e.target.value })) }} style={{ ...fieldStyle, marginTop: 4 }} />
              </label>
            ))}
          </div>
          {canEdit && <div style={{ marginTop: 10 }}><Btn disabled={save.isPending} onClick={() => { const m = valuesError(fields, vals); if (m) { setNote(""); setErr(m) } else { setErr(""); save.mutate() } }}>{save.isPending ? "Saving..." : "Save details"}</Btn></div>}
          {note && <div role="status" style={{ fontSize: 13, color: "var(--hf-accent-text)", marginTop: 8 }}>{note}</div>}
        </div>
      )}
      <p style={sectionTitle}>Attachments</p>
      {list.length === 0 ? <div style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No files attached.</div> : (
        <div style={{ display: "grid", gap: 6 }}>
          {list.map(a => (
            <div key={a.id} style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}>
              <button onClick={() => download(a)} style={{ background: "none", border: "none", padding: 0, color: "var(--hf-primary)", cursor: "pointer", textAlign: "left" }}>{a.fileName}</button>
              <span style={{ color: "var(--hf-text-faint)" }}>{sizeLabel(a.sizeBytes)}</span>
              {canEdit && <button aria-label={`Remove ${a.fileName}`} onClick={() => remove.mutate(a.id)} style={{ marginLeft: "auto", background: "none", border: "none", cursor: "pointer", color: "var(--hf-danger-text)" }}>Remove</button>}
            </div>
          ))}
        </div>
      )}
      {canEdit && <div style={{ marginTop: 10 }}><input ref={fileRef} type="file" aria-label="Attach a file" disabled={upload.isPending} onChange={e => pick(e.target.files?.[0])} style={{ fontSize: 13 }} /></div>}
      {err && <div style={{ marginTop: 10 }}><Notice tone="bad">{err}</Notice></div>}
    </section>
  )
}
