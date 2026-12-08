// src/pages/accountant/ClientTaxDocumentsPanel.tsx
// VAT tax invoices and credit notes for one client. Hidden until the practice has switched tax invoices on, unless the
// client already has documents. Issued documents cannot be edited: a mistake is corrected with a credit note.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { downloadPdf } from "./downloadPdf"
import { usePermission } from "../../hooks/usePermission"
import { fmtR } from "./practice.logic"
import { creditDraftProblem, DOC_LABEL, LEDGER_EFFECT_TEXT } from "./taxDocuments.logic"
import { inpAuto as inp, btn, Notice, btnPrimary } from "./ui"

const unwrap = (r: any) => r.data?.data ?? r.data
const unwrapList = (r: any) => { const p = unwrap(r); return Array.isArray(p) ? p : p?.content ?? [] }

export default function ClientTaxDocumentsPanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canRead = usePermission("ACCOUNTANT_FINANCE_READ") || usePermission("ACCOUNTANT_READ")
  const canIssue = usePermission("ACCOUNTANT_TAX_INVOICE_ISSUE")
  const key = ["acc-tax-documents", clientId]
  const [feeNoteId, setFeeNoteId] = useState("")
  const [credit, setCredit] = useState<{ id: string; subtotal: string; vat: string; reason: string } | null>(null)
  const [error, setError] = useState("")

  const { data: settings } = useQuery<any>({ queryKey: ["acc-billing-settings"], enabled: canRead, queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/billing-settings")) })
  const { data: docs = [] } = useQuery<any[]>({ queryKey: key, enabled: canRead, queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/tax-documents`)) ?? [] })
  const { data: notes = [] } = useQuery<any[]>({
    queryKey: ["acc-client-fee-notes", clientId], enabled: canRead && canIssue && !!settings?.canIssue,
    queryFn: async () => unwrapList(await apiClient.get(`/api/v1/accountant/clients/${clientId}/fee-notes`)),
  })
  const done = () => { setError(""); setFeeNoteId(""); setCredit(null); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["acc-outstanding"] }); qc.invalidateQueries({ queryKey: ["acc-client-fee-notes"] }); qc.invalidateQueries({ queryKey: ["accountant-dashboard"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const issue = useMutation({ mutationFn: () => apiClient.post(`/api/v1/accountant/fee-notes/${feeNoteId}/tax-invoice`), onSuccess: done, onError: fail })
  const issueCredit = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accountant/tax-invoices/${credit!.id}/credit-note`, { subtotal: credit!.subtotal, vatAmount: credit!.vat, reason: credit!.reason }),
    onSuccess: done, onError: fail,
  })

  if (!canRead || !settings) return null
  if (!settings.canIssue && docs.length === 0) return null

  const invoiced = new Set(docs.filter((d: any) => d.type === "TAX_INVOICE").map((d: any) => d.feeNoteId))
  const open = notes.filter((n: any) => !["DRAFT", "WRITTEN_OFF"].includes(n.status) && !invoiced.has(n.id))

  return (
    <div style={{ marginTop: 16 }}>
      <h4 className="hf-acc-h" style={{ margin: "0 0 4px" }}>Tax invoices and credit notes</h4>
      {error && <Notice tone="bad">{error}</Notice>}
      {settings.canIssue && (
        <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 6 }}>
          Fee notes sent from now on are the tax invoice: same number, same date. Use the box below only for a fee note sent before tax invoices were switched on.
        </div>
      )}
      {settings.canIssue && canIssue && (
        <div style={{ display: "flex", gap: 6, marginBottom: 8, flexWrap: "wrap" }}>
          <select style={inp} value={feeNoteId} onChange={e => setFeeNoteId(e.target.value)} aria-label="Fee note to issue as a tax invoice">
            <option value="">Choose a fee note…</option>
            {open.map((n: any) => <option key={n.id} value={n.id}>{n.invoiceNumber} · {fmtR(n.total)}</option>)}
          </select>
          <button style={btnPrimary} disabled={!feeNoteId || issue.isPending} onClick={() => issue.mutate()}>Issue for an earlier fee note</button>
        </div>
      )}
      {docs.length === 0 ? <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>None issued yet.</div> : (
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
          <thead><tr><th align="left">Number</th><th align="left">Type</th><th align="left">Date</th><th align="right">Total</th><th align="left">Ledger</th><th /></tr></thead>
          <tbody>{docs.map((d: any) => (
            <tr key={d.id} style={{ borderTop: "1px solid var(--hf-border)" }}>
              <td>{d.number}</td><td>{DOC_LABEL[d.type] ?? d.type}</td><td>{d.issueDate}</td>
              <td align="right">{d.type === "CREDIT_NOTE" ? "-" : ""}{fmtR(d.total)}</td>
              <td style={{ color: "var(--hf-text-secondary)" }}>{LEDGER_EFFECT_TEXT[d.ledgerEffect] ?? d.ledgerEffect}</td>
              <td style={{ whiteSpace: "nowrap" }}>
                <button style={btn} onClick={() => downloadPdf(`/api/v1/accountant/tax-documents/${d.id}/pdf`, `${d.number}.pdf`).catch(fail)}>PDF</button>{" "}
                {d.type === "TAX_INVOICE" && canIssue && settings.canIssue && <button style={btn} onClick={() => setCredit({ id: d.id, subtotal: "", vat: "", reason: "" })}>Credit note…</button>}
              </td>
            </tr>))}</tbody>
        </table>
      )}
      {credit && (
        <div style={{ marginTop: 8, display: "grid", gap: 6, maxWidth: 420 }}>
          <input style={inp} placeholder="Amount before VAT" inputMode="decimal" value={credit.subtotal} onChange={e => setCredit({ ...credit, subtotal: e.target.value })} />
          <input style={inp} placeholder="VAT on that amount" inputMode="decimal" value={credit.vat} onChange={e => setCredit({ ...credit, vat: e.target.value })} />
          <input style={inp} placeholder="Reason" value={credit.reason} onChange={e => setCredit({ ...credit, reason: e.target.value })} />
          {creditDraftProblem(credit.subtotal, credit.vat, credit.reason) && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{creditDraftProblem(credit.subtotal, credit.vat, credit.reason)}</div>}
          <div>
            <button style={btnPrimary} disabled={!!creditDraftProblem(credit.subtotal, credit.vat, credit.reason) || issueCredit.isPending} onClick={() => issueCredit.mutate()}>Issue credit note</button><button style={btn} onClick={() => setCredit(null)}>Cancel</button>
          </div>
          <div style={{ fontSize: 11, color: "var(--hf-text-secondary)" }}>A credit note is recorded and numbered. It is not yet posted to the ledger or taken off the fee note balance.</div>
        </div>
      )}
    </div>
  )
}
