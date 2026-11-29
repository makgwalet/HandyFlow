import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { BarChart2, TrendingUp, Scale, X, ChevronRight, Download } from "lucide-react"
import { apiClient } from "../../api/client"
import { COMPARE_LABEL, comparativeCsvRows, compareSections, fromLabel, reportCsvRows, reportFileBase, reportHint, toLabel, type CompareWith } from "./reports.logic"
import { downloadCsv } from "./csvExport"
import { downloadPdf, todayLocal } from "./pdfDownload"

type ReportType = "profit-and-loss" | "balance-sheet" | "trial-balance"

interface ReportLine { accountCode: string; accountName: string; amount: number; grossDebit?: number; grossCredit?: number }
interface ReportSection { title: string; lines: ReportLine[]; total: number }
interface Report { reportType: string; fromDate: string; toDate: string; sections: ReportSection[]; netResult: number }

interface DrillDownLine { journalEntryId: string; entryNumber: string; entryDate: string
  entryDescription: string; lineDescription: string | null; debitAmount: number; creditAmount: number }
interface DrillDown { accountCode: string; accountName: string; openingBalance: number
  lines: DrillDownLine[]; totalDebit: number; totalCredit: number; netMovement: number }

const fmtR = (n: number) => n == null ? "—" : `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const fmtDt = (d: string) => new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const inp: React.CSSProperties = {
  padding: "8px 12px", border: "1.5px solid var(--hf-border)",
  borderRadius: 8, fontSize: 13, outline: "none",
}

const REPORT_CONFIG = {
  "profit-and-loss": { label: "Profit & Loss",  icon: TrendingUp,  color: "var(--hf-accent-text)", path: "profit-and-loss" },
  "balance-sheet":   { label: "Balance Sheet",  icon: Scale,       color: "var(--hf-primary-text)", path: "balance-sheet"  },
  "trial-balance":   { label: "Trial Balance",  icon: BarChart2,   color: "var(--hf-violet-text)", path: "trial-balance"  },
}

const now = new Date()
const DEFAULT_FROM = `${now.getFullYear()}-01-01`
const DEFAULT_TO   = todayLocal(now)

export default function ReportsTab() {
  const [reportType, setReportType] = useState<ReportType>("profit-and-loss")
  // The financial year start comes from the company's set-up (audit finding 1.5); January until it loads or when it cannot.
  const { data: setup } = useQuery<{ currentFinancialYearStart?: string }>({
    queryKey: ["acc-setup"],
    queryFn: async () => (await apiClient.get("/api/v1/accounting/setup")).data?.data,
    retry: false,
  })
  const [fromEdited, setFromEdited] = useState<string | null>(null)
  const from = fromEdited ?? setup?.currentFinancialYearStart ?? DEFAULT_FROM
  const setFrom = (v: string) => setFromEdited(v)
  const [to,   setTo]   = useState(DEFAULT_TO)
  const [run,  setRun]  = useState(false)

  const [report, setReport] = useState<Report | null>(null)
  const [compare, setCompare] = useState<CompareWith>("")
  const [previous, setPrevious] = useState<Report | null>(null)
  const [isLoading, setIsLoading] = useState(false)
  const [isError, setIsError] = useState(false)

  const [drillCode, setDrillCode] = useState<string | null>(null)
  const [exportError, setExportError] = useState("")

  const { data: drillDown, isLoading: drillLoading, isError: drillError } = useQuery<DrillDown>({
    queryKey: ["drill-down", drillCode, report?.fromDate, report?.toDate],
    enabled: !!drillCode && !!report,
    queryFn: async () => {
      const res = await apiClient.get(
        `/api/v1/accounting/reports/drill-down?accountCode=${drillCode}&from=${report!.fromDate}&to=${report!.toDate}`)
      return (res.data?.data ?? res.data) as DrillDown
    },
  })

  const handleRun = async () => {
    setIsLoading(true)
    setIsError(false)
    setRun(true)
    try {
      if (reportType === "profit-and-loss" && compare) {
        const res = await apiClient.get(`/api/v1/accounting/reports/profit-and-loss/comparative?from=${from}&to=${to}&compare=${compare}`)
        const body = (res.data?.data ?? res.data) as { current: Report; previous: Report }
        setReport(body.current)
        setPrevious(body.previous)
      } else {
        const res = await apiClient.get(`/api/v1/accounting/reports/${reportType}?from=${from}&to=${to}`)
        setReport((res.data?.data ?? res.data) as Report)
        setPrevious(null)
      }
    } catch {
      setIsError(true)
      setReport(null)
      setPrevious(null)
    } finally {
      setIsLoading(false)
    }
  }

  const config = REPORT_CONFIG[reportType]
  const Icon   = config.icon

  return (
    <div>
      {/* Controls */}
      <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12,
        padding: 20, marginBottom: 20, display: "flex", gap: 16, alignItems: "flex-end", flexWrap: "wrap" }}>
        {/* Report type picker */}
        <div>
          <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 6, textTransform: "uppercase", letterSpacing: "0.05em" }}>Report</label>
          <div style={{ display: "flex", gap: 6 }}>
            {(Object.keys(REPORT_CONFIG) as ReportType[]).map(k => {
              const c = REPORT_CONFIG[k]
              const I = c.icon
              return (
                <button key={k} onClick={() => { setReportType(k); setRun(false) }}
                  style={{ display: "flex", alignItems: "center", gap: 6, padding: "8px 14px",
                    borderRadius: 9, border: "none", fontSize: 13, fontWeight: 600, cursor: "pointer",
                    background: reportType === k ? c.color : "var(--hf-surface-sunken)",
                    color:      reportType === k ? "var(--hf-text-on-solid)"  : "var(--hf-text-muted)" }}>
                  <I size={13} />{c.label}
                </button>
              )
            })}
          </div>
        </div>
        <div>
          <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 6, textTransform: "uppercase", letterSpacing: "0.05em" }}>{fromLabel(reportType)}</label>
          <input type="date" value={from} onChange={e => { setFrom(e.target.value); setRun(false) }} style={inp} />
        </div>
        <div>
          <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 6, textTransform: "uppercase", letterSpacing: "0.05em" }}>{toLabel(reportType)}</label>
          <input type="date" value={to} onChange={e => { setTo(e.target.value); setRun(false) }} style={inp} />
        </div>
        {reportType === "profit-and-loss" && (
          <div>
            <label htmlFor="rep-compare" style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 6, textTransform: "uppercase", letterSpacing: "0.05em" }}>Compare with</label>
            <select id="rep-compare" value={compare} onChange={e => { setCompare(e.target.value as CompareWith); setRun(false) }} style={inp}>
              <option value="">No comparison</option>
              <option value="PRIOR_PERIOD">{COMPARE_LABEL.PRIOR_PERIOD}</option>
              <option value="PRIOR_YEAR">{COMPARE_LABEL.PRIOR_YEAR}</option>
            </select>
          </div>
        )}
        <button onClick={handleRun}
          style={{ padding: "8px 20px", background: config.color, color: "var(--hf-text-on-solid)", border: "none",
            borderRadius: 9, fontSize: 13, fontWeight: 700, cursor: "pointer" }}>
          Run Report
        </button>
      </div>

      {reportHint(reportType) && (
        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 12 }}>{reportHint(reportType)}</div>
      )}

      {isLoading && <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)" }}>Generating report...</div>}
      {isError   && <div style={{ padding: 60, textAlign: "center", color: "var(--hf-danger-text)" }}>Failed to load report — check your date range.</div>}

      {exportError && <div role="alert" style={{ marginBottom: 12, fontSize: 13, color: "var(--hf-danger-text)" }}>{exportError}</div>}

      {report && !isLoading && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          {/* Report header */}
          <div style={{ background: config.color, padding: "20px 28px", display: "flex",
            justifyContent: "space-between", alignItems: "center" }}>
            <div>
              <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                <Icon size={18} style={{ color: "var(--hf-text-on-solid)" }} />
                <span style={{ fontSize: 18, fontWeight: 800, color: "var(--hf-text-on-solid)" }}>{config.label}</span>
              </div>
              <div style={{ fontSize: 12, color: "rgba(255,255,255,0.7)", marginTop: 3 }}>
                {new Date(report.fromDate).toLocaleDateString("en-ZA")} to {new Date(report.toDate).toLocaleDateString("en-ZA")}
              </div>
            </div>
            <div style={{ textAlign: "right" }}>
              <div style={{ display: "flex", gap: 8, justifyContent: "flex-end", marginBottom: 10 }}>
                <button onClick={() => { setExportError(""); downloadCsv(reportFileBase(reportType, report.fromDate, report.toDate), previous && compare ? comparativeCsvRows(compare, report, previous) : reportCsvRows(reportType, report)) }}
                  style={{ display: "inline-flex", alignItems: "center", gap: 5, padding: "5px 10px", borderRadius: 7, border: "1px solid rgba(255,255,255,0.4)",
                    background: "transparent", color: "var(--hf-text-on-solid)", fontSize: 11, fontWeight: 700, cursor: "pointer" }}>
                  <Download size={11} aria-hidden="true" />CSV
                </button>
                <button onClick={async () => {
                    setExportError("")
                    const problem = await downloadPdf(`/api/v1/accounting/reports/${config.path}/pdf?from=${report.fromDate}&to=${report.toDate}`,
                      `${reportFileBase(reportType, report.fromDate, report.toDate)}.pdf`)
                    if (problem) setExportError(problem)
                  }}
                  style={{ display: "inline-flex", alignItems: "center", gap: 5, padding: "5px 10px", borderRadius: 7, border: "1px solid rgba(255,255,255,0.4)",
                    background: "transparent", color: "var(--hf-text-on-solid)", fontSize: 11, fontWeight: 700, cursor: "pointer" }}>
                  <Download size={11} aria-hidden="true" />PDF
                </button>
              </div>
              <div style={{ fontSize: 11, color: "rgba(255,255,255,0.7)", marginBottom: 2 }}>
                {reportType === "profit-and-loss" ? "Net Profit" : reportType === "trial-balance" ? "Net Difference" : "Liabilities + Equity"}
              </div>
              <div style={{ fontSize: 24, fontWeight: 800, color: report.netResult >= 0 ? "var(--hf-success-on-solid)" : "var(--hf-danger-on-solid)" }}>
                {fmtR(report.netResult)}
              </div>
            </div>
          </div>

          {previous && compare && (
            <ComparativeTable current={report} previous={previous} />
          )}

          {/* Sections */}
          {!(previous && compare) && report.sections.map(section => (
            <div key={section.title}>
              <div style={{ padding: "14px 28px 8px", background: "var(--hf-surface-muted)",
                borderBottom: "1px solid var(--hf-border-subtle)", borderTop: "1px solid var(--hf-border-subtle)" }}>
                <span style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase", letterSpacing: "0.06em" }}>
                  {section.title}
                </span>
              </div>

              {/* Trial balance: show gross debit/credit columns */}
              {reportType === "trial-balance" ? (
                <table style={{ width: "100%", borderCollapse: "collapse" }}>
                  <thead>
                    <tr style={{ background: "var(--hf-surface-muted)" }}>
                      <th style={{ textAlign: "left", padding: "8px 28px", fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)" }}>Code</th>
                      <th style={{ textAlign: "left", padding: "8px 0", fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)" }}>Account</th>
                      <th style={{ textAlign: "right", padding: "8px 28px 8px 0", fontSize: 11, fontWeight: 700, color: "var(--hf-primary-text)" }}>Debit</th>
                      <th style={{ textAlign: "right", padding: "8px 28px 8px 0", fontSize: 11, fontWeight: 700, color: "var(--hf-accent-text)" }}>Credit</th>
                    </tr>
                  </thead>
                  <tbody>
                    {section.lines.map((line, i) => (
                      <tr key={i} style={{ borderBottom: "1px solid var(--hf-border-subtle)", cursor: "pointer" }}
                        onClick={() => setDrillCode(line.accountCode)}
                        onMouseEnter={e => (e.currentTarget.style.background = "var(--hf-surface-muted)")}
                        onMouseLeave={e => (e.currentTarget.style.background = "var(--hf-surface)")}>
                        <td style={{ padding: "10px 28px", fontFamily: "monospace", fontSize: 12, color: "var(--hf-text-muted)" }}>{line.accountCode}</td>
                        <td style={{ padding: "10px 0", fontSize: 13, color: "var(--hf-text-secondary)" }}>{line.accountName}</td>
                        <td style={{ padding: "10px 28px 10px 0", textAlign: "right", fontSize: 13, fontWeight: 600,
                          color: (line.grossDebit ?? 0) > 0 ? "var(--hf-primary-text)" : "var(--hf-text-faint)" }}>
                          {(line.grossDebit ?? 0) > 0 ? fmtR(line.grossDebit ?? 0) : "—"}
                        </td>
                        <td style={{ padding: "10px 28px 10px 0", textAlign: "right", fontSize: 13, fontWeight: 600,
                          color: (line.grossCredit ?? 0) > 0 ? "var(--hf-accent-text)" : "var(--hf-text-faint)" }}>
                          {(line.grossCredit ?? 0) > 0 ? fmtR(line.grossCredit ?? 0) : "—"}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                  <tfoot>
                    <tr style={{ borderTop: "2px solid var(--hf-border)", background: "var(--hf-surface-muted)" }}>
                      <td colSpan={2} style={{ padding: "10px 28px", fontWeight: 700, color: "var(--hf-text)" }}>Total</td>
                      <td style={{ padding: "10px 28px 10px 0", textAlign: "right", fontWeight: 700, color: "var(--hf-primary-text)" }}>
                        {fmtR(section.lines.reduce((s, l) => s + (l.grossDebit ?? 0), 0))}
                      </td>
                      <td style={{ padding: "10px 28px 10px 0", textAlign: "right", fontWeight: 700, color: "var(--hf-accent-text)" }}>
                        {fmtR(section.lines.reduce((s, l) => s + (l.grossCredit ?? 0), 0))}
                      </td>
                    </tr>
                  </tfoot>
                </table>
              ) : (
                <>
                  {section.lines.map((line, i) => (
                    <div key={i}
                      style={{ display: "flex", justifyContent: "space-between", padding: "10px 28px",
                        borderBottom: "1px solid var(--hf-border-subtle)", cursor: "pointer" }}
                      onClick={() => setDrillCode(line.accountCode)}
                      onMouseEnter={e => (e.currentTarget.style.background = "var(--hf-surface-muted)")}
                      onMouseLeave={e => (e.currentTarget.style.background = "var(--hf-surface)")}>
                      <div style={{ display: "flex", gap: 14, alignItems: "center" }}>
                        <span style={{ fontFamily: "monospace", fontSize: 12, color: "var(--hf-text-faint)", minWidth: 50 }}>{line.accountCode}</span>
                        <span style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>{line.accountName}</span>
                      </div>
                      <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                        <span style={{ fontSize: 13, fontWeight: 600, color: line.amount >= 0 ? "var(--hf-text)" : "var(--hf-danger-text)" }}>
                          {fmtR(line.amount)}
                        </span>
                        <ChevronRight size={13} style={{ color: 'var(--hf-text-disabled)' }} />
                      </div>
                    </div>
                  ))}
                  <div style={{ display: "flex", justifyContent: "space-between", padding: "12px 28px",
                    borderTop: "2px solid var(--hf-border)", background: "var(--hf-surface-muted)" }}>
                    <span style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)" }}>Total {section.title}</span>
                    <span style={{ fontSize: 15, fontWeight: 800, color: config.color }}>{fmtR(section.total)}</span>
                  </div>
                </>
              )}
            </div>
          ))}
        </div>
      )}

      {!run && !isLoading && (
        <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)", background: "var(--hf-surface)",
          border: "1px solid var(--hf-border)", borderRadius: 12 }}>
          <BarChart2 size={36} style={{ color: 'var(--hf-text-disabled)', marginBottom: 12 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)", marginBottom: 4 }}>Select a report and date range</div>
          <div style={{ fontSize: 13 }}>Click Run Report to generate your financial statement.</div>
        </div>
      )}

      {drillCode && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex",
          alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}
          onClick={() => setDrillCode(null)}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, width: 640, maxHeight: "82vh",
            overflowY: "auto" as const, boxShadow: "0 20px 60px rgba(0,0,0,0.25)" }}
            onClick={e => e.stopPropagation()}>
            <div style={{ padding: "20px 24px", borderBottom: "1px solid var(--hf-border-subtle)",
              display: "flex", justifyContent: "space-between", alignItems: "flex-start", position: "sticky" as const, top: 0, background: "var(--hf-surface)" }}>
              <div>
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)", fontFamily: "monospace", marginBottom: 2 }}>{drillCode}</div>
                <h3 style={{ margin: 0, fontSize: 16, fontWeight: 700 }}>{drillDown?.accountName ?? "Loading..."}</h3>
                {report && (
                  <p style={{ margin: "3px 0 0", fontSize: 12, color: "var(--hf-text-faint)" }}>
                    {new Date(report.fromDate).toLocaleDateString("en-ZA")} – {new Date(report.toDate).toLocaleDateString("en-ZA")}
                  </p>
                )}
              </div>
              <button onClick={() => setDrillCode(null)}
                style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={18} /></button>
            </div>

            {drillLoading && (
              <div style={{ padding: 50, textAlign: "center", color: "var(--hf-text-faint)", fontSize: 13 }}>Loading journal lines...</div>
            )}
            {drillError && (
              <div style={{ padding: 50, textAlign: "center", color: "var(--hf-danger-text)", fontSize: 13 }}>Failed to load drill-down</div>
            )}

            {drillDown && !drillLoading && (
              <div style={{ padding: "8px 0" }}>
                {(drillDown.openingBalance ?? 0) !== 0 && (
                  <div style={{ display: "flex", justifyContent: "space-between", padding: "10px 24px",
                    background: "var(--hf-surface-muted)", fontSize: 12, color: "var(--hf-text-muted)" }}>
                    <span>Opening balance</span>
                    <span style={{ fontWeight: 600 }}>{fmtR(drillDown.openingBalance)}</span>
                  </div>
                )}

                {drillDown.lines.length === 0 ? (
                  <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-faint)", fontSize: 13 }}>
                    No posted journal lines against this account in this date range —
                    the reported amount comes entirely from the opening balance above.
                  </div>
                ) : (
                  <table style={{ width: "100%", borderCollapse: "collapse" }}>
                    <thead>
                      <tr style={{ background: "var(--hf-surface-muted)" }}>
                        {["Journal #", "Date", "Description", "Debit", "Credit"].map(h => (
                          <th key={h} style={{ textAlign: h === "Debit" || h === "Credit" ? "right" : "left",
                            padding: "8px 24px", fontSize: 10, fontWeight: 700, color: "var(--hf-text-faint)",
                            textTransform: "uppercase" as const, letterSpacing: "0.05em" }}>{h}</th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {drillDown.lines.map((l, i) => (
                        <tr key={l.journalEntryId + i} style={{ borderBottom: "1px solid var(--hf-border-subtle)" }}>
                          <td style={{ padding: "10px 24px", fontFamily: "monospace", fontSize: 12, fontWeight: 700, color: "var(--hf-primary-text)" }}>
                            {l.entryNumber}
                          </td>
                          <td style={{ padding: "10px 24px", fontSize: 12, color: "var(--hf-text-muted)" }}>{fmtDt(l.entryDate)}</td>
                          <td style={{ padding: "10px 24px", fontSize: 12, color: "var(--hf-text-secondary)" }}>
                            {l.lineDescription || l.entryDescription}
                          </td>
                          <td style={{ padding: "10px 24px", textAlign: "right", fontSize: 13, fontWeight: 600,
                            color: l.debitAmount > 0 ? "var(--hf-primary-text)" : "var(--hf-text-disabled)" }}>
                            {l.debitAmount > 0 ? fmtR(l.debitAmount) : "—"}
                          </td>
                          <td style={{ padding: "10px 24px", textAlign: "right", fontSize: 13, fontWeight: 600,
                            color: l.creditAmount > 0 ? "var(--hf-accent-text)" : "var(--hf-text-disabled)" }}>
                            {l.creditAmount > 0 ? fmtR(l.creditAmount) : "—"}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                    <tfoot>
                      <tr style={{ borderTop: "2px solid var(--hf-border)", background: "var(--hf-surface-muted)" }}>
                        <td colSpan={3} style={{ padding: "10px 24px", fontWeight: 700, fontSize: 12, color: "var(--hf-text)" }}>Total</td>
                        <td style={{ padding: "10px 24px", textAlign: "right", fontWeight: 700, fontSize: 13, color: "var(--hf-primary-text)" }}>
                          {fmtR(drillDown.totalDebit)}
                        </td>
                        <td style={{ padding: "10px 24px", textAlign: "right", fontWeight: 700, fontSize: 13, color: "var(--hf-accent-text)" }}>
                          {fmtR(drillDown.totalCredit)}
                        </td>
                      </tr>
                    </tfoot>
                  </table>
                )}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  )
}

function ComparativeTable({ current, previous }: { current: Report; previous: Report }) {
  const c = compareSections(current, previous)
  const pct = (p: number | null) => p === null ? "—" : `${p > 0 ? "+" : ""}${p.toFixed(1)}%`
  const th: React.CSSProperties = { padding: "8px 16px", fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textAlign: "right" }
  const td: React.CSSProperties = { padding: "9px 16px", fontSize: 13, textAlign: "right" }
  return (
    <table aria-label="Profit and Loss comparison" style={{ width: "100%", borderCollapse: "collapse" }}>
      <thead>
        <tr style={{ background: "var(--hf-surface-muted)" }}>
          <th style={{ ...th, textAlign: "left", padding: "8px 28px" }}>Account</th>
          <th style={th}>{new Date(current.fromDate).toLocaleDateString("en-ZA")} – {new Date(current.toDate).toLocaleDateString("en-ZA")}</th>
          <th style={th}>{new Date(previous.fromDate).toLocaleDateString("en-ZA")} – {new Date(previous.toDate).toLocaleDateString("en-ZA")}</th>
          <th style={th}>Change</th>
          <th style={th}>%</th>
        </tr>
      </thead>
      {c.sections.map(s => (
        <tbody key={s.title}>
          <tr><td colSpan={5} style={{ padding: "10px 28px", fontSize: 12, fontWeight: 700, background: "var(--hf-surface-muted)", textTransform: "uppercase" }}>{s.title}</td></tr>
          {s.rows.map(r => (
            <tr key={r.accountCode} style={{ borderBottom: "1px solid var(--hf-border-subtle)" }}>
              <td style={{ ...td, textAlign: "left", padding: "9px 28px" }}><span style={{ fontFamily: "monospace", fontSize: 12, color: "var(--hf-text-faint)", marginRight: 10 }}>{r.accountCode}</span>{r.accountName}</td>
              <td style={td}>{fmtR(r.current)}</td><td style={td}>{fmtR(r.previous)}</td><td style={td}>{fmtR(r.change)}</td><td style={td}>{pct(r.percent)}</td>
            </tr>
          ))}
          <tr style={{ borderTop: "2px solid var(--hf-border)", fontWeight: 700 }}>
            <td style={{ ...td, textAlign: "left", padding: "10px 28px" }}>Total {s.title}</td>
            <td style={td}>{fmtR(s.current)}</td><td style={td}>{fmtR(s.previous)}</td><td style={td}>{fmtR(s.change)}</td><td style={td}>{pct(s.percent)}</td>
          </tr>
        </tbody>
      ))}
      <tfoot>
        <tr style={{ borderTop: "2px solid var(--hf-border)", fontWeight: 800, background: "var(--hf-surface-muted)" }}>
          <td style={{ ...td, textAlign: "left", padding: "12px 28px" }}>Net profit</td>
          <td style={td}>{fmtR(c.currentNet)}</td><td style={td}>{fmtR(c.previousNet)}</td><td style={td}>{fmtR(c.netChange)}</td><td style={td}>{pct(c.netPercent)}</td>
        </tr>
      </tfoot>
    </table>
  )
}
