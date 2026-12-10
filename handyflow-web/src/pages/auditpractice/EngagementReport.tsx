// The firm's report: the firm writes it, a partner other than the drafter approves it, issuing records the date. Plain counts of what is open elsewhere are shown; they do not block anything.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { REPORT_STATUS } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const today = () => new Date().toISOString().slice(0, 10)

interface Report { id: string; version: number; body: string; status: string; reportDate: string | null; issuedOn: string | null }
interface Overview { reports: Report[]; readiness: { workpapersNotLocked: number; reviewNotesNotCleared: number; misstatementsUnresolved: number; misstatementsUncorrected: number; checklistItemsOpen: number; qualityPointsNotCleared: number; qualityReviewSignedOff: boolean; representationStatus: string | null } }
type Act = { id: string; kind: "approve" | "withdraw" | "issue"; date: string; reason: string }
const REP: Record<string, string> = { DRAFT: "draft", REQUESTED: "sent to management", RECEIVED: "signed by management", DECLINED: "declined by management" }

export function ReportSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [text, setText] = useState("")
  const [editing, setEditing] = useState<string | null>(null)
  const [a, setA] = useState<Act | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-report", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/reports`)) })
  const done = () => { setError(null); setA(null); setEditing(null); setText(""); qc.invalidateQueries({ queryKey: ["ap-report", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${id}/reports/${editing}`, { body: text.trim() }) : apiClient.post(`${BASE}/${id}/reports`, { body: text.trim() }), onSuccess: done, onError: fail })
  const remove = useMutation({ mutationFn: (rid: string) => apiClient.delete(`${BASE}/${id}/reports/${rid}`), onSuccess: done, onError: fail })
  const act = useMutation({ mutationFn: () => {
    const u = `${BASE}/${id}/reports/${a!.id}`
    if (a!.kind === "approve") return apiClient.post(`${u}/approve`, { reportDate: a!.date })
    if (a!.kind === "issue") return apiClient.post(`${u}/issue`, { issuedOn: a!.date })
    return apiClient.post(`${u}/withdraw`, { reason: a!.reason.trim() })
  }, onSuccess: done, onError: fail })
  const o = q.data
  const rows = o?.reports ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const inProgress = rows.some(r => r.status === "DRAFT" || r.status === "APPROVED")
  const rd = o?.readiness
  const ready = !a ? true : a.kind === "withdraw" ? !!a.reason.trim() : !!a.date
  return (
    <section>
      <h3 style={h3}>Report</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the report. Please try again.</p>}
      {rd && (
        <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 6 }}>
          Elsewhere on this file: {rd.workpapersNotLocked} workpapers not locked · {rd.reviewNotesNotCleared} review notes not cleared · {rd.misstatementsUnresolved} misstatements not yet resolved · {rd.misstatementsUncorrected} left uncorrected · {rd.checklistItemsOpen} checklist items open · quality review {rd.qualityReviewSignedOff ? "signed off" : `not signed off (${rd.qualityPointsNotCleared} points not cleared)`} · representation letter: {rd.representationStatus ? REP[rd.representationStatus] : "none"}. These are counts for your judgement; they do not block the report.
        </div>
      )}
      {o && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No report yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>Version {r.version}</strong> · {REPORT_STATUS[r.status]}{r.reportDate ? ` · dated ${r.reportDate}` : ""}{r.issuedOn ? ` · issued ${r.issuedOn}` : ""}
          <div style={{ whiteSpace: "pre-wrap", color: "var(--hf-text-secondary)" }}>{r.body}</div>
          {open && r.status === "DRAFT" && (
            <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
              <button style={btn} onClick={() => { setEditing(r.id); setText(r.body) }}>Edit version {r.version}</button>
              <button style={btn} onClick={() => setA({ id: r.id, kind: "approve", date: today(), reason: "" })}>Approve version {r.version}</button>
              <button style={btn} onClick={() => remove.mutate(r.id)}>Remove version {r.version}</button>
            </div>
          )}
          {open && r.status === "APPROVED" && (
            <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
              <button style={btn} onClick={() => setA({ id: r.id, kind: "issue", date: today(), reason: "" })}>Issue version {r.version}</button>
              <button style={btn} onClick={() => setA({ id: r.id, kind: "withdraw", date: "", reason: "" })}>Withdraw approval of version {r.version}</button>
            </div>
          )}
          {a?.id === r.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              {a.kind !== "withdraw" && <input aria-label={a.kind === "approve" ? "Date of the report" : "Date issued"} type="date" style={inp} value={a.date} onChange={e => setA({ ...a, date: e.target.value })} />}
              {a.kind === "withdraw" && <input aria-label="Reason" style={{ ...inp, minWidth: 340 }} placeholder="Why the approval is withdrawn" value={a.reason} onChange={e => setA({ ...a, reason: e.target.value })} />}
              <button style={btn} disabled={!ready || act.isPending} onClick={() => act.mutate()}>Save</button>
              <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
            </div>
          )}
        </div>
      ))}
      {open && (editing || !inProgress) && (
        <div style={{ marginTop: 10, display: "flex", flexDirection: "column", gap: 6, maxWidth: 640 }}>
          <textarea aria-label="Report text" rows={8} style={inp} placeholder="The firm's own wording" value={text} onChange={e => setText(e.target.value)} />
          <div style={{ display: "flex", gap: 6 }}>
            <button style={btn} disabled={!text.trim() || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Save as draft"}</button>
            {editing && <button style={btn} onClick={() => { setEditing(null); setText("") }}>Cancel entry</button>}
          </div>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The wording is the firm's own; nothing is supplied here. A partner on the engagement team other than the drafter approves it and sets its date. Approved text is fixed: withdraw the approval, with a reason, to change it. An issued report is never changed; a later version replaces it when issued.</p>
    </section>
  )
}
