// Aged debtors across every client the person may see: what is owed, by how late it is.
import { useQuery } from "@tanstack/react-query"
import { useNavigate } from "react-router-dom"
import { apiClient } from "../../api/client"
import { money, unwrap } from "./bookkeeping.logic"
import { BUCKETS, lateShare, toChase, type DebtorRow, type DebtorsReport } from "./debtors.logic"
import { card, muted, right, td, th } from "./ui"

export default function DebtorsTab() {
  const navigate = useNavigate()
  const { data, isLoading, isError } = useQuery<DebtorsReport>({ queryKey: ["bk-debtors"], queryFn: async () => unwrap(await apiClient.get("/api/v1/bookkeeping/debtors")) as DebtorsReport })
  if (isLoading) return <p style={muted}>Loading…</p>
  if (isError || !data) return <div role="alert" style={card}>We could not load the debtors report.</div>
  const chase = toChase(data.rows)
  const cells = (r: DebtorRow, bold = false) => BUCKETS.map(b => <td key={b.key} style={{ ...td, ...right, fontWeight: bold ? 700 : 400 }}>{(r[b.key] as number) ? money(r[b.key] as number) : <span style={muted}>—</span>}</td>)
  return (
    <div>
      <p style={muted}>What clients owe for invoices that have gone out and are not fully paid, by days past the due date. Draft, paid and cancelled invoices are left out.</p>
      {data.rows.length === 0 ? <div style={card}>Nobody owes the practice anything.</div> : (
        <>
          <div style={{ ...card, display: "flex", gap: 24, flexWrap: "wrap" }}>
            <div><div style={muted}>Total owed</div><b style={{ fontSize: 20 }}>{money(data.totals.total)}</b></div>
            <div><div style={muted}>More than 30 days late</div><b style={{ fontSize: 20 }}>{lateShare(data.totals)}%</b></div>
            <div><div style={muted}>To chase (over 60 days)</div><b style={{ fontSize: 20 }}>{chase.length} {chase.length === 1 ? "client" : "clients"}</b></div>
          </div>
          <div style={card}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
              <thead><tr><th style={th}>Client</th>{BUCKETS.map(b => <th key={b.key} style={{ ...th, ...right }}>{b.label}</th>)}<th style={{ ...th, ...right }}>Total</th><th style={{ ...th, ...right }}>Oldest</th></tr></thead>
              <tbody>
                {data.rows.map(r => (
                  <tr key={r.clientId ?? r.clientName} style={{ borderTop: "1px solid var(--hf-border)" }}>
                    <td style={td}><button onClick={() => navigate(`/bookkeeping/invoices?client=${r.clientId}`)} style={{ all: "unset", cursor: "pointer", fontWeight: 600, textDecoration: "underline" }}>{r.clientName}</button></td>
                    {cells(r)}<td style={{ ...td, ...right, fontWeight: 700 }}>{money(r.total)}</td>
                    <td style={{ ...td, ...right }}>{r.oldestDaysLate > 0 ? `${r.oldestDaysLate} days` : "—"}</td>
                  </tr>))}
                <tr style={{ borderTop: "2px solid var(--hf-border)" }}><td style={td}><b>Total</b></td>{cells(data.totals, true)}<td style={{ ...td, ...right, fontWeight: 700 }}>{money(data.totals.total)}</td><td /></tr>
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  )
}
