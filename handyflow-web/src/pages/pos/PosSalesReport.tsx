// Sales by till or by cashier for a date range (phase 2A). Read-only. Figures include VAT; refunds are taken off.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { defaultRange, money, rangeProblem, type GroupBy, type SalesByData, type SalesLine } from "./posSalesReport.logic"

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not load the report."
}

const th = { textAlign: "left" as const, padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)" }
const td = { padding: "6px 8px", fontSize: 13 }
const num = { ...td, textAlign: "right" as const, fontVariantNumeric: "tabular-nums" as const }

function Row({ g, bold }: { g: SalesLine; bold?: boolean }) {
  const w = bold ? 700 : 400
  return (
    <tr style={{ fontWeight: w }}>
      <td style={td}>{g.label}</td>
      <td style={num}>{g.salesCount}</td>
      <td style={num}>{money(g.salesTotal)}</td>
      <td style={num}>{g.refundCount}</td>
      <td style={num}>{money(g.refundTotal)}</td>
      <td style={num}>{money(g.netTotal)}</td>
      <td style={num}>{money(g.netVat)}</td>
    </tr>
  )
}

export default function PosSalesReport() {
  const initial = defaultRange()
  const [from, setFrom] = useState(initial.from)
  const [to, setTo] = useState(initial.to)
  const [groupBy, setGroupBy] = useState<GroupBy>("TILL")
  const [data, setData] = useState<SalesByData | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const problem = rangeProblem(from, to)

  async function run() {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get("/api/v1/pos/reports/sales-by", { params: { from, to, groupBy } })
      setData(r.data?.data ?? r.data)
    } catch (e) { setError(message(e)); setData(null) } finally { setBusy(false) }
  }

  return (
    <div style={{ maxWidth: 900 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Sales by till or cashier</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Sales less refunds, VAT included. A refund counts for the till or person who processed it, on the day it was processed. Voided sales are left out.
      </p>
      <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginBottom: 12 }}>
        <label style={{ fontSize: 12 }}>From<br /><input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        <label style={{ fontSize: 12 }}>To<br /><input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
        <label style={{ fontSize: 12 }}>By<br />
          <select value={groupBy} onChange={(e) => setGroupBy(e.target.value as GroupBy)}>
            <option value="TILL">Till</option>
            <option value="CASHIER">Cashier</option>
          </select>
        </label>
        <button type="button" disabled={busy || !!problem} onClick={run}>{busy ? "Loading…" : "Show"}</button>
      </div>
      {problem && <p style={{ color: "#b91c1c", fontSize: 12 }}>{problem}</p>}
      {error && !problem && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}

      {data && data.groups.length === 0 && <p style={{ fontSize: 13 }}>No sales or refunds in this period.</p>}
      {data && data.groups.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead>
            <tr>
              <th style={th}>{data.groupBy === "TILL" ? "Till" : "Cashier"}</th>
              <th style={{ ...th, textAlign: "right" }}>Sales</th>
              <th style={{ ...th, textAlign: "right" }}>Sales total</th>
              <th style={{ ...th, textAlign: "right" }}>Refunds</th>
              <th style={{ ...th, textAlign: "right" }}>Refunded</th>
              <th style={{ ...th, textAlign: "right" }}>Net</th>
              <th style={{ ...th, textAlign: "right" }}>Net VAT</th>
            </tr>
          </thead>
          <tbody>
            {data.groups.map((g) => <Row key={g.key} g={g} />)}
            <Row g={data.totals} bold />
          </tbody>
        </table>
      )}
      {data && <p style={{ fontSize: 11, opacity: 0.7 }}>Days are in {data.timeZone} time.</p>}
    </div>
  )
}
