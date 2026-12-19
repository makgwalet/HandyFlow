// Items POS sold that have no catalogue type, so POS counts them as stock. Managers only. Read-only.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { defaultRange, rangeProblem } from "./posSalesReport.logic"
import { itemLabel, kindText, summaryText, type Untyped } from "./posUntypedItems.logic"

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not load the report."
}

const th = { padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)", textAlign: "left" as const }
const td = { padding: "6px 8px", fontSize: 13 }

export default function PosUntypedItems() {
  const initial = defaultRange()
  const [from, setFrom] = useState(initial.from)
  const [to, setTo] = useState(initial.to)
  const [data, setData] = useState<Untyped | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const problem = rangeProblem(from, to)

  async function run() {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get("/api/v1/pos/reports/untyped-items", { params: { from, to } })
      setData(r.data?.data ?? r.data)
    } catch (e) { setError(message(e)); setData(null) } finally { setBusy(false) }
  }

  return (
    <div style={{ maxWidth: 980 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Items with no type</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        POS counts a catalogue item with no type as stock. A service sold without a type would wrongly take stock.
        This lists the items sold in the period that have no type. Set the type in the Catalogue; nothing is changed here.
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
          <p style={{ fontSize: 13, fontWeight: 600 }}>{summaryText(data)}</p>
          {data.items.length > 0 && (
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>Item</th><th style={th}>SKU</th><th style={th}>Problem</th><th style={{ ...th, textAlign: "right" }}>Qty sold</th></tr></thead>
              <tbody>
                {data.items.map((l) => (
                  <tr key={l.itemId}>
                    <td style={td}>{itemLabel(l)}</td><td style={td}>{l.sku ?? ""}</td><td style={td}>{kindText(l.kind)}</td>
                    <td style={{ ...td, textAlign: "right", fontVariantNumeric: "tabular-nums" }}>{Number(l.qtySold)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <ul style={{ fontSize: 11, opacity: 0.75, paddingLeft: 18 }}>{data.notes.map((n) => <li key={n}>{n}</li>)}</ul>
        </>
      )}
    </div>
  )
}
