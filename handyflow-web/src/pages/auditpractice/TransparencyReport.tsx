// The firm's own transparency report: the firm writes it, a firm leader other than the drafter approves it (capturing the firm's figures), publishing records the date.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { TRANSPARENCY_STATUS } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/transparency"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const today = () => new Date().toISOString().slice(0, 10)

interface Report { id: string; version: number; periodLabel: string; body: string; status: string; publishedOn: string | null
  figures: { capturedOn: string; engagementsByStatus: Record<string, number>; reportsIssued: number; engagementsWithQualityReviewSignedOff: number; quality: { activeRisks: number; activeResponses: number; deficienciesNotClosed: number; deficienciesClosed: number } } | null }
type Act = { id: string; kind: "withdraw" | "publish"; text: string; date: string }

export function TransparencySection() {
  const qc = useQueryClient()
  const manage = usePermission("AUDITPRACTICE_MANAGE") || usePermission("AUDITPRACTICE_ADMIN")
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ period: "", body: "" })
  const [editing, setEditing] = useState<string | null>(null)
  const [a, setA] = useState<Act | null>(null)
  const q = useQuery<Report[]>({ queryKey: ["ap-transparency"], queryFn: async () => unwrap(await apiClient.get(BASE)) ?? [] })
  const done = () => { setError(null); setA(null); setEditing(null); setF({ period: "", body: "" }); qc.invalidateQueries({ queryKey: ["ap-transparency"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${editing}`, { periodLabel: f.period.trim(), body: f.body.trim() }) : apiClient.post(BASE, { periodLabel: f.period.trim(), body: f.body.trim() }), onSuccess: done, onError: fail })
  const call = useMutation({ mutationFn: (v: { path: string; method?: "post" | "delete"; body?: any }) => v.method === "delete" ? apiClient.delete(`${BASE}/${v.path}`) : apiClient.post(`${BASE}/${v.path}`, v.body ?? {}), onSuccess: done, onError: fail })
  const rows = q.data ?? []
  const inProgress = rows.some(r => r.status === "DRAFT" || r.status === "APPROVED")
  return (
    <section>
      <h3 style={{ fontSize: 14, margin: "24px 0 6px" }}>Transparency report</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the transparency report. Please try again.</p>}
      {q.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No transparency report yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>Version {r.version}</strong> · {r.periodLabel} · {TRANSPARENCY_STATUS[r.status]}{r.publishedOn ? ` ${r.publishedOn}` : ""}
          <div style={{ whiteSpace: "pre-wrap", color: "var(--hf-text-secondary)" }}>{r.body}</div>
          {r.figures && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Figures captured {r.figures.capturedOn}: engagements {Object.entries(r.figures.engagementsByStatus).map(([k, v]) => `${k.toLowerCase()} ${v}`).join(", ") || "none"} · {r.figures.reportsIssued} reports issued · {r.figures.engagementsWithQualityReviewSignedOff} with the quality review signed off · {r.figures.quality.activeRisks} active quality risks · {r.figures.quality.deficienciesNotClosed} deficiencies not closed, {r.figures.quality.deficienciesClosed} closed</div>}
          {manage && r.status === "DRAFT" && <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
            <button style={btn} onClick={() => { setEditing(r.id); setF({ period: r.periodLabel, body: r.body }) }}>Edit version {r.version}</button>
            <button style={btn} onClick={() => call.mutate({ path: `${r.id}/approve` })}>Approve version {r.version}</button>
            <button style={btn} onClick={() => call.mutate({ path: r.id, method: "delete" })}>Remove version {r.version}</button></div>}
          {manage && r.status === "APPROVED" && <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
            <button style={btn} onClick={() => setA({ id: r.id, kind: "publish", text: "", date: today() })}>Publish version {r.version}</button>
            <button style={btn} onClick={() => setA({ id: r.id, kind: "withdraw", text: "", date: "" })}>Withdraw approval of version {r.version}</button></div>}
          {a?.id === r.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              {a.kind === "publish" ? <input aria-label="Date published" type="date" style={inp} value={a.date} onChange={e => setA({ ...a, date: e.target.value })} />
                : <input aria-label="Reason" style={{ ...inp, minWidth: 320 }} placeholder="Why the approval is withdrawn" value={a.text} onChange={e => setA({ ...a, text: e.target.value })} />}
              <button style={btn} disabled={(a.kind === "publish" ? !a.date : !a.text.trim()) || call.isPending}
                onClick={() => call.mutate(a.kind === "publish" ? { path: `${a.id}/publish`, body: { publishedOn: a.date } } : { path: `${a.id}/withdraw`, body: { reason: a.text.trim() } })}>Save</button>
              <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
            </div>
          )}
        </div>
      ))}
      {manage && (editing || !inProgress) && (
        <div style={{ marginTop: 10, display: "flex", flexDirection: "column", gap: 6, maxWidth: 640 }}>
          <input aria-label="Period covered" style={inp} placeholder="Period covered, e.g. year to 28 Feb 2026" value={f.period} onChange={e => setF({ ...f, period: e.target.value })} />
          <textarea aria-label="Transparency report text" rows={6} style={inp} placeholder="The firm's own wording" value={f.body} onChange={e => setF({ ...f, body: e.target.value })} />
          <div style={{ display: "flex", gap: 6 }}>
            <button style={btn} disabled={!f.period.trim() || !f.body.trim() || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Save as draft"}</button>
            {editing && <button style={btn} onClick={() => { setEditing(null); setF({ period: "", body: "" }) }}>Cancel entry</button>}
          </div>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The wording is the firm's own; nothing is supplied, and this does not say whether the firm must publish one. The firm owner, a managing partner or the quality management partner, other than the drafter, approves it, and the firm's figures at that moment are kept with it. Approved and published text and figures are fixed.</p>
    </section>
  )
}
