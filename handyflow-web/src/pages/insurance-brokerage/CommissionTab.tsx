// What the brokerage has earned in commission and what is still to be paid. Invoices are raised by activating or renewing a
// policy; here they are only read and settled.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, Stat, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { paymentProblem } from "../insurance/insurance.logic"
import { Input, Pager, Pick, money } from "../insurance/parts"
import { BASE, pageOf, useLookups } from "./lookups"
import { COMMISSION_TONE as TONE, bankAccountLabel, creditPrefill, creditProblem } from "./commission.logic"
import VatSetting from "./VatSetting"
import AgreementsPanel from "./AgreementsPanel"
import StatementsPanel from "./StatementsPanel"

interface Inv { creditedAmount?: number; id: string; clientId: string; policyId: string; invoiceNumber: string; description: string | null; invoiceDate: string; dueDate: string | null; subtotal: number; vatAmount: number; total: number; amountPaid: number; balance: number; status: string; paidAt: string | null }
const WORDS = (s: string) => s.replace(/_/g, " ").toLowerCase().replace(/^./, c => c.toUpperCase())
const overdue = (i: Inv) => i.balance > 0 && !!i.dueDate && i.dueDate < new Date().toISOString().slice(0, 10)

export default function CommissionTab() {
  const qc = useQueryClient()
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const { clientName } = useLookups()
  const [page, setPage] = useState(0), [paying, setPaying] = useState<Inv | null>(null), [crediting, setCrediting] = useState<Inv | null>(null), [prefill, setPrefill] = useState<{ amount: string; reason: string }>({ amount: "", reason: "" })
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-commission", page], queryFn: async () => pageOf<Inv>(await apiClient.get(`${BASE}/commission-invoices`, { params: { page, size: 24 } })) })
  const review = useQuery({ queryKey: ["ib-invoices-review"], queryFn: async () => (await apiClient.get(`${BASE}/commission-invoices-to-review`)).data as { invoiceId: string; policyStatus: string }[] })
  const flagged = new Map((review.data ?? []).map(r => [r.invoiceId, r.policyStatus]))
  const rows = data?.content ?? []
  const owing = rows.reduce((s, i) => s + (i.balance > 0 ? i.balance : 0), 0)
  const late = rows.filter(overdue)
  return (
    <div>
      <SectionTitle>Commission</SectionTitle>
      <VatSetting />
      {rows.length > 0 && (
        <div style={{ ...card, display: "flex", gap: 28, flexWrap: "wrap", marginBottom: 12 }}>
          <Stat label={data && data.totalPages > 1 ? "Owing on this page" : "Owing"} value={money(owing)} tone={owing > 0 ? "warn" : "good"} />
          <Stat label="Overdue" value={late.length} sub={late.length ? money(late.reduce((s, i) => s + i.balance, 0)) : undefined} tone={late.length ? "bad" : "good"} />
        </div>)}
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the commission invoices. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No commission invoices yet. One is raised each time a policy is activated or renewed.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Invoice</th><th style={th}>Client</th><th style={th}>Due</th><th style={{ ...th, textAlign: "right" }}>Total</th><th style={{ ...th, textAlign: "right" }}>Paid</th><th style={{ ...th, textAlign: "right" }}>Balance</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(i => (
              <tr key={i.id}>
                <td style={td}><b>{i.invoiceNumber}</b><div style={muted}>{day(i.invoiceDate)}{i.description ? ` · ${i.description}` : ""}</div>{flagged.has(i.id) && <div style={{ marginTop: 3 }}><Pill tone="warning">{flagged.get(i.id) === "CANCELLED" ? "Policy cancelled: review this invoice" : "Policy lapsed: review this invoice"}</Pill></div>}</td>
                <td style={td}>{clientName(i.clientId)}</td>
                <td style={td}>{day(i.dueDate)}{overdue(i) && <div style={{ marginTop: 3 }}><Pill tone="danger">Overdue</Pill></div>}</td>
                <td style={{ ...td, textAlign: "right" }}>{money(i.total)}<div style={muted}>VAT {money(i.vatAmount)}</div></td>
                <td style={{ ...td, textAlign: "right" }}>{money(i.amountPaid)}{!!i.creditedAmount && <div style={muted}>Credited {money(i.creditedAmount)}</div>}</td>
                <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{money(i.balance)}</td>
                <td style={td}><Pill tone={TONE[i.status] ?? "neutral"}>{WORDS(i.status)}</Pill></td>
                <td style={{ ...td, textAlign: "right" }}>{canWrite && i.balance > 0 && <><Btn small onClick={() => setPaying(i)}>Record payment</Btn>{" "}<Btn small onClick={() => { setPrefill(creditPrefill(flagged.get(i.id), i.balance)); setCrediting(i) }}>{flagged.has(i.id) ? "Credit this invoice" : "Credit note"}</Btn></>}</td>
              </tr>))}</tbody>
          </table>)}
      </div>
      <Pager page={page} pages={data?.totalPages ?? 0} onPage={setPage} />
      {paying && <PayDialog invoice={paying} onClose={() => setPaying(null)} onDone={() => { qc.invalidateQueries({ queryKey: ["ib-commission"] }); qc.invalidateQueries({ queryKey: ["ib-client-invoices"] }) }} />}
      {crediting && <CreditDialog invoice={crediting} initial={prefill} onClose={() => setCrediting(null)} onDone={() => { qc.invalidateQueries({ queryKey: ["ib-commission"] }); qc.invalidateQueries({ queryKey: ["ib-client-invoices"] }) }} />}
      <AgreementsPanel />
      <StatementsPanel />
    </div>
  )
}

