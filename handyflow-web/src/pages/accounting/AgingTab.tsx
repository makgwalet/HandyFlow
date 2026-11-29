import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Users, AlertCircle, Download } from "lucide-react"
import { apiClient } from "../../api/client"
import { AGING_ENDPOINT, AGING_WORDS, agingCsv, agingErrorMessage, agingRows, type AgingKind, type RawAgingReport } from "./aging.logic"
import { downloadCsv } from "./csvExport"
import ArReconciliationPanel from "./ArReconciliationPanel"
import ApReconciliationPanel from "./ApReconciliationPanel"

const fmtR  = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const fmtDt = (d: string | null) => d ? new Date(d).toLocaleDateString("en-ZA") : "—"

const BUCKET_STYLE: Record<string, { bg: string; color: string; label: string }> = {
  "CURRENT": { bg: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)", label: "Current" },
  "1-30":    { bg: "var(--hf-warning-soft-strong)", color: "var(--hf-warning-text-deep)", label: "1–30 days" },
  "31-60":   { bg: "var(--hf-orange-soft)", color: "var(--hf-orange-text-strong)", label: "31–60 days" },
  "61-90":   { bg: "var(--hf-danger-soft-strong)", color: "var(--hf-danger-text-strong)", label: "61–90 days" },
  "90+":     { bg: "var(--hf-danger-soft-strong)", color: "var(--hf-danger-text-strong)", label: "90+ days" },
}

