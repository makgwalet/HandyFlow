// Refunds of overpaid money to debtors, for one client. A second person approves and records the bank payment reference.
// Approving writes a REFUND row to the trust ledger; it does not move money.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { useAuthStore } from "../../store/auth.store"
import { fmtMoney, forClient } from "./overpayments.logic"
import { approveProblem, isOwn, requestProblem, waitingFor, type RefundRequest } from "./refund.logic"

const BASE = "/api/v1/collections-agency"
const unwrap = (r: any) => r.data?.data ?? r.data
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const input: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }

export default function RefundRequestsPanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canManage = usePermission("COLLECTIONSAGENCY_MANAGE") || usePermission("COLLECTIONSAGENCY_ADMIN")
  const canAdmin = usePermission("COLLECTIONSAGENCY_ADMIN")
  const userId = useAuthStore(s => s.user?.userId)
  const [asking, setAsking] = useState<string | null>(null)
  const [form, setForm] = useState({ amount: "", reason: "" })
  const [deciding, setDeciding] = useState<string | null>(null)
  const [dec, setDec] = useState({ ref: "", selfReason: "", note: "" })
  const [error, setError] = useState<string | null>(null)
  const [sent, setSent] = useState(false)
  const over = useQuery<any[]>({ queryKey: ["ca-overpayments"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/overpayments`)) ?? [] })
  const pend = useQuery<RefundRequest[]>({ queryKey: ["ca-refunds-pending"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/refund-requests/pending`)) ?? [], enabled: canAdmin })
  const done = () => { setError(null); setAsking(null); setDeciding(null); setForm({ amount: "", reason: "" }); setDec({ ref: "", selfReason: "", note: "" }); qc.invalidateQueries({ queryKey: ["ca-overpayments"] }); qc.invalidateQueries({ queryKey: ["ca-refunds-pending"] }); qc.invalidateQueries({ queryKey: ["ca-trust"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: (accountId: string) => apiClient.post(`${BASE}/debtor-accounts/${accountId}/refund-requests`, { amount: Number(form.amount), reason: form.reason.trim() }), onSuccess: () => { setSent(true); done() }, onError: fail })
  const act = useMutation({ mutationFn: (v: { id: string; verb: "approve" | "reject" | "cancel"; body?: any }) => apiClient.post(`${BASE}/refund-requests/${v.id}/${v.verb}`, v.body ?? {}), onSuccess: done, onError: fail })

  const rows = forClient(over.data ?? [], clientId)
  const waiting = waitingFor(pend.data ?? [], clientId)
  const nameOf = (id: string) => (over.data ?? []).find((a: any) => a.id === id)?.debtorName ?? "Debtor account"
  if (rows.length === 0 && waiting.length === 0 && !sent) return null

  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: "12px 16px", marginBottom: 16 }}>
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 4px" }}>Refund overpayments to debtors</p>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>A different person approves each refund and records the bank payment reference. Approving records the refund in the trust ledger and lowers the amount held for the client; it does not pay the debtor.</p>
      {error && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {sent && <p style={{ fontSize: 12, color: "var(--hf-success-text)" }}>Refund requested. It is waiting for approval.</p>}
      {canManage && rows.map(a => (
        <div key={a.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 8 }}>
            <span>{a.debtorName}{a.accountReference ? ` (${a.accountReference})` : ""}: overpaid <strong>{fmtMoney(a.overpaidAmount)}</strong></span>
            <button style={btn} onClick={() => { setSent(false); setAsking(asking === a.id ? null : a.id); setForm({ amount: String(a.overpaidAmount), reason: "" }) }}>Refund</button>
          </div>
          {asking === a.id && (
            <div style={{ display: "grid", gap: 6, marginTop: 6, maxWidth: 380 }}>
              <label style={{ fontSize: 12 }}>Amount to refund (R)<input aria-label="Amount to refund" type="number" min="0" step="0.01" value={form.amount} onChange={e => setForm({ ...form, amount: e.target.value })} style={{ ...input, width: "100%", display: "block" }} /></label>
              <label style={{ fontSize: 12 }}>Reason<input aria-label="Reason for the refund" value={form.reason} onChange={e => setForm({ ...form, reason: e.target.value })} style={{ ...input, width: "100%", display: "block" }} /></label>
              {form.reason !== "" && requestProblem(form.amount, a.overpaidAmount, form.reason) && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{requestProblem(form.amount, a.overpaidAmount, form.reason)}</div>}
              <div><button style={btn} disabled={!!requestProblem(form.amount, a.overpaidAmount, form.reason) || create.isPending} onClick={() => create.mutate(a.id)}>Send for approval</button></div>
            </div>
          )}
        </div>
      ))}
      {waiting.map(r => {
        const own = isOwn(r, userId)
        return (
          <div key={r.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
            <div><strong>{nameOf(r.debtorAccountId)}</strong>: refund {fmtMoney(r.amount)} · waiting for approval</div>
            <div style={{ color: "var(--hf-text-secondary)" }}>{r.reason}</div>
            <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
              <button style={btn} onClick={() => { setDeciding(deciding === r.id ? null : r.id); setDec({ ref: "", selfReason: "", note: "" }) }}>Decide</button>
              {own && <button style={btn} disabled={act.isPending} onClick={() => act.mutate({ id: r.id, verb: "cancel" })}>Cancel my request</button>}
            </div>
            {deciding === r.id && (
              <div style={{ display: "grid", gap: 6, marginTop: 6, maxWidth: 380 }}>
                <input aria-label="Bank payment reference" placeholder="Bank payment reference" value={dec.ref} onChange={e => setDec({ ...dec, ref: e.target.value })} style={input} />
                {own && <input aria-label="Reason for approving your own request" placeholder="Reason for approving your own request" value={dec.selfReason} onChange={e => setDec({ ...dec, selfReason: e.target.value })} style={input} />}
                <div><button style={btn} disabled={!!approveProblem(dec.ref, own, dec.selfReason) || act.isPending} onClick={() => act.mutate({ id: r.id, verb: "approve", body: { paymentReference: dec.ref.trim(), selfApprovalReason: dec.selfReason.trim() || null } })}>Approve refund</button></div>
                <input aria-label="Reason for declining" placeholder="Reason for declining" value={dec.note} onChange={e => setDec({ ...dec, note: e.target.value })} style={input} />
                <div><button style={btn} disabled={dec.note.trim().length < 5 || act.isPending} onClick={() => act.mutate({ id: r.id, verb: "reject", body: { note: dec.note.trim() } })}>Decline</button></div>
              </div>
            )}
          </div>
        )
      })}
    </div>
  )
}
