// src/pages/accountant/RiskRulesTab.tsx
// Versions of the client-risk rules and who approved them. A new version is proposed, submitted, then approved by a
// different person once a compliance officer is named. Until one is approved the suggestions use the built-in defaults.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { FACTOR_LABEL, STATE_TEXT, STATUS_TEXT, RuleDraft, draftProblem, changes } from "./riskRules.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", width: "100%", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "5px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12, marginRight: 6 }
const today = () => new Date().toISOString().slice(0, 10)

export default function RiskRulesTab() {
  const qc = useQueryClient()
  const canManage = usePermission("ACCOUNTANT_RISK_RULES_MANAGE")
  const canApprove = usePermission("ACCOUNTANT_RISK_RULES_APPROVE")
  const [draft, setDraft] = useState<RuleDraft | null>(null)
  const [officer, setOfficer] = useState<{ name: string; ref: string } | null>(null)
  const [rejecting, setRejecting] = useState<{ id: string; reason: string } | null>(null)
  const [error, setError] = useState("")
  const { data, isLoading, isError } = useQuery<any>({ queryKey: ["acc-risk-rules"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/risk-rules")) })
  const done = () => { setError(""); setDraft(null); setOfficer(null); setRejecting(null); qc.invalidateQueries({ queryKey: ["acc-risk-rules"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const base = "/api/v1/accountant/risk-rules"
  const propose = useMutation({ mutationFn: (d: RuleDraft) => apiClient.post(base, { effectiveFrom: d.effectiveFrom, summary: d.summary, points: d.points, mediumFrom: d.mediumFrom, highFrom: d.highFrom, highRiskCountries: d.countries }), onSuccess: done, onError: fail })
  const submit = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/submit`), onSuccess: done, onError: fail })
  const approve = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/approve`, { approvedOn: today() }), onSuccess: done, onError: fail })
  const reject = useMutation({ mutationFn: (a: { id: string; reason: string }) => apiClient.post(`${base}/${a.id}/reject`, { reason: a.reason }), onSuccess: done, onError: fail })
  const name = useMutation({ mutationFn: (o: { name: string; ref: string }) => apiClient.put(`${base}/officer`, { name: o.name, appointmentRef: o.ref || null }), onSuccess: done, onError: fail })
  if (isError) return <div style={card}>Risk rules could not be loaded. You need permission to see FICA risk profiles.</div>
  if (isLoading || !data) return <div style={card}>Loading risk rules…</div>
  const keys: string[] = data.factorKeys
  const inForce = data.sets.find((s: any) => s.inForce)
  const base0 = inForce?.points ?? data.defaultPoints
  const problem = draft ? draftProblem(draft, keys) : ""
  const startDraft = () => setDraft({ effectiveFrom: today(), summary: "", points: { ...base0 }, mediumFrom: inForce?.mediumFrom ?? data.defaultMediumFrom, highFrom: inForce?.highFrom ?? data.defaultHighFrom, countries: (inForce?.highRiskCountries ?? []).join(",") })
  return (
    <div>
      <div style={card}>
        <h3 style={{ margin: "0 0 4px" }}>Client risk rules</h3>
        <p style={{ margin: "0 0 8px", fontSize: 13 }}>{STATE_TEXT[data.state]}.</p>
        <p style={{ margin: 0, fontSize: 12, color: "var(--hf-text-muted)" }}>
          These rules only change the suggested rating. Staff still set the rating. Recorded assessments keep the rule version they used and are never rewritten.
        </p>
      </div>
      <div style={card}>
        <h4 style={{ margin: "0 0 6px" }}>Compliance officer</h4>
        {data.canApprove ? <p style={{ fontSize: 13, margin: 0 }}>{data.officer.name}{data.officer.appointmentRef ? ` (${data.officer.appointmentRef})` : ""}</p>
          : <p style={{ fontSize: 13, margin: 0, color: "var(--hf-warning-text)" }}>No compliance officer is named. Risk rules cannot be approved until one is.</p>}
        {canManage && !officer && <button style={{ ...btn, marginTop: 8 }} onClick={() => setOfficer({ name: data.officer?.name ?? "", ref: data.officer?.appointmentRef ?? "" })}>{data.canApprove ? "Change" : "Name the compliance officer"}</button>}
        {officer && (
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr auto", gap: 8, marginTop: 8 }}>
            <input style={inp} placeholder="Full name" value={officer.name} onChange={e => setOfficer({ ...officer, name: e.target.value })} />
            <input style={inp} placeholder="Appointment reference (optional)" value={officer.ref} onChange={e => setOfficer({ ...officer, ref: e.target.value })} />
            <div><button style={btn} disabled={!officer.name.trim() || name.isPending} onClick={() => name.mutate(officer)}>Save</button><button style={btn} onClick={() => setOfficer(null)}>Cancel</button></div>
          </div>
        )}
      </div>
      {error && <div style={{ ...card, color: "var(--hf-danger-text)" }}>{error}</div>}
      {canManage && !draft && <button style={{ ...btn, marginBottom: 14 }} onClick={startDraft}>Propose a new version</button>}
      {draft && (
        <div style={card}>
          <h4 style={{ margin: "0 0 8px" }}>New version (starts from {inForce ? `version ${inForce.version}` : "the built-in defaults"})</h4>
          <div style={{ display: "grid", gridTemplateColumns: "180px 1fr", gap: 8, marginBottom: 10 }}>
            <input style={inp} type="date" value={draft.effectiveFrom} onChange={e => setDraft({ ...draft, effectiveFrom: e.target.value })} />
            <input style={inp} placeholder="What changed, and why" value={draft.summary} onChange={e => setDraft({ ...draft, summary: e.target.value })} />
          </div>
          <table style={{ width: "100%", fontSize: 13, borderCollapse: "collapse" }}><tbody>
            {keys.map(k => (
              <tr key={k}><td style={{ padding: "3px 0" }}>{FACTOR_LABEL[k] ?? k}</td>
                <td style={{ width: 90 }}><input style={inp} type="number" min={0} max={10} value={draft.points[k]} onChange={e => setDraft({ ...draft, points: { ...draft.points, [k]: e.target.value === "" ? NaN : Number(e.target.value) } })} /></td></tr>
            ))}
            <tr><td style={{ padding: "6px 0" }}>Medium starts at (points)</td><td><input style={inp} type="number" value={draft.mediumFrom} onChange={e => setDraft({ ...draft, mediumFrom: Number(e.target.value) })} /></td></tr>
            <tr><td>High starts at (points)</td><td><input style={inp} type="number" value={draft.highFrom} onChange={e => setDraft({ ...draft, highFrom: Number(e.target.value) })} /></td></tr>
          </tbody></table>
          <label style={{ fontSize: 12, display: "block", margin: "10px 0 2px" }}>High-risk countries (two-letter codes, comma separated). The practice's compliance officer decides this list.</label>
          <input style={inp} value={draft.countries} onChange={e => setDraft({ ...draft, countries: e.target.value })} />
          {problem && <div style={{ color: "var(--hf-danger-text)", fontSize: 12, marginTop: 8 }}>{problem}</div>}
          <div style={{ marginTop: 10 }}><button style={btn} disabled={!!problem || propose.isPending} onClick={() => propose.mutate(draft)}>Save draft</button><button style={btn} onClick={() => setDraft(null)}>Cancel</button></div>
        </div>
      )}
      {data.sets.map((s: any, i: number) => {
        const prev = data.sets[i + 1]
        const diff = changes(prev?.points ?? data.defaultPoints, s.points, keys)
        return (
          <div key={s.id} style={card}>
            <div style={{ display: "flex", justifyContent: "space-between" }}>
              <strong>Version {s.version}{s.inForce ? " · in force" : ""}</strong><span style={{ fontSize: 12 }}>{STATUS_TEXT[s.status]} · from {s.effectiveFrom}</span>
            </div>
            <p style={{ fontSize: 13, margin: "6px 0" }}>{s.summary}</p>
            <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Medium from {s.mediumFrom}, High from {s.highFrom}{s.highRiskCountries.length ? ` · countries: ${s.highRiskCountries.join(", ")}` : ""}</div>
            {diff.length > 0 && <ul style={{ fontSize: 12, margin: "6px 0", paddingLeft: 18 }}>{diff.map((d: string) => <li key={d}>{d}</li>)}</ul>}
            {s.status === "APPROVED" && <div style={{ fontSize: 12 }}>Approved {s.approvedOn} under compliance officer {s.officerName}.</div>}
            {s.status === "REJECTED" && <div style={{ fontSize: 12 }}>Rejected: {s.rejectReason}</div>}
            {s.status === "DRAFT" && canManage && <button style={{ ...btn, marginTop: 6 }} disabled={submit.isPending} onClick={() => submit.mutate(s.id)}>Submit for approval</button>}
            {s.status === "SUBMITTED" && canApprove && rejecting?.id !== s.id && <div style={{ marginTop: 6 }}>
              <button style={btn} disabled={approve.isPending} onClick={() => approve.mutate(s.id)}>Approve</button>
              <button style={btn} onClick={() => setRejecting({ id: s.id, reason: "" })}>Reject</button></div>}
            {rejecting?.id === s.id && <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
              <input style={inp} placeholder="Reason" value={rejecting.reason} onChange={e => setRejecting({ id: s.id, reason: e.target.value })} />
              <button style={btn} disabled={!rejecting.reason.trim() || reject.isPending} onClick={() => reject.mutate(rejecting)}>Reject</button></div>}
            <details style={{ fontSize: 12, marginTop: 6 }}><summary>History ({s.history.length})</summary>
              {s.history.map((h: any, j: number) => <div key={j}>{String(h.actedAt).slice(0, 10)} · {h.action}{h.note ? ` · ${h.note}` : ""}</div>)}</details>
          </div>
        )
      })}
    </div>
  )
}
