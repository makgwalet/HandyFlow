// Takings split into standard-rated, zero-rated and exempt, sales less refunds. Managers only. Read-only. Not a VAT return.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { defaultRange, money, rangeProblem } from "./posSalesReport.logic"
import { gapText, hasUnrecorded, type TaxClasses } from "./posTaxClasses.logic"

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not load the report."
}

const th = { padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)", textAlign: "right" as const }
const td = { padding: "6px 8px", fontSize: 13, textAlign: "right" as const, fontVariantNumeric: "tabular-nums" as const }

export default function PosTaxClasses() {
  const initial = defaultRange()
  const [from, setFrom] = useState(initial.from)
  const [to, setTo] = useState(initial.to)
  const [data, setData] = useState<TaxClasses | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const problem = rangeProblem(from, to)

  async function run() {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get("/api/v1/pos/reports/tax-classes", { params: { from, to } })
      setData(r.data?.data ?? r.data)
    } catch (e) { setError(message(e)); setData(null) } finally { setBusy(false) }
  }

  return (
    <div style={{ maxWidth: 900 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Takings by tax class</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Sales less refunds, split by the class each item was sold under. This is not a VAT return and not tax advice.
      </p>
      <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginBottom: 12 }}>
        <label style={{ fontSize: 12 }}>From<br /><input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        <label style={{ fontSize: 12 }}>To<br /><input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
        <button type="button" disabled={busy || !!problem} onClick={run}>{busy ? "Loading…" : "Show"}</button>
      </div>
      {problem && <p style={{ color: "#b91c1c", fontSize: 12 }}>{problem}</p>}
      {error && !problem && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {data && (
        <>
          {data.lines.length === 0 ? <p style={{ fontSize: 13, fontWeight: 600 }}>No sales in this period.</p> : (
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={{ ...th, textAlign: "left" }}>Class</th><th style={th}>Net</th><th style={th}>VAT</th><th style={th}>Total</th></tr></thead>
              <tbody>
                {data.lines.map((l) => (
                  <tr key={l.taxClass}>
                    <td style={{ ...td, textAlign: "left" }}>{l.label}</td>
                    <td style={td}>{money(Number(l.net))}</td><td style={td}>{money(Number(l.vat))}</td><td style={td}>{money(Number(l.gross))}</td>
                  </tr>
                ))}
                <tr style={{ fontWeight: 700 }}>
                  <td style={{ ...td, textAlign: "left" }}>{data.total.label}</td>
                  <td style={td}>{money(Number(data.total.net))}</td><td style={td}>{money(Number(data.total.vat))}</td><td style={td}>{money(Number(data.total.gross))}</td>
                </tr>
              </tbody>
            </table>
          )}
          {hasUnrecorded(data) && <p role="note" style={{ fontSize: 12 }}>Some takings have no recorded class (sold before classes were kept). They are shown apart, not guessed.</p>}
          {gapText(data) && <p role="alert" style={{ fontSize: 12, background: "#fffbeb", border: "1px solid #f59e0b", borderRadius: 8, padding: "6px 10px" }}>{gapText(data)}</p>}
          <ul style={{ fontSize: 11, opacity: 0.75, paddingLeft: 18 }}>{data.notes.map((n) => <li key={n}>{n}</li>)}</ul>
        </>
      )}
    </div>
  )
}
