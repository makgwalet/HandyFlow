// Register of suspected reportable irregularities and non-compliance with laws and regulations. The firm decides what is reportable;
// this records what was identified and the dates reports were sent, and counts the days. It sends nothing.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const today = () => new Date().toISOString().slice(0, 10)

export const CATEGORY: Record<string, string> = { REPORTABLE_IRREGULARITY: "Reportable irregularity", NOCLAR: "Non-compliance with laws and regulations" }
export const MATTER_STATUS: Record<string, string> = { ASSESSING: "Being assessed", NOT_REPORTABLE: "Concluded: not reportable", REPORTED: "First report sent", CLOSED: "Closed" }
export const OUTCOME: Record<string, string> = { NO_IRREGULARITY: "No reportable irregularity", RESOLVED: "Resolved", CONTINUING: "Continuing" }

export interface TrackItem { status: string; dueDate: string | null; daysLeft: number | null }
export interface Matter { id: string; reference: string; engagementId: string; engagementReference: string; category: string; description: string; identifiedOn: string; status: string
  firstReportSentOn: string | null; boardNotifiedOn: string | null; secondReportSentOn: string | null; secondReportOutcome: string | null; conclusionNote: string | null
  tracker: { boardNotice: TrackItem; secondReport: TrackItem }; needsAttention: boolean; history: { action: string; onDate: string | null; note: string | null; at: string }[] }

/** One line for a countdown; empty when the first report has not been sent. */
export function trackText(label: string, t: TrackItem): string {
  if (t.status === "NOT_STARTED" || !t.dueDate) return ""
  if (t.status === "DUE") return `${label}: due ${t.dueDate} · ${t.daysLeft === 0 ? "today" : `${t.daysLeft} day${t.daysLeft === 1 ? "" : "s"} left`}`
  if (t.status === "OVERDUE") { const n = Math.abs(t.daysLeft ?? 0); return `${label}: overdue, was due ${t.dueDate} · ${n} day${n === 1 ? "" : "s"} ago` }
  return t.status === "DONE_LATE" ? `${label}: done after the due date (${t.dueDate})` : `${label}: done by the due date (${t.dueDate})`
}

type Act = { id: string; kind: "conclude" | "first" | "board" | "second" } | null

