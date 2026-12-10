// The firm's register of security compromises. It records what happened and what the firm did; it does not say whether anything must be reported.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { byText } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/security-incidents"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const today = () => new Date().toISOString().slice(0, 10)

export const INCIDENT_KIND: Record<string, string> = { UNAUTHORISED_ACCESS: "Unauthorised access", LOST_OR_STOLEN_DEVICE: "Lost or stolen device", MALWARE: "Malware", DATA_LOSS: "Data loss", MISDIRECTED_DISCLOSURE: "Misdirected disclosure", OTHER: "Other" }
export const INCIDENT_STATUS: Record<string, string> = { ASSESSING: "Being assessed", CONTAINED: "Contained", CLOSED: "Closed" }
export const PERSONAL_INFO: Record<string, string> = { YES: "Personal information involved", NO: "No personal information", UNKNOWN: "Not yet known" }
const ACTION: Record<string, string> = { RECORDED: "Recorded", PERSONAL_INFO_YES: "Assessed: personal information involved", PERSONAL_INFO_NO: "Assessed: no personal information", REGULATOR_NOTIFIED: "Information Regulator told", SUBJECTS_NOTIFIED: "People affected told", CONTAINED: "Contained", CLOSED: "Closed" }

interface Ev { action: string; onDate: string | null; note: string | null; byName: string | null; at: string }
export interface Incident { id: string; reference: string; kind: string; description: string; discoveredOn: string; occurredOn: string | null; personalInfo: string; status: string; regulatorNotifiedOn: string | null; subjectsNotifiedOn: string | null; closingNote: string | null; prompt: string | null; history: Ev[] }

/** Why a new incident cannot be saved yet, before it is sent; the server checks the same things. */
export function incidentProblem(description: string, discoveredOn: string, occurredOn: string): string | null {
  if (!description.trim()) return "Describe what happened"
  if (!discoveredOn) return "Give the date it was discovered"
  if (discoveredOn > today()) return "The date discovered cannot be in the future"
  if (occurredOn && occurredOn > discoveredOn) return "It cannot have happened after it was discovered"
  return null
}

type Act = { id: string; kind: "regulator" | "subjects" | "contain" | "close"; on: string; note: string } | null

