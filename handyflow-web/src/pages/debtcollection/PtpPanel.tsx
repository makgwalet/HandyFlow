// src/pages/debtcollection/PtpPanel.tsx
// Promises to pay on a collection case: record (one-off or recurring), confirm, record a payment, re-check, cancel.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { STATUS_LABEL, FREQUENCY_LABEL, SOURCE_LABEL, isOpenPtp, ptpFormProblem, receiptProblem, cancelProblem } from "./ptp.logic"

const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const fmtR = (n: any) => n != null ? `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}` : "—"
const fmtD = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const inp: React.CSSProperties = { width: "100%", padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, boxSizing: "border-box", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const EMPTY = { amount: "", dueDate: "", frequency: "ONE_OFF", additional: "", source: "", graceDays: "2" }
const BASE = "/api/v1/debtcollection"

export default function PtpPanel({ caseId, canManage, onChanged }: { caseId: string; canManage: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const [adding, setAdding] = useState(false)
  const [form, setForm] = useState({ ...EMPTY })
  const [terms, setTerms] = useState("")
  const [accepted, setAccepted] = useState(true)
  const [acting, setActing] = useState<{ id: string; kind: "receipt" | "cancel" } | null>(null)
  const [amount, setAmount] = useState("")
  const [reference, setReference] = useState("")
  const [reason, setReason] = useState("")
  const [error, setError] = useState<string | null>(null)

  const key = ["dc-ptps", caseId]
  const { data: ptps = [] } = useQuery<any[]>({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(`${BASE}/cases/${caseId}/ptps`)) })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: key }); onChanged?.() }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const closeAct = () => { setActing(null); setAmount(""); setReference(""); setReason("") }

  const propose = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/ptps`, {
      amount: Number(form.amount), dueDate: form.dueDate, frequency: form.frequency,
      additionalOccurrences: form.frequency === "ONE_OFF" || form.additional === "" ? 0 : Number(form.additional),
      source: form.source, terms: terms.trim() || null, graceDays: form.graceDays === "" ? 2 : Number(form.graceDays), accepted,
    }),
    onSuccess: () => { done(); setAdding(false); setForm({ ...EMPTY }); setTerms(""); setAccepted(true) }, onError: fail,
  })
  const accept = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/ptps/${id}/accept`), onSuccess: done, onError: fail })
  const recheck = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/ptps/${id}/reconcile`), onSuccess: done, onError: fail })
  const receipt = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/ptps/${id}/receipts`, { amount: Number(amount), reference: reference.trim() || null }),
    onSuccess: () => { done(); closeAct() }, onError: fail,
  })
  const cancel = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/ptps/${id}/cancel`, { reason: reason.trim() }),
    onSuccess: () => { done(); closeAct() }, onError: fail,
  })

  const formProblem = ptpFormProblem(form)
  const openCount = ptps.filter(p => isOpenPtp(p.status)).length

  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em" }}>
          Promises to pay{openCount > 0 ? ` (${openCount} open)` : ""}
        </div>
        {canManage && <button onClick={() => setAdding(a => !a)} style={{ fontSize: 11, color: "var(--hf-orange-text-strong)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>{adding ? "Cancel" : "+ Record promise"}</button>}
      </div>

      {error && <div role="alert" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      {adding && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 8, marginBottom: 8 }}>
            <input aria-label="Amount promised" type="number" placeholder="Amount promised" value={form.amount} onChange={e => setForm(f => ({ ...f, amount: e.target.value }))} style={inp} />
            <input aria-label="Promised date" type="date" value={form.dueDate} onChange={e => setForm(f => ({ ...f, dueDate: e.target.value }))} style={inp} />
            <select aria-label="How promised" value={form.source} onChange={e => setForm(f => ({ ...f, source: e.target.value }))} style={inp}>
              <option value="">How was it promised…</option>
              {Object.entries(SOURCE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <select aria-label="Frequency" value={form.frequency} onChange={e => setForm(f => ({ ...f, frequency: e.target.value }))} style={inp}>
              {Object.entries(FREQUENCY_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <input aria-label="Further promises" type="number" placeholder="Further promises" disabled={form.frequency === "ONE_OFF"} value={form.additional} onChange={e => setForm(f => ({ ...f, additional: e.target.value }))} style={inp} />
            <input aria-label="Grace days" type="number" placeholder="Grace days" value={form.graceDays} onChange={e => setForm(f => ({ ...f, graceDays: e.target.value }))} style={inp} />
          </div>
          <textarea aria-label="Terms" rows={2} placeholder="Terms the debtor agreed to (optional)" value={terms} onChange={e => setTerms(e.target.value)} style={{ ...inp, resize: "vertical", marginBottom: 8 }} />
          <label style={{ fontSize: 12, display: "flex", gap: 6, alignItems: "center", marginBottom: 8 }}>
            <input type="checkbox" checked={accepted} onChange={e => setAccepted(e.target.checked)} /> The debtor confirmed this promise
          </label>
          {formProblem && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{formProblem}</div>}
          <button style={btn} disabled={!!formProblem || propose.isPending} onClick={() => propose.mutate()}>{propose.isPending ? "Saving…" : "Save promise"}</button>
        </div>
      )}

      {ptps.length === 0 ? (
        <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No promises recorded on this case.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
          {ptps.map(p => (
            <div key={p.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "9px 12px", fontSize: 12 }}>
              <div style={{ display: "flex", justifyContent: "space-between" }}>
                <strong>{fmtR(p.amount)} by {fmtD(p.dueDate)}{p.frequency && p.frequency !== "ONE_OFF" ? ` · ${FREQUENCY_LABEL[p.frequency] ?? p.frequency}` : ""}</strong>
                <span style={{ fontWeight: 700 }}>{STATUS_LABEL[p.status] ?? p.status}</span>
              </div>
              <div style={{ color: "var(--hf-text-muted)", margin: "4px 0" }}>
                Grace until {fmtD(p.graceEnd)} · received {fmtR(p.amountReceived)}{Number(p.shortfall) > 0 && p.status !== "PROPOSED" ? ` · short ${fmtR(p.shortfall)}` : ""}
                {p.createdByName ? ` · recorded by ${p.createdByName}` : ""}
              </div>
              {p.terms && <div style={{ color: "var(--hf-text-secondary)" }}>{p.terms}</div>}
              {p.resolutionNote && <div style={{ color: "var(--hf-text-secondary)", marginTop: 2 }}>{p.resolutionNote}</div>}
              {canManage && (isOpenPtp(p.status) || p.status === "BROKEN") && (
                <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
                  {p.status === "PROPOSED" && <button style={btn} disabled={accept.isPending} onClick={() => accept.mutate(p.id)}>Debtor confirmed</button>}
                  {p.status === "ACTIVE" && <button style={btn} onClick={() => { closeAct(); setActing({ id: p.id, kind: "receipt" }) }}>Record payment</button>}
                  {(p.status === "ACTIVE" || p.status === "BROKEN") && <button style={btn} disabled={recheck.isPending} onClick={() => recheck.mutate(p.id)}>Re-check payment</button>}
                  {isOpenPtp(p.status) && <button style={btn} onClick={() => { closeAct(); setActing({ id: p.id, kind: "cancel" }) }}>Cancel promise</button>}
                </div>
              )}
              {acting && acting.id === p.id && acting.kind === "receipt" && (
                <div style={{ marginTop: 8 }}>
                  <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 8, marginBottom: 6 }}>
                    <input aria-label="Amount received" type="number" placeholder="Amount received" value={amount} onChange={e => setAmount(e.target.value)} style={inp} />
                    <input aria-label="Payment reference" placeholder="Reference (optional)" value={reference} onChange={e => setReference(e.target.value)} style={inp} />
                  </div>
                  <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>Use this only for a payment that Invoicing does not show yet.</div>
                  {receiptProblem(amount) && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{receiptProblem(amount)}</div>}
                  <div style={{ display: "flex", gap: 8 }}>
                    <button style={btn} disabled={!!receiptProblem(amount) || receipt.isPending} onClick={() => receipt.mutate(p.id)}>Save payment</button>
                    <button style={btn} onClick={closeAct}>Cancel</button>
                  </div>
                </div>
              )}
              {acting && acting.id === p.id && acting.kind === "cancel" && (
                <div style={{ marginTop: 8 }}>
                  <input aria-label="Reason for cancelling" placeholder="Reason for cancelling" value={reason} onChange={e => setReason(e.target.value)} style={{ ...inp, marginBottom: 6 }} />
                  <div style={{ display: "flex", gap: 8 }}>
                    <button style={btn} disabled={!!cancelProblem(reason) || cancel.isPending} onClick={() => cancel.mutate(p.id)}>Confirm cancel</button>
                    <button style={btn} onClick={closeAct}>Back</button>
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
