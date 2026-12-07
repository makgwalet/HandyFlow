// src/pages/invoicing/dialogs.tsx
//
// The four forms that act on an invoice or schedule: record a payment, log retainer hours, issue a credit note and log
// the hours for a variable-hours cycle. They are used from both the lists and the detail pages, so each one runs its own
// request and tells the caller when it is done. Every form is checked before it is sent.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { AlertTriangle } from "lucide-react"
import { apiClient } from "../../api/client"
import {
  CREDIT_NOTE_APPROVAL_LIMIT, allocateOldestFirst, allocationError, balanceOf, billableHours, creditableQty, creditLinesError, creditLinesTotals, creditNoteError, creditNoteTotals, pickedLines, remainingByLine, cycleHoursError, fmtR, hoursError, num, paymentError, retainerUse, wouldExceed,
  type Invoice, type RecurringSchedule,
} from "./billing.logic"
import { apiMessage, useCustomerNames } from "./queries"
import { Btn, Dialog, Field, Notice, fieldStyle } from "./ui"
import { voidReasonError, voidWarning } from "./voidInvoice.logic"
import { fetchBankAccounts, usableForPayments } from "../../api/bankAccounts"
import { useModule } from "../../hooks/useModule"

const refreshInvoices = (qc: ReturnType<typeof useQueryClient>, id?: string) => {
  qc.invalidateQueries({ queryKey: ["invoices"] })
  if (id) { qc.invalidateQueries({ queryKey: ["invoice", id] }); qc.invalidateQueries({ queryKey: ["credit-notes", id] }); qc.invalidateQueries({ queryKey: ["credit-lines", id] }) }
  qc.invalidateQueries({ queryKey: ["credit-notes-all"] })
}

/** A bank account a payment can be received into (only those linked to a ledger account, so the payment can post). */
interface ReceivingAccount { id: string; bankName: string; accountName: string; accountNumber?: string | null; active?: boolean; accountId?: string | null }

const accountLabel = (b: ReceivingAccount) =>
  `${b.bankName} · ${b.accountName}${b.accountNumber ? ` ···${String(b.accountNumber).slice(-4)}` : ""}`

/**
 * Finance patch F4: the bank accounts this business receives money into. Until now the payment form never said which
 * account received the money, so no invoice payment reached the ledger. Empty when the business keeps no bank accounts in
 * Accounting or the person may not see them; the form then records the payment as before.
 */
export function useReceivingAccounts() {
  // Shared list (seam step 3). A ledger link is needed only when Accounting will post the payment.
  const accounting = useModule("accounting")
  const q = useQuery({
    queryKey: ["receiving-bank-accounts"],
    queryFn: fetchBankAccounts,
    retry: false,
    staleTime: 60_000,
  })
  return usableForPayments((q.data ?? []) as ReceivingAccount[], accounting.isLoading || accounting.on)
}

