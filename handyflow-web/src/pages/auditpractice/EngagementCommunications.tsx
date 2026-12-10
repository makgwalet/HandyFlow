// Management letters and communications with those charged with governance: the points raised, the responses and what is still open.
// The firm writes its own letters and chooses its own wording and severity; this records them. An issued communication is not edited.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { byText } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const today = () => new Date().toISOString().slice(0, 10)

export const COMM_KIND: Record<string, string> = { MANAGEMENT_LETTER: "Management letter", GOVERNANCE_COMMUNICATION: "Communication with those charged with governance" }
export const POINT_CATEGORY: Record<string, string> = { CONTROL_DEFICIENCY: "Control deficiency", AUDIT_MATTER: "Audit matter", OTHER: "Other" }
export const SEVERITY: Record<string, string> = { HIGH: "High", MEDIUM: "Medium", LOW: "Low" }
export const POINT_STATUS: Record<string, string> = { OPEN: "Open", RESPONDED: "Responded", RESOLVED: "Resolved" }

interface Ev { action: string; onDate: string; note: string; at: string; byName?: string | null }
interface Pt { id: string; seq: number; category: string; severity: string; matter: string; recommendation: string | null; status: string; events: Ev[] }
interface Comm { id: string; reference: string; kind: string; title: string; addressee: string; summary: string | null; status: string; issuedOn: string | null; pointsOpen: number; points: Pt[] }

type Act = { cid: string; pid: string; kind: "response" | "resolve" | "reopen" } | null

