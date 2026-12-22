// What one pay run cost, per cost centre. Shown only when at least one cost centre took part in the run.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { hasCentres, type CostReport } from "./journalCentres.logic"

const money = (n: number) => n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export default function PayRunCostPanel({ runId }: { runId: string }) {
  const q = useQuery<CostReport | undefined>({
    queryKey: ["hr-run-cost-report", runId], retry: false,
    queryFn: async () => { const r: any = await apiClient.get(`/api/v1/hr/costing/pay-runs/${runId}/report`); return (r?.data?.data ?? r?.data) as CostReport },
  })
  const r = q.data
  if (q.isError || !hasCentres(r)) return null // no cost centres on this run, or no right to see it: show nothing
  return (
    <div aria-label="Cost by cost centre" style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 12, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 13 }}>Cost by cost centre</div>
      <table style={{ width: "100%", fontSize: 12, marginTop: 6, borderCollapse: "collapse" }}>
        <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th>Cost centre</th><th style={{ textAlign: "right" }}>People</th><th style={{ textAlign: "right" }}>Earnings</th><th style={{ textAlign: "right" }}>PAYE</th><th style={{ textAlign: "right" }}>UIF</th><th style={{ textAlign: "right" }}>SDL</th><th style={{ textAlign: "right" }}>Net pay</th></tr></thead>
        <tbody>{r!.lines.map(l => <tr key={l.costCentreId ?? "none"} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
          <td>{l.costCentre}</td><td style={{ textAlign: "right" }}>{l.employees}</td><td style={{ textAlign: "right" }}>{money(l.earnings)}</td><td style={{ textAlign: "right" }}>{money(l.paye)}</td>
          <td style={{ textAlign: "right" }}>{money(l.uif)}</td><td style={{ textAlign: "right" }}>{money(l.sdl)}</td><td style={{ textAlign: "right" }}>{money(l.netPay)}</td></tr>)}</tbody>
      </table>
    </div>
  )
}
