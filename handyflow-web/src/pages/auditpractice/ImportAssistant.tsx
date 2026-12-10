// Helps load an export from an accounting package. Save the export as CSV (or tab-separated text) from the package or from Excel, choose the file or paste it, confirm which column is which, and use the result.
// The file is read in the browser and nothing is sent until the usual import button is pressed.
import { useMemo, useState } from "react"
import { FIELDS, convert, guessMapping, parseDelimited, type DateOrder, type Target } from "./tabularImport"

const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const MAX_BYTES = 5 * 1024 * 1024

export function ImportAssistant({ target, onUse }: { target: Target; onUse: (text: string) => void }) {
  const [raw, setRaw] = useState("")
  const [hasHeader, setHasHeader] = useState(true)
  const [order, setOrder] = useState<DateOrder>("DMY")
  const [map, setMap] = useState<Record<string, number> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const parsed = useMemo(() => (raw.trim() ? parseDelimited(raw) : null), [raw])
  const headers = parsed?.rows[0] ?? []
  const effective = map ?? (parsed ? guessMapping(target, hasHeader ? headers : []) : null)
  const result = useMemo(() => (parsed && effective ? convert(target, parsed.rows, hasHeader, effective, order) : null), [parsed, effective, hasHeader, order, target])
  const colName = (i: number) => (hasHeader && headers[i] ? headers[i] : `Column ${i + 1}`)
  const onFile = async (f: File | undefined) => {
    if (!f) return
    if (f.size > MAX_BYTES) { setError("That file is too large (5 MB at most)."); return }
    if (/\.xlsx?$/i.test(f.name)) { setError("Save the sheet as CSV from Excel first (File, Save As, CSV), then choose that file."); return }
    setError(null); setMap(null); setRaw(await f.text())
  }
  return (
    <details style={{ width: "100%" }}>
      <summary style={{ fontSize: 13, cursor: "pointer" }}>Load an export from an accounting package</summary>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center", margin: "8px 0" }}>
        <label style={{ fontSize: 12 }}>Choose a CSV or text file <input aria-label="Export file" type="file" accept=".csv,.tsv,.txt,text/csv,text/plain" onChange={e => void onFile(e.target.files?.[0])} /></label>
      </div>
      <textarea aria-label="Pasted export" style={{ ...inp, width: "100%", minHeight: 60 }} placeholder="Or paste the export here, including its heading row" value={raw} onChange={e => { setRaw(e.target.value); setMap(null); setError(null) }} />
      {error && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {parsed && effective && (
        <div style={{ marginTop: 6 }}>
          <label style={{ fontSize: 12 }}><input type="checkbox" checked={hasHeader} onChange={e => { setHasHeader(e.target.checked); setMap(null) }} /> The first row is the heading</label>
          {target === "JOURNAL" && <label style={{ fontSize: 12, marginLeft: 12 }}>Dates written as <select aria-label="Date order" style={inp} value={order} onChange={e => setOrder(e.target.value as DateOrder)}><option value="DMY">day/month/year</option><option value="MDY">month/day/year</option></select></label>}
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", margin: "6px 0" }}>
            {FIELDS[target].map(f => (
              <label key={f.key} style={{ fontSize: 12 }}>{f.label}{f.required ? " *" : ""}{" "}
                <select aria-label={`Column for ${f.label}`} style={inp} value={effective[f.key]} onChange={e => setMap({ ...effective, [f.key]: Number(e.target.value) })}>
                  <option value={-1}>Not in the file</option>
                  {Array.from({ length: Math.max(...parsed.rows.map(r => r.length)) }, (_, i) => <option key={i} value={i}>{colName(i)}</option>)}
                </select>
              </label>))}
          </div>
          {result && result.problems.length > 0 && <ul style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "4px 0" }}>{result.problems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
          {result && result.problems.length === 0 && (
            <>
              <p style={{ fontSize: 12, margin: "4px 0" }}>{result.lines} lines ready. First lines:</p>
              <pre style={{ fontSize: 11, background: "var(--hf-surface-muted)", padding: 6, borderRadius: 6, overflowX: "auto" }}>{result.preview.map(l => l.replace(/\t/g, "  |  ")).join("\n")}</pre>
            </>)}
          <button style={btn} disabled={!result || result.problems.length > 0 || result.lines === 0} onClick={() => { if (result) { onUse(result.text); setRaw(""); setMap(null) } }}>Use these lines</button>
        </div>)}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Works from the column headings and asks you to confirm them; it does not depend on one package's layout. It reads CSV and tab-separated files. For an Excel file, save it as CSV first. This is not a live connection to the package.</p>
    </details>
  )
}
