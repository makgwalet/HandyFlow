// A lease's account: every charge, payment, credit and reversal with the running balance; take a payment, add a charge or credit,
// reverse a mistake, print or email the statement. The old Payments section stays for the month-by-month rent view.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { propertyApi, pdfPath, isPending, type TxRow } from "../../api/propertyLedger.api"
import { fetchBankAccounts } from "../../api/bankAccounts"
import { downloadFile } from "../agriculture/agDownload"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, day, parseAmount, CHARGE_LABEL, CHARGE_TYPES } from "./format"
import { todayLocal } from "./dateHelpers"
import LeasePicker, { type LeaseLite } from "./LeasePicker"
import { Btn, Tile, Pill, Banner, Empty, Field, Modal, Table, th, td, num, inp } from "./ui"

type Dialog = null | { kind: "receipt" | "charge" | "credit" | "reverse"; tx?: TxRow }

export default function LedgerTab({ initialLeaseId }: { initialLeaseId?: string }) {
  const qc = useQueryClient()
  const canManage = usePermission("PROPERTY_FINANCE")
  const [lease, setLease] = useState<LeaseLite | null>(null)
  const [leaseId, setLeaseId] = useState<string | undefined>(initialLeaseId)
  const id = lease?.id ?? leaseId
  const [dialog, setDialog] = useState<Dialog>(null)

  const ledger = useQuery({ queryKey: ["property-ledger", id], enabled: !!id, queryFn: () => propertyApi.ledger(id!) })
  const messages = useQuery({ queryKey: ["property-messages", id], enabled: !!id, queryFn: () => propertyApi.messages(id!) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["property-ledger", id] }); qc.invalidateQueries({ queryKey: ["property-messages", id] }); qc.invalidateQueries({ queryKey: ["property-arrears"] }) }
  const emailStatement = useMutation({
    mutationFn: () => propertyApi.sendStatement(id!),
    onSuccess: () => { toast.success("Statement emailed."); refresh() },
    onError: e => toast.error(errorMessage(e, "The email could not be sent.")),
  })
  const L = ledger.data
  const open = (L?.rows ?? []).filter(r => r.type === "CHARGE" && !r.reversed && (r.owing ?? 0) > 0)

  return (
    <div style={{ display: "flex", gap: 16, flexWrap: "wrap", alignItems: "flex-start" }}>
      <LeasePicker value={id} onChange={l => { setLease(l); setLeaseId(l.id) }} />
      <div style={{ flex: "1 1 520px", minWidth: 0 }}>
        {!id && <Empty>Choose a tenant to see their account.</Empty>}
        {id && ledger.isError && <Banner tone="bad">{errorMessage(ledger.error, "Could not load the account.")}</Banner>}
        {L && (
          <>
            <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
              <Tile label="Balance" value={money(L.balance)} tone={L.balance > 0 ? "warn" : "ok"} sub={L.balance > 0 ? "Tenant owes" : L.balance < 0 ? "In credit" : "Paid up"} />
              <Tile label="Overdue" value={money(L.overdue)} tone={L.overdue > 0 ? "bad" : undefined} />
              <Tile label="Unmatched credit" value={money(L.credit)} />
            </div>
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 14 }}>
              <Btn disabled={!canManage} onClick={() => setDialog({ kind: "receipt" })}>Take payment</Btn>
              <Btn kind="ghost" disabled={!canManage} onClick={() => setDialog({ kind: "charge" })}>Add charge</Btn>
              <Btn kind="ghost" disabled={!canManage || open.length === 0} onClick={() => setDialog({ kind: "credit" })}>Give credit</Btn>
              <Btn kind="ghost" onClick={() => downloadFile(pdfPath.statement(id!), {}, "Statement.pdf")}>Statement PDF</Btn>
              <Btn kind="ghost" disabled={!canManage || emailStatement.isPending} onClick={() => emailStatement.mutate()}>{emailStatement.isPending ? "Sending…" : "Email statement"}</Btn>
            </div>
            {L.rows.length === 0 ? <Empty>Nothing on this account yet. Run billing to charge the rent.</Empty> : (
              <Table>
                <thead><tr><th style={th}>Date</th><th style={th}>What</th><th style={{ ...th, ...num }}>Charge</th><th style={{ ...th, ...num }}>Paid / credit</th><th style={{ ...th, ...num }}>Balance</th><th style={th}></th></tr></thead>
                <tbody>{[...L.rows].reverse().map(r => <Row key={r.id} r={r} leaseId={id!} canManage={canManage} onReverse={() => setDialog({ kind: "reverse", tx: r })} />)}</tbody>
              </Table>
            )}
            <h4 style={{ margin: "22px 0 6px", fontSize: 14 }}>Emails sent</h4>
            {(messages.data ?? []).length === 0 ? <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>None yet.</div> : (
              <ul style={{ margin: 0, paddingLeft: 18, fontSize: 13 }}>
                {messages.data!.slice(0, 8).map(m => <li key={m.id}>{day(m.at)}: {m.subject} <Pill tone={m.status === "SENT" ? "ok" : "bad"}>{m.status === "SENT" ? "Sent" : "Failed"}</Pill></li>)}
              </ul>
            )}
          </>
        )}
      </div>
      {dialog && id && L && <TxDialog dialog={dialog} leaseId={id} open={open} onClose={() => setDialog(null)} onDone={() => { setDialog(null); refresh() }} />}
    </div>
  )
}