function PayDialog({ invoice: i, onClose, onDone }: { invoice: Inv; onClose: () => void; onDone: () => void }) {
  const [amount, setAmount] = useState(String(i.balance)), [err, setErr] = useState(""), [bank, setBank] = useState("")
  const banks = useQuery({ queryKey: ["ib-banks"], queryFn: async () => (await apiClient.get(`${BASE}/commission-invoice-bank-accounts`)).data as { id: string; name: string; linked: boolean }[] })
  const problem = paymentProblem(i.balance, amount)
  const pay = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/commission-invoices/${i.id}/payments`, { amount: Number(amount), bankAccountId: bank || null }),
    onSuccess: () => { toast.success(bank ? "Payment recorded and posted to the ledger" : "Payment recorded"); onDone(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not record the payment")),
  })
  return (
    <Dialog title={`Payment on ${i.invoiceNumber}`} onClose={onClose}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || pay.isPending} onClick={() => { setErr(""); pay.mutate() }}>{pay.isPending ? "Saving…" : "Record payment"}</Btn></>}>
      <div style={{ ...muted, marginBottom: 12, lineHeight: 1.5 }}>Balance owing: <b>{money(i.balance)}</b>. Choose the bank account it was paid into to post it to the ledger. Without one, it is only recorded on the invoice.</div>
      <Input label="Amount received (R)" type="number" min="0" step="0.01" value={amount} onChange={setAmount} autoFocus />
      {banks.isError ? <div style={muted}>Could not load the bank accounts. You can still record the payment without one.</div>
        : <Pick label="Paid into (optional)" value={bank} onChange={setBank} blank="No bank account (do not post)" options={(banks.data ?? []).map(b => [b.id, bankAccountLabel(b)] as const)} />}
      {problem && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function CreditDialog({ invoice: i, initial, onClose, onDone }: { invoice: Inv; initial: { amount: string; reason: string }; onClose: () => void; onDone: () => void }) {
  const [amount, setAmount] = useState(initial.amount), [reason, setReason] = useState(initial.reason), [err, setErr] = useState("")
  const problem = creditProblem(i.balance, amount, reason)
  const notes = useQuery({ queryKey: ["ib-credit-notes", i.id], queryFn: async () => (await apiClient.get(`${BASE}/commission-invoices/${i.id}/credit-notes`)).data as { id: string; creditNoteNumber: string; total: number; reason: string; issuedOn: string }[] })
  const credit = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/commission-invoices/${i.id}/credit-notes`, { amount: Number(amount), reason: reason.trim() }),
    onSuccess: () => { toast.success("Credit note issued"); onDone(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not issue the credit note")),
  })
  return (
    <Dialog title={`Credit note on ${i.invoiceNumber}`} onClose={onClose}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || credit.isPending} onClick={() => { setErr(""); credit.mutate() }}>{credit.isPending ? "Saving…" : "Issue credit note"}</Btn></>}>
      <div style={{ ...muted, marginBottom: 12, lineHeight: 1.5 }}>Balance still owing: <b>{money(i.balance)}</b>. The amount includes VAT, and the VAT part follows this invoice's own VAT. A credit note cannot be changed or deleted once issued, and it posts the reverse of this invoice's entry to the ledger. Money already received is not refunded here.</div>
      <Input label="Credit amount incl. VAT (R)" type="number" min="0" step="0.01" value={amount} onChange={setAmount} autoFocus />
      <Input label="Reason" value={reason} onChange={setReason} />
      {problem && (amount !== "" || reason !== "") && <div style={muted}>{problem}</div>}
      {(notes.data ?? []).length > 0 && <div style={{ ...muted, marginTop: 10 }}>Earlier credit notes: {(notes.data ?? []).map(n => `${n.creditNoteNumber} ${money(n.total)}`).join(", ")}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
