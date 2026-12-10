// The firm's quality management register: its own risks, the responses to them, monitoring checks and deficiencies. Area names are labels only.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { QM_AREAS, QM_DEF_STATUS, qmCheckProblem } from "./auditPractice.logic"
import { TransparencySection } from "./TransparencyReport"

const BASE = "/api/v1/audit-practice/quality"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const today = () => new Date().toISOString().slice(0, 10)

interface Check { checkedOn: string; result: string; note: string | null }
interface Resp { id: string; ref: string; description: string; ownerName: string | null; status: string; lastCheck: Check | null }
interface Risk { id: string; ref: string; area: string; description: string; status: string; responses: Resp[] }
interface Def { id: string; ref: string; riskRef: string | null; responseRef: string | null; description: string; status: string; plan: string | null; closingNote: string | null; closedOn: string | null }
interface Overview { risks: Risk[]; deficiencies: Def[]; recent: { entity: string; action: string; note: string | null; at: string }[] }
type Act = { kind: "retire-risk" | "retire-response" | "check" | "remediate" | "close"; id: string; text: string; result: string; date: string }

export default function QualityTab() {
  const qc = useQueryClient()
  const manage = usePermission("AUDITPRACTICE_MANAGE") || usePermission("AUDITPRACTICE_ADMIN")
  const [error, setError] = useState<string | null>(null)
  const [risk, setRisk] = useState({ area: "GOVERNANCE_AND_LEADERSHIP", description: "" })
  const [resp, setResp] = useState<{ riskId: string; description: string; owner: string } | null>(null)
  const [def, setDef] = useState("")
  const [a, setA] = useState<Act | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-qm"], queryFn: async () => unwrap(await apiClient.get(BASE)) })
  const done = () => { setError(null); setA(null); setResp(null); setRisk({ ...risk, description: "" }); setDef(""); qc.invalidateQueries({ queryKey: ["ap-qm"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const post = useMutation({ mutationFn: (v: { path: string; body: any }) => apiClient.post(`${BASE}/${v.path}`, v.body), onSuccess: done, onError: fail })
  const o = q.data
  const act = () => {
    if (!a) return
    const text = a.text.trim()
    if (a.kind === "retire-risk") post.mutate({ path: `risks/${a.id}/retire`, body: { reason: text } })
    else if (a.kind === "retire-response") post.mutate({ path: `responses/${a.id}/retire`, body: { reason: text } })
    else if (a.kind === "check") post.mutate({ path: `responses/${a.id}/checks`, body: { checkedOn: a.date, result: a.result, note: text || null } })
    else if (a.kind === "remediate") post.mutate({ path: `deficiencies/${a.id}/remediate`, body: { text } })
    else post.mutate({ path: `deficiencies/${a.id}/close`, body: { text } })
  }
  const actProblem = a ? (a.kind === "check" ? qmCheckProblem(a.result, a.text, a.date) : a.text.trim() ? null : "Write a note.") : null
  const entry = (label: string, ph: string) => a && (
    <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
      {a.kind === "check" && <>
        <input aria-label="Date of the check" type="date" style={inp} value={a.date} onChange={e => setA({ ...a, date: e.target.value })} />
        <select aria-label="Result" style={inp} value={a.result} onChange={e => setA({ ...a, result: e.target.value })}><option value="NO_ISSUES">No issues noted</option><option value="ISSUES_NOTED">Issues noted</option></select></>}
      <input aria-label={label} style={{ ...inp, minWidth: 320 }} placeholder={ph} value={a.text} onChange={e => setA({ ...a, text: e.target.value })} />
      <button style={btn} disabled={!!actProblem || post.isPending} onClick={act}>Save</button>
      <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
    </div>)
  return (
    <div style={{ maxWidth: 960 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Quality management</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>The firm's own register of quality risks, the responses to them, monitoring checks and deficiencies. Nothing is supplied: you write it. Area names are labels only; this does not say the firm meets any standard.</p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the register. Please try again.</p>}
      {o && o.risks.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No quality risks recorded yet.</p>}
      {o?.risks.map(r => (
        <div key={r.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.ref}</strong> · {QM_AREAS[r.area]}{r.status === "RETIRED" ? " · retired" : ""}
          <div>{r.description}</div>
          {r.responses.map(s => (
            <div key={s.id} style={{ marginLeft: 18, marginTop: 4 }}>
              <strong>{s.ref}</strong>{s.status === "RETIRED" ? " (retired)" : ""} · {s.description}{s.ownerName ? ` · owner ${s.ownerName}` : ""}
              <div style={{ color: "var(--hf-text-secondary)" }}>{s.lastCheck ? `Last check ${s.lastCheck.checkedOn}: ${s.lastCheck.result === "NO_ISSUES" ? "no issues noted" : `issues noted, ${s.lastCheck.note}`}` : "Not checked yet"}</div>
              {manage && s.status === "ACTIVE" && <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
                <button style={btn} onClick={() => setA({ kind: "check", id: s.id, text: "", result: "NO_ISSUES", date: today() })}>Record check on {s.ref}</button>
                <button style={btn} onClick={() => setA({ kind: "retire-response", id: s.id, text: "", result: "", date: "" })}>Retire {s.ref}</button></div>}
              {a && a.id === s.id && entry(a.kind === "check" ? "Check note" : "Reason for retiring", a.kind === "check" ? "Note (needed if issues were noted)" : "Why it is retired")}
            </div>
          ))}
          {manage && r.status === "ACTIVE" && <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
            <button style={btn} onClick={() => setResp({ riskId: r.id, description: "", owner: "" })}>Add response to {r.ref}</button>
            <button style={btn} onClick={() => setA({ kind: "retire-risk", id: r.id, text: "", result: "", date: "" })}>Retire {r.ref}</button></div>}
          {a && a.id === r.id && entry("Reason for retiring", "Why it is retired")}
          {resp?.riskId === r.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4 }}>
              <input aria-label="Response" style={{ ...inp, minWidth: 320 }} placeholder="What the firm does about it" value={resp.description} onChange={e => setResp({ ...resp, description: e.target.value })} />
              <input aria-label="Owner" style={inp} placeholder="Owner (optional)" value={resp.owner} onChange={e => setResp({ ...resp, owner: e.target.value })} />
              <button style={btn} disabled={!resp.description.trim() || post.isPending} onClick={() => post.mutate({ path: `risks/${r.id}/responses`, body: { description: resp.description.trim(), ownerName: resp.owner.trim() || null } })}>Save response</button>
              <button style={btn} onClick={() => setResp(null)}>Cancel entry</button>
            </div>
          )}
        </div>
      ))}
      {manage && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <select aria-label="Area" style={inp} value={risk.area} onChange={e => setRisk({ ...risk, area: e.target.value })}>{Object.entries(QM_AREAS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Quality risk" style={{ ...inp, minWidth: 340 }} placeholder="A risk to quality the firm has identified" value={risk.description} onChange={e => setRisk({ ...risk, description: e.target.value })} />
          <button style={btn} disabled={!risk.description.trim() || post.isPending} onClick={() => post.mutate({ path: "risks", body: { area: risk.area, description: risk.description.trim() } })}>Add risk</button>
        </div>
      )}

      <h3 style={h3}>Deficiencies</h3>
      {o && o.deficiencies.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No deficiencies recorded.</p>}
      {o?.deficiencies.map(d => (
        <div key={d.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{d.ref}</strong> · {QM_DEF_STATUS[d.status]}{d.responseRef ? ` · ${d.responseRef}` : d.riskRef ? ` · ${d.riskRef}` : ""}
          <div>{d.description}</div>
          {d.plan && <div style={{ color: "var(--hf-text-secondary)" }}>Plan: {d.plan}</div>}
          {d.closingNote && <div style={{ color: "var(--hf-text-secondary)" }}>Closed {d.closedOn}: {d.closingNote}</div>}
          {manage && d.status === "OPEN" && <button style={{ ...btn, marginTop: 3 }} onClick={() => setA({ kind: "remediate", id: d.id, text: "", result: "", date: "" })}>Start remediation of {d.ref}</button>}
          {manage && d.status === "REMEDIATING" && <button style={{ ...btn, marginTop: 3 }} onClick={() => setA({ kind: "close", id: d.id, text: "", result: "", date: "" })}>Close {d.ref}</button>}
          {a && a.id === d.id && entry(a.kind === "remediate" ? "Remediation plan" : "Closing note", a.kind === "remediate" ? "The plan" : "What was done and how it was confirmed")}
        </div>
      ))}
      {manage && (
        <div style={{ marginTop: 10, display: "flex", gap: 6 }}>
          <input aria-label="Deficiency" style={{ ...inp, minWidth: 340 }} placeholder="A deficiency found" value={def} onChange={e => setDef(e.target.value)} />
          <button style={btn} disabled={!def.trim() || post.isPending} onClick={() => post.mutate({ path: "deficiencies", body: { riskId: null, responseId: null, description: def.trim() } })}>Add deficiency</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Nothing is deleted: retire a risk or response with a reason, and close a deficiency with a note. A deficiency is closed by someone other than the person who raised it. Every change is kept in a history.</p>
      <TransparencySection />
      {o && o.recent.length > 0 && (
        <details style={{ marginTop: 8, fontSize: 12, color: "var(--hf-text-secondary)" }}>
          <summary>Recent changes</summary>
          {o.recent.map((e, i) => <div key={i}>{e.at.slice(0, 10)} · {e.entity.toLowerCase()} · {e.action.toLowerCase()}{e.note ? ` · ${e.note}` : ""}</div>)}
        </details>
      )}
    </div>
  )
}
