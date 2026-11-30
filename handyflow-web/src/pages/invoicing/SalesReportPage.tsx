// src/pages/invoicing/SalesReportPage.tsx  (route: /billing/sales)
//
// What the company invoiced in a period, less the credit notes issued in it, by month or by customer.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link } from "react-router-dom"
import { TrendingUp } from "lucide-react"
import { apiClient } from "../../api/client"
import { PageHeader } from "../../components/ui/PageHeader"
import { fmtDate, fmtR, fmtRShort } from "./billing.logic"
import { barPercent, isSalesReport, lineLabel, netOf, periodProblem, salesQuery, type SalesGroup, type SalesReport } from "./sales.logic"
import ExportCsvButton from "./ExportCsvButton"
import { salesCsv } from "./exports.logic"
import { useCustomerNames } from "./queries"
import { BillingNav, FilterPills, Kpis, Loading, LoadError, StateBox, TableShell, Th, fieldStyle, td, trStyle } from "./ui"

/** The company's day, "2026-11-30": the server's own default period starts on 1 January. */
const sastToday = () => new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Johannesburg" }).format(new Date())

export default function SalesReportPage() {
  const names = useCustomerNames()
  const today = sastToday()
  const [from, setFrom] = useState(`${today.slice(0, 4)}-01-01`)
  const [to, setTo] = useState(today)
  const [group, setGroup] = useState<SalesGroup>("MONTH")
  const problem = periodProblem(from, to)
  const { data, isLoading, isError, refetch } = useQuery<SalesReport | null>({
    queryKey: ["sales-report", from, to, group], enabled: !problem, placeholderData: previous => previous,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/reports/sales?${salesQuery(from, to, group)}`); const b = r.data?.data ?? r.data; return isSalesReport(b) ? b : null },
  })
  const t = data?.totals
  const biggest = data ? Math.max(0, ...data.lines.map(netOf)) : 0
  return (
    <div>
      <PageHeader title="Sales" icon={TrendingUp} subtitle="Quotes, invoices, recurring billing and retainers"
        action={<ExportCsvButton fileName={`sales-${from}-to-${to}.csv`} disabled={!data || !!problem || data.lines.length === 0} build={() => ({ csv: salesCsv(data!, names) })} />} />
      <BillingNav />
      <Kpis items={[
        { label: "Sales (ex VAT)", value: t ? fmtRShort(t.net) : "—", hint: t ? `${t.invoices} invoices` : undefined, icon: TrendingUp, tone: "ok" },
        { label: "Invoiced", value: t ? fmtRShort(t.invoiced) : "—", icon: TrendingUp, tone: "neutral" },
        { label: "Credit notes", value: t ? fmtRShort(t.credited) : "—", hint: t ? `${t.creditNotes} issued` : undefined, icon: TrendingUp, tone: t && t.credited > 0 ? "warn" : "neutral" },
        { label: "VAT on sales", value: t ? fmtRShort(t.netVat) : "—", hint: t ? `${fmtRShort(t.netTotal)} incl. VAT` : undefined, icon: TrendingUp, tone: "neutral" },
      ]} />
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "center", marginBottom: 14 }}>
        <label style={{ fontSize: 12, display: "inline-flex", gap: 6, alignItems: "center" }}>From <input type="date" aria-label="From date" value={from} onChange={e => setFrom(e.target.value)} style={{ ...fieldStyle, width: "auto" }} /></label>
        <label style={{ fontSize: 12, display: "inline-flex", gap: 6, alignItems: "center" }}>To <input type="date" aria-label="To date" value={to} onChange={e => setTo(e.target.value)} style={{ ...fieldStyle, width: "auto" }} /></label>
        <FilterPills label="By" value={group} onChange={v => setGroup(v as SalesGroup)} options={[{ value: "MONTH", label: "Month" }, { value: "CUSTOMER", label: "Customer" }]} />
      </div>
      {data && !problem && <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 10 }}>{fmtDate(data.from)} to {fmtDate(data.to)}. Invoices issued in the period, less credit notes issued in it; drafts and cancelled invoices are left out.</div>}
      {problem ? <StateBox icon={TrendingUp} title="Check the period" text={problem} tone="bad" /> :
        isLoading ? <Loading text="Loading sales..." /> : isError || data === null ? <LoadError onRetry={() => refetch()} /> :
        !data || data.lines.length === 0 ? (
          <StateBox icon={TrendingUp} title="No sales in this period" text="Invoices appear here once they are issued." />
        ) : (
          <TableShell>
            <thead><tr style={{ background: "var(--hf-surface-muted)" }}>
              <Th>{group === "MONTH" ? "Month" : "Customer"}</Th><Th align="right">Invoices</Th><Th align="right">Invoiced</Th><Th align="right">Credit notes</Th><Th align="right">Sales</Th><Th align="right">VAT</Th><Th>&nbsp;</Th>
            </tr></thead>
            <tbody>
              {data.lines.map(l => (
                <tr key={l.key ?? "walkin"} style={trStyle(false)}>
                  <td style={{ ...td, fontWeight: 700 }}>{group === "CUSTOMER" && l.key ? <Link to={`/billing/accounts/${l.key}`}>{lineLabel(l, group, names)}</Link> : lineLabel(l, group, names)}</td>
                  <td style={{ ...td, textAlign: "right" }}>{l.invoices}</td>
                  <td style={{ ...td, textAlign: "right" }}>{fmtR(l.invoiced)}</td>
                  <td style={{ ...td, textAlign: "right", color: l.credited > 0 ? "var(--hf-warning-text-deep)" : undefined }}>{l.credited > 0 ? `-${fmtR(l.credited)}` : "–"}</td>
                  <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(netOf(l))}</td>
                  <td style={{ ...td, textAlign: "right" }}>{fmtR(l.invoicedVat - l.creditedVat)}</td>
                  <td style={{ ...td, width: 140 }}><div aria-hidden="true" style={{ height: 8, borderRadius: 4, background: "var(--hf-accent, #2563eb)", width: `${barPercent(netOf(l), biggest)}%` }} /></td>
                </tr>))}
              {t && (
                <tr style={{ borderTop: "2px solid var(--hf-border-subtle)", background: "var(--hf-surface-muted)" }}>
                  <td style={{ ...td, fontWeight: 700 }}>Total</td><td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{t.invoices}</td>
                  <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(t.invoiced)}</td>
                  <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{t.credited > 0 ? `-${fmtR(t.credited)}` : "–"}</td>
                  <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(t.net)}</td><td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(t.netVat)}</td><td style={td} />
                </tr>)}
            </tbody>
          </TableShell>
        )}
    </div>
  )
}
