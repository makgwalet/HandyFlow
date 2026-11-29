// src/pages/accounting/DashboardTab.tsx
// NO external chart library — pure CSS bars and SVG donut to avoid disk space issues
import { useState, useEffect } from "react"
import { TrendingUp, TrendingDown, DollarSign, AlertTriangle, Download, Landmark, Receipt, FileEdit, ShieldAlert } from "lucide-react"
import { apiClient } from "../../api/client"
import { downloadPdf, todayLocal } from "./pdfDownload"

interface MonthlySummary {
  year: number; month: number; monthLabel: string
  revenue: number; expenses: number; netProfit: number
}
interface AgingReport {
  current: number; days1to30: number; days31to60: number
  days61to90: number; over90: number; total: number
  lines: { invoiceNumber: string; customerName: string; balance: number; bucket: string }[]
}

interface Position {
  asAt: string; yearStart: string; netProfitYearToDate: number; receivable: number; vatPayable: number
  bankTotal: number; banks: { bankAccountId: string; name: string; ledgerBalance: number }[]
  draftJournals: number; openPostingProblems: number
}

const fmtR = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 0, maximumFractionDigits: 0 })}`
const fmtRFull = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
// Theme tokens (light values unchanged). Used for text, bars and chart
// strokes; the lighter dark-mode values also read well on dark surfaces.
// SVG usage goes through style={{ fill/stroke }}, where CSS variables resolve.
const TEAL = "var(--hf-accent-text)"; const NAVY = "var(--hf-primary-text)"; const RED = "var(--hf-danger-text)"
const GREEN = "var(--hf-success-text-strong)"; const AMBER = "var(--hf-warning-text)"; const PURPLE = "var(--hf-violet-text)"

// ── Pure CSS grouped bar chart ────────────────────────────────────────────────
function BarChartCss({ data }: { data: MonthlySummary[] }) {
  const max = Math.max(...data.flatMap(m => [m.revenue, m.expenses]), 1)
  return (
    <div style={{ display: "flex", alignItems: "flex-end", gap: 12, height: 180, padding: "0 4px" }}>
      {data.map(m => (
        <div key={`${m.year}-${m.month}`}
          style={{ flex: 1, display: "flex", flexDirection: "column", alignItems: "center", gap: 2 }}>
          <div style={{ display: "flex", alignItems: "flex-end", gap: 3, height: 150, width: "100%" }}>
            <div title={`Revenue: ${fmtRFull(m.revenue)}`}
              style={{ flex: 1, background: TEAL, borderRadius: "3px 3px 0 0",
                height: `${(m.revenue / max) * 100}%`, minHeight: m.revenue > 0 ? 2 : 0,
                transition: "height 0.4s ease" }} />
            <div title={`Expenses: ${fmtRFull(m.expenses)}`}
              style={{ flex: 1, background: RED, borderRadius: "3px 3px 0 0",
                height: `${(m.expenses / max) * 100}%`, minHeight: m.expenses > 0 ? 2 : 0,
                transition: "height 0.4s ease" }} />
          </div>
          <div style={{ fontSize: 10, color: "var(--hf-text-muted)", textAlign: "center" }}>{m.monthLabel}</div>
        </div>
      ))}
    </div>
  )
}

// ── Pure CSS line chart (SVG) ─────────────────────────────────────────────────
function LineChartSvg({ data }: { data: MonthlySummary[] }) {
  if (data.length < 2) return null
  const W = 260; const H = 150; const PAD = 16
  const values = data.map(m => m.netProfit)
  const min = Math.min(...values)
  const max = Math.max(...values)
  const range = max - min || 1

  const pts = data.map((m, i) => ({
    x: PAD + (i / (data.length - 1)) * (W - PAD * 2),
    y: PAD + ((max - m.netProfit) / range) * (H - PAD * 2),
    v: m.netProfit, label: m.monthLabel,
  }))
  const path = pts.map((p, i) => `${i === 0 ? "M" : "L"} ${p.x} ${p.y}`).join(" ")
  const zero = min < 0 && max > 0 ? PAD + (max / range) * (H - PAD * 2) : null

  return (
    <svg width="100%" viewBox={`0 0 ${W} ${H}`} style={{ overflow: "visible" }}>
      {zero && <line x1={PAD} y1={zero} x2={W - PAD} y2={zero}
        strokeWidth={1} strokeDasharray="4 3" style={{ stroke: "var(--hf-border)" }} />}
      <path d={path} fill="none" style={{ stroke: NAVY }} strokeWidth={2.5} strokeLinecap="round" strokeLinejoin="round" />
      {pts.map((p, i) => (
        <g key={i}>
          <circle cx={p.x} cy={p.y} r={4} style={{ fill: NAVY }} />
          <title>{p.label}: {fmtRFull(p.v)}</title>
        </g>
      ))}
      {pts.map((p, i) => (
        <text key={i} x={p.x} y={H - 2} textAnchor="middle"
          fontSize={9} style={{ fill: "var(--hf-text-faint)" }}>{p.label}</text>
      ))}
    </svg>
  )
}

// ── SVG donut chart ───────────────────────────────────────────────────────────
function DonutChart({ revenue, expenses }: { revenue: number; expenses: number }) {
  const total = revenue + expenses || 1
  const r = 50; const cx = 80; const cy = 80
  const circ = 2 * Math.PI * r

  const revPct = revenue / total
  const expPct = expenses / total
  const gap = 0.02 // small gap between segments

  const revDash = circ * (revPct - gap)
  const expOffset = circ * revPct
  const expDash = circ * (expPct - gap)

  return (
    <svg width={160} height={160} viewBox="0 0 160 160">
      <circle cx={cx} cy={cy} r={r} fill="none" style={{ stroke: "var(--hf-surface-sunken)" }} strokeWidth={22} />
      {revenue > 0 && (
        <circle cx={cx} cy={cy} r={r} fill="none" style={{ stroke: TEAL }} strokeWidth={22}
          strokeDasharray={`${revDash} ${circ}`} strokeDashoffset={circ / 4}
          strokeLinecap="round" />
      )}
      {expenses > 0 && (
        <circle cx={cx} cy={cy} r={r} fill="none" style={{ stroke: RED }} strokeWidth={22}
          strokeDasharray={`${expDash} ${circ}`}
          strokeDashoffset={circ / 4 - expOffset * 1}
          strokeLinecap="round" />
      )}
    </svg>
  )
}

// ── Main dashboard ────────────────────────────────────────────────────────────
export default function DashboardTab() {
  const [monthly, setMonthly] = useState<MonthlySummary[]>([])
  const [aging, setAging]     = useState<AgingReport | null>(null)
  // From the ledger; when it cannot be read the cards fall back to the older invoice and monthly figures.
  const [position, setPosition] = useState<Position | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState(false)
  const [pdfError, setPdfError] = useState("")
  // The financial year starts where the company's set-up says (audit finding 1.5); January if that cannot be read.
  const [fyStart, setFyStart] = useState<string | null>(null)

  const today     = todayLocal()
  const yearStart = fyStart ?? `${today.slice(0, 4)}-01-01`

  useEffect(() => {
    Promise.all([
      apiClient.get("/api/v1/accounting/reports/monthly-summary?months=6"),
      apiClient.get("/api/v1/accounting/reports/ar-aging"),
      apiClient.get("/api/v1/accounting/setup").catch(() => null),
      apiClient.get("/api/v1/accounting/dashboard/position").catch(() => null),
    ]).then(([mRes, aRes, sRes, pRes]) => {
      setPosition(pRes ? ((pRes.data?.data ?? pRes.data) as Position) : null)
      setMonthly((mRes.data?.data ?? mRes.data) as MonthlySummary[])
      setAging((aRes.data?.data ?? aRes.data) as AgingReport)
      setFyStart(sRes?.data?.data?.currentFinancialYearStart ?? null)
    }).catch(() => setLoadError(true)).finally(() => setLoading(false))
  }, [])

  if (loading) return (
    <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading dashboard...</div>
  )

  const totalRevenue  = monthly.reduce((s, m) => s + m.revenue, 0)
  const totalExpenses = monthly.reduce((s, m) => s + m.expenses, 0)
  // The margin and the charts are about the six months shown; the headline profit card is the ledger's year to date.
  const sixMonthProfit = totalRevenue - totalExpenses
  const netProfit     = position ? position.netProfitYearToDate : sixMonthProfit
  const margin        = totalRevenue > 0 ? ((sixMonthProfit / totalRevenue) * 100).toFixed(1) : "0"

  if (loadError) return (
    <div role="alert" style={{ padding: 60, textAlign: "center", color: "var(--hf-danger-text)" }}>
      The dashboard could not be loaded. Check your connection and refresh the page.
    </div>
  )

  return (
    <div>
      {/* KPI Cards */}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(4, 1fr)", gap: 16, marginBottom: 24 }}>
        {[
          { label: "Revenue (6 months)",    value: fmtR(totalRevenue),       sub: "Total income posted",       color: TEAL,  icon: <TrendingUp size={18} /> },
          { label: "Expenses (6 months)",   value: fmtR(totalExpenses),      sub: "Total costs posted",        color: RED,   icon: <TrendingDown size={18} /> },
          { label: position ? "Net Profit (year to date)" : "Net Profit", value: fmtR(netProfit), sub: position ? `Since ${position.yearStart}` : `${margin}% margin`,         color: netProfit >= 0 ? GREEN : RED, icon: <DollarSign size={18} /> },
          { label: "Outstanding AR",        value: fmtR(position ? position.receivable : aging?.total ?? 0),  sub: position ? "Per the ledger" : `${aging?.lines?.length ?? 0} invoices`, color: AMBER, icon: <AlertTriangle size={18} /> },
        ].map(k => (
          <div key={k.label} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18 }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 8 }}>
              <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{k.label}</div>
              <div style={{ color: k.color, opacity: 0.6 }}>{k.icon}</div>
            </div>
            <div style={{ fontSize: 20, fontWeight: 800, color: k.color, marginBottom: 3 }}>{k.value}</div>
            <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{k.sub}</div>
          </div>
        ))}
      </div>

      {position && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(4, 1fr)", gap: 16, marginBottom: 24 }}>
          {[
            { label: "Bank balances", value: fmtR(position.bankTotal), sub: `${position.banks.length} account${position.banks.length === 1 ? "" : "s"}, per the ledger`, color: NAVY, icon: <Landmark size={18} /> },
            { label: position.vatPayable < 0 ? "VAT refund due" : "VAT payable", value: fmtR(Math.abs(position.vatPayable)), sub: "Output less input VAT", color: PURPLE, icon: <Receipt size={18} /> },
            { label: "Drafts awaiting posting", value: String(position.draftJournals), sub: "Journals not yet posted", color: position.draftJournals > 0 ? AMBER : GREEN, icon: <FileEdit size={18} /> },
            { label: "Posting problems", value: String(position.openPostingProblems), sub: position.openPostingProblems > 0 ? "Need fixing" : "None open", color: position.openPostingProblems > 0 ? RED : GREEN, icon: <ShieldAlert size={18} /> },
          ].map(k => (
            <div key={k.label} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 8 }}>
                <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{k.label}</div>
                <div style={{ color: k.color, opacity: 0.6 }}>{k.icon}</div>
              </div>
              <div style={{ fontSize: 20, fontWeight: 800, color: k.color, marginBottom: 3 }}>{k.value}</div>
              <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{k.sub}</div>
            </div>
          ))}
        </div>
      )}

      {/* Charts row */}
      <div style={{ display: "grid", gridTemplateColumns: "2fr 1fr", gap: 16, marginBottom: 24 }}>

        {/* Bar chart */}
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20 }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16 }}>
            <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)" }}>Revenue vs Expenses — Last 6 Months</div>
            <div style={{ display: "flex", gap: 14 }}>
              {[{ label: "Revenue", color: TEAL }, { label: "Expenses", color: RED }].map(l => (
                <div key={l.label} style={{ display: "flex", alignItems: "center", gap: 5, fontSize: 11, color: "var(--hf-text-muted)" }}>
                  <div style={{ width: 10, height: 10, borderRadius: 2, background: l.color }} />
                  {l.label}
                </div>
              ))}
            </div>
          </div>
          <BarChartCss data={monthly} />
        </div>

        {/* Line chart */}
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20 }}>
          <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)", marginBottom: 16 }}>Net Profit Trend</div>
          <LineChartSvg data={monthly} />
          {monthly.length > 0 && (
            <div style={{ marginTop: 8, display: "flex", justifyContent: "space-between", fontSize: 11, color: "var(--hf-text-muted)" }}>
              <span>Last: {fmtR(monthly[monthly.length - 1]?.netProfit ?? 0)}</span>
              <span style={{ color: sixMonthProfit >= 0 ? GREEN : RED, fontWeight: 700 }}>
                {sixMonthProfit >= 0 ? "↑" : "↓"} {margin}% margin
              </span>
            </div>
          )}
        </div>
      </div>

      {/* Bottom row */}
      <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 16 }}>

        {/* Donut + legend */}
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20 }}>
          <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)", marginBottom: 16 }}>
            Revenue vs Expenses Split (6 months)
          </div>
          <div style={{ display: "flex", alignItems: "center", gap: 20 }}>
            <DonutChart revenue={totalRevenue} expenses={totalExpenses} />
            <div>
              {[
                { name: "Revenue",  value: totalRevenue,  color: TEAL },
                { name: "Expenses", value: totalExpenses, color: RED  },
              ].map(e => (
                <div key={e.name} style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 12 }}>
                  <div style={{ width: 12, height: 12, borderRadius: 3, background: e.color, flexShrink: 0 }} />
                  <div>
                    <div style={{ fontSize: 12, fontWeight: 600, color: "var(--hf-text)" }}>{e.name}</div>
                    <div style={{ fontSize: 13, fontWeight: 800, color: e.color }}>{fmtR(e.value)}</div>
                  </div>
                </div>
              ))}
              <div style={{ marginTop: 4, paddingTop: 10, borderTop: "1px solid var(--hf-border-subtle)" }}>
                <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>Profit Margin</div>
                <div style={{ fontSize: 16, fontWeight: 800, color: sixMonthProfit >= 0 ? GREEN : RED }}>{margin}%</div>
              </div>
            </div>
          </div>
        </div>

        {/* PDF Downloads */}
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20 }}>
          <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)", marginBottom: 4 }}>Download Reports</div>
          <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 16 }}>Year to date: {yearStart} to {today}</div>
          {pdfError && <div role="alert" style={{ marginBottom: 12, fontSize: 12, color: "var(--hf-danger-text)" }}>{pdfError}</div>}
          <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
            {[
              { label: "Profit & Loss",  url: `/api/v1/accounting/reports/profit-and-loss/pdf?from=${yearStart}&to=${today}`,  file: `PL-${yearStart}-to-${today}.pdf`,          color: TEAL   },
              { label: "Balance Sheet",  url: `/api/v1/accounting/reports/balance-sheet/pdf?from=${yearStart}&to=${today}`,   file: `BS-${yearStart}-to-${today}.pdf`,          color: NAVY   },
              { label: "Trial Balance",  url: `/api/v1/accounting/reports/trial-balance/pdf?from=${yearStart}&to=${today}`,   file: `TB-${yearStart}-to-${today}.pdf`,          color: AMBER  },
              { label: "VAT201 Summary", url: `/api/v1/accounting/reports/vat201/pdf?from=${yearStart}&to=${today}`,         file: `VAT201-${yearStart}-to-${today}.pdf`,       color: PURPLE },
              // FIX (P1 backlog): the endpoint has always existed
              // (GET /reports/ar-aging/pdf) — confirmed via direct grep
              // of the controller — this list just never included it.
              // No from/to params on this one: the endpoint's own
              // @Operation summary states it's always as-at-today, same
              // as the JSON version this dashboard already fetches for
              // its own KPI display above.
              { label: "AR Aging",       url: `/api/v1/accounting/reports/ar-aging/pdf`,                                    file: `AR-Aging-${today}.pdf`,                     color: GREEN  },
            ].map(r => (
              <button key={r.label}
                onClick={async () => { setPdfError(""); const problem = await downloadPdf(r.url, r.file); if (problem) setPdfError(`${r.label}: ${problem}`) }}
                style={{ display: "flex", alignItems: "center", justifyContent: "space-between",
                  padding: "10px 14px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)",
                  borderRadius: 8, cursor: "pointer" }}
                onMouseEnter={e => { const b = e.currentTarget; b.style.background = "var(--hf-surface-sunken)"; b.style.borderColor = r.color }}
                onMouseLeave={e => { const b = e.currentTarget; b.style.background = "var(--hf-surface-muted)"; b.style.borderColor = "var(--hf-border)" }}>
                <span style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{r.label}</span>
                <div style={{ display: "flex", alignItems: "center", gap: 6, color: r.color }}>
                  <span style={{ fontSize: 11, fontWeight: 700 }}>PDF</span>
                  <Download size={13} />
                </div>
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  )
}
