// src/pages/invoicing/DebtorsPage.tsx  (route: /billing/debtors)
//
// Who owes the company money on open invoices and how late it is, as at the company's today. Each customer opens their account.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link } from "react-router-dom"
import { Users } from "lucide-react"
import { apiClient } from "../../api/client"
import { PageHeader } from "../../components/ui/PageHeader"
import { fmtDate, fmtR, fmtRShort } from "./billing.logic"
import { BUCKETS } from "./customerAccount.logic"
import { debtorName, filterRows, isDebtorsReport, overdueOf, overduePercent, sortRows, type DebtorSort, type DebtorsReport } from "./debtors.logic"
import ExportCsvButton from "./ExportCsvButton"
import StatementBatchPanel from "./StatementBatchPanel"
import { debtorsCsv } from "./exports.logic"
import { useCustomerNames } from "./queries"
import { BillingNav, Kpis, Loading, LoadError, SearchBox, StateBox, TableShell, Th, td, trStyle } from "./ui"

export default function DebtorsPage() {
  const names = useCustomerNames()
  const [q, setQ] = useState("")
  const [onlyLate, setOnlyLate] = useState(false)
  const [sort, setSort] = useState<DebtorSort>("total")
  const [asc, setAsc] = useState(false)
  const { data, isLoading, isError, refetch } = useQuery<DebtorsReport | null>({
    queryKey: ["debtors"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/invoicing/reports/debtors"); const b = r.data?.data ?? r.data; return isDebtorsReport(b) ? b : null },
  })
  const onSort = (key: string) => { const k = key as DebtorSort; setAsc(sort === k ? !asc : k === "name"); setSort(k) }
  const th = { active: sort, dir: (asc ? "asc" : "desc") as "asc" | "desc", onSort }
  const t = data?.totals
  const rows = data ? sortRows(filterRows(data.rows, names, q, onlyLate), names, sort, asc) : []
  const pct = t ? overduePercent(t.total, t.overdue) : 0
  return (
    <div>
      <PageHeader title="Debtors" icon={Users} subtitle="Quotes, invoices, recurring billing and retainers"
        action={<ExportCsvButton fileName={`debtors-${data?.asAt ?? "report"}.csv`} disabled={!data || data.rows.length === 0} build={() => ({ csv: debtorsCsv(data!, names) })} />} />
      <BillingNav />
      <StatementBatchPanel />
      <Kpis items={[
        { label: "Owed to you", value: t ? fmtRShort(t.total) : "—", hint: t ? `${t.invoices} open invoices` : undefined, icon: Users, tone: "neutral" },
        { label: "Late", value: t ? fmtRShort(t.overdue) : "—", hint: t ? `${pct}% of what is owed` : undefined, icon: Users, tone: t && t.overdue > 0 ? "warn" : "ok" },
        { label: "Over 90 days", value: t ? fmtRShort(t.d90p) : "—", icon: Users, tone: t && t.d90p > 0 ? "bad" : "ok" },
        { label: "Customers owing", value: t?.customers ?? "—", icon: Users, tone: "neutral" },
      ]} />
      {data && <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 10 }}>As at {fmtDate(data.asAt)}. Open invoices only, after payments, credit notes and write-offs.</div>}
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "center", marginBottom: 14 }}>
        <div style={{ flex: "1 1 260px" }}><SearchBox value={q} onChange={setQ} placeholder="Search customer" /></div>
        <label style={{ fontSize: 12, display: "inline-flex", gap: 6, alignItems: "center" }}>
          <input type="checkbox" checked={onlyLate} onChange={e => setOnlyLate(e.target.checked)} /> Only customers with late invoices
        </label>
      </div>
      {isLoading ? <Loading text="Loading debtors..." /> : isError || data === null ? <LoadError onRetry={() => refetch()} /> :
        !data || data.rows.length === 0 ? (
          <StateBox icon={Users} title="Nobody owes you anything" text="Customers appear here while they have open invoices with a balance." />
        ) : rows.length === 0 ? (
          <StateBox icon={Users} title="No customers match" text="Clear the search or the late-only filter." />
        ) : (
          <TableShell>
            <thead><tr style={{ background: "var(--hf-surface-muted)" }}>
              <Th sortKey="name" {...th}>Customer</Th><Th align="right">Invoices</Th>
              {BUCKETS.map(b => <Th key={b.key} align="right" sortKey={b.key === "d90p" ? "d90p" : undefined} {...th}>{b.label}</Th>)}
              <Th sortKey="overdue" align="right" {...th}>Late</Th><Th sortKey="total" align="right" {...th}>Owed</Th>
            </tr></thead>
            <tbody>
              {rows.map(r => (
                <tr key={r.customerId ?? `walkin:${r.walkinName}`} style={trStyle(false)}>
                  <td style={{ ...td, fontWeight: 700 }}>{r.customerId ? <Link to={`/billing/accounts/${r.customerId}`}>{debtorName(r, names)}</Link> : debtorName(r, names)}</td>
                  <td style={{ ...td, textAlign: "right" }}>{r.invoices}</td>
                  {BUCKETS.map(b => <td key={b.key} style={{ ...td, textAlign: "right", color: r[b.key] > 0 && b.key !== "current" ? "var(--hf-warning-text-deep)" : undefined }}>{r[b.key] > 0 ? fmtR(r[b.key]) : "–"}</td>)}
                  <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{overdueOf(r) > 0 ? fmtR(overdueOf(r)) : "–"}</td>
                  <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(r.total)}</td>
                </tr>))}
              {t && (
                <tr style={{ borderTop: "2px solid var(--hf-border-subtle)", background: "var(--hf-surface-muted)" }}>
                  <td style={{ ...td, fontWeight: 700 }}>All customers</td><td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{t.invoices}</td>
                  {BUCKETS.map(b => <td key={b.key} style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(t[b.key])}</td>)}
                  <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(t.overdue)}</td><td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(t.total)}</td>
                </tr>)}
            </tbody>
          </TableShell>
        )}
    </div>
  )
}