export function CommunicationSection({ id, manage }: { id: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [nw, setNw] = useState({ kind: "MANAGEMENT_LETTER", title: "", addressee: "", summary: "" })
  const [pt, setPt] = useState({ category: "CONTROL_DEFICIENCY", severity: "MEDIUM", matter: "", recommendation: "" })
  const [pointFor, setPointFor] = useState<string | null>(null)
  const [issueFor, setIssueFor] = useState<{ cid: string; on: string } | null>(null)
  const [act, setAct] = useState<Act>(null)
  const [editing, setEditing] = useState<{ cid: string; title: string; addressee: string; summary: string } | null>(null)
  const [ev, setEv] = useState({ on: today(), note: "" })
  const q = useQuery<Comm[]>({ queryKey: ["ap-communications", id], queryFn: async () => { const d = unwrap(await apiClient.get(`${BASE}/${id}/communications`)); return Array.isArray(d) ? d : [] } })
  const done = () => { setError(null); setAct(null); setPointFor(null); setIssueFor(null); setEditing(null); setEv({ on: today(), note: "" }); qc.invalidateQueries({ queryKey: ["ap-communications", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/communications`, { kind: nw.kind, title: nw.title.trim(), addressee: nw.addressee.trim(), summary: nw.summary.trim() || null }),
    onSuccess: () => { setNw({ ...nw, title: "", summary: "" }); done() }, onError: fail })
  const del = useMutation({ mutationFn: (cid: string) => apiClient.delete(`${BASE}/${id}/communications/${cid}`), onSuccess: done, onError: fail })
  const save = useMutation({ mutationFn: () => apiClient.put(`${BASE}/${id}/communications/${editing!.cid}`, { title: editing!.title.trim(), addressee: editing!.addressee.trim(), summary: editing!.summary.trim() || null }), onSuccess: done, onError: fail })
  const addPoint = useMutation({ mutationFn: (cid: string) => apiClient.post(`${BASE}/${id}/communications/${cid}/points`, { category: pt.category, severity: pt.severity, matter: pt.matter.trim(), recommendation: pt.recommendation.trim() || null }),
    onSuccess: () => { setPt({ ...pt, matter: "", recommendation: "" }); done() }, onError: fail })
  const removePoint = useMutation({ mutationFn: (v: { cid: string; pid: string }) => apiClient.delete(`${BASE}/${id}/communications/${v.cid}/points/${v.pid}`), onSuccess: done, onError: fail })
  const issue = useMutation({ mutationFn: (v: { cid: string; on: string }) => apiClient.post(`${BASE}/${id}/communications/${v.cid}/issue`, { issuedOn: v.on }), onSuccess: done, onError: fail })
  const event = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/communications/${act!.cid}/points/${act!.pid}/${act!.kind}`, { onDate: ev.on, note: ev.note.trim() }), onSuccess: done, onError: fail })
  const list = q.data ?? []
  return (
    <section>
      <h3 style={{ fontSize: 14, margin: "20px 0 6px" }}>Management letters and communications</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 6px" }}>Record what the firm communicated, the points raised, management's responses and what is still open. The wording and the severity are the firm's own; nothing here classifies a deficiency under any standard. A partner or manager issues it, and an issued communication cannot be changed: responses are added as dated entries.</p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the communications. Please try again.</p>}
      {q.isSuccess && list.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>None recorded on this engagement.</p>}
      {list.map(c => (
        <div key={c.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div><strong>{c.reference}</strong> · {COMM_KIND[c.kind] ?? c.kind} · {c.title} · to {c.addressee} · {c.status === "ISSUED" ? `issued ${c.issuedOn}` : "draft"}{c.status === "ISSUED" ? ` · ${c.pointsOpen} point${c.pointsOpen === 1 ? "" : "s"} not resolved` : ""}</div>
          {c.summary && <div style={{ color: "var(--hf-text-secondary)" }}>{c.summary}</div>}
          {c.points.map(p => (
            <div key={p.id} style={{ margin: "6px 0 0 14px" }}>
              <div>{p.seq}. [{SEVERITY[p.severity] ?? p.severity}] {POINT_CATEGORY[p.category] ?? p.category}: {p.matter} · <strong>{POINT_STATUS[p.status] ?? p.status}</strong></div>
              {p.recommendation && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Recommendation: {p.recommendation}</div>}
              {p.events.map((e, i) => <div key={i} style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{e.onDate} · {e.action === "RESPONSE" ? "Response" : e.action === "RESOLVED" ? "Resolved" : "Reopened"}{byText(e.byName)}: {e.note}</div>)}
              {manage && c.status === "DRAFT" && <button style={{ ...btn, marginTop: 3 }} onClick={() => removePoint.mutate({ cid: c.id, pid: p.id })}>Remove point</button>}
              {manage && c.status === "ISSUED" && (
                <div style={{ display: "flex", gap: 6, marginTop: 3, flexWrap: "wrap" }}>
                  {p.status !== "RESOLVED" && <button style={btn} onClick={() => setAct({ cid: c.id, pid: p.id, kind: "response" })}>Record response</button>}
                  {p.status !== "RESOLVED" && <button style={btn} onClick={() => setAct({ cid: c.id, pid: p.id, kind: "resolve" })}>Mark resolved</button>}
                  {p.status === "RESOLVED" && <button style={btn} onClick={() => setAct({ cid: c.id, pid: p.id, kind: "reopen" })}>Reopen</button>}
                </div>
              )}
              {act && act.pid === p.id && (
                <div style={{ display: "flex", gap: 6, marginTop: 4, flexWrap: "wrap", alignItems: "center" }}>
                  <input aria-label="Date" type="date" style={inp} value={ev.on} max={today()} onChange={e => setEv({ ...ev, on: e.target.value })} />
                  <input aria-label={act.kind === "response" ? "Management's response" : act.kind === "resolve" ? "How it was resolved" : "Why it is reopened"} style={{ ...inp, minWidth: 320 }}
                    placeholder={act.kind === "response" ? "Management's response" : act.kind === "resolve" ? "How it was resolved" : "Why it is reopened"} value={ev.note} onChange={e => setEv({ ...ev, note: e.target.value })} />
                  <button style={btn} disabled={!ev.note.trim() || !ev.on || event.isPending} onClick={() => event.mutate()}>Save</button>
                  <button style={btn} onClick={() => setAct(null)}>Cancel entry</button>
                </div>
              )}
            </div>
          ))}
          {manage && c.status === "DRAFT" && (
            <div style={{ marginTop: 6 }}>
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                <button style={btn} onClick={() => setPointFor(pointFor === c.id ? null : c.id)}>Add point</button>
                <button style={btn} onClick={() => setIssueFor({ cid: c.id, on: today() })}>Issue</button>
                <button style={btn} onClick={() => setEditing(editing?.cid === c.id ? null : { cid: c.id, title: c.title, addressee: c.addressee, summary: c.summary ?? "" })}>Edit draft</button>
                <button style={btn} onClick={() => del.mutate(c.id)}>Delete draft</button>
              </div>
              {editing?.cid === c.id && (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6 }}>
                  <input aria-label="Draft title" style={{ ...inp, minWidth: 260 }} value={editing.title} onChange={e => setEditing({ ...editing, title: e.target.value })} />
                  <input aria-label="Draft addressee" style={{ ...inp, minWidth: 200 }} value={editing.addressee} onChange={e => setEditing({ ...editing, addressee: e.target.value })} />
                  <input aria-label="Draft summary" style={{ ...inp, minWidth: 320 }} value={editing.summary} onChange={e => setEditing({ ...editing, summary: e.target.value })} />
                  <button style={btn} disabled={!editing.title.trim() || !editing.addressee.trim() || editing.title.trim().length > 200 || editing.addressee.trim().length > 200 || save.isPending} onClick={() => save.mutate()}>Save changes</button>
                  <button style={btn} onClick={() => setEditing(null)}>Cancel</button>
                </div>
              )}
              {pointFor === c.id && (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6 }}>
                  <select aria-label="Kind of point" style={inp} value={pt.category} onChange={e => setPt({ ...pt, category: e.target.value })}>{Object.entries(POINT_CATEGORY).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
                  <select aria-label="Severity" style={inp} value={pt.severity} onChange={e => setPt({ ...pt, severity: e.target.value })}>{Object.entries(SEVERITY).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
                  <input aria-label="The point" style={{ ...inp, minWidth: 300 }} placeholder="What the point is" value={pt.matter} onChange={e => setPt({ ...pt, matter: e.target.value })} />
                  <input aria-label="Recommendation" style={{ ...inp, minWidth: 240 }} placeholder="Recommendation (optional)" value={pt.recommendation} onChange={e => setPt({ ...pt, recommendation: e.target.value })} />
                  <button style={btn} disabled={!pt.matter.trim() || addPoint.isPending} onClick={() => addPoint.mutate(c.id)}>Save point</button>
                </div>
              )}
              {issueFor?.cid === c.id && (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
                  <input aria-label="Date issued" type="date" style={inp} value={issueFor.on} max={today()} onChange={e => setIssueFor({ cid: c.id, on: e.target.value })} />
                  <button style={btn} disabled={!issueFor.on || issue.isPending} onClick={() => issue.mutate(issueFor)}>Confirm issue</button>
                  <button style={btn} onClick={() => setIssueFor(null)}>Cancel entry</button>
                  <span style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>It cannot be changed afterwards.</span>
                </div>
              )}
            </div>
          )}
        </div>
      ))}
      {manage && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
          <select aria-label="Kind of communication" style={inp} value={nw.kind} onChange={e => setNw({ ...nw, kind: e.target.value })}>{Object.entries(COMM_KIND).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
          <input aria-label="Communication title" style={inp} placeholder="Title" value={nw.title} onChange={e => setNw({ ...nw, title: e.target.value })} />
          <input aria-label="Addressed to" style={inp} placeholder="Addressed to" value={nw.addressee} onChange={e => setNw({ ...nw, addressee: e.target.value })} />
          <input aria-label="Summary" style={{ ...inp, minWidth: 260 }} placeholder="Summary (optional)" value={nw.summary} onChange={e => setNw({ ...nw, summary: e.target.value })} />
          <button style={btn} disabled={!nw.title.trim() || !nw.addressee.trim() || create.isPending} onClick={() => create.mutate()}>Start draft</button>
        </div>
      )}
    </section>
  )
}