export function RecordPaymentDialog({ invoice, onClose, onDone }: { invoice: Invoice; onClose: () => void; onDone?: () => void }) {
  const qc = useQueryClient()
  const [f, setF] = useState({ amount: String(balanceOf(invoice)), method: "EFT", reference: "", bank: "" })
  const [err, setErr] = useState("")
  const accounts = useReceivingAccounts()
  const bank = f.bank || (accounts.length === 1 ? accounts[0].id : "")
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/invoices/${invoice.id}/payments`, {
      amountPaid: Number(f.amount), paymentMethod: f.method, reference: f.reference.trim() || undefined,
      bankAccountId: bank || undefined }),
    onSuccess: () => { refreshInvoices(qc, invoice.id); onDone?.(); onClose() },
    onError: (e: any) => setErr(apiMessage(e, "The payment could not be recorded.")),
  })
  const submit = () => {
    const m = paymentError(f.amount, invoice) ?? (accounts.length > 0 && !bank ? "Choose the bank account that received the money." : null)
    if (m) setErr(m); else { setErr(""); save.mutate() }
  }
  return (
    <Dialog title="Record payment" onClose={onClose}
      subtitle={`${invoice.invoiceNumber} · total ${fmtR(invoice.total)} · still owing ${fmtR(balanceOf(invoice))}`}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="success" onClick={submit} disabled={save.isPending}>{save.isPending ? "Saving..." : "Record payment"}</Btn></>}>
      <Field label="Amount received (R)">{id => <input id={id} type="number" min="0.01" step="0.01" value={f.amount} onChange={e => setF({ ...f, amount: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Payment method">{id => (
        <select id={id} value={f.method} onChange={e => setF({ ...f, method: e.target.value })} style={fieldStyle}>
          {["EFT", "CASH", "CARD", "CHEQUE", "OTHER"].map(m => <option key={m}>{m}</option>)}
        </select>)}
      </Field>
      {accounts.length > 0 && (
        <Field label="Received into" hint="The bank account the money arrived in, so the payment reaches the ledger.">{id => (
          <select id={id} value={bank} onChange={e => setF({ ...f, bank: e.target.value })} style={fieldStyle}>
            {accounts.length > 1 && <option value="">Choose an account</option>}
            {accounts.map(b => <option key={b.id} value={b.id}>{accountLabel(b)}</option>)}
          </select>)}
        </Field>
      )}
      <Field label="Reference (optional)" hint="For example the EFT reference from the bank statement.">{id => <input id={id} value={f.reference} onChange={e => setF({ ...f, reference: e.target.value })} style={fieldStyle} />}</Field>
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}

/** The document as it will print, drawn from the server's HTML in a sandboxed frame (no scripts, no outside requests). */
export function DocumentPreviewDialog({ title, path, onClose }: { title: string; path: string; onClose: () => void }) {
  const { data, isLoading, isError } = useQuery<string>({
    queryKey: ["document-preview", path],
    queryFn: async () => (await apiClient.get(path, { responseType: "text", transformResponse: r => r })).data as string,
    staleTime: 0, gcTime: 0, retry: false,
  })
  return (
    <Dialog wide title={title} subtitle="This is how the document will look. Use Download PDF for the file." onClose={onClose} footer={<Btn onClick={onClose}>Close</Btn>}>
      {isLoading && <Notice tone="info">Loading the preview...</Notice>}
      {isError && <Notice tone="bad">The preview could not be loaded.</Notice>}
      {data && <iframe title={`${title} preview`} sandbox="" srcDoc={data} style={{ width: "100%", height: "65vh", border: "1px solid var(--hf-border)", borderRadius: 8, background: "#fff" }} />}
    </Dialog>
  )
}

export function VoidInvoiceDialog({ invoice, onClose, onDone }: { invoice: Invoice; onClose: () => void; onDone?: () => void }) {
  const qc = useQueryClient()
  const [reason, setReason] = useState("")
  const [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/invoices/${invoice.id}/void`, { reason: reason.replace(/\s+/g, " ").trim() }),
    onSuccess: () => { refreshInvoices(qc, invoice.id); onDone?.(); onClose() },
    onError: (e: any) => setErr(apiMessage(e, "The invoice could not be voided.")),
  })
  const submit = () => { const m = voidReasonError(reason); if (m) setErr(m); else { setErr(""); save.mutate() } }
  return (
    <Dialog title="Void invoice" onClose={onClose} subtitle={`${invoice.invoiceNumber} · ${fmtR(invoice.total)}`}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="danger" onClick={submit} disabled={save.isPending}>{save.isPending ? "Voiding..." : "Void invoice"}</Btn></>}>
      <Notice tone="warn">{voidWarning(invoice.status)}</Notice>
      <Field label="Reason">{id => <input id={id} value={reason} onChange={e => setReason(e.target.value)} style={fieldStyle} placeholder="e.g. Issued to the wrong customer" />}</Field>
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}

