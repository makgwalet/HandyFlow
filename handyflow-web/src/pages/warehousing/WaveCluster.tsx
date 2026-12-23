// src/pages/warehousing/WaveCluster.tsx
//
// A released wave laid out for cluster picking: one walk, one tote per order, the quantity for each tote at each stop. A guide only;
// each pick is still recorded on its own order.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { btnPrimary, card, ErrorLine, fmtQty, today } from "./whseUi"
import { statusMark, toteCsv, toteFileName, toteLabel, type Cluster } from "./cluster.logic"

export function WaveCluster({ waveId }: { waveId: string }) {
  const { data, error } = useQuery<Cluster>({ queryKey: ["whse-wave-cluster", waveId], queryFn: async () => (await apiClient.get(`/api/v1/warehousing/pick-waves/${waveId}/cluster`)).data })
  if (error) return <ErrorLine error={error} fallback="Could not load the tote list" />
  if (!data) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>
  const download = () => {
    const url = URL.createObjectURL(new Blob([toteCsv(data)], { type: "text/csv" }))
    const a = document.createElement("a"); a.href = url; a.download = toteFileName(data.summary.number, today()); a.click(); URL.revokeObjectURL(url)
  }
  return (
    <div>
      <div style={{ ...card, marginBottom: 8 }}>
        {data.toteTotals.map(t => (
          <p key={t.tote} style={{ fontSize: 12.5, margin: 0, padding: "5px 12px", borderTop: "1px solid var(--hf-border-subtle)" }}>
            <strong>{toteLabel(t.tote, t.orderReference)}</strong>
            <span style={{ color: "var(--hf-text-muted)", marginLeft: 8 }}>{t.stops === 0 ? "nothing to pick" : `${t.stops} stop${t.stops === 1 ? "" : "s"} · ${fmtQty(t.unitsDone)} of ${fmtQty(t.units)} units picked`}</span>
          </p>))}
      </div>
      {data.stops.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>There is nothing to pick.</p>
        : (
          <div style={{ ...card, overflowX: "auto", marginBottom: 6 }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Stop", "Location", "Item", "Lot", "Into the totes"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{data.stops.map(s => (
                <tr key={s.stop} style={{ borderTop: "1px solid var(--hf-border-subtle)", verticalAlign: "top" }}>
                  <td style={{ padding: "6px 12px" }}>{s.stop}</td>
                  <td style={{ padding: "6px 12px", fontWeight: 600 }}>{s.line.locationCode}</td>
                  <td style={{ padding: "6px 12px" }}>{s.line.sku} <span style={{ color: "var(--hf-text-muted)" }}>{s.line.description ?? ""}</span></td>
                  <td style={{ padding: "6px 12px" }}>{s.line.lotNumber ?? "–"}</td>
                  <td style={{ padding: "6px 12px" }}>{s.totes.map(q => <div key={q.taskId}>Tote {q.tote}: {fmtQty(q.qty)}{statusMark(q.status)}</div>)}</td>
                </tr>))}</tbody>
            </table>
          </div>)}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
        <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: 0 }}>Totes are numbered by order reference. This list is a guide. Record each pick on its own order.</p>
        <button style={btnPrimary} onClick={download}>Download CSV</button>
      </div>
    </div>
  )
}
