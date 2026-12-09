// Effort and revenue per client over a date range. No staff costs are held, so this is not a profit report.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { money, unwrap } from "./bookkeeping.logic"
import { defaultRange, leaking, percent, rangeProblem, type ProfitReport, type ProfitRow } from "./profitability.logic"
import { card, field, muted, right, td, th } from "./ui"

export default function ProfitabilityTab() {
  const start = defaultRange()
  const [from, setFrom] = useState(start.from), [to, setTo] = useState(start.to)
  const problem = rangeProblem(from, to)
  const { data, isLoading, isError } = useQuery<ProfitReport>({
    queryKey: ["bk-profitability", from, to], enabled: !problem,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/bookkeeping/profitability?from=${from}&to=${to}`)) as ProfitReport,
  })
  const leak = data ? leaking(data.rows) : []
  const line = (r: ProfitRow, bold = false) => (
    <tr key={r.clientId ?? "total"} style={{ borderTop: bold ? "2px solid var(--hf-border)" : "1px solid var(--hf-border)", fontWeight: bold ? 700 : 400 }}>
      <td style={td}>{r.clientName}</td><td style={{ ...td, ...right }}>{r.hours}</td><td style={{ ...td, ...right }}>{money(r.timeValue)}</td>
      <td style={{ ...td, ...right }}>{money(r.billedValue)}</td><td style={{ ...td, ...right }}>{money(r.unbilledValue)}</td><td style={{ ...td, ...right }}>{money(r.writtenOffValue)}</td>
      <td style={{ ...td, ...right }}>{percent(r.realisationPct)}</td><td style={{ ...td, ...right }}>{money(r.invoiced)}</td><td style={{ ...td, ...right }}>{r.revenuePerHour == null ? "—" : money(r.revenuePerHour)}</td>
    </tr>)
  return (
    <div>
      <p style={muted}>Hours and invoiced revenue per client. Time is counted by the date it was worked and invoices by issue date (before VAT). The practice holds no staff costs, so this shows effort and revenue, not profit. Time is valued at the rate recorded on each entry.</p>
      <div style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 10, flexWrap: "wrap" }}>
        <label style={muted}>From <input aria-label="From date" type="date" value={from} onChange={e => setFrom(e.target.value)} style={field} /></label>
        <label style={muted}>To <input aria-label="To date" type="date" value={to} onChange={e => setTo(e.target.value)} style={field} /></label>
        {problem && <span role="alert" style={{ color: "var(--hf-danger-text, #b91c1c)" }}>{problem}</span>}
      </div>
      {isLoading && !problem && <p style={muted}>Loading…</p>}
      {isError && <div role="alert" style={card}>We could not load the report.</div>}
      {data && data.rows.length === 0 && <div style={card}>No time or invoices in this range.</div>}
      {data && data.rows.length > 0 && (
        <>
          {leak.length > 0 && <div style={card}><b>Time not being billed:</b> {leak.map(r => r.clientName).join(", ")} — more than a fifth of their time's value is unbilled or written off.</div>}
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
              <thead><tr><th style={th}>Client</th><th style={{ ...th, ...right }}>Hours</th><th style={{ ...th, ...right }}>Time value</th><th style={{ ...th, ...right }}>Billed</th>
                <th style={{ ...th, ...right }}>Unbilled</th><th style={{ ...th, ...right }}>Written off</th><th style={{ ...th, ...right }}>Billed share</th><th style={{ ...th, ...right }}>Invoiced</th><th style={{ ...th, ...right }}>Per hour</th></tr></thead>
              <tbody>{data.rows.map(r => line(r))}{line(data.totals, true)}</tbody>
            </table>
          </div>
        </>
      )}
    </div>
  )
}