export default function AgingTab() {
  const [kind, setKind] = useState<AgingKind>("AR")
  const words = AGING_WORDS[kind]
  const { data: report, isLoading, isError, error, refetch } = useQuery<RawAgingReport>({
    queryKey: [kind === "AR" ? "ar-aging" : "ap-aging"],
    retry: false,
    queryFn: async () => {
      const res = await apiClient.get(AGING_ENDPOINT[kind])
      return (res.data?.data ?? res.data) as RawAgingReport
    },
  })
  const rows = agingRows(kind, report)
  const status = (error as { response?: { status?: number } } | null)?.response?.status

  const buckets = [
    { key: "CURRENT", value: report?.current    },
    { key: "1-30",    value: report?.days1to30  },
    { key: "31-60",   value: report?.days31to60 },
    { key: "61-90",   value: report?.days61to90 },
    { key: "90+",     value: report?.over90     },
  ]

  const switcher = (
    <div role="tablist" aria-label="Aging type" style={{ display: "inline-flex", gap: 6, marginBottom: 16 }}>
      {(["AR", "AP"] as const).map(k => (
        <button key={k} role="tab" aria-selected={kind === k} onClick={() => setKind(k)}
          style={{ padding: "5px 14px", borderRadius: 20, fontSize: 12, fontWeight: 600, cursor: "pointer", border: "none",
            background: kind === k ? "var(--hf-primary)" : "var(--hf-surface-sunken)",
            color: kind === k ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
          {k === "AR" ? "Receivables (customers)" : "Payables (suppliers)"}
        </button>
      ))}
    </div>
  )

  if (isLoading) return <div>{switcher}<div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading {kind} aging report...</div></div>
  if (isError)   return <div>{switcher}<div role="alert" style={{ padding: 60, textAlign: "center", color: "var(--hf-danger-text)" }}>{agingErrorMessage(kind, status)}</div></div>

  return (
    <div>
      {switcher}
      {kind === "AR" && <ArReconciliationPanel />}
      {kind === "AP" && <ApReconciliationPanel billsOwed={report?.total ?? 0} />}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 20 }}>
        <div>
          <h2 style={{ fontSize: 16, fontWeight: 700, color: "var(--hf-text)", margin: 0 }}>{words.title}</h2>
          <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "3px 0 0" }}>
            Outstanding {words.documents} bucketed by days overdue · as at {report ? fmtDt(report.asAt) : "today"}
          </p>
        </div>
        <div style={{ display: "flex", gap: 8 }}>
          <button onClick={() => downloadCsv(`${kind.toLowerCase()}-aging-${report?.asAt ?? "today"}`, agingCsv(kind, report))}
            style={{ display: "inline-flex", alignItems: "center", gap: 6, padding: "8px 16px", background: "var(--hf-surface-sunken)", color: "var(--hf-text-secondary)", border: "none",
              borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
            <Download size={13} aria-hidden="true" />Export CSV
          </button>
          <button onClick={() => refetch()}
            style={{ padding: "8px 16px", background: "var(--hf-surface-sunken)", color: "var(--hf-text-secondary)", border: "none",
              borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
            Refresh
          </button>
        </div>
      </div>

      {/* Bucket summary */}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(5, 1fr)", gap: 12, marginBottom: 24 }}>
        {buckets.map(b => {
          const s = BUCKET_STYLE[b.key]
          return (
            <div key={b.key} style={{ background: s.bg, borderRadius: 10, padding: "14px 16px" }}>
              <div style={{ fontSize: 11, fontWeight: 700, color: s.color, textTransform: "uppercase",
                letterSpacing: "0.05em", marginBottom: 6 }}>{s.label}</div>
              <div style={{ fontSize: 20, fontWeight: 800, color: s.color }}>{fmtR(b.value ?? 0)}</div>
              <div style={{ fontSize: 11, color: s.color, opacity: 0.7, marginTop: 3 }}>
                {rows.filter(l => l.bucket === b.key).length} {rows.filter(l => l.bucket === b.key).length !== 1 ? words.documents : words.document}
              </div>
            </div>
          )
        })}
      </div>

      {/* Total */}
      <div style={{ background: "var(--hf-inverse-surface)", borderRadius: 10, padding: "14px 20px", marginBottom: 20,
        display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <span style={{ fontSize: 14, fontWeight: 600, color: "rgba(255,255,255,0.7)" }}>{words.total}</span>
        <span style={{ fontSize: 22, fontWeight: 800, color: report && report.total > 0 ? "var(--hf-danger-on-inverse)" : "var(--hf-success-on-inverse)" }}>
          {fmtR(report?.total ?? 0)}
        </span>
      </div>

      {/* Lines table */}
      {rows.length === 0 ? (
        <div style={{ padding: 60, textAlign: "center", background: "var(--hf-surface)", border: "1px solid var(--hf-border)",
          borderRadius: 12, color: "var(--hf-text-faint)" }}>
          <Users size={36} style={{ color: 'var(--hf-text-disabled)', marginBottom: 12 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)", marginBottom: 4 }}>All clear — no outstanding {words.documents}</div>
          <div style={{ fontSize: 13 }}>{words.empty}</div>
        </div>
      ) : (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border-subtle)" }}>
                {[kind === "AR" ? "Invoice" : "Bill", words.party, "Due Date", "Days Overdue", "Balance", "Age Bucket"].map(h => (
                  <th key={h} style={{ textAlign: "left", padding: "10px 16px", fontSize: 11,
                    fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((line, i) => {
                const s = BUCKET_STYLE[line.bucket] ?? BUCKET_STYLE["CURRENT"]
                return (
                  <tr key={line.id} style={{ borderBottom: i < rows.length - 1 ? "1px solid var(--hf-border-subtle)" : "none" }}
                    onMouseEnter={e => (e.currentTarget.style.background = "var(--hf-surface-muted)")}
                    onMouseLeave={e => (e.currentTarget.style.background = "var(--hf-surface)")}>
                    <td style={{ padding: "12px 16px" }}>
                      <span style={{ fontFamily: "monospace", fontSize: 13, fontWeight: 700, color: "var(--hf-primary-text)" }}>
                        {line.reference}
                      </span>
                    </td>
                    <td style={{ padding: "12px 16px", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)" }}>
                      {line.party}
                    </td>
                    <td style={{ padding: "12px 16px", fontSize: 13, color: line.daysOverdue > 0 ? "var(--hf-danger-text)" : "var(--hf-text-muted)" }}>
                      {fmtDt(line.dueDate)}
                    </td>
                    <td style={{ padding: "12px 16px" }}>
                      {line.daysOverdue > 0 ? (
                        <span style={{ display: "inline-flex", alignItems: "center", gap: 4 }}>
                          <AlertCircle size={12} style={{ color: 'var(--hf-danger-text)' }} />
                          <span style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-danger-text)" }}>{line.daysOverdue} days</span>
                        </span>
                      ) : (
                        <span style={{ fontSize: 13, color: "var(--hf-success-text-strong)", fontWeight: 600 }}>Current</span>
                      )}
                    </td>
                    <td style={{ padding: "12px 16px", fontSize: 14, fontWeight: 700, color: "var(--hf-text)" }}>
                      {fmtR(line.balance)}
                    </td>
                    <td style={{ padding: "12px 16px" }}>
                      <span style={{ background: s.bg, color: s.color, fontSize: 11,
                        fontWeight: 700, padding: "3px 10px", borderRadius: 10 }}>{s.label}</span>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
