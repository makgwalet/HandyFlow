// Debtor accounts that hold money paid above what was owed, for one client.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { forClient, overpaidTotal, fmtMoney } from "./overpayments.logic"

export default function OverpaymentsPanel({ clientId }: { clientId: string }) {
  const q = useQuery<any[]>({
    queryKey: ["ca-overpayments"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/collections-agency/overpayments"); return r.data?.data ?? r.data ?? [] },
  })
  const rows = forClient(q.data ?? [], clientId)
  if (rows.length === 0) return null
  return (
    <div style={{ border: "1px solid var(--hf-warning-border, var(--hf-border))", background: "var(--hf-warning-soft-strong)", borderRadius: 12, padding: "12px 16px", marginBottom: 16 }}>
      <p style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-warning-text-deep)", margin: "0 0 4px" }}>
        {fmtMoney(overpaidTotal(rows))} was paid above what was owed on {rows.length} account{rows.length === 1 ? "" : "s"}
      </p>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>
        This money is still inside the amount held for the client, and a remittance would include it. Settle it with the debtor before remitting.
      </p>
      {rows.map(a => (
        <p key={a.id} style={{ fontSize: 12.5, margin: "2px 0" }}>
          {a.debtorName}{a.accountReference ? ` (${a.accountReference})` : ""}: <strong>{fmtMoney(a.overpaidAmount)}</strong>
        </p>
      ))}
    </div>
  )
}
