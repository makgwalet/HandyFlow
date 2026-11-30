// src/pages/invoicing/QuoteBillingPanel.tsx
//
// The invoices already made from part of an accepted quote, and the dialog to invoice a deposit or another part.
import { useState } from "react"
import { Link } from "react-router-dom"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { fmtR } from "./billing.logic"
import { partTotal, percentError, type QuoteBilling } from "./quoteBilling.logic"
import { apiMessage } from "./queries"
import { Btn, Dialog, Field, Notice, fieldStyle, panel, sectionTitle, td } from "./ui"

export function QuoteBillingPanel({ billing }: { billing: QuoteBilling }) {
  if (billing.invoices.length === 0) return null
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Invoiced in parts">
      <p style={sectionTitle}>Invoiced in parts · {billing.billedPercent}%</p>
      <table style={{ width: "100%", borderCollapse: "collapse" }}><tbody>
        {billing.invoices.map(p => (
          <tr key={p.invoiceId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
            <td style={td}><Link to={`/invoices/${p.invoiceId}`}>{p.invoiceNumber}</Link></td>
            <td style={{ ...td, textAlign: "right" }}>{p.percent}%</td>
            <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(p.total)}</td>
            <td style={{ ...td, textAlign: "right" }}>{p.status === "CANCELLED" ? "Voided" : ""}</td>
          </tr>))}
      </tbody></table>
      {billing.remainingPercent > 0 && <div style={{ fontSize: 12.5, color: "var(--hf-text-muted)", marginTop: 8 }}>{billing.remainingPercent}% is still to invoice.</div>}
    </section>
  )
}

export function InvoicePartDialog({ quoteId, quoteNumber, quoteTotal, billing, onClose, onDone }:
  { quoteId: string; quoteNumber: string; quoteTotal: number; billing: QuoteBilling; onClose: () => void; onDone: (invoiceId: string | undefined) => void }) {
  const deposit = billing.billedPercent === 0
  const [percent, setPercent] = useState(deposit ? "30" : "")
  const [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/invoicing/quotes/${quoteId}/convert-to-invoice`, { percent: Number(percent) }),
    onSuccess: res => { const id = res.data?.data ?? res.data; onDone(typeof id === "string" ? id : undefined) },
    onError: (e: unknown) => setErr(apiMessage(e, "The invoice could not be created.")),
  })
  const submit = () => { const m = percentError(percent, billing.remainingPercent); if (m) setErr(m); else { setErr(""); save.mutate() } }
  const n = Number(percent)
  return (
    <Dialog title={deposit ? "Invoice a deposit" : "Invoice another part"} subtitle={`${quoteNumber} · ${billing.remainingPercent}% still to invoice`} onClose={onClose}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn variant="primary" onClick={submit} disabled={save.isPending}>{save.isPending ? "Creating..." : "Create invoice"}</Btn></>}>
      <Field label="Percentage of the quote" hint="Use 100 or the full remainder to invoice what is left.">{id =>
        <input id={id} inputMode="decimal" value={percent} onChange={e => setPercent(e.target.value)} style={fieldStyle} />}</Field>
      {n > 0 && n <= billing.remainingPercent && <Notice tone="info">The invoice comes to about {fmtR(partTotal(quoteTotal, n))} including VAT. It is issued straight away and emailed to the client.</Notice>}
      {err && <Notice tone="bad">{err}</Notice>}
    </Dialog>
  )
}
