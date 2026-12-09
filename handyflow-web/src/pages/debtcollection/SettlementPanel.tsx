// Settlement offers on a case: a debtor pays a lower amount in full and final settlement. A different supervisor approves it.
// This records the agreement and tracks payment toward it. It does not change the case balance or write anything off.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"
import { canCancel, canClose, declineProblem, hasLiveOffer, percentLabel, requestProblem, PROGRESS_LABEL, STATUS_LABEL, type SettlementOffer } from "./settlement.logic"

const BASE = "/api/v1/debtcollection"
const unwrap = (r: any) => r.data?.data ?? r.data
const fmtR = (n: any) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const input: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }

export default function SettlementPanel({ caseId, outstanding, canManage, canAdmin, onChanged }: { caseId: string; outstanding: number | null; canManage: boolean; canAdmin: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const userId = useAuthStore(s => s.user?.userId)
  const today = new Date().toISOString().split("T")[0]
  const [open, setOpen] = useState(false)
  const [form, setForm] = useState({ offered: "", validUntil: "", reason: "" })
  const [declining, setDeclining] = useState<string | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)
  const key = ["dc-settlements", caseId]
  const list = useQuery<SettlementOffer[]>({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(`${BASE}/cases/${caseId}/settlement-offers`)) ?? [] })
  const done = () => { setError(null); setOpen(false); setDeclining(null); setNote(""); setForm({ offered: "", validUntil: "", reason: "" }); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["dc-settlements-pending"] }); onChanged?.() }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/settlement-offers`, { offeredAmount: Number(form.offered), validUntil: form.validUntil, reason: form.reason.trim() }), onSuccess: done, onError: fail })
  const act = useMutation({ mutationFn: (v: { id: string; verb: "approve" | "reject" | "cancel" | "close"; note?: string }) => apiClient.post(`${BASE}/settlement-offers/${v.id}/${v.verb}`, v.note ? { note: v.note } : {}), onSuccess: done, onError: fail })

  const offers = list.data ?? []
  if (!list.isLoading && offers.length === 0 && !canManage) return null
  const problem = requestProblem(form.offered, form.validUntil, form.reason, outstanding, today)

  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
        <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em" }}>Settlement offers</div>
        {canManage && !hasLiveOffer(offers) && <button style={btn} onClick={() => setOpen(!open)}>{open ? "Close form" : "Make an offer"}</button>}
      </div>
      {list.isError && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>Could not load the offers.</p>}
      {error && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {open && (
        <div style={{ display: "grid", gap: 6, marginBottom: 10, maxWidth: 420 }}>
          <label style={{ fontSize: 12 }}>Amount the debtor will pay (R)<input aria-label="Amount the debtor will pay" type="number" min="0" step="0.01" value={form.offered} onChange={e => setForm({ ...form, offered: e.target.value })} style={{ ...input, width: "100%", display: "block" }} /></label>
          <label style={{ fontSize: 12 }}>Open until<input aria-label="Open until" type="date" min={today} value={form.validUntil} onChange={e => setForm({ ...form, validUntil: e.target.value })} style={{ ...input, width: "100%", display: "block" }} /></label>
          <label style={{ fontSize: 12 }}>Reason<input aria-label="Reason for the offer" value={form.reason} onChange={e => setForm({ ...form, reason: e.target.value })} style={{ ...input, width: "100%", display: "block" }} /></label>
          {outstanding != null && Number(form.offered) > 0 && Number(form.offered) < outstanding && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{fmtR(outstanding - Number(form.offered))} less than the {fmtR(outstanding)} outstanding.</div>}
          {form.offered !== "" && problem && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</div>}
          <div><button style={btn} disabled={!!problem || create.isPending} onClick={() => create.mutate()}>Send for approval</button></div>
        </div>
      )}
      {offers.map(o => (
        <div key={o.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
            <span><strong>{fmtR(o.offeredAmount)}</strong> of {fmtR(o.outstandingAtOffer)} ({percentLabel(o.discountPercent)})</span>
            <span>{STATUS_LABEL[o.status] ?? o.status}</span>
          </div>
          <div style={{ color: "var(--hf-text-secondary)" }}>{o.reason}</div>
          <div style={{ color: "var(--hf-text-muted)", fontSize: 12 }}>Open until {o.validUntil}</div>
          {o.status === "APPROVED" && o.progress && (
            <div style={{ fontSize: 12, marginTop: 2 }}>{PROGRESS_LABEL[o.progress] ?? o.progress} · paid since approval {fmtR(o.paidSinceApproval)} · still to pay {fmtR(o.stillToPay)}</div>
          )}
          {o.decisionNote && <div style={{ color: "var(--hf-text-muted)", fontSize: 12 }}>Note: {o.decisionNote}</div>}
          <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
            {o.status === "PENDING" && canAdmin && <button style={btn} disabled={act.isPending} onClick={() => act.mutate({ id: o.id, verb: "approve" })}>Approve</button>}
            {o.status === "PENDING" && canAdmin && <button style={btn} onClick={() => { setDeclining(declining === o.id ? null : o.id); setNote("") }}>Decline</button>}
            {canCancel(o, userId) && <button style={btn} disabled={act.isPending} onClick={() => act.mutate({ id: o.id, verb: "cancel" })}>Cancel my offer</button>}
            {canClose(o, canAdmin) && <button style={btn} disabled={act.isPending} onClick={() => act.mutate({ id: o.id, verb: "close" })}>Close offer</button>}
          </div>
          {declining === o.id && (
            <div style={{ marginTop: 6, display: "flex", gap: 6 }}>
              <input aria-label="Reason for declining" value={note} onChange={e => setNote(e.target.value)} style={{ ...input, flex: 1 }} />
              <button style={btn} disabled={!!declineProblem(note)} onClick={() => act.mutate({ id: o.id, verb: "reject", note: note.trim() })}>Send</button>
            </div>
          )}
        </div>
      ))}
      <p style={{ fontSize: 11, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Approval records the agreement and tracks payment. It does not reduce the balance or write anything off; do that separately once the agreed amount is paid.</p>
    </div>
  )
}
