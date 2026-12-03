// src/pages/accountant/ClientMonthsPanel.tsx
// A client's twelve months: open or closed, and how many journals are not posted yet. Closing and reopening are
// separate permissions; reopening needs a written reason.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"

const unwrap = (r: any) => r.data?.data ?? r.data
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16 }
const th: React.CSSProperties = { textAlign: "left", fontWeight: 600, color: "var(--hf-text-secondary)", padding: "4px 6px" }
const td: React.CSSProperties = { padding: "6px", borderTop: "1px solid var(--hf-border)" }
const btn: React.CSSProperties = { padding: "4px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12 }
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

export default function ClientMonthsPanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canClose = usePermission("ACCOUNTANT_PERIOD_CLOSE")
  const canReopen = usePermission("ACCOUNTANT_PERIOD_REOPEN")
  const [year, setYear] = useState(new Date().getFullYear())
  const [error, setError] = useState("")
  const [reopening, setReopening] = useState<number | null>(null)
  const [reason, setReason] = useState("")
  const key = ["acc-client-months", clientId, year]

  const { data: rows = [], isLoading } = useQuery<any[]>({
    queryKey: key,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/periods?year=${year}`)) ?? [],
  })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const done = () => { setError(""); setReopening(null); setReason(""); qc.invalidateQueries({ queryKey: key }) }
  const close = useMutation({
    mutationFn: (month: number) => apiClient.post(`/api/v1/accountant/clients/${clientId}/periods/${year}/${month}/close`),
    onSuccess: done, onError: fail,
  })
  const reopen = useMutation({
    mutationFn: (month: number) => apiClient.post(`/api/v1/accountant/clients/${clientId}/periods/${year}/${month}/reopen`, { reason }),
    onSuccess: done, onError: fail,
  })

  return (
    <div style={card}>
      <div style={{ display: "flex", alignItems: "center", gap: 10, marginBottom: 8 }}>
        <h3 style={{ margin: 0 }}>Months</h3>
        <input type="number" aria-label="Year" value={year} onChange={e => setYear(parseInt(e.target.value) || year)}
          style={{ width: 80, padding: "6px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13 }} />
      </div>
      <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 8 }}>
        A closed month takes no new journals. A month can be closed after its last day, once every journal in it is posted.
      </div>
      {error && <div role="alert" style={{ marginBottom: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
      {isLoading ? <div>Loading…</div> : (
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13 }}>
          <thead><tr><th style={th}>Month</th><th style={th}>Status</th><th style={th}>Journals not posted</th><th style={th}>Closed</th><th style={th}></th></tr></thead>
          <tbody>{rows.map((r: any) => (
            <tr key={r.month}>
              <td style={td}>{MONTHS[r.month - 1]}</td>
              <td style={{ ...td, fontWeight: 600 }}>{r.status === "LOCKED" ? "Closed" : "Open"}</td>
              <td style={td}>{r.unpostedJournals}</td>
              <td style={td}>{r.closedAt ? `${new Date(r.closedAt).toLocaleDateString("en-ZA")}${r.closedBy ? ` by ${r.closedBy}` : ""}` : "—"}
                {r.status !== "LOCKED" && r.lastReopenReason ? <div style={{ fontSize: 11, color: "var(--hf-text-secondary)" }}>Last reopened: {r.lastReopenReason}</div> : null}</td>
              <td style={td}>
                {r.status !== "LOCKED" && canClose && <button style={btn} disabled={close.isPending} onClick={() => close.mutate(r.month)}>Close month</button>}
                {r.status === "LOCKED" && canReopen && reopening !== r.month && <button style={btn} onClick={() => { setReopening(r.month); setReason(""); setError("") }}>Reopen…</button>}
                {reopening === r.month && (
                  <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                    <input aria-label="Reason for reopening" placeholder="Why is it being reopened? (at least 10 characters)" value={reason} maxLength={500}
                      onChange={e => setReason(e.target.value)} style={{ flex: 1, minWidth: 220, padding: "4px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12 }} />
                    <button style={btn} disabled={reason.trim().length < 10 || reopen.isPending} onClick={() => reopen.mutate(r.month)}>Reopen month</button>
                    <button style={btn} onClick={() => setReopening(null)}>Cancel</button>
                  </div>
                )}
              </td>
            </tr>))}</tbody>
        </table>
      )}
    </div>
  )
}