function Row({ r, leaseId, canManage, onReverse }: { r: TxRow; leaseId: string; canManage: boolean; onReverse: () => void }) {
  const isCharge = r.type === "CHARGE"
  const label = r.description ?? (isCharge ? CHARGE_LABEL[r.chargeType ?? ""] ?? "Charge" : r.type === "RECEIPT" ? "Payment" : r.type === "CREDIT" ? "Credit" : "Reversal")
  const up = r.runningBalance !== undefined
  return (
    <tr style={{ opacity: r.reversed ? 0.55 : 1 }}>
      <td style={td}>{day(r.date)}</td>
      <td style={{ ...td, textDecoration: r.reversed ? "line-through" : undefined }}>{label}
        {r.invoiceNumber && <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{r.invoiceNumber}</div>}
        {r.reason && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{r.reason}</div>}
        {isCharge && !r.reversed && (r.owing ?? 0) > 0 && r.dueDate && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Due {day(r.dueDate)}, {money(r.owing)} open</div>}
        {r.reversed && <Pill>Reversed</Pill>}
      </td>
      <td style={{ ...td, ...num }}>{isCharge ? money(r.amount) : ""}</td>
      <td style={{ ...td, ...num }}>{!isCharge && r.type !== "REVERSAL" ? money(r.amount) : ""}</td>
      <td style={{ ...td, ...num }}>{up ? <strong>{money(r.runningBalance)}</strong> : ""}</td>
      <td style={{ ...td, whiteSpace: "nowrap" }}>
        {isCharge && !r.reversed && <button style={link} onClick={() => downloadFile(pdfPath.invoice(leaseId, r.id), {}, "Invoice.pdf")}>Invoice</button>}
        {r.type === "RECEIPT" && !r.reversed && <button style={link} onClick={() => downloadFile(pdfPath.receipt(leaseId, r.id), {}, "Receipt.pdf")}>Receipt</button>}
        {canManage && !r.reversed && (r.type === "CHARGE" || r.type === "RECEIPT" || r.type === "CREDIT") && <button style={{ ...link, color: "var(--hf-danger-text)" }} onClick={onReverse}>Reverse</button>}
      </td>
    </tr>
  )
}
const link: React.CSSProperties = { border: "none", background: "none", color: "var(--hf-primary)", cursor: "pointer", fontSize: 12, fontWeight: 600, padding: "2px 6px" }

