import { useQuery } from "@tanstack/react-query"
import { CheckCircle2, AlertTriangle } from "lucide-react"
import { apiClient } from "../../api/client"

export interface ArReconciliation {
  asAt: string; ledgerBalance: number; invoiceBalance: number; difference: number; matches: boolean
  hints: string[]; openPostingProblems: number; draftJournals: number
}

export interface UnpostedInvoices {
  invoices: { invoiceId: string; invoiceNumber: string; customer: string; issuedOn: string | null; total: number; queued: boolean }[]
  totalCount: number; totalAmount: number; cut: boolean; note: string | null
}

const fmtR = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

/** Accounts Receivable in the ledger against the open invoices: green when they agree, the difference and likely causes when not. */
export default function ArReconciliationPanel() {
  const { data, isError } = useQuery<ArReconciliation>({
    queryKey: ["ar-reconciliation"],
    retry: false,
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/reports/ar-reconciliation")
      return (res.data?.data ?? res.data) as ArReconciliation
    },
  })
  const ok = !!data?.matches
  // Only worth asking when the two disagree: the usual cause is an issued invoice that never reached the ledger.
  const unposted = useQuery<UnpostedInvoices>({
    queryKey: ["ar-reconciliation-unposted"],
    retry: false,
    enabled: !!data && !ok,
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/reports/ar-reconciliation/unposted")
      return (res.data?.data ?? res.data) as UnpostedInvoices
    },
  })
  if (isError || !data) return null
  return (
    <div role="status" aria-label="Receivables reconciliation"
      style={{ marginBottom: 16, padding: "12px 16px", borderRadius: 10, fontSize: 13,
        background: ok ? "var(--hf-success-soft)" : "var(--hf-warning-soft)",
        border: `1px solid ${ok ? "var(--hf-success-text-strong)" : "var(--hf-warning-text-deep)"}`,
        color: ok ? "var(--hf-success-text-strong)" : "var(--hf-warning-text-deep)" }}>
      <div style={{ display: "flex", alignItems: "center", gap: 8, fontWeight: 700 }}>
        {ok ? <CheckCircle2 size={16} aria-hidden="true" /> : <AlertTriangle size={16} aria-hidden="true" />}
        {ok ? "The ledger and the invoices agree" : `The ledger and the invoices differ by ${fmtR(Math.abs(data.difference))}`}
      </div>
      <div style={{ marginTop: 4 }}>
        Accounts Receivable in the ledger: {fmtR(data.ledgerBalance)} · Open invoices: {fmtR(data.invoiceBalance)}
      </div>
      {!ok && unposted.data && unposted.data.totalCount > 0 && (
        <div style={{ marginTop: 8 }}>
          <div style={{ fontWeight: 600 }}>{unposted.data.note}</div>
          <table aria-label="Invoices not in the ledger" style={{ marginTop: 4, width: "100%", fontSize: 12, borderCollapse: "collapse" }}>
            <tbody>
              {unposted.data.invoices.map(l => (
                <tr key={l.invoiceId}>
                  <td style={{ padding: "2px 8px 2px 0" }}>{l.invoiceNumber}</td>
                  <td style={{ padding: "2px 8px" }}>{l.customer}</td>
                  <td style={{ padding: "2px 8px" }}>{l.issuedOn ?? ""}</td>
                  <td style={{ padding: "2px 8px", textAlign: "right" }}>{fmtR(l.total)}</td>
                  <td style={{ padding: "2px 0 2px 8px" }}>{l.queued ? "In Posting problems" : "Never posted"}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {unposted.data.cut && <div style={{ marginTop: 2 }}>Showing the first {unposted.data.invoices.length} of {unposted.data.totalCount}.</div>}
        </div>
      )}
      {!ok && data.hints.length > 0 && (
        <ul style={{ margin: "6px 0 0", paddingLeft: 18 }}>
          {data.hints.map((h, i) => <li key={i}>{h}</li>)}
        </ul>
      )}
    </div>
  )
}
