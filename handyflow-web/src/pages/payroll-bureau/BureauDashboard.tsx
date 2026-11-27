// The bureau's landing page: where the bureau stands today across all clients.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { BureauDashboard as Dash, BureauMonthRow } from "../../types/payrollBureau.types"
import { Table, Empty, StatusBadge, ErrorBox } from "./ui"
import { fmtR, fmtD, BORDER, INK, MUTED, FAINT, NAVY, NAVY_TEXT, btnLink, btnPrimary, btnSecondary, rowStyle, cellStyle, card, pageTitle } from "./uiStyles"
import { monthName, daysLabel, deadlineLabel, shortMoney } from "./bureauHelpers"

export type BureauView = "dashboard" | "clients" | "runs" | "compliance" | "billing" | "workload" | "exceptions" | "payments" | "corrections" | "leave" | "reports" | "design" | "selfservice" | "evidence" | "roles"

const message = (e: unknown, fallback: string) =>
  (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

const REVENUE = "var(--hf-primary)"
const PROFIT = "var(--hf-success-text-strong)"

function Tile({ label, value, sub, tone }: { label: string; value: string; sub?: string; tone?: "good" | "bad" }) {
  return (
    <div style={card}>
      <div style={{ fontSize: 12, color: MUTED, fontWeight: 600 }}>{label}</div>
      <div style={{ fontSize: 26, fontWeight: 800, color: INK, margin: "6px 0 2px" }}>{value}</div>
      {sub && <div style={{ fontSize: 12, color: tone === "bad" ? "var(--hf-danger-text)" : tone === "good" ? "var(--hf-success-text-strong)" : FAINT }}>{sub}</div>}
    </div>
  )
}

function RunDonut({ completed, inProgress, none }: { completed: number; inProgress: number; none: number }) {
  const total = completed + inProgress + none
  const r = 52, c = 2 * Math.PI * r
  const parts = [
    { label: "Completed", n: completed, color: "var(--hf-success-text-strong)" },
    { label: "In progress", n: inProgress, color: "var(--hf-info-text)" },
    { label: "Not started", n: none, color: "var(--hf-warning-text)" },
  ]
  let offset = 0
  return (
    <div style={{ display: "flex", alignItems: "center", gap: 22 }}>
      <svg width="140" height="140" viewBox="0 0 140 140" role="img" aria-label={`${total} clients: ${completed} completed, ${inProgress} in progress, ${none} not started`}>
        <circle cx="70" cy="70" r={r} fill="none" stroke="var(--hf-surface-sunken)" strokeWidth="18" />
        {total > 0 && parts.map(p => {
          const len = (p.n / total) * c
          const el = <circle key={p.label} cx="70" cy="70" r={r} fill="none" stroke={p.color} strokeWidth="18"
            strokeDasharray={`${Math.max(len - 2, 0)} ${c - Math.max(len - 2, 0)}`} strokeDashoffset={-offset} transform="rotate(-90 70 70)"><title>{`${p.label}: ${p.n}`}</title></circle>
          offset += len
          return p.n > 0 ? el : null
        })}
        <text x="70" y="68" textAnchor="middle" fontSize="26" fontWeight="800" fill="currentColor">{total}</text>
        <text x="70" y="86" textAnchor="middle" fontSize="11" fill="currentColor" opacity="0.6">clients</text>
      </svg>
      <div style={{ display: "grid", gap: 8, fontSize: 13 }}>
        {parts.map(p => (
          <div key={p.label} style={{ display: "flex", alignItems: "center", gap: 8 }}>
            <span style={{ width: 10, height: 10, borderRadius: 3, background: p.color, display: "inline-block" }} />
            <span style={{ color: MUTED, minWidth: 82 }}>{p.label}</span><strong>{p.n}</strong>
          </div>
        ))}
      </div>
    </div>
  )
}

function MoneyChart({ months }: { months: BureauMonthRow[] }) {
  const W = 520, H = 190, padL = 46, padB = 24, padT = 12
  const max = Math.max(1, ...months.map(m => Math.max(m.revenue, m.profit, 0)))
  const plotH = H - padB - padT
  const step = (W - padL) / months.length
  const barW = Math.min(34, step * 0.55)
  const y = (v: number) => padT + plotH - (Math.max(v, 0) / max) * plotH
  const profitPoints = months.map((m, i) => `${padL + step * i + step / 2},${y(m.profit)}`).join(" ")
  return (
    <div>
      <svg viewBox={`0 0 ${W} ${H}`} width="100%" role="img" aria-label="Revenue and profit for the last six months">
        {[0, 0.5, 1].map(t => (
          <g key={t}>
            <line x1={padL} x2={W} y1={y(max * t)} y2={y(max * t)} stroke="var(--hf-border)" strokeWidth="1" />
            <text x={padL - 6} y={y(max * t) + 4} textAnchor="end" fontSize="10" fill="currentColor" opacity="0.55">{shortMoney(max * t)}</text>
          </g>
        ))}
        {months.map((m, i) => {
          const x = padL + step * i + step / 2
          const top = y(m.revenue)
          return (
            <g key={m.month}>
              <path d={`M${x - barW / 2},${padT + plotH} V${top + 4} Q${x - barW / 2},${top} ${x - barW / 2 + 4},${top} H${x + barW / 2 - 4} Q${x + barW / 2},${top} ${x + barW / 2},${top + 4} V${padT + plotH} Z`} fill={REVENUE} opacity="0.85">
                <title>{`${monthName(m.month)}: billed ${fmtR(m.revenue)}, cost ${fmtR(m.cost)}, profit ${fmtR(m.profit)}`}</title>
              </path>
              <text x={x} y={H - 6} textAnchor="middle" fontSize="11" fill="currentColor" opacity="0.65">{monthName(m.month)}</text>
            </g>
          )
        })}
        <polyline points={profitPoints} fill="none" stroke={PROFIT} strokeWidth="2" />
        {months.map((m, i) => <circle key={m.month} cx={padL + step * i + step / 2} cy={y(m.profit)} r="4" fill={PROFIT} stroke="var(--hf-surface)" strokeWidth="2"><title>{`${monthName(m.month)} profit ${fmtR(m.profit)}`}</title></circle>)}
      </svg>
      <div style={{ display: "flex", gap: 16, fontSize: 12, color: MUTED, marginTop: 4 }}>
        <span><span style={{ display: "inline-block", width: 10, height: 10, borderRadius: 3, background: REVENUE, marginRight: 6 }} />Billed (before VAT)</span>
        <span><span style={{ display: "inline-block", width: 14, height: 3, background: PROFIT, marginRight: 6, verticalAlign: "middle" }} />Profit</span>
      </div>
      <details style={{ marginTop: 8, fontSize: 12 }}>
        <summary style={{ cursor: "pointer", color: NAVY_TEXT }}>View as table</summary>
        <table style={{ width: "100%", marginTop: 6, borderCollapse: "collapse" as const }}>
          <thead><tr style={{ color: MUTED, textAlign: "left" as const }}><th>Month</th><th>Billed</th><th>Cost</th><th>Profit</th></tr></thead>
          <tbody>{months.map(m => <tr key={m.month}><td>{monthName(m.month)}</td><td>{fmtR(m.revenue)}</td><td>{fmtR(m.cost)}</td><td>{fmtR(m.profit)}</td></tr>)}</tbody>
        </table>
      </details>
    </div>
  )
}

export function BureauDashboard({ onNavigate }: { onNavigate: (view: BureauView, clientId?: string, tab?: string) => void }) {
  const [d, setD] = useState<Dash | null>(null)
  const [error, setError] = useState("")
  useEffect(() => { payrollBureauApi.getDashboard().then(setD).catch(e => setError(message(e, "Could not load the dashboard"))) }, [])

  if (error) return <ErrorBox text={error} />
  if (!d) return <Empty text="Loading…" />

  const a = d.attention
  const change = d.payrollChangePercent
  const attentionItems: { text: string; view: BureauView }[] = []
  if (a.overdueDeadlines > 0) attentionItems.push({ text: `${a.overdueDeadlines} SARS deadline${a.overdueDeadlines > 1 ? "s" : ""} overdue`, view: "compliance" })
  if (a.runsAwaitingClient > 0) attentionItems.push({ text: `${a.runsAwaitingClient} run${a.runsAwaitingClient > 1 ? "s" : ""} waiting for the client to approve`, view: "runs" })
  if (a.runsOpenPastPayDate > 0) attentionItems.push({ text: `${a.runsOpenPastPayDate} run${a.runsOpenPastPayDate > 1 ? "s" : ""} not finalised after the pay date`, view: "runs" })
  if (a.unbilledRuns > 0) attentionItems.push({ text: `${a.unbilledRuns} finalised run${a.unbilledRuns > 1 ? "s" : ""} not invoiced yet`, view: "billing" })
  if (a.overdueFeeNotes > 0) attentionItems.push({ text: `${a.overdueFeeNotes} invoice${a.overdueFeeNotes > 1 ? "s" : ""} overdue (${fmtR(a.overdueFeeNotesAmount)})`, view: "billing" })

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-end", marginBottom: 18, gap: 12, flexWrap: "wrap" as const }}>
        <div>
          <h1 style={pageTitle}>Dashboard</h1>
          <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>Your bureau at a glance, {fmtD(d.today)}.</p>
        </div>
        <div style={{ display: "flex", gap: 8 }}>
          <button onClick={() => onNavigate("clients")} style={btnSecondary}>Clients</button>
          <button onClick={() => onNavigate("runs")} style={btnPrimary}>Payroll runs</button>
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(210px, 1fr))", gap: 14, marginBottom: 14 }}>
        <Tile label="Active clients" value={String(d.activeClients)} sub={d.newClientsThisMonth > 0 ? `${d.newClientsThisMonth} new this month` : "None new this month"} tone={d.newClientsThisMonth > 0 ? "good" : undefined} />
        <Tile label="Employees" value={d.employees.toLocaleString("en-ZA")} sub="Active, across all clients" />
        <Tile label="Payroll processed this month" value={shortMoney(d.payrollThisMonth)}
          sub={change == null ? "Gross pay of finalised runs" : `${change >= 0 ? "Up" : "Down"} ${Math.abs(change)}% on last month`} tone={change == null ? undefined : change >= 0 ? "good" : "bad"} />
        <Tile label="Filed on time" value={d.complianceRate == null ? "—" : `${d.complianceRate}%`}
          sub={d.deadlinesChecked === 0 ? "No deadlines have fallen due yet" : `${d.deadlinesChecked} deadlines in the last 12 months`} tone={d.complianceRate != null && d.complianceRate < 100 ? "bad" : undefined} />
      </div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(340px, 1fr))", gap: 14, marginBottom: 14 }}>
        <div style={card}>
          <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 12 }}>
            <strong style={{ fontSize: 14 }}>Pay runs this month</strong>
            <button onClick={() => onNavigate("runs")} style={btnLink}>View all</button>
          </div>
          <RunDonut completed={d.runsCompleted} inProgress={d.runsInProgress} none={d.clientsWithoutRun} />
        </div>

        <div style={card}>
          <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 8 }}>
            <strong style={{ fontSize: 14 }}>Upcoming deadlines</strong>
            <button onClick={() => onNavigate("compliance")} style={btnLink}>View calendar</button>
          </div>
          {d.upcomingDeadlines.length === 0 ? <div style={{ fontSize: 13, color: FAINT, padding: "18px 0" }}>Nothing due in the next 45 days.</div> : (
            <div>
              {d.upcomingDeadlines.map(x => (
                <button key={x.id} onClick={() => onNavigate("clients", x.clientId)}
                  style={{ display: "flex", width: "100%", justifyContent: "space-between", alignItems: "center", gap: 8, padding: "9px 0", background: "none", border: "none", borderTop: `1px solid ${BORDER}`, cursor: "pointer", textAlign: "left" as const, color: INK }}>
                  <span style={{ fontSize: 13 }}><strong>{deadlineLabel(x.type)}</strong> <span style={{ color: MUTED }}>{x.clientName}</span><br /><span style={{ fontSize: 12, color: FAINT }}>{fmtD(x.dueDate)}</span></span>
                  <span style={{ fontSize: 11.5, fontWeight: 700, padding: "2px 8px", borderRadius: 20, whiteSpace: "nowrap" as const,
                    background: x.daysLeft < 0 ? "var(--hf-danger-soft)" : x.daysLeft <= 7 ? "var(--hf-warning-soft)" : "var(--hf-info-soft)",
                    color: x.daysLeft < 0 ? "var(--hf-danger-text)" : x.daysLeft <= 7 ? "var(--hf-warning-text)" : "var(--hf-info-text)" }}>{daysLabel(x.daysLeft)}</span>
                </button>
              ))}
            </div>
          )}
        </div>

        <div style={card}>
          <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 8 }}>
            <strong style={{ fontSize: 14 }}>Revenue and profitability</strong>
            <button onClick={() => onNavigate("billing")} style={btnLink}>Details</button>
          </div>
          <MoneyChart months={d.months} />
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(100%, 340px), 1fr))", gap: 14 }}>
        <div style={{ ...card, minWidth: 0 }}>
          <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 10 }}>
            <strong style={{ fontSize: 14 }}>Client performance</strong>
            <button onClick={() => onNavigate("clients")} style={btnLink}>View all clients</button>
          </div>
          {d.clients.length === 0 ? <Empty text="No clients yet." /> : (
            <Table headers={["Client", "Employees", "Last run", "Billed, 12 months", "Health"]}>
              {d.clients.slice(0, 8).map(c => (
                <tr key={c.clientId} style={rowStyle}>
                  <td style={cellStyle}><button onClick={() => onNavigate("clients", c.clientId)} style={{ ...btnLink, fontSize: 13, padding: 0, color: NAVY }}>{c.clientName}</button></td>
                  <td style={cellStyle}>{c.employees}</td>
                  <td style={cellStyle}>{c.lastPayDate ? <>{fmtD(c.lastPayDate)} {c.lastRunStatus && <StatusBadge status={c.lastRunStatus} />}</> : <span style={{ color: FAINT }}>No runs yet</span>}</td>
                  <td style={cellStyle}>{fmtR(c.revenueLast12Months)}</td>
                  <td style={cellStyle}><StatusBadge status={c.health} /></td>
                </tr>
              ))}
            </Table>
          )}
        </div>

        <div style={card}>
          <strong style={{ fontSize: 14 }}>Needs attention</strong>
          {attentionItems.length === 0 ? (
            <div style={{ marginTop: 12, padding: 14, borderRadius: 10, background: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)", fontSize: 13, fontWeight: 600 }}>
              Nothing needs attention right now.
            </div>
          ) : attentionItems.map(i => (
            <button key={i.text} onClick={() => onNavigate(i.view)} style={{ display: "block", width: "100%", textAlign: "left" as const, marginTop: 8, padding: "10px 12px", borderRadius: 8, border: `1px solid ${BORDER}`, background: "var(--hf-surface)", cursor: "pointer", fontSize: 13, color: INK }}>
              {i.text} <span style={{ float: "right" as const, color: NAVY_TEXT, fontWeight: 700 }}>›</span>
            </button>
          ))}
        </div>
      </div>
    </div>
  )
}