function TxDialog({ dialog, leaseId, open, onClose, onDone }: { dialog: NonNullable<Dialog>; leaseId: string; open: ReturnType<() => TxRow[]>; onClose: () => void; onDone: () => void }) {
  const [amount, setAmount] = useState(""); const [date, setDate] = useState(todayLocal()); const [method, setMethod] = useState("EFT")
  const [reference, setReference] = useState(""); const [bank, setBank] = useState(""); const [chargeId, setChargeId] = useState("")
  const [type, setType] = useState("OTHER"); const [desc, setDesc] = useState(""); const [reason, setReason] = useState(""); const [vat, setVat] = useState("")
  const banks = useQuery({ queryKey: ["bank-accounts-options"], queryFn: fetchBankAccounts, staleTime: 60_000, enabled: dialog.kind === "receipt" })
  const active = (banks.data ?? []).filter(b => b.active !== false)
  const amt = parseAmount(amount)
  const k = dialog.kind

  const save = useMutation({
    mutationFn: async () => {
      if (k === "receipt") return propertyApi.receive(leaseId, { amount: amt!, paidDate: date, method, reference: reference || undefined, bankAccountId: bank || undefined, chargeId: chargeId || undefined })
      if (k === "charge") return propertyApi.charge(leaseId, { chargeType: type, description: desc.trim(), amount: amt!, dueDate: date, vatTreatment: vat || undefined })
      if (k === "credit") return propertyApi.credit(leaseId, { chargeId, amount: amt!, reason: reason.trim() })
      return propertyApi.reverse(leaseId, dialog.tx!.id, reason.trim())
    },
    onSuccess: r => { toast.success(isPending(r) ? "Sent for approval. A second person must approve it before it is done." : "Saved."); onDone() },
    onError: e => toast.error(errorMessage(e, "That did not save.")),
  })
  const valid = k === "reverse" ? reason.trim().length > 2
    : k === "receipt" ? amt !== null && !!date && (active.length <= 1 || !!bank)
    : k === "charge" ? amt !== null && desc.trim().length > 1 && !!date
    : amt !== null && !!chargeId && reason.trim().length > 2
  const title = k === "receipt" ? "Take payment" : k === "charge" ? "Add charge" : k === "credit" ? "Give credit" : "Reverse this entry"
  return (
    <Modal title={title} onClose={onClose}>
      {k === "reverse" && <Banner tone="warn">Reversing keeps the original on the account, crossed out, and posts the opposite entry. Say why.</Banner>}
      {k !== "reverse" && <Field label={k === "charge" ? "Amount (before VAT)" : "Amount"}><input aria-label="Amount" inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} style={inp} placeholder="0.00" /></Field>}
      {k === "receipt" && <>
        <Field label="Date paid"><input type="date" value={date} max={todayLocal()} onChange={e => setDate(e.target.value)} style={inp} /></Field>
        <Field label="Method"><select value={method} onChange={e => setMethod(e.target.value)} style={inp}>{["EFT", "CASH", "CARD", "DEBIT_ORDER", "OTHER"].map(m => <option key={m}>{m}</option>)}</select></Field>
        {active.length > 1 && <Field label="Paid into"><select value={bank} onChange={e => setBank(e.target.value)} style={inp}><option value="">Choose the bank account</option>{active.map(b => <option key={b.id} value={b.id}>{b.bankName} {b.accountName}</option>)}</select></Field>}
        <Field label="Reference" hint="Optional. What the tenant put on the payment."><input value={reference} onChange={e => setReference(e.target.value)} style={inp} /></Field>
        {open.length > 0 && <Field label="Pay off" hint="Leave on automatic to settle the oldest first."><select value={chargeId} onChange={e => setChargeId(e.target.value)} style={inp}><option value="">Automatic (oldest first)</option>{open.map(c => <option key={c.id} value={c.id}>{c.description} · {money(c.owing)}</option>)}</select></Field>}
      </>}
      {k === "charge" && <>
        <Field label="Type"><select value={type} onChange={e => setType(e.target.value)} style={inp}>{CHARGE_TYPES.map(t => <option key={t} value={t}>{CHARGE_LABEL[t]}</option>)}</select></Field>
        <Field label="Description"><input value={desc} onChange={e => setDesc(e.target.value)} style={inp} maxLength={200} /></Field>
        <Field label="Due date"><input type="date" value={date} onChange={e => setDate(e.target.value)} style={inp} /></Field>
        <Field label="VAT" hint="Leave on the lease default unless this charge differs."><select value={vat} onChange={e => setVat(e.target.value)} style={inp}><option value="">Lease default</option><option value="EXEMPT">No VAT</option><option value="STANDARD">Add VAT</option></select></Field>
      </>}
      {k === "credit" && <Field label="Credit against"><select value={chargeId} onChange={e => setChargeId(e.target.value)} style={inp}><option value="">Choose a charge</option>{open.map(c => <option key={c.id} value={c.id}>{c.description} · {money(c.owing)} open</option>)}</select></Field>}
      {(k === "credit" || k === "reverse") && <Field label="Reason"><input value={reason} onChange={e => setReason(e.target.value)} style={inp} maxLength={300} /></Field>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 6 }}>
        <Btn kind="ghost" onClick={onClose}>Cancel</Btn>
        <Btn disabled={!valid || save.isPending} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save"}</Btn>
      </div>
    </Modal>
  )
}
