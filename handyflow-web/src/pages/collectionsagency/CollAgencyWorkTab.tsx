// My work: accounts that need attention today and why. Computed on the server from the contact log, receipts and disputes; nothing is stored here.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { emptyMessage, groupByReason, truncationNote, type WorkOverview } from "./work.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const fmtMoney = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)
const th: React.CSSProperties = { textAlign: "left", padding: "6px 8px", fontSize: 12, color: "var(--hf-text-muted)", borderBottom: "1px solid var(--hf-border)" }
const td: React.CSSProperties = { padding: "7px 8px", fontSize: 13, borderBottom: "1px solid var(--hf-border)" }

export default function CollAgencyWorkTab() {
  const canManage = usePermission("COLLECTIONSAGENCY_MANAGE") || usePermission("COLLECTIONSAGENCY_ADMIN")
  const [scope, setScope] = useState<"mine" | "all">("mine")
  const [staleDays, setStaleDays] = useState(14)
  const q = useQuery<WorkOverview>({ queryKey: ["ca-my-work", scope, staleDays], queryFn: async () => unwrap(await apiClient.get("/api/v1/collections-agency/my-work", { params: { scope, staleDays } })), enabled: canManage })

  if (!canManage) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>You do not have access to this list.</p>
  const o = q.data
  const groups = groupByReason(o?.items ?? [])
  const note = truncationNote(o)

  return (
    <div style={{ maxWidth: 960 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>My work</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Accounts that need attention, most urgent first. This list is worked out each time you open it from the contact log, receipts and disputes.</p>
      <div style={{ display: "flex", gap: 12, alignItems: "center", marginBottom: 14, flexWrap: "wrap" }}>
        <label style={{ fontSize: 13 }}>Show <select aria-label="Scope" value={scope} onChange={e => setScope(e.target.value as "mine" | "all")} style={{ marginLeft: 4 }}><option value="mine">My accounts</option><option value="all">All accounts</option></select></label>
        <label style={{ fontSize: 13 }}>No recent contact after <input aria-label="Days without contact" type="number" min={1} max={365} value={staleDays} onChange={e => setStaleDays(Math.min(365, Math.max(1, Number(e.target.value) || 14)))} style={{ width: 60, margin: "0 4px" }} /> days</label>
      </div>
      {q.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger, #b00020)" }}>Could not load the list. Please try again.</p>}
      {o && o.items.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>{emptyMessage(o)}</p>}
      {groups.map(g => (
        <section key={g.reason} style={{ marginBottom: 18 }}>
          <h3 style={{ fontSize: 13.5, fontWeight: 700, margin: "0 0 6px" }}>{g.label} ({g.items.length})</h3>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Debtor</th><th style={th}>Reference</th><th style={{ ...th, textAlign: "right" }}>Balance</th><th style={th}>Why</th></tr></thead>
            <tbody>{g.items.map(i => (
              <tr key={i.accountId}><td style={td}>{i.debtorName}</td><td style={td}>{i.accountReference ?? ""}</td><td style={{ ...td, textAlign: "right" }}>{fmtMoney(i.balance)}</td><td style={td}>{i.detail}</td></tr>
            ))}</tbody>
          </table>
        </section>
      ))}
      {note && <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>{note}</p>}
    </div>
  )
}
