// Changes to an approved plan wait here for a different approver; below them, the plan's versions.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAuth } from "../../hooks/useAuth"
import { usePermission } from "../../hooks/usePermission"
import { canDecide, isRequester } from "./riskOverride.logic"
import { type PlanChangeRequestRow, type PlanVersionRow, requestLine, versionLabel } from "./planChange.logic"

const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

export function PlanChangeRequests({ planId }: { planId: string }) {
  const qc = useQueryClient()
  const { user } = useAuth()
  const myId: string | null = (user as any)?.userId ?? (user as any)?.id ?? null
  const isAdmin = usePermission("AUDIT_ADMIN")
  const canPlanApprove = usePermission("AUDIT_PLAN_APPROVE")
  const [error, setError] = useState("")
  const [showVersions, setShowVersions] = useState(false)

  const requests = useQuery<PlanChangeRequestRow[]>({
    queryKey: ["ia-plan-change-requests", planId],
    queryFn: async () => (await apiClient.get(`/api/v1/internal-audit/plans/${planId}/change-requests`)).data,
  })
  const versions = useQuery<PlanVersionRow[]>({
    queryKey: ["ia-plan-versions", planId], enabled: showVersions,
    queryFn: async () => (await apiClient.get(`/api/v1/internal-audit/plans/${planId}/versions`)).data,
  })
  const waiting = (requests.data ?? []).filter(r => r.status === "PENDING")

  const decide = useMutation({
    mutationFn: ({ id, verb, note }: { id: string; verb: "approve" | "reject" | "withdraw"; note?: string }) =>
      apiClient.post(`/api/v1/internal-audit/plan-change-requests/${id}/${verb}`, verb === "withdraw" ? undefined : { note }),
    onSuccess: () => {
      setError("")
      for (const k of ["ia-plan-change-requests", "ia-plan-versions", "ia-plans", "ia-plan-changes"]) qc.invalidateQueries({ queryKey: [k] })
    },
    onError: (e: any, vars) => {
      const code = e?.response?.data?.errorCode ?? e?.response?.data?.code
      if (code === "SEGREGATION_OF_DUTIES" && vars.verb === "approve" && !vars.note) {
        const note = (window.prompt(`${errorOf(e, "You asked for this change.")}\n\nReason for approving it yourself (10 to 500 characters):`) ?? "").trim()
        if (note.length >= 10) { decide.mutate({ id: vars.id, verb: "approve", note }); return }
      }
      setError(errorOf(e, "Could not record the decision"))
    },
  })
  const reject = (id: string) => {
    const note = window.prompt("Why is the change rejected? (10 to 500 characters)")
    if (note && note.trim().length >= 10) decide.mutate({ id, verb: "reject", note: note.trim() })
    else if (note) setError("A reason of at least 10 characters is needed.")
  }
  const btn: React.CSSProperties = { padding: "2px 8px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 10.5, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }

  return (
    <div style={{ marginTop: 12 }}>
      {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, margin: "0 0 6px" }}>{error}</p>}
      {waiting.length > 0 && (
        <div style={{ padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10, background: "var(--hf-surface-muted)", marginBottom: 10 }}>
          <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 6 }}>Changes waiting for approval — {waiting.length}</div>
          {waiting.map(r => (
            <div key={r.id} style={{ fontSize: 12, padding: "6px 0", borderTop: "1px dashed var(--hf-border)" }}>
              <div><strong>{requestLine(r)}</strong>: {r.reason}</div>
              <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                {canDecide(isAdmin, canPlanApprove) && <>
                  <button style={btn} disabled={decide.isPending} onClick={() => decide.mutate({ id: r.id, verb: "approve" })}>Approve</button>
                  <button style={btn} disabled={decide.isPending} onClick={() => reject(r.id)}>Reject</button>
                </>}
                {isRequester(r, myId) && <button style={btn} disabled={decide.isPending} onClick={() => decide.mutate({ id: r.id, verb: "withdraw" })}>Withdraw</button>}
              </div>
            </div>
          ))}
        </div>
      )}
      <button onClick={() => setShowVersions(s => !s)} style={{ background: "none", border: "none", padding: 0, fontSize: 12, fontWeight: 600, color: "var(--hf-primary-text)", cursor: "pointer" }}>
        {showVersions ? "Hide plan versions" : "Show plan versions"}
      </button>
      {showVersions && (
        versions.isLoading ? <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading…</p>
          : versions.isError ? <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The versions could not be loaded.</p>
          : !versions.data?.length ? <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No versions yet. A version is saved when a plan is approved, and after each approved change.</p>
          : (
            <ol style={{ listStyle: "none", margin: "8px 0 0", padding: 0, display: "flex", flexDirection: "column", gap: 6 }}>
              {versions.data.map(v => (
                <li key={v.id} style={{ padding: "8px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12 }}>
                  <div><strong>{versionLabel(v)}</strong> · {v.entries.length} {v.entries.length === 1 ? "entry" : "entries"} · {new Date(v.createdAt).toLocaleString()}</div>
                  {v.reason && <div style={{ color: "var(--hf-warning-text-strong)", fontStyle: "italic" }}>Reason: {v.reason}</div>}
                  {v.changesFromPrevious.map((c, i) => <div key={i} style={{ color: "var(--hf-text-muted)" }}>{c}</div>)}
                </li>
              ))}
            </ol>
          )
      )}
    </div>
  )
}
