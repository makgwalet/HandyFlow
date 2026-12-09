// Settlement offers waiting for a decision across all cases, oldest first.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { useAuthStore } from "../../store/auth.store"
import { canCancel, daysBetween, declineProblem, percentLabel, type PendingSettlement } from "./settlement.logic"

const BASE = "/api/v1/debtcollection/settlement-offers"
const unwrap = (r: any) => r.data?.data ?? r.data
const fmtR = (n: any) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export default function SettlementPendingTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const userId = useAuthStore(s => s.user?.userId)
  const [declining, setDeclining] = useState<string | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)
  const list = useQuery<PendingSettlement[]>({ queryKey: ["dc-settlements-pending"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/pending`)) ?? [], enabled: canAdmin })
  const done = () => { setError(null); setDeclining(null); setNote(""); qc.invalidateQueries({ queryKey: ["dc-settlements-pending"] }); qc.invalidateQueries({ queryKey: ["dc-settlements"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const act = useMutation({ mutationFn: (v: { id: string; verb: "approve" | "reject" | "cancel"; note?: string }) => apiClient.post(`${BASE}/${v.id}/${v.verb}`, v.note ? { note: v.note } : {}), onSuccess: done, onError: fail })

  if (!canAdmin) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Only supervisors with administrator access can decide settlement offers.</p>
  const rows = list.data ?? []
  const today = new Date().toISOString().split("T")[0]

  return (
    <div style={{ maxWidth: 960 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Settlement offers</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Offers where a debtor pays less than the balance, waiting for a decision. The person who made the offer cannot approve it unless nobody else could. Approving records the agreement; it does not change the balance.</p>
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the offers. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No settlement offers are waiting.</p>}
      {rows.map(({ offer: o, caseNumber, debtorName }) => (
        <div key={o.id} style={{ padding: "10px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
            <span><strong>{caseNumber}</strong> · {debtorName}</span>
            <span><strong>{fmtR(o.offeredAmount)}</strong> of {fmtR(o.outstandingAtOffer)} ({percentLabel(o.discountPercent)})</span>
          </div>
          <div style={{ color: "var(--hf-text-secondary)", marginTop: 2 }}>{o.reason}</div>
          <div style={{ color: "var(--hf-text-muted)", fontSize: 12, marginTop: 2 }}>Open until {o.validUntil} ({daysBetween(today, o.validUntil)} days left)</div>
          <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
            <button style={btn} disabled={act.isPending} onClick={() => act.mutate({ id: o.id, verb: "approve" })}>Approve</button>
            <button style={btn} onClick={() => { setDeclining(declining === o.id ? null : o.id); setNote("") }}>Decline</button>
            {canCancel(o, userId) && <button style={btn} disabled={act.isPending} onClick={() => act.mutate({ id: o.id, verb: "cancel" })}>Cancel my offer</button>}
          </div>
          {declining === o.id && (
            <div style={{ marginTop: 6, display: "flex", gap: 6 }}>
              <input aria-label="Reason for declining" value={note} onChange={e => setNote(e.target.value)} style={{ flex: 1, padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }} />
              <button style={btn} disabled={!!declineProblem(note)} onClick={() => act.mutate({ id: o.id, verb: "reject", note: note.trim() })}>Send</button>
            </div>
          )}
        </div>
      ))}
    </div>
  )
}
