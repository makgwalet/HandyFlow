// Month-by-month counts of what the firm recorded. Counts only: no target, no score, no judgement.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const unwrap = (r: any) => r.data?.data ?? r.data
const th: React.CSSProperties = { textAlign: "right", padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)", whiteSpace: "nowrap" }
const td: React.CSSProperties = { padding: "6px 8px", fontSize: 13, borderBottom: "1px solid var(--hf-border-subtle)", textAlign: "right" }

interface Trends { months: string[]; series: { key: string; label: string; values: number[] }[]; hours: number[] }

export default function FirmTrends() {
  const [months, setMonths] = useState(12)
  const q = useQuery<Trends>({ queryKey: ["ap-trends", months], queryFn: async () => unwrap(await apiClient.get(`/api/v1/audit-practice/inspection/trends?months=${months}`)) })
  const t = q.data
  const ok = t && Array.isArray(t.months) && Array.isArray(t.series)
  const max = (v: number[]) => Math.max(1, ...v)
  return (
    <div style={{ marginTop: 22 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "0 0 6px" }}>
        <h3 style={{ fontSize: 14, margin: 0 }}>Month by month</h3>
        <select aria-label="Months shown" value={months} onChange={e => setMonths(Number(e.target.value))} style={{ padding: "5px 8px", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
          <option value={6}>Last 6 months</option><option value={12}>Last 12 months</option><option value={24}>Last 24 months</option>
        </select>
      </div>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>How many of each were recorded in each month. A busy or quiet month is not a finding either way, and no target is set here.</p>
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the monthly figures. Please try again.</p>}
      {ok && (
        <div style={{ overflowX: "auto" }}>
          <table style={{ borderCollapse: "collapse", width: "100%" }}>
            <thead><tr><th style={{ ...th, textAlign: "left" }}> </th>{t!.months.map(m => <th key={m} style={th}>{m}</th>)}<th style={th}>Total</th></tr></thead>
            <tbody>
              {t!.series.map(s => (
                <tr key={s.key}>
                  <td style={{ ...td, textAlign: "left" }}>{s.label}</td>
                  {s.values.map((v, i) => (
                    <td key={i} style={td} title={`${s.label}, ${t!.months[i]}: ${v}`}>
                      <div style={{ display: "inline-block", width: 18, height: 28, position: "relative", verticalAlign: "bottom", marginRight: 4 }} aria-hidden="true">
                        <div style={{ position: "absolute", bottom: 0, width: "100%", height: `${(v / max(s.values)) * 100}%`, background: "var(--hf-border)", borderRadius: "3px 3px 0 0" }} />
                      </div>
                      {v}
                    </td>))}
                  <td style={td}><strong>{s.values.reduce((a, b) => a + b, 0)}</strong></td>
                </tr>))}
              {Array.isArray(t!.hours) && (
                <tr><td style={{ ...td, textAlign: "left" }}>Hours logged</td>{t!.hours.map((h, i) => <td key={i} style={td}>{h}</td>)}<td style={td}><strong>{t!.hours.reduce((a, b) => a + Number(b), 0)}</strong></td></tr>)}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
