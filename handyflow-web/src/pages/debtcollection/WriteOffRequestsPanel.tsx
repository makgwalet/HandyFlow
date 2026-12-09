// src/pages/debtcollection/WriteOffRequestsPanel.tsx
// Write-off requests on a case: who asked, how much and why, and the decision. Supervisors approve or decline waiting ones.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"
import { STATUS_LABEL, canCancel, canDecide, declineProblem, type WriteOffRequest } from "./writeoff.logic"

const fmtR = (n: any) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export default function WriteOffRequestsPanel({ caseId, canAdmin, onChanged }: { caseId: string; canAdmin: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const userId = useAuthStore(s => s.user?.userId)
  const [declining, setDeclining] = useState<string | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)
  const key = ["dc-writeoffs", caseId]
  const { data: list = [] } = useQuery<WriteOffRequest[]>({ queryKey: key, queryFn: async () => { const r = await apiClient.get(`/api/v1/debtcollection/cases/${caseId}/write-off-requests`); return r.data?.data ?? r.data ?? [] } })
  const done = () => { setError(null); setDeclining(null); setNote(""); qc.invalidateQueries({ queryKey: key }); onChanged?.() }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const approve = useMutation({ mutationFn: (id: string) => apiClient.post(`/api/v1/debtcollection/write-off-requests/${id}/approve`, {}), onSuccess: done, onError: fail })
  const reject = useMutation({ mutationFn: (v: { id: string; note: string }) => apiClient.post(`/api/v1/debtcollection/write-off-requests/${v.id}/reject`, { note: v.note }), onSuccess: done, onError: fail })

  const cancel = useMutation({ mutationFn: (id: string) => apiClient.post(`/api/v1/debtcollection/write-off-requests/${id}/cancel`), onSuccess: done, onError: fail })

  if (list.length === 0) return null
  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 8 }}>Write-off requests</div>
      {error && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.map(r => (
        <div key={r.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}><strong>{fmtR(r.amount)}</strong><span>{STATUS_LABEL[r.status] ?? r.status}</span></div>
          <div style={{ color: "var(--hf-text-secondary)", marginTop: 2 }}>{r.reason}</div>
          {r.decisionNote && <div style={{ color: "var(--hf-text-muted)", marginTop: 2 }}>Decision: {r.decisionNote}</div>}
          {canDecide(r, canAdmin) && (
            <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
              <button style={btn} onClick={() => approve.mutate(r.id)} disabled={approve.isPending}>Approve write-off</button>
              {canCancel(r, userId) && <button style={btn} onClick={() => cancel.mutate(r.id)} disabled={cancel.isPending}>Cancel my request</button>}
              <button style={btn} onClick={() => { setDeclining(declining === r.id ? null : r.id); setNote("") }}>Decline</button>
            </div>
          )}
          {declining === r.id && (
            <div style={{ marginTop: 6, display: "flex", gap: 6 }}>
              <input aria-label="Reason for declining" value={note} onChange={e => setNote(e.target.value)} style={{ flex: 1, padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }} />
              <button style={btn} disabled={!!declineProblem(note)} onClick={() => reject.mutate({ id: r.id, note: note.trim() })}>Send</button>
            </div>
          )}
        </div>
      ))}
    </div>
  )
}
