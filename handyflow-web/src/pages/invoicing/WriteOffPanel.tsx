// src/pages/invoicing/WriteOffPanel.tsx
//
// Bad-debt write-offs of one invoice, on its page. One person asks, another approves (the same rule as large credit notes).
// Money that arrives later on a written-off invoice is recorded here as a recovery: it is income, not a payment.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { useAuthStore } from "../../store/auth.store"
import { fmtDate, fmtR } from "./billing.logic"
import { apiMessage, refreshWriteOffs } from "./queries"
import { WRITE_OFF_LABEL, canDecide, cannotWriteOff, recoveryError, requestError, totalRecovered, totalWrittenOff, vatText, type WriteOff } from "./writeOff.logic"
import { Btn, Dialog, Field, Notice, fieldStyle, panel, sectionTitle } from "./ui"
import { fetchBankAccounts } from "../../api/bankAccounts"

interface BankLite { id: string; accountName?: string; name?: string }

export default function WriteOffPanel({ invoiceId, status, balance }: { invoiceId: string; status: string; balance: number }) {
  const qc = useQueryClient()
  const me = useAuthStore(s => s.user?.userId)
  const canAsk = usePermission("CREDIT_NOTE_ISSUE")
  const canApprove = usePermission("CREDIT_NOTE_APPROVE")
  const canRecover = usePermission("INVOICE_PAYMENT")
  const [dialog, setDialog] = useState<"ask" | "recover" | null>(null)
  const [deciding, setDeciding] = useState<{ w: WriteOff; kind: "reject" | "reverse" } | null>(null)
  const [note, setNote] = useState("")
  const [f, setF] = useState({ amount: "", reason: "", debtSold: false, bank: "", received: "", reference: "" })
  const [err, setErr] = useState("")
  const [done, setDone] = useState("")

  const { data } = useQuery<WriteOff[]>({
    queryKey: ["write-offs", invoiceId],
    queryFn: async () => (await apiClient.get(`/api/v1/invoicing/write-offs/invoice/${invoiceId}`)).data?.data ?? [],
  })
  const { data: banks = [] } = useQuery<BankLite[]>({
    queryKey: ["bank-accounts-lite"], enabled: dialog === "recover",
    queryFn: fetchBankAccounts as () => Promise<BankLite[]>,  // shared list, works without Accounting (seam step 3)
  })
  const rows = Array.isArray(data) ? data : []
  const pending = rows.some(w => w.status === "REQUESTED")
  const written = totalWrittenOff(rows), recovered = totalRecovered(rows)
  const block = cannotWriteOff(status, balance, pending)

  const ok = (m: string) => { setErr(""); setDone(m); setDialog(null); setDeciding(null); setNote(""); refreshWriteOffs(qc, invoiceId) }
  const bad = (m: string) => (e: unknown) => { setDone(""); setErr(apiMessage(e, m)) }
  const ask = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/write-offs/invoice/${invoiceId}`, { amount: Number(f.amount), reason: f.reason.trim(), debtSold: f.debtSold }),
    onSuccess: () => { setF({ ...f, amount: "", reason: "", debtSold: false }); ok("Write-off sent for approval.") }, onError: bad("The write-off could not be requested."),
  })
  const approve = useMutation({
    mutationFn: (w: WriteOff) => apiClient.post(`/api/v1/invoicing/write-offs/${w.id}/approve`, {}),
    onSuccess: () => ok("Write-off approved. The balance has been reduced."), onError: bad("The write-off could not be approved."),
  })
  const decide = useMutation({
    mutationFn: ({ w, kind }: { w: WriteOff; kind: "reject" | "reverse" }) => apiClient.post(`/api/v1/invoicing/write-offs/${w.id}/${kind}`, { note: note.trim() }),
    onSuccess: (_d, v) => ok(v.kind === "reject" ? "Write-off rejected." : "Write-off reversed."), onError: bad("That could not be saved."),
  })
  const recover = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/write-offs/invoice/${invoiceId}/recoveries`, {
      amount: Number(f.amount), bankAccountId: f.bank, receivedOn: f.received || undefined, reference: f.reference.trim() || undefined }),
    onSuccess: () => { setF({ ...f, amount: "", reference: "" }); ok("Recovery recorded.") }, onError: bad("The recovery could not be recorded."),
  })

  const hasAnything = rows.length > 0
  if (!hasAnything && (!canAsk || block)) return null
  return (
    <section aria-label="Bad-debt write-offs" style={{ ...panel, padding: 16, marginTop: 16 }}>
      <p style={sectionTitle}>Bad debt{written > 0 ? ` · ${fmtR(written)} written off${recovered > 0 ? `, ${fmtR(recovered)} recovered` : ""}` : ""}</p>
      {done && <Notice tone="ok">{done}</Notice>}
      {err && !dialog && !deciding && <Notice tone="bad">{err}</Notice>}
      <div style={{ display: "grid", gap: 8, marginTop: 8 }}>
        {rows.map(w => (
          <div key={w.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap", padding: "10px 12px", border: "1px solid var(--hf-border-subtle)", borderRadius: 8 }}>
            <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", minWidth: 220 }}>
              <strong style={{ color: "var(--hf-text-primary)" }}>{fmtR(w.amount)}</strong> · {WRITE_OFF_LABEL[w.status] ?? w.status}{w.writtenOffOn ? ` · ${fmtDate(w.writtenOffOn)}` : ""}
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{w.reason}{w.decisionNote ? ` — ${w.decisionNote}` : ""}</div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{vatText(w)}{w.recovered > 0 ? ` ${fmtR(w.recovered)} recovered.` : ""}</div>
            </div>
            <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
              {canApprove && canDecide(w, me) && <>
                <Btn small variant="success" disabled={approve.isPending} onClick={() => approve.mutate(w)} aria-label={`Approve write-off of ${fmtR(w.amount)}`}>Approve</Btn>
                <Btn small variant="danger" onClick={() => { setErr(""); setNote(""); setDeciding({ w, kind: "reject" }) }} aria-label={`Reject write-off of ${fmtR(w.amount)}`}>Reject</Btn>
              </>}
              {w.status === "REQUESTED" && !canDecide(w, me) && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Waiting for someone else to approve</span>}
              {canApprove && w.status === "APPROVED" && w.recovered <= 0 && <Btn small onClick={() => { setErr(""); setNote(""); setDeciding({ w, kind: "reverse" }) }} aria-label={`Reverse write-off of ${fmtR(w.amount)}`}>Reverse</Btn>}
            </div>
          </div>
        ))}
      </div>
      <div style={{ display: "flex", gap: 8, marginTop: 12 }}>
        {canAsk && !block && <Btn onClick={() => { setErr(""); setDialog("ask") }}>Write off bad debt</Btn>}
        {canRecover && written - recovered > 0.004 && <Btn onClick={() => { setErr(""); setDialog("recover") }}>Record recovery</Btn>}
      </div>

      {dialog === "ask" && (
        <Dialog title="Write off bad debt" subtitle={`${fmtR(balance)} still owing`} onClose={() => setDialog(null)}
          footer={<><Btn onClick={() => setDialog(null)}>Cancel</Btn>
            <Btn variant="danger" disabled={ask.isPending} onClick={() => { const m = requestError(f.amount, balance, f.reason); if (m) setErr(m); else { setErr(""); ask.mutate() } }}>{ask.isPending ? "Sending..." : "Send for approval"}</Btn></>}>
          <Field label="Amount to write off (R, VAT included)">{id => <input id={id} type="number" min="0.01" step="0.01" value={f.amount} onChange={e => setF({ ...f, amount: e.target.value })} style={fieldStyle} />}</Field>
          <Field label="Why can this not be collected?">{id => <textarea id={id} rows={3} value={f.reason} onChange={e => setF({ ...f, reason: e.target.value })} style={fieldStyle} />}</Field>
          <label style={{ display: "flex", gap: 8, fontSize: 13, margin: "8px 0" }}><input type="checkbox" checked={f.debtSold} onChange={e => setF({ ...f, debtSold: e.target.checked })} />The debt was sold to a debt collector or factor</label>
          <Notice tone="info">Someone else must approve this. Whether the VAT can be claimed back is worked out then.</Notice>
          {err && <Notice tone="bad">{err}</Notice>}
        </Dialog>
      )}
      {dialog === "recover" && (
        <Dialog title="Record recovery" subtitle={`${fmtR(written - recovered)} written off and not yet recovered`} onClose={() => setDialog(null)}
          footer={<><Btn onClick={() => setDialog(null)}>Cancel</Btn>
            <Btn variant="success" disabled={recover.isPending} onClick={() => { const m = recoveryError(f.amount, f.bank, written, recovered); if (m) setErr(m); else { setErr(""); recover.mutate() } }}>{recover.isPending ? "Saving..." : "Record recovery"}</Btn></>}>
          <Field label="Amount received (R)">{id => <input id={id} type="number" min="0.01" step="0.01" value={f.amount} onChange={e => setF({ ...f, amount: e.target.value })} style={fieldStyle} />}</Field>
          <Field label="Paid into">{id => <select id={id} value={f.bank} onChange={e => setF({ ...f, bank: e.target.value })} style={fieldStyle}>
            <option value="">Choose a bank account</option>{banks.map(b => <option key={b.id} value={b.id}>{b.accountName ?? b.name}</option>)}</select>}</Field>
          <Field label="Date received">{id => <input id={id} type="date" value={f.received} onChange={e => setF({ ...f, received: e.target.value })} style={fieldStyle} />}</Field>
          <Field label="Reference (optional)">{id => <input id={id} value={f.reference} onChange={e => setF({ ...f, reference: e.target.value })} style={fieldStyle} />}</Field>
          <Notice tone="info">This is recorded as income, and any VAT that was claimed back is paid back in proportion.</Notice>
          {err && <Notice tone="bad">{err}</Notice>}
        </Dialog>
      )}
      {deciding && (
        <Dialog title={deciding.kind === "reject" ? "Reject write-off" : "Reverse write-off"} subtitle={`${fmtR(deciding.w.amount)}`} onClose={() => setDeciding(null)}
          footer={<><Btn onClick={() => setDeciding(null)}>Cancel</Btn>
            <Btn variant="danger" disabled={decide.isPending || note.trim().length < 3} onClick={() => decide.mutate(deciding)}>{decide.isPending ? "Saving..." : deciding.kind === "reject" ? "Reject" : "Reverse"}</Btn></>}>
          <Field label="Reason">{id => <textarea id={id} rows={3} value={note} onChange={e => setNote(e.target.value)} style={fieldStyle} />}</Field>
          {deciding.kind === "reverse" && <Notice tone="info">This can only be done while the VAT period it fell in is still open.</Notice>}
          {err && <Notice tone="bad">{err}</Notice>}
        </Dialog>
      )}
    </section>
  )
}
