// The record that the file was assembled, with the retention date the firm chooses. The date can only be extended, with a reason.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { assemblyDeadlineText } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const today = () => new Date().toISOString().slice(0, 10)

interface Change { madeOn: string; madeBy: string; description: string; reason: string; recordedAt: string }
interface Overview { changes?: Change[]; deadline?: { status: string; dueDate: string | null; daysLeft: number | null } | null; retentionWarning?: string | null; engagementStatus: string; workpapers: number; workpapersLocked: number; latestReportIssued: string | null
  assembly: { assembledOn: string; retentionUntil: string; note: string; recordedAt: string } | null; history: { action: string; retentionUntil: string; reason: string | null; at: string }[] }

export function FileAssemblySection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ on: today(), keep: "", note: "" })
  const [ext, setExt] = useState<{ keep: string; reason: string } | null>(null)
  const [chg, setChg] = useState<{ on: string; by: string; what: string; why: string } | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-file", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/file-assembly`)) })
  const done = () => { setError(null); setExt(null); setChg(null); qc.invalidateQueries({ queryKey: ["ap-file", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const record = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/file-assembly`, { assembledOn: f.on, retentionUntil: f.keep, note: f.note.trim() }), onSuccess: done, onError: fail })
  const extend = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/file-assembly/extend`, { retentionUntil: ext!.keep, reason: ext!.reason.trim() }), onSuccess: done, onError: fail })
  const addChange = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/file-assembly/changes`, { madeOn: chg!.on, madeBy: chg!.by.trim(), description: chg!.what.trim(), reason: chg!.why.trim() }), onSuccess: done, onError: fail })
  const o = q.data
  const a = o?.assembly
  const canRecord = manage && ["COMPLETED", "ARCHIVED"].includes(status) && !a
  return (
    <section>
      <h3 style={h3}>File assembly and retention</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the file assembly record. Please try again.</p>}
      {o && <p style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>{o.workpapersLocked} of {o.workpapers} workpapers locked{o.latestReportIssued ? ` · report issued ${o.latestReportIssued}` : " · no report issued"}.</p>}
      {o && assemblyDeadlineText(o.deadline) && (
        <p role="status" style={{ fontSize: 13, margin: "4px 0", fontWeight: o.deadline?.status === "OVERDUE" ? 700 : 400, color: o.deadline?.status === "OVERDUE" ? "var(--hf-danger-text)" : "var(--hf-text-secondary)" }}>
          File assembly: {assemblyDeadlineText(o.deadline)}
        </p>
      )}
      {o?.retentionWarning && <p role="alert" style={{ fontSize: 12, color: "var(--hf-warning-text, var(--hf-text-secondary))", margin: "4px 0" }}>{o.retentionWarning}</p>}
      {a && (
        <div style={{ fontSize: 13 }}>
          <div>Assembled {a.assembledOn}. Kept until {a.retentionUntil}.</div>
          <div style={{ color: "var(--hf-text-secondary)" }}>{a.note}</div>
          {o!.history.filter(h => h.action === "EXTENDED").map((h, i) => <div key={i} style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{h.at.slice(0, 10)} · extended to {h.retentionUntil} · {h.reason}</div>)}
          {manage && !ext && <button style={{ ...btn, marginTop: 4 }} onClick={() => setExt({ keep: "", reason: "" })}>Extend retention</button>}
          {ext && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              <input aria-label="New retention date" type="date" style={inp} value={ext.keep} onChange={e => setExt({ ...ext, keep: e.target.value })} />
              <input aria-label="Reason for extending" style={{ ...inp, minWidth: 300 }} placeholder="Why retention is extended" value={ext.reason} onChange={e => setExt({ ...ext, reason: e.target.value })} />
              <button style={btn} disabled={!ext.keep || !ext.reason.trim() || extend.isPending} onClick={() => extend.mutate()}>Save</button>
              <button style={btn} onClick={() => setExt(null)}>Cancel entry</button>
            </div>
          )}
        </div>
      )}
      {a && (
        <div style={{ marginTop: 10, fontSize: 13 }}>
          <strong>Added or changed after assembly</strong>
          {(o?.changes ?? []).length === 0 && <div style={{ color: "var(--hf-text-muted)" }}>Nothing recorded.</div>}
          {(o?.changes ?? []).map((c, i) => <div key={i} style={{ fontSize: 12, color: "var(--hf-text-secondary)", padding: "3px 0" }}>{c.madeOn} · {c.madeBy} · {c.description} · Reason: {c.reason}</div>)}
          {manage && !chg && <button style={{ ...btn, marginTop: 4 }} onClick={() => setChg({ on: today(), by: "", what: "", why: "" })}>Record a change after assembly</button>}
          {chg && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              <input aria-label="Date of change" type="date" style={inp} value={chg.on} max={today()} onChange={e => setChg({ ...chg, on: e.target.value })} />
              <input aria-label="Who made the change" style={inp} placeholder="Who made it" value={chg.by} onChange={e => setChg({ ...chg, by: e.target.value })} />
              <input aria-label="What was added or changed" style={{ ...inp, minWidth: 280 }} placeholder="What was added or changed" value={chg.what} onChange={e => setChg({ ...chg, what: e.target.value })} />
              <input aria-label="Why it was necessary" style={{ ...inp, minWidth: 240 }} placeholder="Why it was necessary" value={chg.why} onChange={e => setChg({ ...chg, why: e.target.value })} />
              <button style={btn} disabled={!chg.on || !chg.by.trim() || !chg.what.trim() || !chg.why.trim() || addChange.isPending} onClick={() => addChange.mutate()}>Save</button>
              <button style={btn} onClick={() => setChg(null)}>Cancel entry</button>
              <span style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>The entry cannot be changed or deleted.</span>
            </div>
          )}
        </div>
      )}
      {o && !a && !canRecord && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Not recorded yet. It can be recorded once the engagement is completed.</p>}
      {canRecord && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Date assembled" type="date" style={inp} value={f.on} onChange={e => setF({ ...f, on: e.target.value })} />
          <input aria-label="Keep until" type="date" style={inp} value={f.keep} onChange={e => setF({ ...f, keep: e.target.value })} />
          <input aria-label="What was assembled and where it is kept" style={{ ...inp, minWidth: 320 }} placeholder="What was assembled and where it is kept" value={f.note} onChange={e => setF({ ...f, note: e.target.value })} />
          <button style={btn} disabled={!f.on || !f.keep || !f.note.trim() || record.isPending} onClick={() => record.mutate()}>Record file as assembled</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The retention date is the firm's own choice. A note appears if it is earlier than five years after the report date, and the assembly period runs 60 days from the report date: both are planning labels from the IRBA rule, to be confirmed against your own policy, and neither blocks anything. Once the engagement is completed its records are locked; anything added or changed afterwards is logged above, with who, when and why, and the log cannot be edited. A partner or manager on the engagement team records it once the engagement is completed. The record cannot be changed or deleted, and the date can only be moved later, with a reason. This is a record only: it does not archive, move or delete anything.</p>
    </section>
  )
}
