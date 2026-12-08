// Requests and decisions to dispose of records past retention, inside the Retention panel. Nothing here deletes anything.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import type { RetentionRow } from "./retention.logic"
import { type DisposalDecision, decisionText, openRequests, requestProblem, requestable } from "./disposal.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const btn: React.CSSProperties = { padding: "2px 8px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 11, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const base = "/api/v1/internal-audit/retention/disposal"
const KEY = ["ia-disposal"]

export function DisposalDecisions({ engagements }: { engagements: RetentionRow[] }) {
  const qc = useQueryClient()
  const canRequest = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE", "AUDIT_MANAGE"])
  const canDecide = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const [error, setError] = useState("")
  const [engagementId, setEngagementId] = useState("")
  const [reason, setReason] = useState("")
  const q = useQuery<DisposalDecision[]>({ queryKey: KEY, queryFn: async () => unwrap<DisposalDecision[]>(await apiClient.get(base)), retry: false })
  const done = (d: DisposalDecision[]) => { qc.setQueryData(KEY, d); setError(""); setReason(""); setEngagementId("") }
  const fail = (fallback: string) => (e: any) => setError(errorOf(e, fallback))
  const request = useMutation({ mutationFn: () => apiClient.post(base, { engagementId, reason: reason.trim() }).then(r => unwrap<DisposalDecision[]>(r)), onSuccess: done, onError: fail("Could not put this forward") })
  const decide = useMutation({ mutationFn: (p: { id: string; verb: "approve" | "reject"; note: string }) => apiClient.post(`${base}/${p.id}/${p.verb}`, { note: p.note }).then(r => unwrap<DisposalDecision[]>(r)), onSuccess: done, onError: fail("Could not record the decision") })
  const withdraw = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/withdraw`, {}).then(r => unwrap<DisposalDecision[]>(r)), onSuccess: done, onError: fail("Could not withdraw the request") })

  if (!q.data) return null // fails quietly: the retention panel works without it
  const open = openRequests(q.data)
  const options = requestable(engagements, q.data)
  const ask = (id: string, verb: "approve" | "reject") => {
    const note = window.prompt(verb === "approve" ? "Note (optional; needed if you asked for this yourself)" : "Why is this rejected? (10 to 500 characters)")
    if (note === null) return
    decide.mutate({ id, verb, note: note.trim() })
  }
  return (
    <div style={{ marginTop: 10 }}>
      <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 4 }}>Disposal decisions — {open.length} waiting</div>
      <p style={{ fontSize: 11, margin: "0 0 6px", color: "var(--hf-text-faint)" }}>An approval records that a person agreed the records may be disposed of. Nothing is deleted here; disposal is carried out elsewhere.</p>
      {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, margin: "0 0 6px" }}>{error}</p>}
      {q.data.length === 0 ? <p style={{ fontSize: 12, margin: "0 0 8px", color: "var(--hf-text-faint)" }}>No disposal requests yet.</p> : (
        <ul style={{ listStyle: "none", margin: "0 0 8px", padding: 0, display: "grid", gap: 4 }}>
          {q.data.map(x => (
            <li key={x.id} style={{ fontSize: 12 }}>
              {decisionText(x)} <span style={{ color: "var(--hf-text-faint)" }}>— asked by {x.requestedBy}: {x.reason}{x.decisionNote ? ` · ${x.decisionNote}` : ""}</span>
              {x.status === "REQUESTED" && canDecide && <>
                <button style={{ ...btn, marginLeft: 6 }} disabled={decide.isPending} onClick={() => ask(x.id, "approve")}>Approve</button>
                <button style={{ ...btn, marginLeft: 4 }} disabled={decide.isPending} onClick={() => ask(x.id, "reject")}>Reject</button>
              </>}
              {x.status === "REQUESTED" && canRequest && <button style={{ ...btn, marginLeft: 4 }} disabled={withdraw.isPending} onClick={() => withdraw.mutate(x.id)}>Withdraw</button>}
            </li>
          ))}
        </ul>
      )}
      {canRequest && options.length > 0 && (
        <div style={{ display: "grid", gap: 6, maxWidth: 520 }}>
          <select aria-label="Engagement to put forward for disposal" value={engagementId} onChange={e => setEngagementId(e.target.value)} style={{ fontSize: 12 }}>
            <option value="">Choose an engagement past retention…</option>
            {options.map(e => <option key={e.engagementId} value={e.engagementId}>{e.name}</option>)}
          </select>
          <input aria-label="Reason for disposal" value={reason} onChange={e => setReason(e.target.value)} placeholder="Why may these records be disposed of? (10 to 500 characters)" maxLength={500} style={{ fontSize: 12 }} />
          <div><button style={btn} disabled={request.isPending || !engagementId || !!requestProblem(reason)} onClick={() => request.mutate()}>Put forward for disposal</button></div>
        </div>
      )}
    </div>
  )
}
