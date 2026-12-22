// "Employment equity worksheets": who joined and left in a period, and annual basic pay by level and group. Each is fetched only when asked for.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { canSeeProfile, columnLabel } from "./equity.logic"
import { canSeeEquityPay, money, movementCsv, movementFileName, movementUrl, payCsv, payFileName, payUrl, periodProblem, type EquityMovement, type EquityPay } from "./equityWorksheets.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const cell = { padding: "5px 6px", textAlign: "right" as const, fontSize: 12, borderTop: "1px solid var(--hf-border-subtle)" }
const btn = { padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }
const field = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }

function save(text: string, name: string) {
  const url = URL.createObjectURL(new Blob([text], { type: "text/csv" }))
  const a = document.createElement("a"); a.href = url; a.download = name; a.click(); URL.revokeObjectURL(url)
}

export default function EquityWorksheetsPanel({ permissions }: { permissions: string[] }) {
  const today = new Date().toISOString().slice(0, 10)
  const [from, setFrom] = useState(`${new Date().getFullYear() - 1}-10-01`), [to, setTo] = useState(`${new Date().getFullYear()}-09-30`), [asOf, setAsOf] = useState(today)
  const [move, setMove] = useState<EquityMovement | null>(null), [pay, setPay] = useState<EquityPay | null>(null), [error, setError] = useState("")
  if (!canSeeProfile(permissions)) return null
  const mayPay = canSeeEquityPay(permissions)
  const problem = periodProblem(from, to)
  const loadMove = async () => { try { setError(""); setMove(unwrap<EquityMovement>(await apiClient.get(movementUrl(from, to)))) } catch (e: any) { setMove(null); setError(e?.response?.data?.message ?? "The movement worksheet could not be made.") } }
  const loadPay = async () => { try { setError(""); setPay(unwrap<EquityPay>(await apiClient.get(payUrl(asOf)))) } catch (e: any) { setPay(null); setError(e?.response?.data?.message ?? "The pay worksheet could not be made.") } }

  const grid = (title: string, rows: EquityMovement["recruitment"], cols: string[]) => (
    <div style={{ overflowX: "auto", marginTop: 8 }} role="region" aria-label={title}>
      <div style={{ fontWeight: 600, fontSize: 13 }}>{title}</div>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={{ ...cell, textAlign: "left", borderTop: "none" }}>Occupational level</th>{cols.map(c => <th key={c} style={{ ...cell, borderTop: "none", fontWeight: 600 }}>{columnLabel(c)}</th>)}<th style={{ ...cell, borderTop: "none" }}>Total</th></tr></thead>
        <tbody>{rows.map(r => <tr key={r.level} style={{ fontWeight: r.level === "TOTAL" ? 700 : 400 }}><td style={{ ...cell, textAlign: "left" }}>{r.label}</td>{cols.map(c => <td key={c} style={cell}>{r.counts?.[c] ?? 0}</td>)}<td style={cell}>{r.total}</td></tr>)}</tbody>
      </table>
    </div>)

  return (
    <section aria-label="Employment equity worksheets" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginTop: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Employment equity worksheets</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>Worksheets to work from, not Employment Equity forms. They hold race, gender and pay: keep downloads safe.</div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <div><label htmlFor="eq-from" style={{ display: "block", fontSize: 12 }}>From</label><input id="eq-from" type="date" value={from} style={field} onChange={e => setFrom(e.target.value)} /></div>
        <div><label htmlFor="eq-to" style={{ display: "block", fontSize: 12 }}>To</label><input id="eq-to" type="date" value={to} style={field} onChange={e => setTo(e.target.value)} /></div>
        <button type="button" style={btn} disabled={!!problem} onClick={loadMove}>Show who joined and left</button>
        {mayPay && <>
          <div><label htmlFor="eq-asof" style={{ display: "block", fontSize: 12 }}>Pay on</label><input id="eq-asof" type="date" value={asOf} style={field} onChange={e => setAsOf(e.target.value)} /></div>
          <button type="button" style={btn} disabled={!asOf} onClick={loadPay}>Show annual basic pay</button></>}
      </div>
      {problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{problem}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
      {move && <div>
        {grid("Recruitment", move.recruitment, move.columns)}{grid("Terminations", move.terminations, move.columns)}
        {(move.notes ?? []).slice(1).map(n => <div key={n} style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>{n}</div>)}
        <button type="button" style={{ ...btn, marginTop: 8 }} onClick={() => save(movementCsv(move), movementFileName(move.from, move.to))}>Download movement as spreadsheet</button>
      </div>}
      {pay && <div role="region" aria-label="Annual basic pay" style={{ marginTop: 10, overflowX: "auto" }}>
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr>{["Occupational level", "Group", "People", "Highest", "Lowest", "Mean", "Median"].map((h, i) => <th key={h} style={{ ...cell, borderTop: "none", textAlign: i < 2 ? "left" : "right" }}>{h}</th>)}</tr></thead>
          <tbody>{pay.groups.map((g, i) => <tr key={i}><td style={{ ...cell, textAlign: "left" }}>{g.label}</td><td style={{ ...cell, textAlign: "left" }}>{g.column ? columnLabel(g.column) : "All in this level"}</td>
            <td style={cell}>{g.count}</td><td style={cell}>{money(g.highest)}</td><td style={cell}>{money(g.lowest)}</td><td style={cell}>{money(g.mean)}</td><td style={cell}>{money(g.median)}</td></tr>)}</tbody>
        </table>
        {(pay.notes ?? []).slice(1).map(n => <div key={n} style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>{n}</div>)}
        <button type="button" style={{ ...btn, marginTop: 8 }} onClick={() => save(payCsv(pay), payFileName(pay.asOf))}>Download pay as spreadsheet</button>
      </div>}
    </section>
  )
}
