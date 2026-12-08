// src/pages/accountant/ClientFicaProfilePanel.tsx
// Structured FICA risk profile: business type, country, purpose, source of funds, and a PEP check for each linked person.
// Sensitive, so it only appears for people with the FICA profile permission. It records facts and flags; it never sets the rating.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { AlertTriangle, CheckCircle2, CircleDashed, Eye } from "lucide-react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import Chip, { type ChipTone } from "../../components/ui/Chip"
import { PEP_LABEL, METHOD_LABEL, OVERALL_TEXT, personDraftProblem, normaliseCountry, accountableText } from "./ficaProfile.logic"
import { inp, btn, btnPrimary, muted, Field, Notice, Actions } from "./ui"
import { todayIso } from "./localDate"

const unwrap = (r: any) => r.data?.data ?? r.data
const today = () => todayIso()
const OVERALL: Record<string, { tone: ChipTone; icon: React.JSX.Element }> = {
  OK: { tone: "ok", icon: <CheckCircle2 size={12} aria-hidden /> },
  INCOMPLETE: { tone: "neutral", icon: <CircleDashed size={12} aria-hidden /> },
  REVIEW: { tone: "warn", icon: <Eye size={12} aria-hidden /> },
  HIGH: { tone: "bad", icon: <AlertTriangle size={12} aria-hidden /> },
}
const PEP_TONE: Record<string, ChipTone> = { NOT_PEP: "ok", UNKNOWN: "neutral", DOMESTIC_PEP: "warn", FAMILY_OR_ASSOCIATE: "warn", FOREIGN_PEP: "bad" }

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
  const { data: suggestion } = useQuery<any>({ queryKey: ["acc-risk-one", clientId], enabled: canRead, retry: false, queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/risk-assessment`)) })
  const { data: recorded = [] } = useQuery<any[]>({ queryKey: ["acc-risk-history", clientId], enabled: canRead, retry: false, queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/risk-assessment/history`)) ?? [] })
  const done = () => { setError(""); setForm(null); setEditing(null); qc.invalidateQueries({ queryKey: ["acc-fica-profile", clientId] }); qc.invalidateQueries({ queryKey: ["acc-risk-one", clientId] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const save = useMutation({ mutationFn: (b: any) => apiClient.put(base, b), onSuccess: done, onError: fail })
  const check = useMutation({ mutationFn: (a: { id: string; b: any }) => apiClient.put(`${base}/people/${a.id}`, a.b), onSuccess: done, onError: fail })
  const review = useMutation({ mutationFn: () => apiClient.post(`${base}/review`, {}), onSuccess: done, onError: fail })
  const record = useMutation({ mutationFn: () => apiClient.post(`/api/v1/accountant/clients/${clientId}/risk-assessment/record`), onSuccess: () => { done(); qc.invalidateQueries({ queryKey: ["acc-risk-history", clientId] }) }, onError: fail })
  if (!canRead || !v) return null
  const p = v.profile
  const f = form ?? { businessType: p.businessType ?? "", country: p.country ?? "", relationshipPurpose: p.relationshipPurpose ?? "", sourceOfFunds: p.sourceOfFunds ?? "", ownersConfirmed: p.ownersConfirmed, screeningNote: p.screeningNote ?? "" }
  const set = (k: string, val: any) => setForm({ ...f, [k]: val })
  const countryBad = f.country.trim() !== "" && !normaliseCountry(f.country)
  const submitProfile = () => {
    if (countryBad) { setError("Country must be a two-letter code, for example ZA."); return }
    save.mutate({ ...f, country: f.country.trim() ? normaliseCountry(f.country) : null, nextReviewDue: null })
  }
  const problem = editing ? personDraftProblem(pep.status, pep.method, pep.checkedOn, pep.note, today()) : ""
  const o = OVERALL[v.overall] ?? OVERALL.INCOMPLETE
  return (
    <section aria-labelledby={`fica-${clientId}`} style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
        <h4 className="hf-acc-h" id={`fica-${clientId}`} style={{ margin: 0, fontSize: 14 }}>FICA risk profile</h4>
        <Chip tone={o.tone} icon={o.icon}>{OVERALL_TEXT[v.overall]}</Chip>
      </div>
      <p style={{ ...muted, margin: "6px 0 10px" }}>
        Sensitive. This records facts and flags what needs a person's judgement. It does not change the client's risk rating. {accountableText(v.accountableInstitution)}.
      </p>
      {v.flags.length > 0 && (
        <ul className="hf-acc-list" style={{ margin: "0 0 12px", paddingLeft: 18, fontSize: 12.5 }}>
          {v.flags.map((x: any, i: number) => <li key={i} style={{ color: x.level === "HIGH" ? "var(--hf-danger-text)" : undefined, fontWeight: x.level === "HIGH" ? 600 : undefined }}>{x.text}</li>)}
        </ul>
      )}

      <div className="hf-acc-grid">
        <Field label="Business type"><input style={inp} disabled={!canWrite} value={f.businessType} onChange={e => set("businessType", e.target.value)} /></Field>
        <Field label="Country" hint="Two-letter code, for example ZA"><input style={inp} disabled={!canWrite} maxLength={2} aria-invalid={countryBad} value={f.country} onChange={e => set("country", e.target.value)} /></Field>
        <Field label="Purpose of the relationship"><input style={inp} disabled={!canWrite} value={f.relationshipPurpose} onChange={e => set("relationshipPurpose", e.target.value)} /></Field>
        <Field label="Source of funds"><input style={inp} disabled={!canWrite} value={f.sourceOfFunds} onChange={e => set("sourceOfFunds", e.target.value)} /></Field>
        <Field label="Screening note" span><input style={inp} disabled={!canWrite} value={f.screeningNote} onChange={e => set("screeningNote", e.target.value)} /></Field>
      </div>
      <label style={{ fontSize: 13, display: "flex", alignItems: "center", gap: 8, margin: "10px 0 0" }}>
        <input type="checkbox" disabled={!canWrite} checked={f.ownersConfirmed} onChange={e => set("ownersConfirmed", e.target.checked)} /> Beneficial owners confirmed
      </label>
      {canWrite && (
        <Actions>
          <button style={btnPrimary} disabled={!form || save.isPending} onClick={submitProfile}>Save profile</button>
          <button style={btn} disabled={review.isPending} onClick={() => review.mutate()}>Mark reviewed today</button>
          <span style={muted}>{p.nextReviewDue ? `Next review ${p.nextReviewDue}` : "No review date set"}</span>
        </Actions>
      )}
      {error && <Notice tone="bad">{error}</Notice>}

      {suggestion && (
        <div style={{ borderTop: "1px solid var(--hf-border)", marginTop: 14, paddingTop: 10, fontSize: 13 }}>
          <div><strong>Suggested rating: {suggestion.suggestedRating}</strong> <span style={muted}>({suggestion.score} points · current rating {suggestion.currentRating})</span></div>
          <div style={muted}>{suggestion.rulesApproved ? `Using approved risk rules, version ${suggestion.ruleVersion}.` : "Using the built-in default weights, which have not been approved."}</div>
          {canWrite && <Actions><button style={btn} disabled={record.isPending} onClick={() => record.mutate()}>Record this assessment</button></Actions>}
          {recorded.length > 0 && (
            <details style={{ marginTop: 6, fontSize: 12 }}><summary>Recorded assessments ({recorded.length})</summary>
              {recorded.map((r: any) => (
                <div key={r.id} style={{ padding: "3px 0" }}>
                  {String(r.recordedAt).slice(0, 10)} · {r.suggested} ({r.score} points) · {r.rulesApproved ? `rules v${r.ruleVersion}` : "default weights, not approved"}
                  {r.outOfDate ? <span style={{ color: "var(--hf-warning-text)" }}> · the rules have changed since</span> : ""}
                </div>
              ))}
            </details>
          )}
        </div>
      )}

      <h5 className="hf-acc-h" style={{ margin: "16px 0 6px", fontSize: 13 }}>Linked people</h5>
      {v.people.length === 0 ? <p style={{ ...muted, margin: 0 }}>No owners, directors or trustees are linked to this client yet. Add them under Ownership and directors.</p> : v.people.map((x: any) => (
        <div key={x.linkId} style={{ borderTop: "1px solid var(--hf-border)", padding: "8px 0", fontSize: 13 }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
            <span><strong>{x.name}</strong> <span style={muted}>{x.kind.toLowerCase()}{x.percent ? ` · ${x.percent}%` : ""}</span></span>
            <span style={{ display: "flex", alignItems: "center", gap: 8 }}>
              <Chip tone={PEP_TONE[x.pepStatus] ?? "neutral"}>{PEP_LABEL[x.pepStatus]}</Chip>
              {x.checkedOn && <span style={muted}>{METHOD_LABEL[x.method] ?? ""} · {x.checkedOn}</span>}
            </span>
          </div>
          {x.note && <div style={{ ...muted, marginTop: 2 }}>{x.note}</div>}
          {canWrite && editing !== x.linkId && <Actions><button style={btn} onClick={() => { setEditing(x.linkId); setError(""); setPep({ status: x.pepStatus, method: x.method ?? "", checkedOn: x.checkedOn ?? today(), note: x.note ?? "" }) }}>Record check</button></Actions>}
          {editing === x.linkId && (
            <>
              <div className="hf-acc-grid" style={{ marginTop: 8 }}>
                <Field label="PEP status"><select style={inp} value={pep.status} onChange={e => setPep({ ...pep, status: e.target.value })}>{Object.entries(PEP_LABEL).map(([k, t]) => <option key={k} value={k}>{t}</option>)}</select></Field>
                <Field label="How it was checked"><select style={inp} value={pep.method} disabled={pep.status === "UNKNOWN"} onChange={e => setPep({ ...pep, method: e.target.value })}><option value="">Choose…</option>{Object.entries(METHOD_LABEL).map(([k, t]) => <option key={k} value={k}>{t}</option>)}</select></Field>
                <Field label="Date checked"><input style={inp} type="date" max={today()} disabled={pep.status === "UNKNOWN"} value={pep.checkedOn} onChange={e => setPep({ ...pep, checkedOn: e.target.value })} /></Field>
                <Field label="Note" hint="Position held or relationship, needed for a PEP"><input style={inp} value={pep.note} onChange={e => setPep({ ...pep, note: e.target.value })} /></Field>
              </div>
              {problem && <Notice tone="bad">{problem}</Notice>}
              <Actions>
                <button style={btnPrimary} disabled={!!problem || check.isPending} onClick={() => check.mutate({ id: x.linkId, b: { pepStatus: pep.status, checkMethod: pep.method || null, checkedOn: pep.status === "UNKNOWN" ? null : pep.checkedOn, note: pep.note } })}>Save check</button>
                <button style={btn} onClick={() => setEditing(null)}>Cancel</button>
              </Actions>
            </>
          )}
        </div>
      ))}
      {v.history.length > 0 && (
        <details style={{ marginTop: 10, fontSize: 12 }}><summary>History ({v.history.length})</summary>
          {v.history.map((h: any, i: number) => <div key={i} style={{ padding: "2px 0" }}>{h.at.slice(0, 10)} · {h.detail}</div>)}
        </details>
      )}
    </section>
  )
}
