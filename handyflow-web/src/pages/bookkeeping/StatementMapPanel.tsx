// Import a bank file whose columns are not Date, Description, Reference, Amount: confirm which column is which, check the preview, then import.
import { useState } from "react"
import { money } from "./bookkeeping.logic"
import { analyse, mapRows, toStandardCsv, type Analysis, type DateFormat, type Mapping } from "./statementMap.logic"
import { btn, card, danger, field, muted, primary, right, td, th } from "./ui"

type Props = { onImport: (standardCsv: string) => void; busy?: boolean }

export default function StatementMapPanel({ onImport, busy }: Props) {
  const [open, setOpen] = useState(false)
  const [a, setA] = useState<Analysis | null>(null), [m, setM] = useState<Mapping | null>(null), [name, setName] = useState("")
  const load = async (f: File | undefined) => {
    if (!f) return
    const an = analyse(await f.text())
    setA(an); setM(an.guess); setName(f.name)
  }
  if (!open) return <button style={btn} onClick={() => setOpen(true)}>Import a file with other columns…</button>

  const mapped = a && m ? mapRows(a, m) : null
  const labels = a ? (a.headers.length ? a.headers : (a.rows[0]?.cells ?? []).map((_, i) => `Column ${i + 1}`)) : []
  const col = (label: string, key: keyof Mapping, none: string) => (
    <label style={muted}>{label}{" "}
      <select aria-label={label} value={m ? (m[key] as number) : -1} onChange={e => setM({ ...m!, [key]: Number(e.target.value) })} style={field}>
        <option value={-1}>{none}</option>
        {labels.map((h, i) => <option key={i} value={i}>{h || `Column ${i + 1}`}</option>)}
      </select>
    </label>
  )
  const canImport = !!mapped && mapped.problems.length === 0 && mapped.lines.length > 0 && !busy
  return (
    <div style={{ ...card, marginTop: 10 }}>
      <h3 style={{ marginTop: 0 }}>Import a bank file with other columns</h3>
      <p style={muted}>Choose the file, confirm which column is which and how dates are written, check the preview, then import. It becomes the usual statement file, so the same checks apply: the same lines are never imported twice, and nothing is imported unless every line reads cleanly.</p>
      <label style={muted}>File <input aria-label="Bank file" type="file" accept=".csv,.txt,.tsv" onChange={e => load(e.target.files?.[0])} /></label>
      {a && m && (
        <div style={{ marginTop: 10 }}>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 8 }}>
            {col("Date column", "date", "Choose…")}
            {col("Description column", "description", "Choose…")}
            {col("Reference column", "reference", "None")}
            {col("Amount column", "amount", "None (use debit and credit)")}
            {m.amount < 0 && col("Debit column", "debit", "Choose…")}
            {m.amount < 0 && col("Credit column", "credit", "Choose…")}
            <label style={muted}>Dates are written{" "}
              <select aria-label="Date style" value={m.dateFormat} onChange={e => setM({ ...m, dateFormat: e.target.value as DateFormat })} style={field}>
                <option value="DMY">Day / month / year</option><option value="MDY">Month / day / year</option><option value="YMD">Year first</option>
              </select>
            </label>
          </div>
          {a.warnings.map((w, i) => <p key={i} style={muted}>{w}</p>)}
          {mapped && mapped.problems.length > 0 && <ul role="alert" style={danger}>{mapped.problems.slice(0, 8).map((p, i) => <li key={i}>{p}</li>)}{mapped.problems.length > 8 && <li>…and {mapped.problems.length - 8} more.</li>}</ul>}
          {mapped && mapped.lines.length > 0 && (
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
              <thead><tr><th style={th}>Date</th><th style={th}>Description</th><th style={th}>Reference</th><th style={{ ...th, ...right }}>Amount (+ in, − out)</th></tr></thead>
              <tbody>{mapped.lines.slice(0, 8).map(l => <tr key={l.line} style={{ borderTop: "1px solid var(--hf-border)" }}><td style={td}>{l.date}</td><td style={td}>{l.description}</td><td style={td}>{l.reference}</td><td style={{ ...td, ...right }}>{money(l.amount)}</td></tr>)}</tbody>
            </table>
          )}
          {mapped && mapped.lines.length > 0 && <p style={muted}>{mapped.lines.length} {mapped.lines.length === 1 ? "line" : "lines"} in {name}{mapped.skippedSummaryRows > 0 ? `; ${mapped.skippedSummaryRows} balance or total ${mapped.skippedSummaryRows === 1 ? "row" : "rows"} left out` : ""}. Check the first few above before importing.</p>}
        </div>
      )}
      <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
        <button style={primary} disabled={!canImport} onClick={() => { if (mapped) { onImport(toStandardCsv(mapped.lines)); setOpen(false); setA(null); setM(null) } }}>Import these lines</button>
        <button style={btn} onClick={() => { setOpen(false); setA(null); setM(null) }}>Close</button>
      </div>
    </div>
  )
}
