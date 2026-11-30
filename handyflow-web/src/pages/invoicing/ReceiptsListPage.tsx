// src/pages/invoicing/ReceiptsListPage.tsx  (route: /receipts)
//
// Every receipt of the company: money received, how much of it has been used on invoices and how much is still credit on the
// customer's account. Filters and totals come from the server, so they cover all receipts, not just the newest page.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link } from "react-router-dom"
import { Receipt } from "lucide-react"
import { apiClient } from "../../api/client"
import { PageHeader } from "../../components/ui/PageHeader"
import { fmtDate, fmtR, fmtRShort } from "./billing.logic"
import { isReceiptPage, methodLabel, receiptKindLabel, receiptQuery, type ReceiptFilters, type ReceiptPage, type ReceiptRow } from "./receipts.logic"
import ExportCsvButton from "./ExportCsvButton"
import { EXPORT_PAGE, fetchAllPages, receiptsCsv } from "./exports.logic"
import { useCustomerNames } from "./queries"
import { BillingNav, FilterPills, Kpis, Loading, LoadError, Pager, SearchBox, StateBox, TableShell, Th, fieldStyle, td, trStyle } from "./ui"

const SIZE = 25

export default function ReceiptsListPage() {
  const names = useCustomerNames()
  const [f, setF] = useState<ReceiptFilters>({ kind: "ALL", q: "", from: "", to: "", unusedOnly: false, page: 0, sort: "receivedOn", asc: false })
  const set = (patch: Partial<ReceiptFilters>) => setF(x => ({ ...x, page: 0, ...patch }))
  const { data, isLoading, isError, refetch } = useQuery<ReceiptPage | null>({
    queryKey: ["receipts", f], placeholderData: previous => previous,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/receipts?${receiptQuery(f, SIZE)}`); const b = r.data?.data ?? r.data; return isReceiptPage(b) ? b : null },
  })
  const onSort = (key: string) => setF(x => ({ ...x, sort: key, asc: x.sort === key ? !x.asc : false, page: 0 }))
  const th = { active: f.sort, dir: (f.asc ? "asc" : "desc") as "asc" | "desc", onSort }
  const s = data?.summary
  const pages = data ? Math.max(1, Math.ceil(data.total / SIZE)) : 1
  const from = data && data.total > 0 ? f.page * SIZE + 1 : 0
  const to = data ? Math.min(data.total, (f.page + 1) * SIZE) : 0
  return (
    <div>
      <PageHeader title="Receipts" icon={Receipt} subtitle="Quotes, invoices, recurring billing and retainers"
        action={<ExportCsvButton fileName="receipts.csv" disabled={!data || data.total === 0} build={async () => {
          const all = await fetchAllPages<ReceiptRow>(async page => {
            const r = await apiClient.get(`/api/v1/invoicing/receipts?${receiptQuery({ ...f, page }, EXPORT_PAGE)}`)
            const b = r.data?.data ?? r.data
            if (!isReceiptPage(b)) throw new Error("bad page")
            return { rows: b.rows, total: b.total }
          })
          return { csv: receiptsCsv(all.rows, names), truncated: all.truncated }
        }} />} />
      <BillingNav />
      <Kpis items={[
        { label: "Receipts", value: s?.count ?? "—", icon: Receipt, tone: "neutral" },
        { label: "Money received", value: s ? fmtRShort(s.received) : "—", icon: Receipt, tone: "ok" },
        { label: "Used on invoices", value: s ? fmtRShort(s.allocated) : "—", icon: Receipt, tone: "neutral" },
        { label: "Credit still unused", value: s ? fmtRShort(s.unused) : "—", hint: "on customer accounts", icon: Receipt, tone: "warn" },
      ]} />
      <div style={{ display: "grid", gap: 10, marginBottom: 14 }}>
        <SearchBox value={f.q} onChange={v => set({ q: v })} placeholder="Search receipt number or reference" />
        <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "center" }}>
          <FilterPills label="Kind" value={f.kind} onChange={v => set({ kind: v })}
            options={[{ value: "ALL", label: "All" }, { value: "PAYMENT", label: "Payments" }, { value: "CREDIT_NOTE", label: "Credit notes" }, { value: "CARRIED_OVERPAYMENT", label: "Overpayments" }]} />
          <label style={{ fontSize: 12, display: "inline-flex", gap: 6, alignItems: "center" }}>From <input type="date" aria-label="From date" value={f.from} onChange={e => set({ from: e.target.value })} style={{ ...fieldStyle, width: "auto" }} /></label>
          <label style={{ fontSize: 12, display: "inline-flex", gap: 6, alignItems: "center" }}>To <input type="date" aria-label="To date" value={f.to} onChange={e => set({ to: e.target.value })} style={{ ...fieldStyle, width: "auto" }} /></label>
          <label style={{ fontSize: 12, display: "inline-flex", gap: 6, alignItems: "center" }}>
            <input type="checkbox" checked={f.unusedOnly} onChange={e => set({ unusedOnly: e.target.checked })} /> Only receipts with credit left
          </label>
        </div>
      </div>
      {isLoading ? <Loading text="Loading receipts..." /> : isError || data === null ? <LoadError onRetry={() => refetch()} /> :
        !data || data.total === 0 ? (
          <StateBox icon={Receipt} title="No receipts match" text="Receipts appear here when you record a payment against an invoice or receive money from a customer." />
        ) : (
          <>
            <TableShell>
              <thead><tr style={{ background: "var(--hf-surface-muted)" }}>
                <Th sortKey="receiptNumber" {...th}>Receipt</Th><Th>Customer</Th><Th>Kind</Th><Th>Method</Th>
                <Th sortKey="amount" align="right" {...th}>Amount</Th><Th align="right">Used</Th><Th align="right">Credit left</Th><Th sortKey="receivedOn" {...th}>Received</Th>
              </tr></thead>
              <tbody>
                {data.rows.map(r => (
                  <tr key={r.id} style={trStyle()}>
                    <td style={{ ...td, fontWeight: 700, color: "var(--hf-text-primary)" }}>{r.receiptNumber}{r.reference ? <div style={{ fontWeight: 400, fontSize: 11.5, color: "var(--hf-text-muted)" }}>{r.reference}</div> : null}</td>
                    <td style={td}>{r.customerId ? <Link to={`/billing/accounts/${r.customerId}`}>{names[r.customerId] ?? "Customer"}</Link> : "Walk-in client"}</td>
                    <td style={td}>{receiptKindLabel(r.kind)}</td>
                    <td style={td}>{methodLabel(r.method)}</td>
                    <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(r.amount)}</td>
                    <td style={{ ...td, textAlign: "right" }}>{fmtR(r.allocated)}</td>
                    <td style={{ ...td, textAlign: "right", fontWeight: r.unused > 0 ? 700 : 400, color: r.unused > 0 ? "var(--hf-warning-text-deep)" : undefined }}>{fmtR(r.unused)}</td>
                    <td style={td}>{fmtDate(r.receivedOn)}</td>
                  </tr>))}
              </tbody>
            </TableShell>
            <Pager page={f.page} pages={pages} from={from} to={to} total={data.total} onPage={p => setF(x => ({ ...x, page: p }))} />
          </>
        )}
    </div>
  )
}
