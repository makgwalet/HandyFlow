// src/pages/accountant/UsageTab.tsx
// How much of the Accountant module the practice uses, today and by month. Counts only. Nothing is limited by this screen.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { UsageMonth, monthLabel, bytesText, changeText } from "./usage.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
const th: React.CSSProperties = { textAlign: "left", fontSize: 12, padding: "6px 8px", borderBottom: "1px solid var(--hf-border)", color: "var(--hf-text-muted)" }
const td: React.CSSProperties = { fontSize: 13, padding: "6px 8px", borderBottom: "1px solid var(--hf-border)" }

export default function UsageTab() {
  const { data, isLoading, isError } = useQuery<any>({ queryKey: ["acc-usage"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/usage?months=12")) })
  if (isLoading) return <div style={card}>Loading usage…</div>
  if (isError || !data) return <div style={card}>Usage could not be loaded. You need permission to manage the practice to see it.</div>
  const t = data.today
  const months: UsageMonth[] = [...(data.months ?? [])].reverse()
  const tiles: [string, string][] = [
    ["Active clients", String(t.activeClients)], ["Staff using the module", String(t.staffUsers)], ["Client portal users", String(t.portalUsers)],
    ["Branches", String(t.branches)], ["Fee notes this month", String(t.feeNotesMonth)], ["Tax documents this month", String(t.taxDocumentsMonth)],
    ["Document requests this month", String(t.docRequestsMonth)], ["Documents stored", String(t.documentsStored)], ["Storage used", bytesText(t.storageBytes)],
  ]
  return (
    <div>
      <div style={card}>
        <h3 style={{ margin: "0 0 4px" }}>Usage today</h3>
        <p style={{ margin: "0 0 12px", fontSize: 12, color: "var(--hf-text-muted)" }}>Counts only, recorded daily. Nothing is limited or blocked by these numbers.</p>
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(170px, 1fr))", gap: 10 }}>
          {tiles.map(([k, v]) => (
            <div key={k} style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 10 }}>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{k}</div>
              <div style={{ fontSize: 20, fontWeight: 600 }}>{v}</div>
            </div>
          ))}
        </div>
      </div>
      <div style={card}>
        <h3 style={{ margin: "0 0 8px" }}>By month</h3>
        {months.length === 0 ? <p style={{ fontSize: 13 }}>History starts building from tonight's first daily count.</p> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr>
              {["Month", "Clients (peak)", "Staff (peak)", "Portal users (peak)", "Fee notes", "Tax documents", "Requests", "Documents (peak)", "Storage (peak)"].map(h => <th key={h} style={th}>{h}</th>)}
            </tr></thead>
            <tbody>
              {months.map((m, i) => {
                const prev = months[i + 1]
                return (
                  <tr key={m.month}>
                    <td style={td}>{monthLabel(m.month)}<div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{m.days} day{m.days === 1 ? "" : "s"} counted</div></td>
                    <td style={td}>{m.peakActiveClients}<div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{changeText(m.peakActiveClients, prev?.peakActiveClients)}</div></td>
                    <td style={td}>{m.peakStaffUsers}</td><td style={td}>{m.peakPortalUsers}</td><td style={td}>{m.feeNotes}</td>
                    <td style={td}>{m.taxDocuments}</td><td style={td}>{m.docRequests}</td><td style={td}>{m.peakDocumentsStored}</td>
                    <td style={td}>{bytesText(m.peakStorageBytes)}</td>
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
