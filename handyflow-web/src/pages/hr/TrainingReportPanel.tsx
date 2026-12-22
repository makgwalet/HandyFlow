// "Training report": who took part in training in a period, from Training. Fetched only when asked for.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { columnLabel } from "./equity.logic"
import { STATUS_TEXT, canSeeTraining, hoursText, rand, trainingCsvUrl, trainingFile, trainingPeriodProblem, trainingUrl, type TrainingWorksheet } from "./trainingReport.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const cell = { padding: "5px 6px", textAlign: "right" as const, fontSize: 12, borderTop: "1px solid var(--hf-border-subtle)" }
const btn = { padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }
const field = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }

export default function TrainingReportPanel({ permissions }: { permissions: string[] }) {
  const y = new Date().getFullYear()
  const [from, setFrom] = useState(`${y - 1}-04-01`), [to, setTo] = useState(`${y}-03-31`)
  const [sheet, setSheet] = useState<TrainingWorksheet | null>(null), [error, setError] = useState("")
  if (!canSeeTraining(permissions)) return null
  const problem = trainingPeriodProblem(from, to)
  const show = async () => { try { setError(""); setSheet(unwrap<TrainingWorksheet>(await apiClient.get(trainingUrl(from, to)))) } catch (e: any) { setSheet(null); setError(e?.response?.data?.message ?? "The training worksheet could not be made.") } }
  const download = async () => {
    try {
      const res = await apiClient.get(trainingCsvUrl(from, to), { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "text/csv" }))
      const a = document.createElement("a"); a.href = url; a.download = trainingFile(from, to); a.click(); URL.revokeObjectURL(url)
    } catch { setError("The file could not be downloaded.") }
  }
  const grid = (title: string, rows: TrainingWorksheet["peopleGrid"], cols: string[]) => (
    <div style={{ overflowX: "auto", marginTop: 8 }} role="region" aria-label={title}>
      <div style={{ fontWeight: 600, fontSize: 13 }}>{title}</div>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={{ ...cell, textAlign: "left", borderTop: "none" }}>Occupational level</th>{cols.map(c => <th key={c} style={{ ...cell, borderTop: "none", fontWeight: 600 }}>{columnLabel(c)}</th>)}<th style={{ ...cell, borderTop: "none" }}>Total</th></tr></thead>
        <tbody>{rows.map(r => <tr key={r.level} style={{ fontWeight: r.level === "TOTAL" ? 700 : 400 }}><td style={{ ...cell, textAlign: "left" }}>{r.label}</td>{cols.map(c => <td key={c} style={cell}>{r.counts?.[c] ?? 0}</td>)}<td style={cell}>{r.total}</td></tr>)}</tbody>
      </table>
    </div>)
  return (
    <section aria-label="Training report" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginTop: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Training report</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>A worksheet from the sessions recorded in Training, to work from when completing the annual training report. Not a form. It holds race and gender: keep downloads safe.</div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div><label htmlFor="tr-from" style={{ display: "block", fontSize: 12 }}>Training from</label><input id="tr-from" type="date" value={from} style={field} onChange={e => setFrom(e.target.value)} /></div>
        <div><label htmlFor="tr-to" style={{ display: "block", fontSize: 12 }}>Training to</label><input id="tr-to" type="date" value={to} style={field} onChange={e => setTo(e.target.value)} /></div>
        <button type="button" style={btn} disabled={!!problem} onClick={show}>Show training</button>
        {sheet && <button type="button" style={btn} onClick={download}>Download as spreadsheet (with gender and race)</button>}
      </div>
      {problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{problem}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
      {sheet && <div role="region" aria-label="Training worksheet" style={{ marginTop: 10 }}>
        <div style={{ fontSize: 13 }}>{sheet.people} people · {sheet.events} places on sessions · {hoursText(sheet.totalHours)} · {rand(sheet.totalCost)} recorded cost</div>
        {grid("People trained", sheet.peopleGrid, sheet.columns)}
        {grid("Places on sessions", sheet.eventsGrid, sheet.columns)}
        <div style={{ overflowX: "auto", marginTop: 10 }} role="region" aria-label="Training by level">
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr>{["Occupational level", "People", "Places", "Hours", "Cost"].map((h, i) => <th key={h} style={{ ...cell, borderTop: "none", textAlign: i === 0 ? "left" : "right" }}>{h}</th>)}</tr></thead>
            <tbody>{sheet.levels.map(l => <tr key={l.level}><td style={{ ...cell, textAlign: "left" }}>{l.label}</td><td style={cell}>{l.people}</td><td style={cell}>{l.events}</td><td style={cell}>{hoursText(l.hours)}</td><td style={cell}>{rand(l.cost)}</td></tr>)}</tbody>
          </table>
        </div>
        <div style={{ overflowX: "auto", marginTop: 10 }} role="region" aria-label="Training by course">
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr>{["Course", "People", "Hours", "Cost"].map((h, i) => <th key={h} style={{ ...cell, borderTop: "none", textAlign: i === 0 ? "left" : "right" }}>{h}</th>)}</tr></thead>
            <tbody>{sheet.courses.map(c => <tr key={c.courseCode}><td style={{ ...cell, textAlign: "left" }}>{c.courseCode} · {c.courseTitle}</td><td style={cell}>{c.people}</td><td style={cell}>{hoursText(c.hours)}</td><td style={cell}>{rand(c.cost)}</td></tr>)}</tbody>
          </table>
        </div>
        <div style={{ overflowX: "auto", marginTop: 10 }} role="region" aria-label="Training lines">
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr>{["Person", "Course", "Date", "Hours", "Cost share", "Result"].map((h, i) => <th key={h} style={{ ...cell, borderTop: "none", textAlign: i < 3 || i === 5 ? "left" : "right" }}>{h}</th>)}</tr></thead>
            <tbody>{sheet.lines.map((l, i) => <tr key={i}><td style={{ ...cell, textAlign: "left" }}>{l.employeeNumber} · {l.name}</td><td style={{ ...cell, textAlign: "left" }}>{l.courseCode} · {l.courseTitle}</td>
              <td style={{ ...cell, textAlign: "left" }}>{l.on}</td><td style={cell}>{l.hours == null ? "—" : hoursText(l.hours)}</td><td style={cell}>{l.cost == null ? "—" : rand(l.cost)}</td><td style={{ ...cell, textAlign: "left" }}>{STATUS_TEXT[l.status] ?? l.status}</td></tr>)}</tbody>
          </table>
        </div>
        {(sheet.notes ?? []).map(n => <div key={n} style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>{n}</div>)}
      </div>}
    </section>
  )
}
