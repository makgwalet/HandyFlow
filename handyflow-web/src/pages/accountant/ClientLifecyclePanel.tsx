// src/pages/accountant/ClientLifecyclePanel.tsx
// Where this client is in the engagement: onboarding, active, paused, offboarding, closed. Closing deactivates the client.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { moveDraftProblem, MOVE_LABEL, STAGE_LABEL } from "./lifecycle.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)", width: "100%", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "5px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12, marginRight: 6 }

export default function ClientLifecyclePanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canWrite = usePermission("ACCOUNTANT_CLIENT_WRITE") || usePermission("ACCOUNTANT_WRITE")
  const isPartner = usePermission("ACCOUNTANT_SIGNOFF")
  const base = `/api/v1/accountant/clients/${clientId}/lifecycle`
  const [to, setTo] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [override, setOverride] = useState(false)
  const [error, setError] = useState("")

  const { data: v } = useQuery<any>({ queryKey: ["acc-lifecycle", clientId], queryFn: async () => unwrap(await apiClient.get(base)) })
  const { data: ready = [] } = useQuery<any[]>({ queryKey: ["acc-lifecycle-ready", clientId], queryFn: async () => unwrap(await apiClient.get(`${base}/readiness`)) ?? [] })
  const move = useMutation({
    mutationFn: () => apiClient.post(base, { stage: to, reason, override }),
    onSuccess: () => {
      setTo(null); setReason(""); setOverride(false); setError("")
      for (const k of ["acc-lifecycle", "acc-lifecycle-ready", "acc-clients"]) qc.invalidateQueries({ queryKey: [k] })
    },
    onError: (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again."),
  })
  if (!v) return null
  const blockers: string[] = ready.find((r: any) => r.stage === to)?.blockers ?? []
  const problem = to ? moveDraftProblem(v.stage, to, reason, blockers, override, isPartner) : null

  return (
    <div style={{ marginTop: 16 }}>
      <h4 style={{ margin: "0 0 4px" }}>Engagement stage: {STAGE_LABEL[v.stage] ?? v.stage}</h4>
      {v.since && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Since {String(v.since).slice(0, 10)}{v.reason ? `. ${v.reason}` : ""}</div>}
      {canWrite && v.nextStages.length > 0 && !to && (
        <div style={{ marginTop: 6 }}>{v.nextStages.map((s: string) => <button key={s} style={btn} onClick={() => { setTo(s); setError("") }}>{MOVE_LABEL[s] ?? s}</button>)}</div>
      )}
      {to && (
        <div style={{ marginTop: 8, display: "grid", gap: 6, maxWidth: 460 }}>
          <div style={{ fontSize: 13, fontWeight: 600 }}>{MOVE_LABEL[to] ?? to}</div>
          {blockers.length > 0 && <ul style={{ fontSize: 12, margin: "0 0 0 16px", padding: 0 }}>{blockers.map(b => <li key={b}>{b}</li>)}</ul>}
          {blockers.length > 0 && isPartner && <label style={{ fontSize: 12 }}><input type="checkbox" checked={override} onChange={e => setOverride(e.target.checked)} /> Move the client anyway (partner)</label>}
          <input style={inp} placeholder="Reason" value={reason} onChange={e => setReason(e.target.value)} />
          {problem && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{problem}</div>}
          {error && <div role="alert" style={{ fontSize: 12, color: "#b91c1c" }}>{error}</div>}
          <div>
            <button style={btn} disabled={!!problem || move.isPending} onClick={() => move.mutate()}>Save</button>
            <button style={btn} onClick={() => { setTo(null); setOverride(false); setError("") }}>Cancel</button>
          </div>
          {to === "CLOSED" && <div style={{ fontSize: 11, color: "var(--hf-text-secondary)" }}>Closing a client deactivates it. Bring it back with Make active.</div>}
        </div>
      )}
      {v.history.length > 0 && (
        <details style={{ marginTop: 8, fontSize: 12 }}>
          <summary>History ({v.history.length})</summary>
          <ul style={{ margin: "4px 0 0 16px", padding: 0 }}>
            {v.history.map((h: any, i: number) => (
              <li key={i}>{String(h.changedAt).slice(0, 10)}: {STAGE_LABEL[h.from] ?? h.from} to {STAGE_LABEL[h.to] ?? h.to}{h.reason ? `. ${h.reason}` : ""}{h.overridden ? ` (moved anyway: ${h.blockers})` : ""}</li>
            ))}
          </ul>
        </details>
      )}
    </div>
  )
}
