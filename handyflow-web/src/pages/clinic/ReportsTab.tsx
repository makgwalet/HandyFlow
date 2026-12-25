// The practice reports (patch 1004): takings, claim outcomes, activity and debtors by scheme. Totals only; the server never sends a patient's name.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { BORDER, GRAY } from "./patientFile.shared"
import { REPORTS, defaultPeriod, formatCell, isNumberCell, periodProblem, reportParams, reportUrl, csvUrl, type ReportKey, type ReportTable } from "./reportView"

export default function ReportsTab() {
  const [key, setKey] = useState<ReportKey>("takings")
  const initial = defaultPeriod(new Date())
  const [from, setFrom] = useState(initial.from)
  const [to, setTo] = useState(initial.to)
  const [downloadError, setDownloadError] = useState("")
  const report = REPORTS.find(r => r.key === key)!
  const problem = report.usesPeriod ? periodProblem(from, to) : ""
  const params = reportParams(key, from, to)

  const q = useQuery<ReportTable>({
    queryKey: ["clinic-report", key, params.from ?? "", params.to ?? ""],
    enabled: !problem,
    retry: false,
    queryFn: async () => { const r: any = await apiClient.get(reportUrl(key), { params }); return r?.data?.data ?? r?.data },
  })

  const download = async () => {
    setDownloadError("")
    try {
      const res: any = await apiClient.get(csvUrl(key), { params, responseType: "blob" } as any)
      const url = URL.createObjectURL(new Blob([res.data], { type: "text/csv" }))
      const link = document.createElement("a")
      link.href = url
      link.download = `clinic-${key}${report.usesPeriod ? `-${from}-to-${to}` : ""}.csv`
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch { setDownloadError("The file could not be downloaded.") }
  }

  const t = q.data
  const label: React.CSSProperties = { fontSize: 12, color: GRAY, display: "block", marginBottom: 4 }
  const input: React.CSSProperties = { padding: "7px 10px", borderRadius: 8, border: `1px solid ${BORDER}`, background: "var(--hf-surface)", color: "inherit" }
  return (
    <div>
      <div role="tablist" aria-label="Report" style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12 }}>
        {REPORTS.map(r => (
          <button key={r.key} role="tab" aria-selected={r.key === key} onClick={() => setKey(r.key)}
            style={{ padding: "7px 14px", borderRadius: 8, border: `1px solid ${BORDER}`, cursor: "pointer", fontWeight: 600,
              background: r.key === key ? "var(--hf-accent-solid-strong)" : "var(--hf-surface)", color: r.key === key ? "var(--hf-text-on-solid)" : "inherit" }}>
            {r.label}
          </button>
        ))}
      </div>
      <div style={{ fontSize: 13, color: GRAY, marginBottom: 12 }}>{report.about} Totals only: no patient is named.</div>
      <div style={{ display: "flex", gap: 12, alignItems: "flex-end", flexWrap: "wrap", marginBottom: 12 }}>
        {report.usesPeriod ? (
          <>
            <div><label htmlFor="rep-from" style={label}>First day</label><input id="rep-from" type="date" value={from} onChange={e => setFrom(e.target.value)} style={input} /></div>
            <div><label htmlFor="rep-to" style={label}>Last day</label><input id="rep-to" type="date" value={to} onChange={e => setTo(e.target.value)} style={input} /></div>
          </>
        ) : <div style={{ fontSize: 13, color: GRAY }}>This report is always as at today.</div>}
        <button onClick={download} disabled={!!problem || !t}
          style={{ padding: "8px 14px", borderRadius: 8, border: `1px solid ${BORDER}`, background: "var(--hf-surface)", cursor: problem || !t ? "not-allowed" : "pointer", fontWeight: 600, opacity: problem || !t ? 0.5 : 1 }}>
          Download CSV
        </button>
      </div>
      {problem && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginBottom: 8 }}>{problem}</div>}
      {downloadError && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginBottom: 8 }}>{downloadError}</div>}
      {!problem && q.isLoading && <div style={{ fontSize: 13, color: GRAY }}>Loading…</div>}
      {!problem && q.isError && (
        <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>
          {(q.error as any)?.response?.data?.message ?? "The report could not be loaded."}
        </div>
      )}
      {!problem && t && (
        <div>
          <div style={{ fontWeight: 700, marginBottom: 8 }}>{t.title}</div>
          {t.rows.length === 0 ? (
            <div style={{ fontSize: 13, color: GRAY }}>Nothing was recorded in this period.</div>
          ) : (
            <div style={{ overflowX: "auto" }}>
              <table style={{ borderCollapse: "collapse", width: "100%", fontSize: 13 }}>
                <thead>
                  <tr>{t.columns.map((c, i) => (
                    <th key={c} scope="col" style={{ textAlign: i === 0 ? "left" : "right", padding: "6px 10px", borderBottom: `1px solid ${BORDER}`, color: GRAY, fontWeight: 600, whiteSpace: "nowrap" }}>{c}</th>
                  ))}</tr>
                </thead>
                <tbody>
                  {t.rows.map((row, ri) => {
                    const total = row[0] === "Total"
                    return (
                      <tr key={ri} style={{ fontWeight: total ? 700 : 400, borderTop: total ? `2px solid ${BORDER}` : undefined }}>
                        {row.map((v, ci) => (
                          <td key={ci} style={{ textAlign: isNumberCell(v) ? "right" : "left", padding: "6px 10px", borderBottom: `1px solid ${BORDER}`, fontVariantNumeric: "tabular-nums", whiteSpace: "nowrap" }}>
                            {formatCell(t.key, t.columns[ci], v)}
                          </td>
                        ))}
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          )}
          {t.notes.length > 0 && (
            <ul style={{ fontSize: 12, color: GRAY, margin: "10px 0 0", paddingLeft: 18, lineHeight: 1.6 }}>
              {t.notes.map(n => <li key={n}>{n}</li>)}
            </ul>
          )}
        </div>
      )}
    </div>
  )
}
