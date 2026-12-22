// "Keeping leavers' details": how long after leaving a person's identity details are kept, and the manual step that anonymises one of them.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import {
  ANONYMISE_WARNING, canAnonymise, canSetRetention, retentionBody, retentionProblem, sameAsSaved, summary,
  type RetentionForm, type RetentionView,
} from "./retention.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }

export default function RetentionPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const canSet = canSetRetention(permissions)
  const canDo = canAnonymise(permissions)
  const q = useQuery<RetentionView>({
    queryKey: ["hr-retention"],
    queryFn: async () => unwrap<RetentionView>(await apiClient.get("/api/v1/hr/retention")),
  })
  const view = q.data && q.data.retention ? q.data : null
  const leavers = view && Array.isArray(view.leavers) ? view.leavers : []
  const [form, setForm] = useState<RetentionForm | null>(null)
  const [error, setError] = useState("")
  const [saved, setSaved] = useState(false)
  const [confirming, setConfirming] = useState<string | null>(null)
  const current: RetentionForm = form ?? { years: view?.retention.years == null ? "" : String(view.retention.years), reason: "" }

  const save = useMutation({
    mutationFn: async () => unwrap<RetentionView>(await apiClient.put("/api/v1/hr/retention", retentionBody(current))),
    onSuccess: () => { setError(""); setSaved(true); setForm(null); qc.invalidateQueries({ queryKey: ["hr-retention"] }) },
    onError: (e: any) => { setSaved(false); setError(e?.response?.data?.message ?? "The period could not be saved.") },
  })
  const anonymise = useMutation({
    mutationFn: async (id: string) => unwrap<RetentionView>(await apiClient.post(`/api/v1/hr/retention/employees/${id}/anonymise`)),
    onSuccess: () => { setError(""); setConfirming(null); qc.invalidateQueries({ queryKey: ["hr-retention"] }) },
    onError: (e: any) => { setConfirming(null); setError(e?.response?.data?.message ?? "This person could not be anonymised.") },
  })

  const problem = view ? retentionProblem(current) : null
  const same = view ? sameAsSaved(view.retention, current) : true
  return (
    <section style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18, marginBottom: 16 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 15 }}>Keeping leavers' details</h3>
      <p style={{ margin: "0 0 8px", fontSize: 12, color: "var(--hf-text-muted)" }}>
        How long your company keeps the identity details of people who have left. The right period is for your tax and labour advisers; it can never be less than 5 years.
      </p>
      {q.isError && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>The retention settings could not be loaded.</div>}
      {q.isLoading && <div style={{ fontSize: 13 }}>Loading…</div>}
      {view && (
        <>
          <div style={{ fontSize: 13, marginBottom: 10 }}>{summary(view.retention)}</div>
          {canSet && (
            <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
              <div>
                <label htmlFor="ret-years" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Years to keep (blank = off)</label>
                <input id="ret-years" inputMode="numeric" value={current.years} style={{ ...field, width: 90 }} onChange={e => { setSaved(false); setForm({ ...current, years: e.target.value }) }} />
              </div>
              <div style={{ flex: "1 1 220px" }}>
                <label htmlFor="ret-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason for the change</label>
                <input id="ret-why" value={current.reason} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(false); setForm({ ...current, reason: e.target.value }) }} />
              </div>
              <button type="button" disabled={!!problem || same || save.isPending} aria-label="Save retention period" onClick={() => save.mutate()}
                style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer",
                  background: problem || same ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
            </div>
          )}
          {canSet && !same && problem && current.reason.trim() !== "" && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</div>}
          {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>Saved.</div>}
          {!canSet && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 6 }}>Only someone with payroll configuration access can change the period.</div>}

          {view.retention.years != null && (
            <div style={{ marginTop: 14 }}>
              <div style={{ fontWeight: 700, fontSize: 13, marginBottom: 6 }}>People who have left</div>
              {leavers.length === 0 && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Nobody who has left is waiting.</div>}
              {leavers.map(l => (
                <div key={l.employeeId} style={{ display: "flex", gap: 10, alignItems: "center", padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
                  <div style={{ flex: 1 }}>
                    <strong>{l.name}</strong> <span style={{ color: "var(--hf-text-muted)" }}>({l.employeeNumber}) left {l.endDate}</span>
                    <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{l.due ? "The period has run out." : `Kept until ${l.eligibleFrom}.`}</div>
                  </div>
                  {l.due && canDo && confirming !== l.employeeId && (
                    <button type="button" aria-label={`Anonymise ${l.name}`} onClick={() => setConfirming(l.employeeId)}
                      style={{ padding: "6px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 12, cursor: "pointer" }}>Anonymise…</button>
                  )}
                  {confirming === l.employeeId && (
                    <div role="alertdialog" aria-label={`Confirm anonymising ${l.name}`} style={{ maxWidth: 340, fontSize: 12 }}>
                      <div style={{ marginBottom: 6 }}>{ANONYMISE_WARNING}</div>
                      <button type="button" disabled={anonymise.isPending} onClick={() => anonymise.mutate(l.employeeId)}
                        style={{ padding: "6px 12px", border: "none", borderRadius: 8, background: "var(--hf-danger-solid, #b42318)", color: "var(--hf-text-on-solid)", fontSize: 12, cursor: "pointer", marginRight: 6 }}>Anonymise now</button>
                      <button type="button" onClick={() => setConfirming(null)} style={{ padding: "6px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 12, cursor: "pointer" }}>Cancel</button>
                    </div>
                  )}
                </div>
              ))}
              {!canDo && leavers.some(l => l.due) && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 6 }}>Anonymising needs HR management and access to sensitive records.</div>}
            </div>
          )}
        </>
      )}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
    </section>
  )
}
