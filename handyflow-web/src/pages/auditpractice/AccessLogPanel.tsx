// Who opened workpapers and downloaded reports. Opens are recorded by the server; downloads are built in the browser and reported by it.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { accessLogText, type AccessLogEntry } from "./auditPractice.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const th: React.CSSProperties = { textAlign: "left", fontSize: 12, padding: "6px 8px", borderBottom: "1px solid var(--hf-border)", whiteSpace: "nowrap" }
const td: React.CSSProperties = { fontSize: 13, padding: "6px 8px", borderBottom: "1px solid var(--hf-border-subtle)" }

export function AccessLogPanel({ engagementId }: { engagementId?: string }) {
  const q = useQuery<AccessLogEntry[]>({
    queryKey: ["ap-access-log", engagementId ?? "all"],
    queryFn: async () => {
      const d = unwrap(await apiClient.get("/api/v1/audit-practice/access-log", { params: engagementId ? { engagementId, limit: 100 } : { limit: 100 } }))
      return Array.isArray(d) ? d : []
    },
  })
  const rows = q.data ?? []
  return (
    <section style={{ margin: "22px 0 0" }}>
      <h3 style={{ fontSize: 14, margin: "0 0 4px" }}>Access log</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>
        Who opened {engagementId ? "this engagement's" : "the firm's"} workpapers and downloaded reports (latest 100). Opening a workpaper is recorded by the system; a repeat open within 10 minutes is one entry.
        A download is reported by the browser that made it, so it shows a download was made, not that the file was kept or shared. Entries cannot be changed or deleted.
      </p>
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the access log. Please try again.</p>}
      {q.isSuccess && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Nothing recorded yet.</p>}
      {rows.length > 0 && (
        <div style={{ overflowX: "auto" }}>
          <table style={{ borderCollapse: "collapse", width: "100%" }}>
            <thead><tr><th style={th}>When</th><th style={th}>Who</th><th style={th}>What</th>{!engagementId && <th style={th}>Engagement</th>}</tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.id}>
                <td style={td}>{new Date(r.at).toLocaleString()}</td>
                <td style={td}>{r.userName || "Unknown user"}</td>
                <td style={td}>{accessLogText(r)}</td>
                {!engagementId && <td style={td}>{r.engagementReference ?? "-"}</td>}
              </tr>))}</tbody>
          </table>
        </div>
      )}
    </section>
  )
}
