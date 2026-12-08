// Requests to accept a register risk, waiting for an approver who is not the risk owner or the person who asked.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAuth } from "../../hooks/useAuth"
import { usePermission } from "../../hooks/usePermission"
import { canDecide, isRequester } from "./riskOverride.logic"
import type { AcceptanceRow } from "./riskRegister.logic"

const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

export function RiskAcceptances() {
  const qc = useQueryClient()
  const { user } = useAuth()
  const myId: string | null = (user as any)?.userId ?? (user as any)?.id ?? null
  const isAdmin = usePermission("AUDIT_ADMIN")
  const canPlanApprove = usePermission("AUDIT_PLAN_APPROVE")
  const [error, setError] = useState("")

  const { data: pending = [] } = useQuery<AcceptanceRow[]>({
    queryKey: ["ia-risk-acceptances-pending"],
    queryFn: async () => (await apiClient.get("/api/v1/internal-audit/risk-acceptances/pending")).data,
  })
  const decide = useMutation({
    mutationFn: ({ id, verb, note }: { id: string; verb: "approve" | "reject" | "withdraw"; note?: string }) =>
      apiClient.post(`/api/v1/internal-audit/risk-acceptances/${id}/${verb}`, verb === "withdraw" ? undefined : { note }),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: ["ia-risk-acceptances-pending"] }); qc.invalidateQueries({ queryKey: ["ia-risks"] }) },
    onError: (e: any, vars) => {
      const code = e?.response?.data?.errorCode ?? e?.response?.data?.code
      if (code === "SEGREGATION_OF_DUTIES" && vars.verb === "approve" && !vars.note) {
        const note = (window.prompt(`${errorOf(e, "You cannot accept this on your own.")}\n\nReason for accepting it yourself (10 to 500 characters):`) ?? "").trim()
        if (note.length >= 10) { decide.mutate({ id: vars.id, verb: "approve", note }); return }
      }
      setError(errorOf(e, "Could not record the decision"))
    },
  })
  const reject = (id: string) => {
    const note = window.prompt("Why is the acceptance rejected? (10 to 500 characters)")
    if (note && note.trim().length >= 10) decide.mutate({ id, verb: "reject", note: note.trim() })
    else if (note) setError("A reason of at least 10 characters is needed.")
  }

  if (pending.length === 0 && !error) return null
  const btn: React.CSSProperties = { padding: "2px 8px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 10.5, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
  return (
    <div style={{ marginBottom: 14, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10, background: "var(--hf-surface)" }}>
      <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 6 }}>Risk acceptances waiting for approval — {pending.length}</div>
      {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, margin: "0 0 6px" }}>{error}</p>}
      {pending.map(r => (
        <div key={r.id} style={{ fontSize: 12, padding: "6px 0", borderTop: "1px dashed var(--hf-border)" }}>
          <div><strong>{r.riskTitle}</strong>, until {r.acceptedUntil}: {r.reason}</div>
          <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
            {canDecide(isAdmin, canPlanApprove) && <>
              <button style={btn} disabled={decide.isPending} onClick={() => decide.mutate({ id: r.id, verb: "approve" })}>Accept the risk</button>
              <button style={btn} disabled={decide.isPending} onClick={() => reject(r.id)}>Reject</button>
            </>}
            {isRequester(r, myId) && <button style={btn} disabled={decide.isPending} onClick={() => decide.mutate({ id: r.id, verb: "withdraw" })}>Withdraw</button>}
          </div>
        </div>
      ))}
    </div>
  )
}
