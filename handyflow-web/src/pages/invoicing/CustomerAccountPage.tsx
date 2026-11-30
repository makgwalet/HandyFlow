// src/pages/invoicing/CustomerAccountPage.tsx  (route: /billing/accounts/:customerId)
//
// One customer's account in one place: what they owe and how old it is, the invoices still open, their credit, the receipts,
// the customer's own payment terms and reminders, and the statement as a PDF.
import { useState } from "react"
import { Link, useParams } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import { Download, Receipt, Users } from "lucide-react"
import { apiClient } from "../../api/client"
import { PageHeader } from "../../components/ui/PageHeader"
import { usePermission } from "../../hooks/usePermission"
import { fmtDate, fmtR } from "./billing.logic"
import { BUCKETS, ageing, cleanReceipts, daysOverdue, isAccount, netOwed, type AccountReceipt, type AccountView } from "./customerAccount.logic"
import CustomerReminderToggle from "./CustomerReminderToggle"
import CustomerPriceListField from "./CustomerPriceListField"
import CustomerTermsField from "./CustomerTermsField"
import { ReceivePaymentDialog } from "./dialogs"
import { downloadPdf, useCustomerNames } from "./queries"
import { receiptKindLabel } from "./receipts.logic"
import { BillingNav, Btn, Kpis, Loading, LoadError, Notice, TableShell, Th, panel, sectionTitle, td, trStyle } from "./ui"

const todayKey = () => new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Johannesburg" }).format(new Date())

