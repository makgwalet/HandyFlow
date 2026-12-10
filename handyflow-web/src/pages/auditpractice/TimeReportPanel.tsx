// Hours against budget for every engagement and hours by person, for a period. Hours only: no rates are held, so no value of time is shown.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { logDownload } from "./accessLogClient"
import { reportPeriodProblem, timeReportCsv, type TimeReportEngagement, type TimeReportPerson } from "./auditPractice.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const th: React.CSSProperties = { textAlign: "left", fontSize: 12, padding: "6px 8px", borderBottom: "1px solid var(--hf-border)", whiteSpace: "nowrap" }
const td: React.CSSProperties = { fontSize: 13, padding: "6px 8px", borderBottom: "1px solid var(--hf-border-subtle)" }

interface Report { totalHoursInPeriod: number; totalBillableInPeriod: number; engagements: TimeReportEngagement[]; people: TimeReportPerson[] }

export function TimeReportPanel() {
  const [from, setFrom] = useState("")
  const [to, setTo] = useState("")
  const [applied, setApplied] = useState<{ from: string; to: string }>({ from: "", to: "" })
  const problem = reportPeriodProblem(from, to)
  const q = useQuery<Report | null>({
    queryKey: ["ap-time-report", applied.from, applied.to],
    queryFn: async () => {
      const d = unwrap(await apiClient.get("/api/v1/audit-practice/time-report", { params: applied.from ? { from: applied.from, to: applied.to } : {} }))
      return d && Array.isArray(d.engagements) ? d : null
    },
  })
  const r = q.data
  const download = () => {
    if (!r) return
    const url = URL.createObjectURL(new Blob([timeReportCsv(r.engagements)], { type: "text/csv" }))
    const a = document.createElement("a"); a.href = url; a.download = "time-and-budget.csv"; a.click(); URL.revokeObjectURL(url)
    logDownload("TIME_REPORT")
  }
  return (
    <section style={{ margin: "22px 0 0" }}>
      <h3 style={{ fontSize: 14, margin: "0 0 4px" }}>Time and budget</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>Hours logged against each engagement's budget, and hours by person. It shows hours only; no rates are held, so it does not value the time or create invoices. Leave the dates empty for all time.</p>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center", marginBottom: 8 }}>
        <input aria-label="Report from" type="date" style={inp} value={from} onChange={e => setFrom(e.target.value)} />
        <input aria-label="Report to" type="date" style={inp} value={to} onChange={e => setTo(e.target.value)} />
        <button style={btn} disabled={!!problem} onClick={() => setApplied({ from, to })}>Run report</button>
        {r && r.engagements.length > 0 && <button style={btn} onClick={download}>Download as CSV</button>}
      </div>
      {problem && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 6px" }}>{problem}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the report. Please try again.</p>}
      {r && (<>
        <p style={{ fontSize: 13, margin: "0 0 6px" }}>{r.totalHoursInPeriod} hours in the period, {r.totalBillableInPeriod} billable.</p>
        {r.engagements.length === 0 ? <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No engagements yet.</p> : (
          <div style={{ overflowX: "auto" }}>
            <table style={{ borderCollapse: "collapse", width: "100%" }}>
              <thead><tr>{["Engagement", "Client", "Status", "Budget hours", "Hours in period", "Hours to date", "Used", "Fee budget", "Last entry"].map(h => <th key={h} style={th}>{h}</th>)}</tr></thead>
              <tbody>{r.engagements.map(e => (
                <tr key={e.reference}>
                  <td style={td}><strong>{e.reference}</strong> {e.name}</td><td style={td}>{e.clientName}</td><td style={td}>{e.status}</td>
                  <td style={td}>{e.budgetHours ?? "-"}</td><td style={td}>{e.hoursInPeriod}</td><td style={td}>{e.hoursToDate}</td>
                  <td style={{ ...td, fontWeight: e.overBudget ? 700 : 400 }}>{e.usedPercent == null ? "no budget" : `${e.usedPercent}%${e.overBudget ? " over budget" : ""}`}</td>
                  <td style={td}>{e.budgetFee ?? "-"}</td><td style={td}>{e.lastEntry ?? "-"}</td>
                </tr>))}</tbody>
            </table>
          </div>
        )}
        {r.people.length > 0 && (
          <div style={{ marginTop: 12 }}>
            <h4 style={{ fontSize: 13, margin: "0 0 4px" }}>By person</h4>
            {r.people.map(p => <div key={p.name + p.hoursInPeriod} style={{ fontSize: 13, padding: "3px 0" }}>{p.name || "Unnamed user"} · {p.hoursInPeriod} hours ({p.billableInPeriod} billable) on {p.engagements} engagement{p.engagements === 1 ? "" : "s"}</div>)}
          </div>
        )}
      </>)}
    </section>
  )
}
