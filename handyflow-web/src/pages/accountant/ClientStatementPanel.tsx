// src/pages/accountant/ClientStatementPanel.tsx
// One client's statement: what is still owed, with payments and credits taken off, aged. A view, not a new invoice.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { fmtR } from "./practice.logic"
import { btn, card } from "./ui"
const unwrap = (r: any) => r.data?.data ?? r.data

export default function ClientStatementPanel({ clientId }: { clientId: string }) {
  const canFinance = usePermission("ACCOUNTANT_FINANCE_READ") || usePermission("ACCOUNTANT_READ")
  const [open, setOpen] = useState(false)
  const { data: s, isLoading } = useQuery<any>({
    queryKey: ["acc-client-statement", clientId], enabled: open && canFinance,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/statement`)),
  })
  if (!canFinance) return null
  const lines: any[] = s?.members?.[0]?.lines ?? []
  return (
    <div style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <h3 className="hf-acc-h" style={{ margin: 0 }}>Statement</h3>
        <button style={btn} onClick={() => setOpen(!open)}>{open ? "Hide" : "Show statement"}</button>
      </div>
      {open && (isLoading || !s ? <div>Loading…</div> : (
        <div className="hf-print-area" style={{ fontSize: 12, marginTop: 8 }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline" }}>
            <b>Statement for {s.groupName}, as at {s.asOf}</b>
            <button style={btn} onClick={() => window.print()}>Print</button>
          </div>
          {lines.length === 0 ? <div style={{ margin: "6px 0", color: "var(--hf-text-secondary)" }}>Nothing owing.</div> : (
            <table style={{ width: "100%", borderCollapse: "collapse", marginTop: 6 }}>
              <thead><tr><th style={{ textAlign: "left" }}>Invoice</th><th style={{ textAlign: "left" }}>Due</th><th style={{ textAlign: "right" }}>Total</th><th style={{ textAlign: "right" }}>Paid</th><th style={{ textAlign: "right" }}>Credited</th><th style={{ textAlign: "right" }}>Balance</th><th style={{ textAlign: "right" }}>Days overdue</th></tr></thead>
              <tbody>{lines.map((l: any) => (
                <tr key={l.feeNoteId}><td>{l.invoiceNumber}</td><td>{l.dueDate}</td><td style={{ textAlign: "right" }}>{fmtR(l.total)}</td><td style={{ textAlign: "right" }}>{fmtR(l.paid)}</td><td style={{ textAlign: "right" }}>{fmtR(l.credited)}</td><td style={{ textAlign: "right" }}>{fmtR(l.balance)}</td><td style={{ textAlign: "right" }}>{l.daysOverdue || "—"}</td></tr>))}</tbody>
            </table>)}
          <div style={{ marginTop: 8, display: "flex", gap: 14, flexWrap: "wrap" }}>
            <span>Current {fmtR(s.current)}</span><span>1–30 {fmtR(s.d1to30)}</span><span>31–60 {fmtR(s.d31to60)}</span><span>61–90 {fmtR(s.d61to90)}</span><span>Over 90 {fmtR(s.over90)}</span>
            <b style={{ marginLeft: "auto" }}>Total owing {fmtR(s.totalBalance)}</b>
          </div>
        </div>))}
    </div>
  )
}
