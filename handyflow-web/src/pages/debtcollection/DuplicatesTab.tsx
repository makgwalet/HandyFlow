// src/pages/debtcollection/DuplicatesTab.tsx
// Open cases that may be the same debtor opened more than once. Read-only: nothing is merged or changed here.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { reasonText, strengthLabel, summaryText, type Overview } from "./duplicates.logic"

const fmtR = (n: any) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`

export default function DuplicatesTab() {
  const { data, isLoading, isError } = useQuery<Overview>({ queryKey: ["dc-duplicates"], queryFn: async () => { const r = await apiClient.get("/api/v1/debtcollection/cases/possible-duplicates"); return r.data?.data ?? r.data } })
  return (
    <div style={{ maxWidth: 900 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Possible duplicate cases</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Open cases that share a customer, email, phone number or name. This only points them out; nothing is merged. Open each case from the Cases screen to compare and decide.</p>
      {isLoading && <p style={{ fontSize: 12.5 }}>Loading…</p>}
      {isError && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>Could not load the list. Please try again.</p>}
      {data && <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>{summaryText(data, data.groups.length)}</p>}
      {data?.groups.map((g, gi) => (
        <div key={gi} style={{ border: "1px solid var(--hf-border)", borderRadius: 12, marginBottom: 12, overflow: "hidden" }}>
          <div style={{ padding: "9px 16px", background: "var(--hf-surface)", fontSize: 12.5, display: "flex", justifyContent: "space-between", gap: 12 }}>
            <span><strong>{strengthLabel(g)}</strong> · {reasonText(g.reasons)}</span>
            <span style={{ fontWeight: 600 }}>{fmtR(g.combinedOutstanding)} together</span>
          </div>
          {g.cases.map(c => (
            <div key={c.id} style={{ padding: "8px 16px", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5, display: "flex", justifyContent: "space-between", gap: 12 }}>
              <span><strong>{c.caseNumber}</strong> · {c.debtorName}{c.email ? ` · ${c.email}` : ""}{c.phone ? ` · ${c.phone}` : ""}</span>
              <span>{c.status.replace(/_/g, " ").toLowerCase()} · {fmtR(c.outstanding)}</span>
            </div>
          ))}
        </div>
      ))}
    </div>
  )
}
