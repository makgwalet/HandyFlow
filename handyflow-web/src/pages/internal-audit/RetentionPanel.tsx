// Retention and legal holds, inside Audit Settings. Nothing here deletes anything.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { DisposalDecisions } from "./DisposalDecisions"
import { type RetentionRegister, activeHolds, pastRetention, stateLabel, yearsProblem, reasonProblem } from "./retention.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const base = "/api/v1/internal-audit/retention"

export function RetentionPanel() {
  const qc = useQueryClient()
  const canYears = usePermissions(["AUDIT_ADMIN", "AUDIT_SETTINGS_MANAGE"])
  const canHold = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const [error, setError] = useState("")
  const [years, setYears] = useState("")
  const [engagementId, setEngagementId] = useState("")
  const [reason, setReason] = useState("")
  const q = useQuery<RetentionRegister>({ queryKey: ["ia-retention"], queryFn: async () => unwrap<RetentionRegister>(await apiClient.get(base)) })
  const done = (r: RetentionRegister) => { qc.setQueryData(["ia-retention"], r); setError(""); setYears(""); setReason("") }
  const save = useMutation({ mutationFn: (y: number) => apiClient.put(`${base}/years`, { years: y }).then(r => unwrap<RetentionRegister>(r)), onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not save")) })
  const place = useMutation({ mutationFn: () => apiClient.post(`${base}/holds`, { engagementId: engagementId || null, reason: reason.trim() }).then(r => unwrap<RetentionRegister>(r)), onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not place the hold")) })
  const release = useMutation({ mutationFn: ({ id, why }: { id: string; why: string }) => apiClient.post(`${base}/holds/${id}/release`, { reason: why }).then(r => unwrap<RetentionRegister>(r)), onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not release the hold")) })

  if (q.isLoading) return null
  if (q.isError || !q.data) return <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>Retention could not be loaded.</p>
  const r = q.data
  const holds = activeHolds(r)
  const past = pastRetention(r)
  const askRelease = (id: string) => {
    const why = (window.prompt("Why is the hold released? (10 to 500 characters)") ?? "").trim()
    if (!why) return
    const p = reasonProblem(why)
    if (p) setError(p); else release.mutate({ id, why })
  }

  return (
    <Panel title="Retention and legal holds">
      <p style={{ fontSize: 12, margin: "0 0 8px", color: "var(--hf-text-muted)" }}>
        Audit records are kept for <strong>{r.years} years</strong> after an engagement ends or its report is issued, whichever is later. {r.notice}
      </p>
      {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, margin: "0 0 6px" }}>{error}</p>}
      {canYears && (
        <div style={{ display: "flex", gap: 6, alignItems: "center", marginBottom: 10 }}>
          <input aria-label="Retention years" inputMode="numeric" value={years} onChange={e => setYears(e.target.value)} placeholder={String(r.years)} style={{ width: 70 }} />
          <button style={btn} disabled={save.isPending || !!yearsProblem(Number(years))} onClick={() => save.mutate(Number(years))}>Change years</button>
        </div>
      )}

      <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 4 }}>Legal holds — {holds.length} active</div>
      {holds.length === 0 ? <p style={{ fontSize: 12, margin: "0 0 8px", color: "var(--hf-text-faint)" }}>No holds. Workpapers can be deleted (and restored) as usual.</p> : (
        <ul style={{ listStyle: "none", margin: "0 0 8px", padding: 0, display: "grid", gap: 4 }}>
          {holds.map(h => (
            <li key={h.id} style={{ fontSize: 12, display: "flex", gap: 8, alignItems: "center" }}>
              <strong>{h.engagementName}</strong><span>{h.reason}</span>
              {canHold && <button style={btn} disabled={release.isPending} onClick={() => askRelease(h.id)}>Release</button>}
            </li>
          ))}
        </ul>
      )}
      {canHold && (
        <div style={{ display: "grid", gap: 6, maxWidth: 520, marginBottom: 10 }}>
          <select aria-label="Hold on" value={engagementId} onChange={e => setEngagementId(e.target.value)} style={{ fontSize: 12 }}>
            <option value="">All engagements</option>
            {r.engagements.map(e => <option key={e.engagementId} value={e.engagementId}>{e.name}</option>)}
          </select>
          <input aria-label="Reason for the hold" value={reason} onChange={e => setReason(e.target.value)} placeholder="Why are the records held? (10 to 500 characters)" maxLength={500} style={{ fontSize: 12 }} />
          <div><button style={btn} disabled={place.isPending || !!reasonProblem(reason)} onClick={() => place.mutate()}>Place legal hold</button></div>
        </div>
      )}

      <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 4 }}>Past retention — {past.length}</div>
      {past.length === 0 ? <p style={{ fontSize: 12, margin: 0, color: "var(--hf-text-faint)" }}>No closed engagement is past its retention period.</p> : (
        <ul style={{ margin: 0, paddingLeft: 18, fontSize: 12 }}>{past.map(e => <li key={e.engagementId}>{e.name}: kept until {e.retainUntil}</li>)}</ul>
      )}
      <DisposalDecisions engagements={r.engagements} />
      <details style={{ marginTop: 8 }}>
        <summary style={{ fontSize: 12, cursor: "pointer" }}>All engagements</summary>
        <ul style={{ margin: "6px 0 0", paddingLeft: 18, fontSize: 12 }}>
          {r.engagements.map(e => <li key={e.engagementId}>{e.name}: {stateLabel(e.state)}{e.retainUntil ? `, until ${e.retainUntil}` : ""}{e.holdReason ? ` (${e.holdReason})` : ""}</li>)}
        </ul>
      </details>
    </Panel>
  )
}
