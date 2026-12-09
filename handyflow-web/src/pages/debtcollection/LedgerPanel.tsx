// src/pages/debtcollection/LedgerPanel.tsx
// Recovery ledger on a case: what has been recovered and charged, side by side with what Invoicing says is still owed.
// Record a payment, charge an approved fee, reverse a payment or waive fees (the last two are supervisor-only).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ENTRY_LABEL, SOURCE_LABEL, paymentProblem, feeProblem, waiveProblem, reasonProblem, canReverse, signedAmount, outstandingDiffers } from "./ledger.logic"

const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const fmtR = (n: any) => n != null ? `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}` : "—"
const fmtD = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const inp: React.CSSProperties = { width: "100%", padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, boxSizing: "border-box", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const BASE = "/api/v1/debtcollection"
type Mode = "payment" | "fee" | "waive" | null

export default function LedgerPanel({ caseId, canManage, canAdmin, onChanged }: { caseId: string; canManage: boolean; canAdmin: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const [mode, setMode] = useState<Mode>(null)
  const [pay, setPay] = useState({ amount: "", source: "", reference: "", allocateToFees: "" })
  const [ruleCode, setRuleCode] = useState("")
  const [waive, setWaive] = useState({ amount: "", reason: "" })
  const [reversing, setReversing] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [error, setError] = useState<string | null>(null)

  const entriesKey = ["dc-ledger", caseId], sumKey = ["dc-ledger-summary", caseId]
  const { data: entries = [] } = useQuery<any[]>({ queryKey: entriesKey, queryFn: async () => unwrap(await apiClient.get(`${BASE}/cases/${caseId}/ledger`)) })
  const { data: sum } = useQuery<any>({ queryKey: sumKey, queryFn: async () => (await apiClient.get(`${BASE}/cases/${caseId}/ledger/summary`)).data?.data })
  const { data: rules = [] } = useQuery<any[]>({ queryKey: ["dc-fee-rules-approved"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/fee-rules/approved`)), enabled: mode === "fee" })

  const done = () => { setError(null); qc.invalidateQueries({ queryKey: entriesKey }); qc.invalidateQueries({ queryKey: sumKey }); onChanged?.() }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const close = () => { setMode(null); setReversing(null); setReason(""); setRuleCode(""); setPay({ amount: "", source: "", reference: "", allocateToFees: "" }); setWaive({ amount: "", reason: "" }) }

  const recordPayment = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/ledger/payments`, {
      amount: Number(pay.amount), source: pay.source, externalReference: pay.reference.trim() || null,
      allocateToFees: pay.allocateToFees === "" ? null : Number(pay.allocateToFees),
    }), onSuccess: () => { done(); close() }, onError: fail,
  })
  const chargeFee = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/ledger/fees`, { ruleCode }), onSuccess: () => { done(); close() }, onError: fail,
  })
  const waiveFees = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/ledger/fee-waivers`, { amount: Number(waive.amount), reason: waive.reason.trim() }),
    onSuccess: () => { done(); close() }, onError: fail,
  })
  const reverse = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/ledger/entries/${id}/reverse`, { reason: reason.trim() }), onSuccess: () => { done(); close() }, onError: fail,
  })

  const feesOwed = Number(sum?.feesOutstanding ?? 0)
  const differs = outstandingDiffers(sum?.liveInvoicingOutstanding, sum?.caseSnapshotOutstanding)
  const link: React.CSSProperties = { fontSize: 11, color: "var(--hf-orange-text-strong)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }

  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em" }}>Recovery ledger</div>
        <div style={{ display: "flex", gap: 12 }}>
          {canManage && <button style={link} onClick={() => { close(); setMode("payment") }}>+ Record payment</button>}
          {canManage && <button style={link} onClick={() => { close(); setMode("fee") }}>+ Charge fee</button>}
          {canAdmin && feesOwed > 0 && <button style={link} onClick={() => { close(); setMode("waive") }}>Waive fees</button>}
        </div>
      </div>

      {sum && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(4, 1fr)", gap: 8, marginBottom: 10 }}>
          {[["Recovered (net)", sum.netRecovered], ["Principal recovered", sum.principalRecoveredNet], ["Fees owed", sum.feesOutstanding], ["Still owed (Invoicing)", sum.liveInvoicingOutstanding]].map(([l, v]) => (
            <div key={l as string} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 10px" }}>
              <div style={{ fontSize: 14, fontWeight: 800 }}>{fmtR(v)}</div>
              <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{l}</div>
            </div>
          ))}
        </div>
      )}
      {differs && <div role="status" style={{ fontSize: 12, marginBottom: 8, color: "var(--hf-danger-text)" }}>The case shows {fmtR(sum.caseSnapshotOutstanding)} owed but Invoicing shows {fmtR(sum.liveInvoicingOutstanding)}. Check for a payment not yet recorded in one of them.</div>}
      {error && <div role="alert" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      {mode === "payment" && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr 1fr", gap: 8, marginBottom: 8 }}>
            <input aria-label="Amount received" type="number" placeholder="Amount received" value={pay.amount} onChange={e => setPay(p => ({ ...p, amount: e.target.value }))} style={inp} />
            <select aria-label="Paid by" value={pay.source} onChange={e => setPay(p => ({ ...p, source: e.target.value }))} style={inp}>
              <option value="">Paid by…</option>
              {Object.entries(SOURCE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <input aria-label="Bank reference" placeholder="Bank reference" value={pay.reference} onChange={e => setPay(p => ({ ...p, reference: e.target.value }))} style={inp} />
            <input aria-label="Part for fees" type="number" placeholder="Part for fees (optional)" value={pay.allocateToFees} onChange={e => setPay(p => ({ ...p, allocateToFees: e.target.value }))} style={inp} />
          </div>
          <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>Recording the same bank reference twice is safe: it is only counted once.</div>
          {paymentProblem(pay) && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{paymentProblem(pay)}</div>}
          <div style={{ display: "flex", gap: 8 }}>
            <button style={btn} disabled={!!paymentProblem(pay) || recordPayment.isPending} onClick={() => recordPayment.mutate()}>Save payment</button>
            <button style={btn} onClick={close}>Cancel</button>
          </div>
        </div>
      )}
      {mode === "fee" && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <select aria-label="Fee" value={ruleCode} onChange={e => setRuleCode(e.target.value)} style={{ ...inp, marginBottom: 8 }}>
            <option value="">Choose an approved fee…</option>
            {rules.map(r => <option key={r.id} value={r.code}>{r.code}: {r.description}</option>)}
          </select>
          <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>The amount is worked out from the approved rule and its limits; you cannot type it.</div>
          {feeProblem(ruleCode) && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{feeProblem(ruleCode)}</div>}
          <div style={{ display: "flex", gap: 8 }}>
            <button style={btn} disabled={!!feeProblem(ruleCode) || chargeFee.isPending} onClick={() => chargeFee.mutate()}>Charge fee</button>
            <button style={btn} onClick={close}>Cancel</button>
          </div>
        </div>
      )}
      {mode === "waive" && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 2fr", gap: 8, marginBottom: 8 }}>
            <input aria-label="Amount to waive" type="number" placeholder="Amount to waive" value={waive.amount} onChange={e => setWaive(w => ({ ...w, amount: e.target.value }))} style={inp} />
            <input aria-label="Reason for waiving" placeholder="Reason" value={waive.reason} onChange={e => setWaive(w => ({ ...w, reason: e.target.value }))} style={inp} />
          </div>
          {waiveProblem(waive.amount, waive.reason, feesOwed) && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{waiveProblem(waive.amount, waive.reason, feesOwed)}</div>}
          <div style={{ display: "flex", gap: 8 }}>
            <button style={btn} disabled={!!waiveProblem(waive.amount, waive.reason, feesOwed) || waiveFees.isPending} onClick={() => waiveFees.mutate()}>Waive</button>
            <button style={btn} onClick={close}>Cancel</button>
          </div>
        </div>
      )}

      {entries.length === 0 ? (
        <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Nothing recorded in the ledger yet.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 4 }}>
          {entries.map(e => (
            <div key={e.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "6px 10px", fontSize: 12 }}>
              <div style={{ display: "flex", gap: 10 }}>
                <span style={{ color: "var(--hf-text-muted)", minWidth: 84 }}>{fmtD(e.effectiveDate)}</span>
                <span style={{ flex: 1 }}>
                  <strong>{ENTRY_LABEL[e.entryType] ?? e.entryType}</strong>
                  {e.source ? ` · ${SOURCE_LABEL[e.source] ?? e.source}` : ""}{e.externalReference ? ` · ${e.externalReference}` : ""}{e.feeRuleCode ? ` · ${e.feeRuleCode}` : ""}
                  {e.entryType === "PAYMENT" && <span style={{ color: "var(--hf-text-muted)" }}> (principal {fmtR(e.allocatedPrincipal)}, fees {fmtR(e.allocatedFees)})</span>}
                </span>
                <strong>{fmtR(signedAmount(e))}</strong>
                {canAdmin && canReverse(e, entries) && <button style={{ ...btn, padding: "2px 8px" }} onClick={() => { close(); setReversing(e.id) }}>Reverse</button>}
              </div>
              {e.notes && <div style={{ color: "var(--hf-text-secondary)", marginTop: 2 }}>{e.notes}</div>}
              {reversing === e.id && (
                <div style={{ marginTop: 6 }}>
                  <input aria-label="Reason for reversing" placeholder="Why is this being reversed (for example, EFT bounced)" value={reason} onChange={ev => setReason(ev.target.value)} style={{ ...inp, marginBottom: 6 }} />
                  {reasonProblem(reason) && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{reasonProblem(reason)}</div>}
                  <div style={{ display: "flex", gap: 8 }}>
                    <button style={btn} disabled={!!reasonProblem(reason) || reverse.isPending} onClick={() => reverse.mutate(e.id)}>Confirm reversal</button>
                    <button style={btn} onClick={close}>Back</button>
                  </div>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