export function SecurityIncidents() {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ kind: "UNAUTHORISED_ACCESS", description: "", discoveredOn: today(), occurredOn: "", personalInfo: "UNKNOWN" })
  const [act, setAct] = useState<Act>(null)
  const q = useQuery<Incident[]>({ queryKey: ["ap-security-incidents"], queryFn: async () => { const d = unwrap(await apiClient.get(BASE)); return Array.isArray(d) ? d.filter((x: any) => x && typeof x.reference === "string") : [] } })
  const done = () => { setError(null); setAct(null); qc.invalidateQueries({ queryKey: ["ap-security-incidents"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: () => apiClient.post(BASE, { kind: f.kind, description: f.description.trim(), discoveredOn: f.discoveredOn, occurredOn: f.occurredOn || null, personalInfo: f.personalInfo }),
    onSuccess: () => { setF({ ...f, description: "", occurredOn: "", personalInfo: "UNKNOWN" }); done() }, onError: fail })
  const assess = useMutation({ mutationFn: (v: { id: string; personalInfo: string }) => apiClient.post(`${BASE}/${v.id}/assess`, { personalInfo: v.personalInfo }), onSuccess: done, onError: fail })
  const run = useMutation({
    mutationFn: () => {
      const a = act!
      if (a.kind === "regulator" || a.kind === "subjects") return apiClient.post(`${BASE}/${a.id}/notified`, { who: a.kind === "regulator" ? "REGULATOR" : "SUBJECTS", sentOn: a.on, note: a.note.trim() || null })
      return apiClient.post(`${BASE}/${a.id}/status`, { status: a.kind === "contain" ? "CONTAINED" : "CLOSED", note: a.note.trim() || null })
    }, onSuccess: done, onError: fail })
  const list = q.data ?? []
  const problem = incidentProblem(f.description, f.discoveredOn, f.occurredOn)
  const actNeedsNote = act?.kind === "close"
  const actNeedsDate = act?.kind === "regulator" || act?.kind === "subjects"
  return (
    <section style={{ margin: "22px 0 0" }}>
      <h3 style={{ fontSize: 14, margin: "0 0 4px" }}>Security incidents</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>
        A register of lost devices, unauthorised access, malware and similar. Record what happened and what the firm did. Whether and when to tell the Information Regulator or the people affected is for the firm to decide with its own adviser; this register does not decide it or set a deadline.
        Details and recorded dates cannot be changed afterwards.
      </p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the security incidents. Please try again.</p>}
      {q.isSuccess && list.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No incidents recorded.</p>}
      {list.map(i => (
        <div key={i.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div><strong>{i.reference}</strong> · {INCIDENT_KIND[i.kind] ?? i.kind} · discovered {i.discoveredOn}{i.occurredOn ? ` (happened ${i.occurredOn})` : ""} · <strong>{INCIDENT_STATUS[i.status] ?? i.status}</strong> · {PERSONAL_INFO[i.personalInfo] ?? i.personalInfo}</div>
          <div style={{ color: "var(--hf-text-secondary)" }}>{i.description}</div>
          <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>
            Information Regulator told: {i.regulatorNotifiedOn ?? "not recorded"} · People affected told: {i.subjectsNotifiedOn ?? "not recorded"}{i.closingNote ? ` · Closed: ${i.closingNote}` : ""}
          </div>
          {i.prompt && <div role="status" style={{ fontSize: 12, fontWeight: 600 }}>{i.prompt}</div>}
          {i.history.map((e, n) => <div key={n} style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{(e.onDate ?? e.at?.slice(0, 10)) || ""} · {ACTION[e.action] ?? e.action}{byText(e.byName)}{e.note ? ` · ${e.note}` : ""}</div>)}
          {i.status !== "CLOSED" && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4 }}>
              {i.personalInfo === "UNKNOWN" && <>
                <button style={btn} onClick={() => assess.mutate({ id: i.id, personalInfo: "YES" })}>Personal information was involved: {i.reference}</button>
                <button style={btn} onClick={() => assess.mutate({ id: i.id, personalInfo: "NO" })}>No personal information: {i.reference}</button>
              </>}
              {!i.regulatorNotifiedOn && <button style={btn} onClick={() => setAct({ id: i.id, kind: "regulator", on: today(), note: "" })}>Record Regulator told: {i.reference}</button>}
              {!i.subjectsNotifiedOn && <button style={btn} onClick={() => setAct({ id: i.id, kind: "subjects", on: today(), note: "" })}>Record people affected told: {i.reference}</button>}
              {i.status === "ASSESSING" && <button style={btn} onClick={() => setAct({ id: i.id, kind: "contain", on: today(), note: "" })}>Mark contained: {i.reference}</button>}
              <button style={btn} onClick={() => setAct({ id: i.id, kind: "close", on: today(), note: "" })}>Close: {i.reference}</button>
            </div>
          )}
          {act?.id === i.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6 }}>
              {actNeedsDate && <input aria-label="Date told" type="date" style={inp} value={act.on} onChange={e => setAct({ ...act, on: e.target.value })} />}
              <input aria-label={actNeedsNote ? "How it was dealt with" : "Note"} style={{ ...inp, minWidth: 280 }} placeholder={actNeedsNote ? "How it was dealt with" : "Note (optional)"} value={act.note} onChange={e => setAct({ ...act, note: e.target.value })} />
              <button style={btn} disabled={run.isPending || (actNeedsNote && !act.note.trim()) || (actNeedsDate && !act.on)} onClick={() => run.mutate()}>Save</button>
              <button style={btn} onClick={() => setAct(null)}>Cancel</button>
            </div>
          )}
        </div>
      ))}
      <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
        <select aria-label="Kind of incident" style={inp} value={f.kind} onChange={e => setF({ ...f, kind: e.target.value })}>{Object.entries(INCIDENT_KIND).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
        <input aria-label="What happened" style={{ ...inp, minWidth: 300 }} placeholder="What happened" value={f.description} onChange={e => setF({ ...f, description: e.target.value })} />
        <input aria-label="Date discovered" type="date" style={inp} value={f.discoveredOn} onChange={e => setF({ ...f, discoveredOn: e.target.value })} />
        <input aria-label="Date it happened (if known)" type="date" style={inp} value={f.occurredOn} onChange={e => setF({ ...f, occurredOn: e.target.value })} />
        <select aria-label="Personal information involved" style={inp} value={f.personalInfo} onChange={e => setF({ ...f, personalInfo: e.target.value })}>{Object.entries(PERSONAL_INFO).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
        <button style={btn} disabled={!!problem || create.isPending} onClick={() => create.mutate()}>Record incident</button>
      </div>
      {problem && f.description.trim() && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "4px 0 0" }}>{problem}</p>}
    </section>
  )
}
