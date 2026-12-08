// Importing journals or bank payments from a CSV file, on the monitoring page. Imported rows are read only by the company's own rules.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { type BatchesView, type Preview, COLUMN_HELP, KINDS, batchText, fileProblem, kindLabel, previewText, sampleText } from "./imports.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const base = "/api/v1/internal-audit/imports"
const btn: React.CSSProperties = { padding: "3px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }

export function ImportsPanel() {
  const qc = useQueryClient()
  const canImport = usePermissions(["AUDIT_MANAGE", "AUDIT_MONITORING_MANAGE"])
  const [kind, setKind] = useState<string>("BANK")
  const [file, setFile] = useState<{ name: string; text: string } | null>(null)
  const [note, setNote] = useState("")
  const [preview, setPreview] = useState<Preview | null>(null)
  const [error, setError] = useState("")
  const q = useQuery<BatchesView>({ queryKey: ["ia-imports"], queryFn: async () => unwrap<BatchesView>(await apiClient.get(base)), retry: false })
  const reset = () => { setFile(null); setPreview(null); setNote(""); setError("") }
  const check = useMutation({ mutationFn: () => apiClient.post(`${base}/preview`, { kind, csv: file!.text }).then(r => unwrap<Preview>(r)), onSuccess: p => { setPreview(p); setError("") }, onError: (e: any) => setError(errorOf(e, "Could not read the file")) })
  const commit = useMutation({ mutationFn: () => apiClient.post(base, { kind, fileName: file!.name, csv: file!.text, note: note.trim() || null }).then(r => unwrap<BatchesView>(r)), onSuccess: v => { qc.setQueryData(["ia-imports"], v); reset() }, onError: (e: any) => setError(errorOf(e, "Could not import the file")) })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/${id}`).then(r => unwrap<BatchesView>(r)), onSuccess: v => { qc.setQueryData(["ia-imports"], v); setError("") }, onError: (e: any) => setError(errorOf(e, "Could not remove the file")) })

  // Extras stay out of the way when they cannot be loaded.
  if (q.isLoading || q.isError || !q.data) return null
  const pick = async (f: File | undefined) => {
    setPreview(null); setError("")
    if (!f) { setFile(null); return }
    const problem = fileProblem(f.name, f.size)
    if (problem) { setFile(null); setError(problem); return }
    setFile({ name: f.name, text: await f.text() })
  }
  return (
    <Panel title="Imported data">
      <p style={{ margin: "0 0 6px", fontSize: 12, color: "var(--hf-text-muted)" }}>{q.data.notice}</p>
      {error && <p role="alert" style={{ margin: "0 0 6px", fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.data.batches.length === 0 ? <p style={{ margin: "0 0 8px", fontSize: 12, color: "var(--hf-text-faint)" }}>Nothing imported yet.</p> : (
        <ul style={{ listStyle: "none", margin: "0 0 8px", padding: 0, display: "grid", gap: 3 }}>
          {q.data.batches.map(b => (
            <li key={b.id} style={{ fontSize: 12 }}>{batchText(b)}{b.note ? <span style={{ color: "var(--hf-text-faint)" }}> · {b.note}</span> : null}
              {canImport && <button aria-label={`Remove ${b.fileName}`} style={{ ...btn, padding: "1px 6px", marginLeft: 6, fontSize: 11 }} disabled={remove.isPending}
                onClick={() => { if (window.confirm(`Remove ${b.fileName} and its ${b.rows} rows? Alerts already filed from it stay.`)) remove.mutate(b.id) }}>Remove</button>}
            </li>
          ))}
        </ul>
      )}
      {canImport && (
        <div style={{ display: "grid", gap: 6, maxWidth: 640 }}>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
            <select aria-label="What the file holds" style={field} value={kind} onChange={e => { setKind(e.target.value); setPreview(null) }}>{KINDS.map(k => <option key={k} value={k}>{kindLabel(k)}</option>)}</select>
            <input aria-label="CSV file" type="file" accept=".csv,text/csv" style={{ fontSize: 12 }} onChange={e => pick(e.target.files?.[0])} />
            <button style={btn} disabled={!file || check.isPending} onClick={() => check.mutate()}>Check the file</button>
          </div>
          <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{COLUMN_HELP[kind]}</span>
          {preview && (
            <div role="status" style={{ fontSize: 12 }}>
              <div style={{ color: preview.ok ? "var(--hf-text-muted)" : "var(--hf-danger-text)" }}>{previewText(preview)}</div>
              {preview.errors.length > 0 && <ul style={{ margin: "4px 0 0", paddingLeft: 18 }}>{preview.errors.map((m, i) => <li key={i}>{m}</li>)}</ul>}
              {preview.ok && preview.samples.length > 0 && <ul style={{ margin: "4px 0 0", paddingLeft: 18, color: "var(--hf-text-muted)" }}>{preview.samples.map(s => <li key={s.rowNo}>{sampleText(s)}</li>)}</ul>}
            </div>
          )}
          {preview?.ok && (
            <div style={{ display: "flex", gap: 6, alignItems: "center" }}>
              <input aria-label="Note about this file" placeholder="Note (optional)" maxLength={300} style={{ ...field, flex: 1 }} value={note} onChange={e => setNote(e.target.value)} />
              <button style={btn} disabled={commit.isPending} onClick={() => commit.mutate()}>Import</button>
              <button style={btn} onClick={reset}>Cancel</button>
            </div>
          )}
        </div>
      )}
    </Panel>
  )
}
