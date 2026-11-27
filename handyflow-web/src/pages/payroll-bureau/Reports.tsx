// The reports catalogue: choose a report, set the range and client, run it on screen, or download it as CSV or PDF.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { Report, ReportInfo, ReportParams } from "../../types/payReports.types"
import type { PayClient } from "../../types/payrollBureau.types"
import { Table, Empty, ErrorBox } from "./ui"
import { INK, MUTED, inputStyle, btnPrimary, btnSecondary, rowStyle, cellStyle, pageTitle } from "./uiStyles"
import { defaultRange, formatCell, isNumericColumn, paramsProblem } from "./reportHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

export function BureauReportsPage() {
  const [catalogue, setCatalogue] = useState<{ data?: ReportInfo[]; error?: string } | null>(null)
  const [clients, setClients] = useState<PayClient[]>([])
  const [key, setKey] = useState("")
  const [range, setRange] = useState(() => defaultRange(new Date()))
  const [clientId, setClientId] = useState("")
  const [result, setResult] = useState<{ report?: Report; error?: string } | null>(null)
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState("")
  useEffect(() => {
    payrollBureauApi.getReportCatalogue().then(data => setCatalogue({ data })).catch(e => setCatalogue({ error: message(e, "Could not load the reports") }))
    payrollBureauApi.getClients(0, 200).then(r => setClients(r.content)).catch(() => setClients([]))
  }, [])

  const info = catalogue?.data?.find(r => r.key === key)
  const params: ReportParams = { ...(info?.dateRange ? range : {}), ...(info?.clientFilter && clientId ? { clientId } : {}) }
  const problem = info ? paramsProblem(params, info.dateRange) : "Choose a report."

  const run = async () => {
    if (!info) return
    setBusy(true); setNote("")
    try { setResult({ report: await payrollBureauApi.runReport(info.key, params) }) }
    catch (e) { setResult({ error: message(e, "Could not run the report") }) }
    finally { setBusy(false) }
  }
  const download = async (format: "csv" | "pdf") => {
    if (!info) return
    setNote("")
    try {
      const blob = await payrollBureauApi.downloadReport(info.key, format, params)
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url; a.download = `report-${info.key}.${format}`
      document.body.appendChild(a); a.click(); a.remove()
      window.URL.revokeObjectURL(url)
    } catch (e) { setNote(message(e, "Could not download the report")) }
  }

  return (
    <div>
      <h1 style={pageTitle}>Reports</h1>
      <p style={{ margin: "4px 0 16px", fontSize: 13, color: MUTED }}>Run a report on screen, or download it to open in Excel (CSV) or to send on (PDF).</p>
      {!catalogue ? <Empty text="Loading…" /> : catalogue.error || !catalogue.data ? <ErrorBox text={catalogue.error ?? "Could not load the reports"} /> : (
        <>
          <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 12 }}>
            <label style={{ fontSize: 12, color: MUTED }}>Report<br />
              <select aria-label="Report" style={{ ...inputStyle, width: 280 }} value={key} onChange={e => { setKey(e.target.value); setResult(null) }}>
                <option value="">Choose a report…</option>
                {catalogue.data.map(r => <option key={r.key} value={r.key}>{r.title}</option>)}
              </select>
            </label>
            {info?.dateRange && <>
              <label style={{ fontSize: 12, color: MUTED }}>Pay dates from<br /><input aria-label="From" type="date" style={inputStyle} value={range.from} onChange={e => setRange({ ...range, from: e.target.value })} /></label>
              <label style={{ fontSize: 12, color: MUTED }}>to<br /><input aria-label="To" type="date" style={inputStyle} value={range.to} onChange={e => setRange({ ...range, to: e.target.value })} /></label>
            </>}
            {info?.clientFilter && (
              <label style={{ fontSize: 12, color: MUTED }}>Client<br />
                <select aria-label="Client" style={{ ...inputStyle, width: 200 }} value={clientId} onChange={e => setClientId(e.target.value)}>
                  <option value="">All clients</option>
                  {clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
                </select>
              </label>
            )}
            <button style={btnPrimary} disabled={busy || !!problem} onClick={run}>Run report</button>
            <button style={btnSecondary} disabled={!!problem} onClick={() => download("csv")}>Download CSV</button>
            <button style={btnSecondary} disabled={!!problem} onClick={() => download("pdf")}>Download PDF</button>
          </div>
          {info && <div style={{ fontSize: 12.5, color: MUTED, marginBottom: 12 }}>{info.description}</div>}
          {problem && key && <div style={{ fontSize: 12, color: MUTED, marginBottom: 8 }}>{problem}</div>}
          {note && <div role="alert" style={{ color: "var(--hf-danger-text)", marginBottom: 8 }}>{note}</div>}
          {result?.error && <ErrorBox text={result.error} />}
          {result?.report && <ReportTable report={result.report} />}
        </>
      )}
    </div>
  )
}

function ReportTable({ report }: { report: Report }) {
  const cols = report.columns
  const cell = (c: (typeof cols)[number], v: string | number | null | undefined, bold = false) => (
    <td key={c.key} style={{ ...cellStyle, textAlign: isNumericColumn(c) ? "right" : "left", fontWeight: bold ? 700 : undefined }}>{formatCell(c, v)}</td>
  )
  return (
    <div>
      <h2 style={{ ...pageTitle, fontSize: 16 }}>{report.title}</h2>
      {report.subtitle && <div style={{ fontSize: 12.5, color: MUTED, marginBottom: 8 }}>{report.subtitle}</div>}
      {report.rows.length === 0 ? <Empty text="Nothing to show for these choices." /> : (
        <Table headers={cols.map(c => c.label)}>
          {report.rows.map((r, i) => <tr key={i} style={rowStyle}>{cols.map((c, j) => cell(c, r[j]))}</tr>)}
          {report.totals && <tr style={rowStyle}>{cols.map((c, j) => cell(c, report.totals?.[j], true))}</tr>}
        </Table>
      )}
      <ul style={{ margin: "12px 0 0", paddingLeft: 18, fontSize: 12, color: INK, display: "grid", gap: 4 }}>
        {report.notes.map((n, i) => <li key={i}>{n}</li>)}
      </ul>
    </div>
  )
}
