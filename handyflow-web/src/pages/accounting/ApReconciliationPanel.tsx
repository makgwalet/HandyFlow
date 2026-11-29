import { useQuery } from "@tanstack/react-query"
import { CheckCircle2, AlertTriangle } from "lucide-react"
import { apiClient } from "../../api/client"
import { compareAp, payablesBalance } from "./apReconciliation.logic"

const fmtR = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

/**
 * Accounts Payable in the ledger against the open bills on the AP aging beside it. Shows nothing when the ledger balance
 * cannot be read (someone with AP access but not Accounting access), so it never says "agree" on missing data.
 */
export default function ApReconciliationPanel({ billsOwed }: { billsOwed: number }) {
  const { data: balance } = useQuery<number | null>({
    queryKey: ["ap-reconciliation-ledger"],
    retry: false,
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/accounts/balances")
      return payablesBalance((res.data?.data ?? res.data) as { accountCode: string; balance: number }[])
    },
  })
  if (balance === undefined || balance === null) return null
  const r = compareAp(balance, billsOwed)
  return (
    <div role="status" aria-label="Payables reconciliation"
      style={{ marginBottom: 16, padding: "12px 16px", borderRadius: 10, fontSize: 13,
        background: r.matches ? "var(--hf-success-soft)" : "var(--hf-warning-soft)",
        border: `1px solid ${r.matches ? "var(--hf-success-text-strong)" : "var(--hf-warning-text-deep)"}`,
        color: r.matches ? "var(--hf-success-text-strong)" : "var(--hf-warning-text-deep)" }}>
      <div style={{ display: "flex", alignItems: "center", gap: 8, fontWeight: 700 }}>
        {r.matches ? <CheckCircle2 size={16} aria-hidden="true" /> : <AlertTriangle size={16} aria-hidden="true" />}
        {r.matches ? "The ledger and the bills agree" : `The ledger and the bills differ by ${fmtR(Math.abs(r.difference))}`}
      </div>
      <div style={{ marginTop: 4 }}>Accounts Payable in the ledger: {fmtR(r.ledgerOwed)} · Open bills: {fmtR(r.billsOwed)}</div>
      {!r.matches && <ul style={{ margin: "6px 0 0", paddingLeft: 18 }}>{r.hints.map((h, i) => <li key={i}>{h}</li>)}</ul>}
    </div>
  )
}
