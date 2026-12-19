// Read-only card on the Stock screen: what Supply Chain says to reorder. Nothing is written from here. It shows only
// when the shop's stock lives in Supply Chain, and stays out of sight when the person lacks permission or the plan
// has no Supply Chain (the server refuses and the card is simply not drawn).
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { topRecommendations, urgencyLabel, coverText, moreText, type Recommendation } from "./posRunningLow.logic"

export default function PosRunningLow({ stockSource, max = 10 }: { stockSource?: string; max?: number }) {
  const { data: all = [] } = useQuery<Recommendation[]>({
    queryKey: ["pos-running-low"],
    enabled: stockSource === "SUPPLYCHAIN",
    retry: false,
    queryFn: async () => {
      try {
        const r = await apiClient.get("/api/v1/supply-chain/replenishment")
        const rows = r.data?.data ?? r.data
        return Array.isArray(rows) ? rows : []
      } catch { return [] }
    },
  })
  if (stockSource !== "SUPPLYCHAIN" || all.length === 0) return null
  const rows = topRecommendations(all, max)
  const more = moreText(all.length, rows.length)
  return (
    <section aria-label="Running low" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: "10px 14px", marginBottom: 14, fontSize: 13 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 6 }}>
        <strong>Running low (from Supply Chain)</strong>
        <a href="/supply-chain/replenishment">Open in Supply Chain</a>
      </div>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr style={{ textAlign: "left", fontSize: 11, opacity: 0.7 }}>
          <th>Item</th><th>On hand</th><th>Cover</th><th>Suggested</th><th>Status</th>
        </tr></thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.catalogueItemId} title={r.reason ?? undefined}>
              <td>{r.itemName}</td><td>{Number(r.available)}</td><td>{coverText(r.daysCover)}</td>
              <td>{Number(r.suggestedQty)}</td><td>{urgencyLabel(r.urgency)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {more && <div style={{ fontSize: 11, opacity: 0.7, marginTop: 4 }}>{more}</div>}
    </section>
  )
}
