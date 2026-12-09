// Allocation: spread accounts that have no collector over the collectors by workload. Only fills empty assignments; never moves an account.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { excludedNames, incoming, summarySentence, type AllocPreview } from "./allocation.logic"

const BASE = "/api/v1/collections-agency/allocation"
const unwrap = (r: any) => r.data?.data ?? r.data
const fmtMoney = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 13, fontWeight: 600, cursor: "pointer" }
const th: React.CSSProperties = { textAlign: "left", padding: "6px 8px", fontSize: 12, color: "var(--hf-text-muted)", borderBottom: "1px solid var(--hf-border)" }
const td: React.CSSProperties = { padding: "7px 8px", fontSize: 13, borderBottom: "1px solid var(--hf-border)" }

export default function CollAgencyAllocationTab() {
  const qc = useQueryClient()
  const canManage = usePermission("COLLECTIONSAGENCY_MANAGE") || usePermission("COLLECTIONSAGENCY_ADMIN")
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const q = useQuery<AllocPreview>({ queryKey: ["ca-alloc"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/preview`)), enabled: canManage })
  const apply = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/apply`),
    onSuccess: (r: any) => { const n = unwrap(r)?.assigned ?? 0; setError(null); setMessage(`${n} account${n === 1 ? "" : "s"} assigned.`); qc.invalidateQueries({ queryKey: ["ca-alloc"] }); qc.invalidateQueries({ queryKey: ["ca-my-work"] }) },
    onError: (e: any) => { setMessage(null); setError(e?.response?.data?.message ?? "Could not assign. Please try again.") },
  })

  if (!canManage) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>You do not have access to allocation.</p>
  const p = q.data
  const proposed = p ? p.rows.filter(r => r.collectorId).length : 0

  return (
    <div style={{ maxWidth: 960 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Allocation</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Gives accounts that have no collector to the collector with the lightest workload. Accounts that already have a collector are never moved. Nothing changes until you press Assign.</p>
      {q.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger, #b00020)" }}>Could not load the proposal. Please try again.</p>}
      {message && <p role="status" style={{ fontSize: 13 }}>{message}</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger, #b00020)" }}>{error}</p>}
      {p && <>
        <p style={{ fontSize: 13 }}>{summarySentence(p)}</p>
        {excludedNames(p).length > 0 && <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>Left out because the recorded registration has expired: {excludedNames(p).join(", ")}.</p>}
        {proposed > 0 && <>
          <table style={{ width: "100%", borderCollapse: "collapse", marginBottom: 14 }}>
            <thead><tr><th style={th}>Collector</th><th style={{ ...th, textAlign: "right" }}>Now</th><th style={{ ...th, textAlign: "right" }}>Would receive</th><th style={{ ...th, textAlign: "right" }}>After</th></tr></thead>
            <tbody>{incoming(p).map(c => <tr key={c.id}><td style={td}>{c.name}</td><td style={{ ...td, textAlign: "right" }}>{c.before}</td><td style={{ ...td, textAlign: "right" }}>{c.add}</td><td style={{ ...td, textAlign: "right" }}>{c.after}</td></tr>)}</tbody>
          </table>
          <table style={{ width: "100%", borderCollapse: "collapse", marginBottom: 14 }}>
            <thead><tr><th style={th}>Debtor</th><th style={th}>Reference</th><th style={{ ...th, textAlign: "right" }}>Balance</th><th style={th}>Proposed collector</th></tr></thead>
            <tbody>{p.rows.map(r => <tr key={r.accountId}><td style={td}>{r.debtorName}</td><td style={td}>{r.accountReference ?? ""}</td><td style={{ ...td, textAlign: "right" }}>{fmtMoney(r.balance)}</td><td style={td}>{r.collectorName ?? ""}</td></tr>)}</tbody>
          </table>
          <button style={btn} disabled={apply.isPending} onClick={() => apply.mutate()}>{apply.isPending ? "Assigning..." : `Assign ${proposed} account${proposed === 1 ? "" : "s"}`}</button>
        </>}
      </>}
    </div>
  )
}
