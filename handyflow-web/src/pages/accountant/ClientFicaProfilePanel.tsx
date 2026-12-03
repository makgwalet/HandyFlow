// src/pages/accountant/ClientFicaProfilePanel.tsx
// Structured FICA risk profile: business type, country, purpose, source of funds, and a PEP check for each linked person.
// Sensitive, so it only appears for people with the FICA profile permission. It records facts and flags; it never sets the rating.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { PEP_LABEL, METHOD_LABEL, OVERALL_TEXT, OVERALL_COLOUR, personDraftProblem, normaliseCountry, accountableText } from "./ficaProfile.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)", width: "100%", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "5px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12, marginRight: 6 }
const lbl: React.CSSProperties = { fontSize: 11, color: "var(--hf-text-muted)", display: "block", marginBottom: 2 }
const today = () => new Date().toISOString().slice(0, 10)

export default function ClientFicaProfilePanel({ clientId }: { clientId: string }) {
  const canRead = usePermission("ACCOUNTANT_FICA_PROFILE_READ")
  const canWrite = usePermission("ACCOUNTANT_FICA_PROFILE_WRITE")
  const qc = useQueryClient()
  const base = `/api/v1/accountant/clients/${clientId}/fica-profile`
  const [form, setForm] = useState<any>(null)
  const [editing, setEditing] = useState<string | null>(null)
  const [pep, setPep] = useState({ status: "", method: "", checkedOn: today(), note: "" })
  const [error, setError] = useState("")
  const { data: v } = useQuery<any>({ queryKey: ["acc-fica-profile", clientId], enabled: canRead, queryFn: async () => unwrap(await apiClient.get(base)) })
  const done = () => { setError(""); setForm(null); setEditing(null); qc.invalidateQueries({ queryKey: ["acc-fica-profile", clientId] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const save = useMutation({ mutationFn: (b: any) => apiClient.put(base, b), onSuccess: done, onError: fail })
  const check = useMutation({ mutationFn: (a: { id: string; b: any }) => apiClient.put(`${base}/people/${a.id}`, a.b), onSuccess: done, onError: fail })
  const { data: suggestion } = useQuery<any>({ queryKey: ["acc-risk-one", clientId], enabled: canRead, queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/risk-assessment`)) })
  const { data: recorded = [] } = useQuery<any[]>({ queryKey: ["acc-risk-history", clientId], enabled: canRead, queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/risk-assessment/history`)) ?? [] })
  const record = useMutation({ mutationFn: () => apiClient.post(`/api/v1/accountant/clients/${clientId}/risk-assessment/record`), onSuccess: () => { done(); qc.invalidateQueries({ queryKey: ["acc-risk-history", clientId] }) }, onError: fail })
  const review = useMutation({ mutationFn: () => apiClient.post(`${base}/review`, {}), onSuccess: done, onError: fail })
  if (!canRead || !v) return null
  const p = v.profile
  const f = form ?? { businessType: p.businessType ?? "", country: p.country ?? "", relationshipPurpose: p.relationshipPurpose ?? "", sourceOfFunds: p.sourceOfFunds ?? "", ownersConfirmed: p.ownersConfirmed, screeningNote: p.screeningNote ?? "" }
  const set = (k: string, val: any) => setForm({ ...f, [k]: val })
  const submitProfile = () => {
    const c = f.country.trim() ? normaliseCountry(f.country) : ""
    if (f.country.trim() && !c) { setError("Country must be a two-letter code, for example ZA."); return }
    save.mutate({ ...f, country: c || null, nextReviewDue: null })
  }
  const problem = editing ? personDraftProblem(pep.status, pep.method, pep.checkedOn, pep.note, today()) : ""
  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline" }}>
        <h4 style={{ margin: 0 }}>FICA risk profile</h4>
        <span style={{ fontSize: 12, fontWeight: 600, color: OVERALL_COLOUR[v.overall] }}>{OVERALL_TEXT[v.overall]}</span>
      </div>
      <p style={{ fontSize: 11, color: "var(--hf-text-muted)", margin: "4px 0 10px" }}>
        Sensitive. This records facts and flags what needs a person's judgement. It does not change the client's risk rating. {accountableText(v.accountableInstitution)}.
      </p>
      {v.flags.length > 0 && (
        <ul style={{ margin: "0 0 10px", paddingLeft: 18, fontSize: 12 }}>
          {v.flags.map((x: any, i: number) => <li key={i} style={{ color: x.level === "HIGH" ? "var(--hf-danger-text)" : undefined }}>{x.text}</li>)}
        </ul>
      )}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(220px, 1fr))", gap: 10 }}>
        <div><label style={lbl}>Business type</label><input style={inp} disabled={!canWrite} value={f.businessType} onChange={e => set("businessType", e.target.value)} /></div>
        <div><label style={lbl}>Country (two letters)</label><input style={inp} disabled={!canWrite} maxLength={2} value={f.country} onChange={e => set("country", e.target.value)} /></div>
        <div><label style={lbl}>Purpose of the relationship</label><input style={inp} disabled={!canWrite} value={f.relationshipPurpose} onChange={e => set("relationshipPurpose", e.target.value)} /></div>
        <div><label style={lbl}>Source of funds</label><input style={inp} disabled={!canWrite} value={f.sourceOfFunds} onChange={e => set("sourceOfFunds", e.target.value)} /></div>
        <div style={{ gridColumn: "1 / -1" }}><label style={lbl}>Screening note</label><input style={inp} disabled={!canWrite} value={f.screeningNote} onChange={e => set("screeningNote", e.target.value)} /></div>
      </div>
      <label style={{ fontSize: 12, display: "block", margin: "8px 0" }}>
        <input type="checkbox" disabled={!canWrite} checked={f.ownersConfirmed} onChange={e => set("ownersConfirmed", e.target.checked)} /> Beneficial owners confirmed
      </label>
      {canWrite && <div><button style={btn} disabled={!form || save.isPending} onClick={submitProfile}>Save profile</button>
        <button style={btn} disabled={review.isPending} onClick={() => review.mutate()}>Mark reviewed today</button>
        <span style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{p.nextReviewDue ? `Next review ${p.nextReviewDue}` : "No review date set"}</span></div>}
      {error && <div style={{ color: "var(--hf-danger-text)", fontSize: 12, marginTop: 6 }}>{error}</div>}

      {suggestion && (
        <div style={{ borderTop: "1px solid var(--hf-border)", marginTop: 12, paddingTop: 8, fontSize: 12 }}>
          <strong>Suggested rating: {suggestion.suggestedRating}</strong> ({suggestion.score} points; current rating {suggestion.currentRating}). {suggestion.rulesApproved ? `Using approved risk rules, version ${suggestion.ruleVersion}.` : "Using the built-in default weights, which have not been approved."}
          {canWrite && <button style={{ ...btn, marginLeft: 8 }} disabled={record.isPending} onClick={() => record.mutate()}>Record this assessment</button>}
          {recorded.length > 0 && (
            <details style={{ marginTop: 4 }}><summary>Recorded assessments ({recorded.length})</summary>
              {recorded.map((r: any) => (
                <div key={r.id} style={{ padding: "3px 0" }}>
                  {String(r.recordedAt).slice(0, 10)} · {r.suggested} ({r.score} points) · {r.rulesApproved ? `rules v${r.ruleVersion}` : "default weights, not approved"}
                  {r.outOfDate ? " · the rules have changed since" : ""}
                </div>
              ))}
            </details>
          )}
        </div>
      )}

      <h5 style={{ margin: "14px 0 6px" }}>Linked people</h5>
      {v.people.length === 0 ? <p style={{ fontSize: 12 }}>No owners, directors or trustees are linked to this client yet.</p> : v.people.map((x: any) => (
        <div key={x.linkId} style={{ borderTop: "1px solid var(--hf-border)", padding: "6px 0", fontSize: 12 }}>
          <div style={{ display: "flex", justifyContent: "space-between" }}>
            <span><strong>{x.name}</strong> ({x.kind.toLowerCase()}{x.percent ? `, ${x.percent}%` : ""})</span>
            <span>{PEP_LABEL[x.pepStatus]}{x.method ? ` · ${METHOD_LABEL[x.method]}` : ""}{x.checkedOn ? ` · ${x.checkedOn}` : ""}</span>
          </div>
          {x.note && <div style={{ color: "var(--hf-text-muted)" }}>{x.note}</div>}
          {canWrite && editing !== x.linkId && <button style={{ ...btn, marginTop: 4 }} onClick={() => { setEditing(x.linkId); setPep({ status: x.pepStatus, method: x.method ?? "", checkedOn: x.checkedOn ?? today(), note: x.note ?? "" }) }}>Record check</button>}
          {editing === x.linkId && (
            <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(180px, 1fr))", gap: 8, marginTop: 6 }}>
              <select style={inp} value={pep.status} onChange={e => setPep({ ...pep, status: e.target.value })}>{Object.entries(PEP_LABEL).map(([k, t]) => <option key={k} value={k}>{t}</option>)}</select>
              <select style={inp} value={pep.method} onChange={e => setPep({ ...pep, method: e.target.value })}><option value="">How checked</option>{Object.entries(METHOD_LABEL).map(([k, t]) => <option key={k} value={k}>{t}</option>)}</select>
              <input style={inp} type="date" value={pep.checkedOn} onChange={e => setPep({ ...pep, checkedOn: e.target.value })} />
              <input style={inp} placeholder="Note (position held, relationship)" value={pep.note} onChange={e => setPep({ ...pep, note: e.target.value })} />
              <div>{problem && <div style={{ color: "var(--hf-danger-text)", marginBottom: 4 }}>{problem}</div>}
                <button style={btn} disabled={!!problem || check.isPending} onClick={() => check.mutate({ id: x.linkId, b: { pepStatus: pep.status, checkMethod: pep.method || null, checkedOn: pep.status === "UNKNOWN" ? null : pep.checkedOn, note: pep.note } })}>Save check</button>
                <button style={btn} onClick={() => setEditing(null)}>Cancel</button></div>
            </div>
          )}
        </div>
      ))}
      {v.history.length > 0 && (
        <details style={{ marginTop: 10, fontSize: 12 }}><summary>History ({v.history.length})</summary>
          {v.history.map((h: any, i: number) => <div key={i} style={{ padding: "2px 0" }}>{h.at.slice(0, 10)} · {h.detail}</div>)}
        </details>
      )}
    </div>
  )
}
