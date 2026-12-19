// Margin per item for a date range (phase 2E). Managers only: it shows what items cost. Revenue is ex-VAT.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { defaultRange, money, rangeProblem } from "./posSalesReport.logic"
import { coverageNote, pct, type MarginData, type MarginLine } from "./posMargin"

function message(e: unknown): string {
  return (e as { response?: { status?: number; data?: { message?: string } } } | null)?.response?.data?.message || "Could not load the report."
}

const th = { padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)", textAlign: "right" as const }
const td = { padding: "6px 8px", fontSize: 13, textAlign: "right" as const, fontVariantNumeric: "tabular-nums" as const }

function Row({ g, bold }: { g: MarginLine; bold?: boolean }) {
  return (
    <tr style={{ fontWeight: bold ? 700 : 400 }}>
      <td style={{ ...td, textAlign: "left" }}>{g.label}</td>
      <td style={td}>{Number(g.qty)}</td>
      <td style={td}>{money(g.revenue)}</td>
      <td style={td}>{money(g.cost)}</td>
      <td style={td}>{money(g.margin)}</td>
      <td style={td}>{pct(g.marginPct)}</td>
      <td style={td}>{g.unknownCostRevenue > 0 ? money(g.unknownCostRevenue) : ""}</td>
    </tr>
  )
}

export default function PosMarginReport() {
  const initial = defaultRange()
  const [from, setFrom] = useState(initial.from)
  const [to, setTo] = useState(initial.to)
  const [data, setData] = useState<MarginData | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const problem = rangeProblem(from, to)

  async function run() {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get("/api/v1/pos/reports/margin", { params: { from, to } })
      setData(r.data?.data ?? r.data)
    } catch (e) { setError(message(e)); setData(null) } finally { setBusy(false) }
  }

  const note = data ? coverageNote(data.totals) : null

  return (
    <div style={{ maxWidth: 980 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Margin by item</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Sales less returns, VAT left out. Margin uses the cost each item had when it was sold; sales made before costs were kept, or on items with no cost set, are not guessed at.
      </p>
      <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginBottom: 12 }}>
        <label style={{ fontSize: 12 }}>From<br /><input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        <label style={{ fontSize: 12 }}>To<br /><input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
        <button type="button" disabled={busy || !!problem} onClick={run}>{busy ? "Loading…" : "Show"}</button>
      </div>
      {problem && <p style={{ color: "#b91c1c", fontSize: 12 }}>{problem}</p>}
      {error && !problem && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}

      {data && data.items.length === 0 && <p style={{ fontSize: 13 }}>No sales in this period.</p>}
      {data && data.items.length > 0 && (
        <>
          {note && <p style={{ fontSize: 12, background: "#fffbeb", border: "1px solid #f59e0b", borderRadius: 8, padding: "6px 10px" }}>{note}</p>}
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr>
                <th style={{ ...th, textAlign: "left" }}>Item</th><th style={th}>Qty</th><th style={th}>Revenue</th>
                <th style={th}>Cost</th><th style={th}>Margin</th><th style={th}>Margin %</th><th style={th}>Cost unknown</th>
              </tr>
            </thead>
            <tbody>
              {data.items.map((g) => <Row key={g.key} g={g} />)}
              <Row g={data.totals} bold />
            </tbody>
          </table>
          <p style={{ fontSize: 11, opacity: 0.7 }}>
            "Cost unknown" is revenue left out of the margin. A discount on the whole sale is not in these figures, so margin can read a little high on those sales. Days are in {data.timeZone} time.
          </p>
        </>
      )}
    </div>
  )
}
