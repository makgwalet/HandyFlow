// The payments on an invoice, and recording and reversing them. The same window for every module that bills its own clients (the server's InvoicePayments).
import { useState, type ReactNode } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { Dialog } from "../ui/Dialog"
import { SelectField, TextField } from "../ui/fields"
import { LEDGER, METHODS, bankWarning, formProblem, rand, reasonProblem, type InvoicePayment, type PaymentForm, type PaymentsOverview } from "./payments.logic"

interface Props {
  /** The invoice's own address, for example /api/v1/bookkeeping/invoices/{id}. */
  url: string
  invoiceNumber: string
  balance: number
  canReverse: boolean
  onClose: () => void
  /** The invoice's balance changed. */
  onChanged: () => void
}
const small = { fontSize: 12, color: "var(--hf-text-muted)" }
const warn = { fontSize: 12.5, color: "var(--hf-warning-text-deep)", background: "var(--hf-warning-soft-strong)", borderRadius: 8, padding: "8px 10px", margin: "8px 0" }

export function InvoicePaymentsDialog({ url, invoiceNumber, balance, canReverse, onClose, onChanged }: Props) {
  const qc = useQueryClient()
  const { data, isError } = useQuery({ queryKey: ["invoice-payments", url], queryFn: async () => (await apiClient.get(`${url}/payments`)).data as PaymentsOverview })
  const changed = () => { void qc.invalidateQueries({ queryKey: ["invoice-payments", url] }); onChanged() }
  return (
    <Dialog title={`Payments on ${invoiceNumber}`} onClose={onClose}>
      <p style={{ ...small, marginTop: 0 }}>{balance > 0 ? `${rand(balance)} outstanding` : "Paid in full"}</p>
      {isError && <p role="alert" style={{ color: "var(--hf-danger-text)" }}>Could not load the payments. Close this window and try again.</p>}
      {!data && !isError && <p style={small}>Loading…</p>}
      {data && data.payments.map(p => <PaymentRow key={p.id} url={url} payment={p} overview={data} canReverse={canReverse} onChanged={changed} />)}
      {data && balance > 0 && <NewPayment url={url} balance={balance} overview={data} onSaved={() => { changed(); onClose() }} />}
    </Dialog>
  )
}

function NewPayment({ url, balance, overview, onSaved }: { url: string; balance: number; overview: PaymentsOverview; onSaved: () => void }) {
  const today = new Date().toLocaleDateString("en-CA")
  const banks = overview.bankAccounts
  const [f, setF] = useState<PaymentForm>({ amount: String(balance), paidDate: today, bankAccountId: banks.length === 1 ? banks[0].id : "", method: "EFT", reference: "" })
  // One key for each opening of this window: pressing twice, or again after a lost connection, is one payment.
  const [key] = useState(() => crypto.randomUUID())
  const [error, setError] = useState("")
  const set = (k: keyof PaymentForm) => (v: string) => setF(was => ({ ...was, [k]: v }))
  const problem = formProblem(f, balance, today), warning = bankWarning(overview, f.bankAccountId)
  const save = useMutation({
    mutationFn: () => apiClient.post(`${url}/payments`, { amount: Number(f.amount), paidDate: f.paidDate, bankAccountId: f.bankAccountId || null, method: f.method, reference: f.reference.trim() || null, idempotencyKey: key }),
    onSuccess: onSaved, onError: async e => setError(await errorText(e, "Could not record this payment")),
  })
  return (
    <div style={{ display: "grid", gap: 10, marginTop: 12 }}>
      <b style={{ fontSize: 13 }}>New payment</b>
      <TextField label="Amount received" type="number" min="0" step="0.01" value={f.amount} onChange={set("amount")} />
      <TextField label="Received on" type="date" max={today} value={f.paidDate} onChange={set("paidDate")} />
      <SelectField label="Into which bank account" value={f.bankAccountId} onChange={set("bankAccountId")} none="Not chosen" options={banks.map(b => ({ value: b.id, label: b.label }))} />
      <SelectField label="How it was paid" value={f.method} onChange={set("method")} options={METHODS} />
      <TextField label="Reference" value={f.reference} maxLength={100} onChange={set("reference")} />
      {warning && <div role="status" style={warn}>{warning}</div>}
      {problem && <div style={small}>{problem}</div>}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</div>}
      <button type="button" className="hf-btn primary" disabled={!!problem || save.isPending} onClick={() => { setError(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save payment"}</button>
    </div>
  )
}

function PaymentRow({ url, payment: p, overview, canReverse, onChanged }: { url: string; payment: InvoicePayment; overview: PaymentsOverview; canReverse: boolean; onChanged: () => void }) {
  const [reversing, setReversing] = useState(false), [reason, setReason] = useState(""), [bank, setBank] = useState(p.bankAccountId ?? ""), [error, setError] = useState("")
  const waits = !p.reversedAt && !!p.reversalRequestedBy
  const act = useMutation({
    mutationFn: ({ step, body }: { step: string; body?: object }) => apiClient.post(`${url}/payments/${p.id}/${step}`, body ?? {}),
    onSuccess: () => { setReversing(false); setReason(""); onChanged() }, onError: async e => setError(await errorText(e, "Could not do this")),
  })
  const go = (step: string, body?: object) => { setError(""); act.mutate({ step, body }) }
  const button = (text: string, step: () => void, disabled = false): ReactNode => <button type="button" className="hf-btn secondary" disabled={disabled || act.isPending} onClick={step}>{text}</button>
  return (
    <div style={{ borderTop: "1px solid var(--hf-border)", padding: "8px 0", fontSize: 13 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 8 }}>
        <span style={{ textDecoration: p.reversedAt ? "line-through" : undefined }}><b>{rand(p.amount)}</b> on {p.paidOn}{p.reference ? `, ${p.reference}` : ""}</span>
        <span style={small}>{LEDGER[p.ledger]}</span>
      </div>
      {p.recordedByName && <div style={small}>Recorded by {p.recordedByName}</div>}
      {p.reversedAt && <div style={small}>Reversed by {p.reversedByName ?? "—"}: {p.reversalReason}</div>}
      {p.ledger === "PROBLEM" && !waits && (
        <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap" }}>
          {!p.bankAccountId && <SelectField label="Bank account that received it" value={bank} onChange={setBank} none="Not chosen" options={overview.bankAccounts.map(b => ({ value: b.id, label: b.label }))} />}
          {button("Post again", () => go("post", { bankAccountId: bank || null }), !bank)}
        </div>)}
      {waits && (
        <div style={warn}>
          {p.reversalRequestedByName ?? "Somebody"} asked to reverse this: {p.reversalReason}. A second person must approve it.
          {canReverse && <div style={{ display: "flex", gap: 8, marginTop: 6 }}>{button("Approve the reversal", () => go("reversal/approve"))}{button("Keep the payment", () => go("reversal/decline"))}</div>}
        </div>)}
      {canReverse && !p.reversedAt && !waits && !reversing && <div style={{ marginTop: 4 }}>{button("Reverse", () => setReversing(true))}</div>}
      {reversing && (
        <div style={{ display: "grid", gap: 8, marginTop: 6 }}>
          <TextField label="Why is this payment reversed?" value={reason} maxLength={500} onChange={setReason} hint={p.amount > overview.secondPersonAbove ? "A second person must approve this." : "The invoice is open again and the ledger gets an opposite entry."} />
          <div style={{ display: "flex", gap: 8 }}>{button("Reverse the payment", () => go("reverse", { reason: reason.trim() }), !!reasonProblem(reason))}{button("Cancel", () => setReversing(false))}</div>
        </div>)}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
    </div>
  )
}
