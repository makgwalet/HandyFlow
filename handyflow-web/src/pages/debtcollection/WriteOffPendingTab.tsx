// Waiting write-off requests across all cases, oldest first, so a supervisor can decide them without opening each case.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { useAuthStore } from "../../store/auth.store"
import { canCancel, daysWaiting, declineProblem, type PendingWriteOff } from "./writeoff.logic"

const BASE = "/api/v1/debtcollection/write-off-requests"
const unwrap = (r: any) => r.data?.data ?? r.data
const fmtR = (n: any) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export default function WriteOffPendingTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const userId = useAuthStore(s => s.user?.userId)
  const [declining, setDeclining] = useState<string | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)
  const list = useQuery<PendingWriteOff[]>({ queryKey: ["dc-writeoffs-pending"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/pending-with-case`)) ?? [], enabled: canAdmin })
  const done = () => { setError(null); setDeclining(null); setNote(""); qc.invalidateQueries({ queryKey: ["dc-writeoffs-pending"] }); qc.invalidateQueries({ queryKey: ["dc-writeoffs"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const approve = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/${id}/approve`, {}), onSuccess: done, onError: fail })
  const reject = useMutation({ mutationFn: (v: { id: string; note: string }) => apiClient.post(`${BASE}/${v.id}/reject`, { note: v.note }), onSuccess: done, onError: fail })
  const cancel = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/${id}/cancel`), onSuccess: done, onError: fail })

  if (!canAdmin) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Only supervisors with administrator access can decide write-off requests.</p>
  const rows = list.data ?? []
  const now = new Date()

  return (
    <div style={{ maxWidth: 960 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Write-off requests</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Requests waiting for a decision, oldest first. The person who asked cannot approve their own request unless nobody else could.</p>
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the requests. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No write-off requests are waiting.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "10px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
            <span><strong>{r.caseNumber}</strong> · {r.debtorName}</span>
            <span><strong>{fmtR(r.amount)}</strong> of {fmtR(r.outstanding)} outstanding</span>
          </div>
          <div style={{ color: "var(--hf-text-secondary)", marginTop: 2 }}>{r.reason}</div>
          <div style={{ color: "var(--hf-text-muted)", fontSize: 12, marginTop: 2 }}>Waiting {daysWaiting(r.requestedAt, now)} day{daysWaiting(r.requestedAt, now) === 1 ? "" : "s"}</div>
          <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
            <button style={btn} onClick={() => approve.mutate(r.id)} disabled={approve.isPending}>Approve write-off</button>
            <button style={btn} onClick={() => { setDeclining(declining === r.id ? null : r.id); setNote("") }}>Decline</button>
            {canCancel({ status: "PENDING", requestedBy: r.requestedBy }, userId) && <button style={btn} onClick={() => cancel.mutate(r.id)} disabled={cancel.isPending}>Cancel my request</button>}
          </div>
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
