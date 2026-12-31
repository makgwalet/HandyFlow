// src/pages/ap/CancelBill.tsx — cancelling a supplier bill: the reason, the second person for an approved one, and old cancellations that still count in the ledger.
import { useId, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Dialog } from "../../components/ui/Dialog"
import { FactTable } from "../../components/ui/FactTable"

interface Line { accountCode: string; accountName: string; debit: number; credit: number }
interface Counted {
  billId: string; billNumber: string; supplierName: string; totalAmount: number; vatAmount: number; journalNumber: string; journalDate: string
  waitingReversal: string | null; vatDeclared: boolean; correctionDate: string; correction: Line[]
}
interface BillLike { billNumber: string; supplierName: string; status: string; cancelReason?: string | null; cancelWaiting?: boolean; cancelledAt?: string | null }

const rand = (n: number) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const day = (d: string) => new Date(`${d.slice(0, 10)}T12:00:00`).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const said = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "That did not work. Please try again."
const box: React.CSSProperties = { width: "100%", padding: "10px 14px", background: "var(--hf-warning-soft)", border: "1px solid var(--hf-warning-border)", borderRadius: 9, fontSize: 13, color: "var(--hf-warning-text)" }

const MIN_REASON = 5

export function CancelBillModal({ bill, approved, busy, error, onConfirm, onClose }: { bill: BillLike; approved: boolean; busy: boolean; error: unknown; onConfirm: (reason: string) => void; onClose: () => void }) {
  const [reason, setReason] = useState(""), id = useId(), ok = reason.trim().length >= MIN_REASON
  return (
    <Dialog title={`Cancel bill ${bill.billNumber}?`} onClose={onClose} busy={busy} actions={<>
      <button type="button" className="hf-btn secondary" onClick={onClose} disabled={busy}>Go back</button>
      <button type="submit" form={`${id}-f`} className="hf-btn primary" disabled={!ok || busy}>{approved ? "Ask to cancel" : "Cancel bill"}</button>
    </>}>
      <form id={`${id}-f`} onSubmit={e => { e.preventDefault(); if (ok && !busy) onConfirm(reason.trim()) }}>
        <p style={{ fontSize: 13, lineHeight: 1.6, margin: "0 0 14px" }}>
          {approved ? `This bill from ${bill.supplierName} is approved, so it is in the ledger. A second person has to agree. Then its cost and VAT are taken out again, dated on that day.`
            : `This bill from ${bill.supplierName} is not approved yet. It is cancelled at once and cannot be opened again.`}
        </p>
        <label htmlFor={id} style={{ fontSize: 13, fontWeight: 600 }}>Reason</label>
        <textarea id={id} rows={3} maxLength={500} value={reason} onChange={e => setReason(e.target.value)}
          style={{ width: "100%", boxSizing: "border-box", marginTop: 6, padding: 10, borderRadius: 8, border: "1px solid var(--hf-border-strong)", background: "var(--hf-surface)", color: "inherit", font: "inherit", fontSize: 13 }} />
        {!!error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, margin: "10px 0 0" }}>{said(error)}</p>}
      </form>
    </Dialog>
  )
}

/** On a bill that somebody asked to cancel; on a cancelled one, why. */
export function CancelWaiting({ bill, canAgree, canKeep, busy, error, onAgree, onKeep }: { bill: BillLike; canAgree: boolean; canKeep: boolean; busy: boolean; error: unknown; onAgree: () => void; onKeep: () => void }) {
  if (bill.status === "CANCELLED") return bill.cancelReason ? <div style={{ ...box, background: "var(--hf-surface-muted)", borderColor: "var(--hf-border)", color: "var(--hf-text-muted)" }}>Cancelled{bill.cancelledAt ? ` on ${day(bill.cancelledAt)}` : ""}: {bill.cancelReason}</div> : null
  if (!bill.cancelWaiting) return null
  return (
    <div style={box}>
      <strong>Somebody asked to cancel this bill</strong>
      <div style={{ margin: "4px 0 0" }}>{bill.cancelReason}</div>
      <div style={{ margin: "4px 0 0" }}>It is not paid or put in a batch until a second person decides.</div>
      {!!error && <p role="alert" style={{ color: "var(--hf-danger-text)", margin: "8px 0 0" }}>{said(error)}</p>}
      <div style={{ display: "flex", flexWrap: "wrap", gap: 8, marginTop: 10 }}>
        {canAgree && <button type="button" className="hf-btn primary" disabled={busy} onClick={onAgree}>Agree and cancel the bill</button>}
        {canKeep && <button type="button" className="hf-btn secondary" disabled={busy} onClick={onKeep}>Keep the bill</button>}
      </div>
    </div>
  )
}

/** Bills cancelled before cancelling corrected the ledger. Shows what is wrong; the correction is made under Accounting. */
export function CancelledWithJournal() {
  const { data = [] } = useQuery<Counted[]>({ queryKey: ["ap-cancelled-with-journal"], retry: false, queryFn: async () => { const r = await apiClient.get("/api/v1/ap/reports/cancelled-with-journal"); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] } })
  if (data.length === 0) return null
  return (
    <details style={{ ...box, marginBottom: 14 }}>
      <summary style={{ cursor: "pointer", fontWeight: 600 }}>{data.length === 1 ? "1 cancelled bill still counts" : `${data.length} cancelled bills still count`} in the ledger</summary>
      <p style={{ margin: "8px 0" }}>Their cost, VAT and creditor were not taken out when they were cancelled. Nothing has been posted: let your accountant check each one and reverse its journal under Accounting, Journal entries.</p>
      <ul style={{ margin: 0, paddingLeft: 18 }}>
        {data.map(b => (
          <li key={b.billId} style={{ marginBottom: 12 }}>
            <strong>{b.supplierName}, {b.billNumber}</strong>: {rand(b.totalAmount)}, journal {b.journalNumber} of {day(b.journalDate)}
            {b.waitingReversal && <div>Reversal {b.waitingReversal} is waiting to be posted.</div>}
            {b.vatDeclared && <div>Its VAT ({rand(b.vatAmount)}) is in a VAT period that is closed. Decide with your accountant how to correct that first.</div>}
            <FactTable caption={`Correction for ${b.billNumber}, dated ${day(b.correctionDate)}`} columns={[{ title: "Account" }, { title: "Debit", number: true }, { title: "Credit", number: true }]}
              rows={b.correction.map((l, i) => ({ key: String(i), cells: [`${l.accountCode} ${l.accountName}`, Number(l.debit) ? rand(l.debit) : "", Number(l.credit) ? rand(l.credit) : ""] }))} />
          </li>
        ))}
      </ul>
    </details>
  )
}