export function IrregularitySection({ id, manage }: { id: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [add, setAdd] = useState({ category: "REPORTABLE_IRREGULARITY", description: "", on: today() })
  const [act, setAct] = useState<Act>(null)
  const [f, setF] = useState({ on: today(), note: "", outcome: "RESOLVED" })
  const q = useQuery<Matter[]>({ queryKey: ["ap-irregularities", id], queryFn: async () => { const d = unwrap(await apiClient.get(`${BASE}/engagements/${id}/irregularities`)); return Array.isArray(d) ? d : [] } })
  const done = () => { setError(null); setAct(null); setF({ on: today(), note: "", outcome: "RESOLVED" }); qc.invalidateQueries({ queryKey: ["ap-irregularities", id] }); qc.invalidateQueries({ queryKey: ["ap-irregularities-open"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: () => apiClient.post(`${BASE}/engagements/${id}/irregularities`, { category: add.category, description: add.description.trim(), identifiedOn: add.on }),
    onSuccess: () => { setAdd({ ...add, description: "" }); done() }, onError: fail })
  const send = useMutation({
    mutationFn: () => {
      const a = act!
      if (a.kind === "conclude") return apiClient.post(`${BASE}/irregularities/${a.id}/conclude`, { note: f.note.trim() })
      if (a.kind === "first") return apiClient.post(`${BASE}/irregularities/${a.id}/first-report`, { sentOn: f.on, note: f.note.trim() || null })
      if (a.kind === "board") return apiClient.post(`${BASE}/irregularities/${a.id}/board-notice`, { sentOn: f.on, note: f.note.trim() || null })
      return apiClient.post(`${BASE}/irregularities/${a.id}/second-report`, { sentOn: f.on, outcome: f.outcome, note: f.note.trim() || null })
    }, onSuccess: done, onError: fail })
  const list = q.data ?? []
  const need = act?.kind === "conclude"
  return (
    <section>
      <h3 style={{ fontSize: 14, margin: "20px 0 6px" }}>Irregularities and non-compliance</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 6px" }}>The firm decides what is reportable. This register records what was identified and the dates reports were sent, and counts the days from the first report (3 days for the notice to the board and 30 days for the second report: planning labels from section 45 of the Auditing Profession Act, to be confirmed by your technical partner). It sends nothing and cannot be edited or deleted once recorded.</p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the register. Please try again.</p>}
      {q.isSuccess && list.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Nothing recorded on this engagement.</p>}
      {list.map(m => (
        <div key={m.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div><strong>{m.reference}</strong> · {CATEGORY[m.category] ?? m.category} · identified {m.identifiedOn} · <span style={{ fontWeight: m.needsAttention ? 700 : 400 }}>{MATTER_STATUS[m.status] ?? m.status}</span></div>
          <div style={{ color: "var(--hf-text-secondary)" }}>{m.description}</div>
          {[trackText("Notice to the board", m.tracker.boardNotice), trackText("Second report", m.tracker.secondReport)].filter(Boolean).map(t => (
            <div key={t} style={{ fontSize: 12, fontWeight: t.includes("overdue") ? 700 : 400, color: t.includes("overdue") ? "var(--hf-danger-text)" : "var(--hf-text-secondary)" }}>{t}</div>
          ))}
          {m.firstReportSentOn && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>First report sent {m.firstReportSentOn}{m.boardNotifiedOn ? ` · board notified ${m.boardNotifiedOn}` : ""}{m.secondReportSentOn ? ` · second report ${m.secondReportSentOn} (${OUTCOME[m.secondReportOutcome ?? ""] ?? m.secondReportOutcome})` : ""}</div>}
          {m.conclusionNote && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Conclusion: {m.conclusionNote}</div>}
          {manage && (
            <div style={{ marginTop: 4, display: "flex", gap: 6, flexWrap: "wrap" }}>
              {m.status === "ASSESSING" && m.category === "REPORTABLE_IRREGULARITY" && <button style={btn} onClick={() => setAct({ id: m.id, kind: "first" })}>Record first report sent</button>}
              {m.status === "ASSESSING" && <button style={btn} onClick={() => setAct({ id: m.id, kind: "conclude" })}>{m.category === "REPORTABLE_IRREGULARITY" ? "Conclude: not reportable" : "Close with a note"}</button>}
              {m.status === "REPORTED" && !m.boardNotifiedOn && <button style={btn} onClick={() => setAct({ id: m.id, kind: "board" })}>Record notice to the board</button>}
              {m.status === "REPORTED" && <button style={btn} onClick={() => setAct({ id: m.id, kind: "second" })}>Record second report sent</button>}
            </div>
          )}
          {act && act.id === m.id && (
            <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
              {!need && <input aria-label="Date sent" type="date" style={inp} value={f.on} max={today()} onChange={e => setF({ ...f, on: e.target.value })} />}
              {act.kind === "second" && (
                <select aria-label="Outcome stated in the second report" style={inp} value={f.outcome} onChange={e => setF({ ...f, outcome: e.target.value })}>
                  {Object.entries(OUTCOME).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                </select>
              )}
              <input aria-label={need ? "Why" : "Note (optional)"} style={{ ...inp, minWidth: 300 }} placeholder={need ? (m.category === "REPORTABLE_IRREGULARITY" ? "Why it is not treated as reportable" : "How it was dealt with") : "Note (optional)"} value={f.note} onChange={e => setF({ ...f, note: e.target.value })} />
              <button style={btn} disabled={send.isPending || (need ? !f.note.trim() : !f.on)} onClick={() => send.mutate()}>Save</button>
              <button style={btn} onClick={() => setAct(null)}>Cancel entry</button>
              <span style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>Recorded dates cannot be changed.</span>
            </div>
          )}
        </div>
      ))}
      {manage && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
          <select aria-label="Kind of matter" style={inp} value={add.category} onChange={e => setAdd({ ...add, category: e.target.value })}>
            {Object.entries(CATEGORY).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
          <input aria-label="Date identified" type="date" style={inp} value={add.on} max={today()} onChange={e => setAdd({ ...add, on: e.target.value })} />
          <input aria-label="What was identified" style={{ ...inp, minWidth: 320 }} placeholder="What was identified" value={add.description} onChange={e => setAdd({ ...add, description: e.target.value })} />
          <button style={btn} disabled={!add.description.trim() || !add.on || create.isPending} onClick={() => create.mutate()}>Record matter</button>
        </div>
      )}
    </section>
  )
}

/** The firm's open matters across engagements, overdue ones first. Shown on the inspection summary. */
export function OpenIrregularities() {
  const q = useQuery<Matter[]>({ queryKey: ["ap-irregularities-open"], queryFn: async () => { const d = unwrap(await apiClient.get(`${BASE}/irregularities`)); return Array.isArray(d) ? d : [] } })
  const list = q.data ?? []
  if (!q.isSuccess || list.length === 0) return null
  return (
    <section style={{ margin: "0 0 18px" }}>
      <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Open irregularity and non-compliance matters</h3>
      {list.map(m => (
        <div key={m.id} style={{ fontSize: 13, padding: "4px 0", borderTop: "1px solid var(--hf-border-subtle)", fontWeight: m.needsAttention ? 700 : 400 }}>
          {m.reference} · {m.engagementReference} · {CATEGORY[m.category] ?? m.category} · {MATTER_STATUS[m.status] ?? m.status}
          {[trackText("board notice", m.tracker.boardNotice), trackText("second report", m.tracker.secondReport)].filter(t => t.includes("overdue")).map(t => ` · ${t}`)}
        </div>
      ))}
    </section>
  )
}
