// Read-only panel: what one linked customer has bought here, newest first. POS's own records only.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { money } from "./posSalesReport.logic"
import { hasMore, signedTotal, summaryLine, type History } from "./posCustomerHistory.logic"

export default function PosCustomerHistory({ customerId, name, onClose }: { customerId: string; name: string; onClose: () => void }) {
  const [page, setPage] = useState(0)
  const { data, isLoading, isError } = useQuery<History>({
    queryKey: ["pos-customer-history", customerId, page],
    retry: false,
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/pos/customers/${customerId}/purchases`, { params: { page, size: 20 } })
      return r.data?.data ?? r.data
    },
  })
  return (
    <div role="dialog" aria-label={`Purchase history for ${name}`} style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, background: "var(--hf-surface)", fontSize: 12 }}>
      <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 6 }}>
        <strong>{name}</strong>
        <button type="button" onClick={onClose} aria-label="Close history">Close</button>
      </div>
      {isLoading && <div>Loading…</div>}
      {isError && <div role="alert">The history could not be loaded. You may not have permission to see it.</div>}
      {data && (
        <>
          <div style={{ marginBottom: 6 }}>
            {summaryLine(data)} · net {money(Number(data.netTotal))}
            {data.lastPurchaseAt ? ` · last ${new Date(data.lastPurchaseAt).toLocaleDateString()}` : ""}
          </div>
          {data.rows.length === 0 ? <div>No purchases recorded for this customer yet.</div> : (
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr style={{ textAlign: "left", fontSize: 11, opacity: 0.7 }}><th>Date</th><th>Number</th><th>Items</th><th style={{ textAlign: "right" }}>Total</th></tr></thead>
              <tbody>
                {data.rows.map((r) => (
                  <tr key={r.id}>
                    <td>{new Date(r.createdAt).toLocaleDateString()}</td>
                    <td>{r.transactionNumber}{r.kind === "REFUND" ? " (refund)" : ""}</td>
                    <td>{r.items}</td>
                    <td style={{ textAlign: "right" }}>{money(signedTotal(r))}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
            <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</button>
            <button type="button" disabled={!hasMore(data)} onClick={() => setPage(page + 1)}>Older</button>
          </div>
        </>
      )}
    </div>
  )
}