export function LogHoursDialog({ invoice, onClose, onDone }: { invoice: Invoice; onClose: () => void; onDone?: () => void }) {
  const qc = useQueryClient()
  const [f, setF] = useState({ hours: "", note: "" })
  const [err, setErr] = useState("")
  const use = retainerUse(invoice)
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/invoices/${invoice.id}/hours`, { hours: Number(f.hours), note: f.note.trim() || undefined }),
    onSuccess: () => { refreshInvoices(qc, invoice.id); onDone?.(); onClose() },
    onError: (e: any) => setErr(apiMessage(e, "The hours could not be logged.")),
  })
  const submit = () => { const m = hoursError(f.hours); if (m) setErr(m); else { setErr(""); save.mutate() } }
  return (
    <Dialog title="Log hours" onClose={onClose}
      subtitle={`${invoice.invoiceNumber} · ${use?.consumed ?? 0}h used of ${use?.committed ?? 0}h committed`}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="primary" onClick={submit} disabled={save.isPending}>{save.isPending ? "Saving..." : "Log hours"}</Btn></>}>
      <Field label="Hours worked" hint={`Remaining commitment: ${use?.remaining ?? 0}h`}>{id => <input id={id} type="number" min="0.01" step="0.25" value={f.hours} onChange={e => setF({ ...f, hours: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Note (optional)">{id => <input id={id} value={f.note} onChange={e => setF({ ...f, note: e.target.value })} style={fieldStyle} placeholder="e.g. Dozer on site 07:00 to 13:00" />}</Field>
      {wouldExceed(f.hours, invoice) && <Notice tone="warn"><AlertTriangle size={14} aria-hidden="true" /> This takes the retainer past its committed hours, so it will go into overage.</Notice>}
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}

export function CreditNoteDialog({ invoice, onClose, onDone }: { invoice: Invoice; onClose: () => void; onDone?: () => void }) {
  const qc = useQueryClient()
  const lines = (invoice.lineItems ?? []).filter(l => !!l.id)
  const [mode, setMode] = useState<"amount" | "lines">("amount")
  const [f, setF] = useState({ reason: "", description: "", amount: "", vatRate: "15" })
  const [qty, setQty] = useState<Record<string, string>>({})
  const [err, setErr] = useState("")
  const { data: creditRows } = useQuery({
    queryKey: ["credit-lines", invoice.id], enabled: lines.length > 0,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/invoices/${invoice.id}/credit-lines`); return r.data?.data ?? r.data },
  })
  const left = remainingByLine(creditRows)
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/invoices/${invoice.id}/credit-notes`, mode === "lines"
      ? { reason: f.reason.trim(), description: f.description.trim() || undefined, lines: pickedLines(lines, qty) }
      : { reason: f.reason.trim(), description: f.description.trim() || undefined, amount: Number(f.amount), vatRate: Number(f.vatRate || 15) }),
    onSuccess: () => { refreshInvoices(qc, invoice.id); onDone?.(); onClose() },
    onError: (e: any) => setErr(apiMessage(e, "The credit note could not be issued.")),
  })
  const t = mode === "lines" ? creditLinesTotals(lines, qty) : creditNoteTotals(f.amount, f.vatRate)
  const submit = () => {
    const m = mode === "lines" ? creditLinesError(f.reason, lines, qty, left) : creditNoteError(f.reason, f.amount, f.vatRate)
    if (m) setErr(m); else { setErr(""); save.mutate() }
  }
  return (
    <Dialog title="Issue credit note" onClose={onClose} subtitle={`${invoice.invoiceNumber} · invoice total ${fmtR(invoice.total)}`}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="danger" onClick={submit} disabled={save.isPending}>{save.isPending ? "Issuing..." : "Issue credit note"}</Btn></>}>
      <Field label="Reason">{id => <input id={id} value={f.reason} onChange={e => setF({ ...f, reason: e.target.value })} style={fieldStyle} placeholder="e.g. Overcharged for materials" />}</Field>
      {lines.length > 0 && (
        <div role="group" aria-label="What to credit" style={{ display: "flex", gap: 8 }}>
          <Btn small variant={mode === "amount" ? "primary" : undefined} onClick={() => { setMode("amount"); setErr("") }}>An amount</Btn>
          <Btn small variant={mode === "lines" ? "primary" : undefined} onClick={() => { setMode("lines"); setErr("") }}>Invoice lines</Btn>
        </div>)}
      {mode === "amount" ? (
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
          <Field label="Amount (R, excluding VAT)">{id => <input id={id} type="number" min="0.01" step="0.01" value={f.amount} onChange={e => setF({ ...f, amount: e.target.value })} style={fieldStyle} />}</Field>
          <Field label="VAT rate (%)">{id => <input id={id} type="number" min="0" max="100" step="0.5" value={f.vatRate} onChange={e => setF({ ...f, vatRate: e.target.value })} style={fieldStyle} />}</Field>
        </div>
      ) : (
        <div style={{ display: "grid", gap: 8 }}>
          {lines.map(l => (
            <div key={l.id} style={{ display: "grid", gridTemplateColumns: "1fr 110px", gap: 10, alignItems: "center" }}>
              <div style={{ fontSize: 13, overflowWrap: "anywhere" }}>{l.description} <span style={{ color: "var(--hf-text-muted)" }}>· invoiced {num(l.quantity)} · {fmtR(l.lineTotal)}{creditableQty(l, left) < num(l.quantity) && ` · ${creditableQty(l, left) <= 0 ? "already credited in full" : `${creditableQty(l, left)} left to credit`}`}</span></div>
              <input type="number" min="0" max={creditableQty(l, left)} disabled={creditableQty(l, left) <= 0} step="any" value={qty[l.id!] ?? ""} aria-label={`Quantity to credit: ${l.description}`}
                onChange={e => setQty({ ...qty, [l.id!]: e.target.value })} style={fieldStyle} />
            </div>))}
        </div>)}
      <Field label="Description (optional)">{id => <input id={id} value={f.description} onChange={e => setF({ ...f, description: e.target.value })} style={fieldStyle} />}</Field>
      {t.subtotal > 0 && <Notice tone="info">Credit of {fmtR(t.subtotal)} plus {fmtR(t.vat)} VAT: {fmtR(t.total)} in total.</Notice>}
      {t.total >= CREDIT_NOTE_APPROVAL_LIMIT && <Notice tone="warn">Credit notes of {fmtR(CREDIT_NOTE_APPROVAL_LIMIT)} or more wait for someone else to approve them before they take effect.</Notice>}
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}

export function CycleHoursDialog({ schedule, onClose, onDone }: { schedule: RecurringSchedule; onClose: () => void; onDone?: () => void }) {
  const qc = useQueryClient()
  const [f, setF] = useState({ actualHours: "", periodLabel: "", operatorNotes: "" })
  const [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/recurring-schedules/${schedule.id}/log-cycle-hours`, {
      actualHours: Number(f.actualHours), periodLabel: f.periodLabel.trim(), operatorNotes: f.operatorNotes.trim() || undefined }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["recurring-schedules"] }); qc.invalidateQueries({ queryKey: ["recurring", schedule.id] })
      qc.invalidateQueries({ queryKey: ["invoices"] }); onDone?.(); onClose()
    },
    onError: (e: any) => setErr(apiMessage(e, "The hours could not be logged.")),
  })
  const min = num(schedule.minimumHoursPerCycle)
  const billed = billableHours(f.actualHours, schedule.minimumHoursPerCycle)
  const submit = () => { const m = cycleHoursError(f.actualHours, f.periodLabel); if (m) setErr(m); else { setErr(""); save.mutate() } }
  return (
    <Dialog title="Log cycle hours" onClose={onClose} subtitle={`${schedule.title} · minimum ${min}h a cycle at ${fmtR(schedule.ratePerHour)} an hour`}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="primary" onClick={submit} disabled={save.isPending}>{save.isPending ? "Saving..." : "Log hours and invoice"}</Btn></>}>
      <Field label="Actual hours worked" hint={`At least ${min}h is billed whatever was worked.`}>{id => <input id={id} type="number" min="0" step="0.25" value={f.actualHours} onChange={e => setF({ ...f, actualHours: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Period">{id => <input id={id} value={f.periodLabel} onChange={e => setF({ ...f, periodLabel: e.target.value })} style={fieldStyle} placeholder="e.g. June 2026" />}</Field>
      <Field label="Notes (optional)">{id => <input id={id} value={f.operatorNotes} onChange={e => setF({ ...f, operatorNotes: e.target.value })} style={fieldStyle} placeholder="e.g. Down 3 days for a scheduled service" />}</Field>
      {f.actualHours.trim() !== "" && Number(f.actualHours) < min && <Notice tone="warn"><AlertTriangle size={14} aria-hidden="true" /> Below the minimum, so the invoice bills {billed}h, not {f.actualHours}h.</Notice>}
      {f.actualHours.trim() !== "" && <Notice tone="info">This creates an issued invoice for {billed}h at {fmtR(schedule.ratePerHour)}.</Notice>}
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}

// ── Finance patch F8: money from a customer, spread over their invoices; the rest stays as their credit ──

interface OpenInvoiceRow { id: string; invoiceNumber: string; dueDate: string | null; balanceDue: number }
interface CustomerAccount { customerId: string; owed: number; creditAvailable: number; openInvoices: OpenInvoiceRow[]; creditReceipts: { id: string; receiptNumber: string; available: number }[] }

export function useCustomerAccount(customerId: string | null | undefined) {
  return useQuery<CustomerAccount>({
    queryKey: ["customer-account", customerId], enabled: !!customerId,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/customers/${customerId}/account`); return r.data?.data ?? r.data },
  })
}

export function ReceivePaymentDialog({ onClose, onDone, customerId: fixedCustomer }: { onClose: () => void; onDone?: () => void; customerId?: string }) {
  const qc = useQueryClient()
  const names = useCustomerNames()
  const accounts = useReceivingAccounts()
  const today = new Date().toISOString().slice(0, 10)
  const [f, setF] = useState({ customerId: fixedCustomer ?? "", amount: "", receivedOn: today, method: "EFT", reference: "", bank: "", notes: "" })
  const [alloc, setAlloc] = useState<Record<string, number> | null>(null)
  const [err, setErr] = useState("")
  const account = useCustomerAccount(f.customerId || null)
  const open = account.data?.openInvoices ?? []
  const amount = Number(f.amount) || 0
  const allocations = alloc ?? allocateOldestFirst(amount, open)
  const allocated = Object.values(allocations).reduce((a, b) => a + (Number(b) || 0), 0)
  const keptAsCredit = Math.max(0, Math.round((amount - allocated) * 100) / 100)
  const bank = f.bank || (accounts.length === 1 ? accounts[0].id : "")

  const save = useMutation({
    mutationFn: () => apiClient.post("/api/v1/invoicing/receipts", {
      customerId: f.customerId, amount, receivedOn: f.receivedOn, method: f.method, reference: f.reference.trim() || undefined,
      bankAccountId: bank || undefined, notes: f.notes.trim() || undefined,
      allocations: open.filter(o => (allocations[o.id] ?? 0) > 0).map(o => ({ invoiceId: o.id, amount: allocations[o.id] })),
    }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["invoices"] }); qc.invalidateQueries({ queryKey: ["customer-account"] })
      qc.invalidateQueries({ queryKey: ["invoice"] }); onDone?.(); onClose()
    },
    onError: (e: any) => setErr(apiMessage(e, "The payment could not be recorded.")),
  })
  const submit = () => {
    const m = !f.customerId ? "Choose the customer the money came from."
      : allocationError(amount, allocations, open) ?? (accounts.length > 0 && !bank ? "Choose the bank account that received the money." : null)
    if (m) setErr(m); else { setErr(""); save.mutate() }
  }
  const customerOptions = Object.entries(names).sort((a, b) => a[1].localeCompare(b[1]))

  return (
    <Dialog title="Receive payment" onClose={onClose}
      subtitle="Money from a customer: settle their invoices, and keep anything left as their credit."
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="success" onClick={submit} disabled={save.isPending}>{save.isPending ? "Saving..." : "Record payment"}</Btn></>}>
      {!fixedCustomer && (
        <Field label="Customer">{id => (
          <select id={id} value={f.customerId} onChange={e => { setF({ ...f, customerId: e.target.value }); setAlloc(null) }} style={fieldStyle}>
            <option value="">Choose a customer</option>
            {customerOptions.map(([cid, n]) => <option key={cid} value={cid}>{n}</option>)}
          </select>)}
        </Field>
      )}
      <Field label="Amount received (R)">{id => <input id={id} type="number" min="0.01" step="0.01" value={f.amount} onChange={e => { setF({ ...f, amount: e.target.value }); setAlloc(null) }} style={fieldStyle} />}</Field>
      <Field label="Date received">{id => <input id={id} type="date" max={today} value={f.receivedOn} onChange={e => setF({ ...f, receivedOn: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Payment method">{id => (
        <select id={id} value={f.method} onChange={e => setF({ ...f, method: e.target.value })} style={fieldStyle}>
          {["EFT", "CASH", "CARD", "CHEQUE", "OTHER"].map(m => <option key={m}>{m}</option>)}
        </select>)}
      </Field>
      {accounts.length > 0 && (
        <Field label="Received into">{id => (
          <select id={id} value={bank} onChange={e => setF({ ...f, bank: e.target.value })} style={fieldStyle}>
            {accounts.length > 1 && <option value="">Choose an account</option>}
            {accounts.map(b => <option key={b.id} value={b.id}>{accountLabel(b)}</option>)}
          </select>)}
        </Field>
      )}
      <Field label="Reference (optional)">{id => <input id={id} value={f.reference} onChange={e => setF({ ...f, reference: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Note (optional)" hint="For a deposit before invoicing, say what it is for; it stays as credit until an invoice uses it.">{id => <input id={id} value={f.notes} onChange={e => setF({ ...f, notes: e.target.value })} style={fieldStyle} placeholder="e.g. Deposit for quote QT-0012" />}</Field>
      {f.customerId && (
        <div role="group" aria-label="Allocate to invoices" style={{ marginTop: 8 }}>
          <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 6 }}>
            Settle invoices{account.data ? ` · ${fmtR(account.data.owed)} owing` : ""}
          </div>
          {account.isLoading ? <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Loading invoices...</div>
            : open.length === 0 ? <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>No open invoices; the whole amount is kept as credit.</div>
            : open.map(o => (
              <label key={o.id} style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 13, marginBottom: 6 }}>
                <span style={{ flex: 1 }}>{o.invoiceNumber} <span style={{ color: "var(--hf-text-faint)" }}>owes {fmtR(o.balanceDue)}</span></span>
                <input aria-label={`Allocate to ${o.invoiceNumber}`} type="number" min="0" step="0.01" value={allocations[o.id] ?? ""}
                  onChange={e => setAlloc({ ...allocations, [o.id]: Number(e.target.value) || 0 })} style={{ ...fieldStyle, width: 120 }} />
              </label>
            ))}
          {amount > 0 && <Notice tone={keptAsCredit > 0 ? "info" : "ok"}>{keptAsCredit > 0 ? `${fmtR(keptAsCredit)} will be kept as the customer's credit.` : "The full amount settles invoices."}</Notice>}
        </div>
      )}
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}

// ── Finance patch F9: paying customer credit back ──

export interface CreditSource { id: string; receiptNumber: string; available: number }

export function RefundDialog({ credits, onClose, onDone }: { credits: CreditSource[]; onClose: () => void; onDone?: () => void }) {
  const qc = useQueryClient()
  const accounts = useReceivingAccounts()
  const usable = credits.filter(c => Number(c.available) > 0)
  const [f, setF] = useState({ receiptId: usable[0]?.id ?? "", amount: String(usable[0]?.available ?? ""), bank: "", reference: "", reason: "" })
  const [err, setErr] = useState("")
  const [sentForApproval, setSentForApproval] = useState(false)
  const chosen = usable.find(c => c.id === f.receiptId)
  const bank = f.bank || (accounts.length === 1 ? accounts[0].id : "")
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/receipts/${f.receiptId}/refunds`, {
      amount: Number(f.amount), bankAccountId: bank, reference: f.reference.trim() || undefined, reason: f.reason.trim() }),
    onSuccess: (res: any) => {
      qc.invalidateQueries({ queryKey: ["customer-account"] }); qc.invalidateQueries({ queryKey: ["invoice-credit"] }); qc.invalidateQueries({ queryKey: ["pending-refunds"] })
      onDone?.()
      // The newest refund on the receipt tells us whether it was paid at once or is waiting for a second person.
      const refunds: { status?: string }[] = res?.data?.data?.refunds ?? []
      if (refunds.length > 0 && refunds[refunds.length - 1].status === "PENDING") setSentForApproval(true); else onClose()
    },
    onError: (e: any) => setErr(apiMessage(e, "The refund could not be recorded.")),
  })
  const submit = () => {
    const a = Number(f.amount)
    const m = !chosen ? "Choose the credit to refund."
      : !(a > 0) ? "Enter the amount to refund."
      : a > Number(chosen.available) + 0.005 ? `Only ${fmtR(chosen.available)} of this credit is left.`
      : !bank ? "Choose the bank account the refund is paid from."
      : f.reason.trim().length < 5 ? "Say why the money is refunded."
      : null
    if (m) setErr(m); else { setErr(""); save.mutate() }
  }
  if (sentForApproval) {
    return (
      <Dialog title="Refund sent for approval" onClose={onClose} footer={<Btn variant="primary" onClick={onClose}>Close</Btn>}>
        <Notice tone="info">A refund pays money out of the business, so someone else with refund permission has to approve it before it is paid. The credit is held back until then.</Notice>
      </Dialog>
    )
  }
  return (
    <Dialog title="Refund credit" onClose={onClose} subtitle="Pay customer credit back. It is posted from the bank account you choose."
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="danger" onClick={submit} disabled={save.isPending}>{save.isPending ? "Saving..." : "Record refund"}</Btn></>}>
      {usable.length > 1 && (
        <Field label="Credit">{id => (
          <select id={id} value={f.receiptId} onChange={e => { const c = usable.find(x => x.id === e.target.value); setF({ ...f, receiptId: e.target.value, amount: String(c?.available ?? "") }) }} style={fieldStyle}>
            {usable.map(c => <option key={c.id} value={c.id}>{c.receiptNumber} · {fmtR(c.available)} left</option>)}
          </select>)}
        </Field>
      )}
      <Field label="Amount to refund (R)">{id => <input id={id} type="number" min="0.01" step="0.01" value={f.amount} onChange={e => setF({ ...f, amount: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Paid from">{id => (
        <select id={id} value={bank} onChange={e => setF({ ...f, bank: e.target.value })} style={fieldStyle}>
          {accounts.length !== 1 && <option value="">Choose an account</option>}
          {accounts.map(b => <option key={b.id} value={b.id}>{accountLabel(b)}</option>)}
        </select>)}
      </Field>
      <Field label="Reference (optional)">{id => <input id={id} value={f.reference} onChange={e => setF({ ...f, reference: e.target.value })} style={fieldStyle} />}</Field>
      <Field label="Reason">{id => <input id={id} value={f.reason} onChange={e => setF({ ...f, reason: e.target.value })} style={fieldStyle} placeholder="e.g. Order cancelled, deposit returned" />}</Field>
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}
