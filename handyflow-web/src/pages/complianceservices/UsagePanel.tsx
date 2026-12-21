// src/pages/complianceservices/UsagePanel.tsx
//
// How much of the module the practice uses, today and by month. Counts only; no client details. Nothing is limited by these numbers.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { monthLabel, changeText, type UsagePoint, type UsageMonth } from "./usageRules"

const unwrap = <T,>(r: { data: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const box: React.CSSProperties = { border: "1px solid var(--hf-border)", borderRadius: 10, padding: "12px 14px" }
const th: React.CSSProperties = { textAlign: "right", fontSize: 12, fontWeight: 600, color: "var(--hf-text-muted)", padding: "6px 8px" }
const td: React.CSSProperties = { textAlign: "right", fontSize: 13, color: "var(--hf-text)", padding: "6px 8px" }

export default function UsagePanel() {
  const { data, isLoading, isError } = useQuery<{ today: UsagePoint; months: UsageMonth[] }>({
    queryKey: ["cs-usage"],
    queryFn: async () => unwrap(await apiClient.get("/api/v1/compliance-services/usage?months=12")),
    retry: false,
  })
  if (isLoading) return <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading...</div>
  if (isError || !data) return <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text, #c0392b)" }}>Usage could not be loaded. You need the administrator permission to see it.</div>
  const t = data.today
  const months = [...(data.months ?? [])].reverse()
  const tiles: [string, number][] = [
    ["Active clients", t.activeClients], ["Staff using the module", t.staffUsers], ["Client portal users", t.portalUsers],
    ["Active agreements", t.activeAgreements], ["Text messages this month", t.smsMonth], ["Quotes this month", t.quotesMonth],
  ]
  return (
    <div style={{ display: "grid", gap: 14 }}>
      <div style={box}>
        <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)" }}>Usage today</div>
        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "2px 0 10px" }}>Counts only, recorded daily. Nothing is limited or blocked by these numbers.</div>
        <div style={{ display: "flex", flexWrap: "wrap", gap: 10 }}>
          {tiles.map(([k, v]) => (
            <div key={k} style={{ ...box, flex: "1 1 150px" }}>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{k}</div>
              <div style={{ fontSize: 20, fontWeight: 700, color: "var(--hf-text)" }}>{v}</div>
            </div>
          ))}
        </div>
      </div>
      <div style={box}>
        <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)", marginBottom: 6 }}>By month</div>
        {months.length === 0 ? (
          <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No history yet. Counts are recorded once a day, so the first month appears after tonight's count.</div>
        ) : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <caption style={{ textAlign: "left", fontSize: 12, color: "var(--hf-text-muted)", paddingBottom: 6 }}>Highest count in the month for clients, staff, portal users and agreements. Final figure for text messages and quotes.</caption>
            <thead><tr>
              <th scope="col" style={{ ...th, textAlign: "left" }}>Month</th><th scope="col" style={th}>Clients</th><th scope="col" style={th}>Staff</th>
              <th scope="col" style={th}>Portal users</th><th scope="col" style={th}>Agreements</th><th scope="col" style={th}>Texts</th><th scope="col" style={th}>Quotes</th>
            </tr></thead>
            <tbody>
              {months.map((m, i) => {
                const change = changeText(m.peakActiveClients, months[i + 1]?.peakActiveClients)
                return (
                  <tr key={m.month}>
                    <th scope="row" style={{ ...td, textAlign: "left", fontWeight: 600 }}>{monthLabel(m.month)}<div style={{ fontSize: 11, fontWeight: 400, color: "var(--hf-text-muted)" }}>{m.days} day{m.days === 1 ? "" : "s"} counted</div></th>
                    <td style={td}>{m.peakActiveClients}{change && <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{change}</div>}</td>
                    <td style={td}>{m.peakStaffUsers}</td><td style={td}>{m.peakPortalUsers}</td><td style={td}>{m.peakActiveAgreements}</td><td style={td}>{m.smsSent}</td><td style={td}>{m.quotes}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        )}
      </div>
    </div>
  )
}