export default function CustomerAccountPage() {
  const { customerId = "" } = useParams<{ customerId: string }>()
  const names = useCustomerNames()
  const canPay = usePermission("INVOICE_PAYMENT")
  const canSend = usePermission("INVOICE_SEND")
  const [paying, setPaying] = useState(false)
  const [msg, setMsg] = useState("")
  const base = `/api/v1/invoicing/customers/${customerId}`
  const account = useQuery<AccountView | null>({
    queryKey: ["customer-account-page", customerId], enabled: !!customerId,
    queryFn: async () => { const r = await apiClient.get(`${base}/account`); const b = r.data?.data ?? r.data; return isAccount(b) ? b : null },
  })
  const receipts = useQuery<AccountReceipt[]>({
    queryKey: ["customer-receipts-page", customerId], enabled: !!customerId,
    queryFn: async () => { const r = await apiClient.get(`${base}/receipts`); return cleanReceipts(r.data?.data ?? r.data) },
  })
  const name = names[customerId] ?? "Customer"
  const a = account.data
  const today = todayKey()
  const bands = a ? ageing(a.openInvoices, today) : null
  const overdueTotal = bands ? bands.d30 + bands.d60 + bands.d90 + bands.d90p : 0
  const refresh = () => { account.refetch(); receipts.refetch() }
  const statement = async () => { const m = await downloadPdf(`${base}/statement`, `statement-${name.replace(/\s+/g, "-")}.pdf`); setMsg(m ?? "") }

  return (
    <div>
      <PageHeader title={name} icon={Users} subtitle="Customer account"
        breadcrumbs={[{ label: "Invoices", to: "/invoices" }, { label: name }]}
        action={<>
          <Btn icon={Download} onClick={statement}>Statement (PDF)</Btn>
          {canPay && <Btn variant="primary" icon={Receipt} onClick={() => setPaying(true)}>Receive payment</Btn>}
        </>} />
      <BillingNav />
      {msg && <div style={{ marginBottom: 12 }}><Notice tone="bad">{msg}</Notice></div>}
      {account.isLoading ? <Loading text="Loading account..." /> : account.isError || !a ? <LoadError onRetry={() => account.refetch()} /> : (
        <>
          <Kpis items={[
            { label: "Owes", value: fmtR(a.owed), hint: `${a.openInvoices.length} open invoice${a.openInvoices.length === 1 ? "" : "s"}`, icon: Receipt, tone: a.owed > 0 ? "warn" : "ok" },
            { label: "Overdue", value: fmtR(overdueTotal), icon: Receipt, tone: overdueTotal > 0 ? "bad" : "ok" },
            { label: "Credit to use", value: fmtR(a.creditAvailable), hint: a.creditAvailable > 0 ? `net owing ${fmtR(netOwed(a))}` : undefined, icon: Receipt, tone: "neutral" },
          ]} />
          <section style={{ ...panel, padding: 18, marginBottom: 16 }} aria-label="Age of what is owed">
            <p style={sectionTitle}>How old is it</p>
            <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(130px, 1fr))", gap: 12 }}>
              {BUCKETS.map(b => (
                <div key={b.key}><div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{b.label}</div>
                  <div style={{ fontSize: 17, fontWeight: 800, color: b.key === "current" ? "var(--hf-text-primary)" : bands![b.key] > 0 ? "var(--hf-danger-text-strong)" : "var(--hf-text-primary)" }}>{fmtR(bands![b.key])}</div></div>))}
            </div>
          </section>
          <div style={{ display: "flex", flexWrap: "wrap", gap: 16, alignItems: "flex-start" }}>
            <div style={{ display: "grid", gap: 16, flex: "2 1 480px", minWidth: 0 }}>
              <section aria-label="Open invoices">
                <p style={sectionTitle}>Open invoices</p>
                {a.openInvoices.length === 0 ? <div style={{ ...panel, padding: 16, fontSize: 13, color: "var(--hf-text-muted)" }}>Nothing owing.</div> : (
                  <TableShell>
                    <thead><tr style={{ background: "var(--hf-surface-muted)" }}><Th>Invoice</Th><Th>Due</Th><Th align="right">Total</Th><Th align="right">Balance</Th></tr></thead>
                    <tbody>
                      {a.openInvoices.map(i => {
                        const late = daysOverdue(i.dueDate, today)
                        return (
                          <tr key={i.id} style={trStyle()}>
                            <td style={td}><Link to={`/invoices/${i.id}`} style={{ fontWeight: 700 }}>{i.invoiceNumber}</Link></td>
                            <td style={td}>{fmtDate(i.dueDate)}{late > 0 && <span style={{ color: "var(--hf-danger-text-strong)", fontSize: 12 }}> · {late} day{late === 1 ? "" : "s"} late</span>}</td>
                            <td style={{ ...td, textAlign: "right" }}>{fmtR(i.total)}</td>
                            <td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(i.balanceDue)}</td>
                          </tr>)
                      })}
                    </tbody>
                  </TableShell>)}
              </section>
              <section aria-label="Receipts">
                <p style={sectionTitle}>Receipts</p>
                {(receipts.data ?? []).length === 0 ? <div style={{ ...panel, padding: 16, fontSize: 13, color: "var(--hf-text-muted)" }}>No receipts yet.</div> : (
                  <TableShell>
                    <thead><tr style={{ background: "var(--hf-surface-muted)" }}><Th>Receipt</Th><Th>Kind</Th><Th align="right">Amount</Th><Th align="right">Credit left</Th><Th>Received</Th></tr></thead>
                    <tbody>
                      {(receipts.data ?? []).map(r => (
                        <tr key={r.id} style={trStyle()}>
                          <td style={{ ...td, fontWeight: 700 }}>{r.receiptNumber}</td><td style={td}>{receiptKindLabel(r.kind)}</td>
                          <td style={{ ...td, textAlign: "right" }}>{fmtR(r.amount)}</td>
                          <td style={{ ...td, textAlign: "right", fontWeight: r.available > 0 ? 700 : 400 }}>{fmtR(r.available)}</td><td style={td}>{fmtDate(r.receivedOn)}</td>
                        </tr>))}
                    </tbody>
                  </TableShell>)}
              </section>
            </div>
            <aside style={{ display: "grid", gap: 16, flex: "1 1 260px", minWidth: 0 }}>
              <CustomerTermsField customerId={customerId} canChange={canSend} />
              <CustomerPriceListField customerId={customerId} canChange={canSend} />
              <CustomerReminderToggle customerId={customerId} canChange={canSend} />
            </aside>
          </div>
        </>)}
      {paying && <ReceivePaymentDialog customerId={customerId} onClose={() => setPaying(false)} onDone={refresh} />}
    </div>
  )
}
