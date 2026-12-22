// "Compensation Fund earnings": what each person was paid from 1 March to the end of February, held to the Fund's maximum. Fetched only when asked for.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { useAuth } from "../../hooks/useAuth"
import { COIDA_NOTE, canSeeCoida, coidaCsvUrl, coidaFile, coidaProblem, coidaUrl, rand, type CoidaWorksheet } from "./coidaEarnings.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const cell = { padding: "5px 6px", textAlign: "right" as const, fontSize: 12, borderTop: "1px solid var(--hf-border-subtle)" }
const btn = { padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }
const field = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }

export default function CoidaEarningsPanel() {
  const { user } = useAuth()
  const [year, setYear] = useState(new Date().getMonth() >= 2 ? new Date().getFullYear() + 1 : new Date().getFullYear()), [maximum, setMaximum] = useState("")
  const [sheet, setSheet] = useState<CoidaWorksheet | null>(null), [error, setError] = useState("")
  if (!canSeeCoida(user?.permissions ?? [])) return null
  const problem = coidaProblem(year, maximum)
  const show = async () => { try { setError(""); setSheet(unwrap<CoidaWorksheet>(await apiClient.get(coidaUrl(year, maximum)))) } catch (e: any) { setSheet(null); setError(e?.response?.data?.message ?? "The worksheet could not be made.") } }
  const download = async () => {
    try {
      const res = await apiClient.get(coidaCsvUrl(year, maximum), { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "text/csv" }))
      const a = document.createElement("a"); a.href = url; a.download = coidaFile(year); a.click(); URL.revokeObjectURL(url)
    } catch (e: any) { setError("The file could not be downloaded.") }
  }
  return (
    <section aria-label="Compensation Fund earnings" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginTop: 22, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Compensation Fund earnings</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>{COIDA_NOTE}</div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div><label htmlFor="coida-year" style={{ display: "block", fontSize: 12 }}>Period ends in February of</label><input id="coida-year" type="number" value={year} style={{ ...field, width: 90 }} onChange={e => setYear(Number(e.target.value))} /></div>
        <div><label htmlFor="coida-max" style={{ display: "block", fontSize: 12 }}>Maximum earnings per person (R)</label><input id="coida-max" inputMode="decimal" value={maximum} style={{ ...field, width: 140 }} onChange={e => setMaximum(e.target.value)} /></div>
        <button type="button" style={btn} disabled={!!problem} onClick={show}>Show earnings</button>
        {sheet && <button type="button" style={btn} onClick={download}>Download as spreadsheet (with ID numbers)</button>}
      </div>
      {maximum.trim() !== "" && problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{problem}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
      {sheet && <div role="region" aria-label="Earnings worksheet" style={{ marginTop: 10, overflowX: "auto" }}>
        <div style={{ fontSize: 13 }}>{sheet.people} people paid {sheet.from} to {sheet.to} · average {sheet.averageEmployees} paid a month · paid {rand(sheet.totalPaid)} · counted {rand(sheet.totalCounted)} · {sheet.overMaximum} over the maximum</div>
        <table style={{ width: "100%", borderCollapse: "collapse", marginTop: 6 }}>
          <thead><tr><th style={{ ...cell, textAlign: "left", borderTop: "none" }}>Employee</th><th style={{ ...cell, borderTop: "none" }}>Paid</th><th style={{ ...cell, borderTop: "none" }}>Counted</th><th style={{ ...cell, textAlign: "left", borderTop: "none" }}>Check</th></tr></thead>
          <tbody>{sheet.lines.map(l => <tr key={l.employeeNumber + l.name}><td style={{ ...cell, textAlign: "left" }}>{l.employeeNumber} · {l.name}</td><td style={cell}>{rand(l.earnings)}</td>
            <td style={cell}>{rand(l.counted)}{l.overMaximum ? " (held to the maximum)" : ""}</td><td style={{ ...cell, textAlign: "left" }}>{l.check ?? ""}</td></tr>)}</tbody>
        </table>
        {sheet.notes.map(n => <div key={n} style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>{n}</div>)}
      </div>}
    </section>
  )
}
