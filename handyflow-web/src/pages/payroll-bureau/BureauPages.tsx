// Bureau-wide pages that look across all clients: pay runs, compliance calendar, billing.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { BureauRunRow, BureauDeadlineRow, BureauFeeNoteRow } from "../../types/payrollBureau.types"
import { Table, Empty, StatusBadge, ErrorBox, Field } from "./ui"
import { fmtR, fmtD, INK, MUTED, FAINT, NAVY_TEXT, inputStyle, btnLink, btnSecondary, rowStyle, cellStyle, card, pageTitle } from "./uiStyles"
import { monthStart, monthEnd, daysLabel, deadlineLabel } from "./bureauHelpers"
import { ProfitabilityPanel } from "./Pricing"
import type { BureauView } from "./BureauDashboard"

type Go = (view: BureauView, clientId?: string, tab?: string) => void

const message = (e: unknown, fallback: string) =>
  (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

function Header({ title, sub, children }: { title: string; sub: string; children?: React.ReactNode }) {
  return (
    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-end", gap: 12, flexWrap: "wrap" as const, marginBottom: 16 }}>
      <div><h1 style={pageTitle}>{title}</h1><p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>{sub}</p></div>
      <div style={{ display: "flex", gap: 8, alignItems: "flex-end" }}>{children}</div>
    </div>
  )
}

function Range({ from, to, setFrom, setTo }: { from: string; to: string; setFrom: (v: string) => void; setTo: (v: string) => void }) {
  return (
    <>
      <Field label="From"><input aria-label="From date" type="date" value={from} onChange={e => setFrom(e.target.value)} style={{ ...inputStyle, width: 150 }} /></Field>
      <Field label="To"><input aria-label="To date" type="date" value={to} onChange={e => setTo(e.target.value)} style={{ ...inputStyle, width: 150 }} /></Field>
    </>
  )
}

const RUN_STATUSES = ["DRAFT", "CALCULATED", "APPROVED", "AWAITING_CLIENT", "CLIENT_APPROVED", "FINALISED", "REVERSED"]

export function BureauRunsPage({ go }: { go: Go }) {
  const [from, setFrom] = useState(monthStart(-2))
  const [to, setTo] = useState(monthEnd(0))
  const [status, setStatus] = useState("")
  const key = `${from}|${to}|${status}`
  const [loaded, setLoaded] = useState<{ key: string; rows?: BureauRunRow[]; error?: string } | null>(null)
  useEffect(() => {
    payrollBureauApi.getBureauRuns(from, to, status || undefined)
      .then(rows => setLoaded({ key, rows })).catch(e => setLoaded({ key, error: message(e, "Could not load the runs") }))
  }, [from, to, status, key])
  const current = loaded?.key === key ? loaded : null
  const rows = current?.rows ?? null
  const error = current?.error ?? ""

  return (
    <div>
      <Header title="Payroll runs" sub="Every client's pay runs, by pay date.">
        <Range from={from} to={to} setFrom={setFrom} setTo={setTo} />
        <Field label="Status">
          <select aria-label="Status" value={status} onChange={e => setStatus(e.target.value)} style={{ ...inputStyle, width: 170 }}>
            <option value="">All</option>
            {RUN_STATUSES.map(s => <option key={s} value={s}>{s.replace(/_/g, " ")}</option>)}
          </select>
        </Field>
      </Header>
      {error && <ErrorBox text={error} />}
      {!rows ? (error ? null : <Empty text="Loading…" />) : rows.length === 0 ? <Empty text="No pay runs in this period." /> : (
        <Table headers={["Client", "Run", "Pay date", "Employees", "Gross", "Net", "Status", "Invoice", ""]}>
          {rows.map(r => (
            <tr key={r.id} style={rowStyle}>
              <td style={{ ...cellStyle, fontWeight: 700 }}>{r.clientName}</td>
              <td style={cellStyle}>{r.runNumber}<div style={{ fontSize: 11.5, color: FAINT }}>{fmtD(r.periodStart)} to {fmtD(r.periodEnd)}</div></td>
              <td style={cellStyle}>{fmtD(r.payDate)}</td>
              <td style={cellStyle}>{r.employees}</td>
              <td style={cellStyle}>{r.gross == null ? "—" : fmtR(r.gross)}</td>
              <td style={cellStyle}>{r.net == null ? "—" : fmtR(r.net)}</td>
              <td style={cellStyle}><StatusBadge status={r.status} /></td>
              <td style={cellStyle}>{r.status !== "FINALISED" ? <span style={{ color: FAINT }}>—</span> : r.billed ? <span style={{ color: "var(--hf-success-text-strong)", fontWeight: 600 }}>Invoiced</span> : <span style={{ color: "var(--hf-warning-text)", fontWeight: 600 }}>Not invoiced</span>}</td>
              <td style={cellStyle}><button onClick={() => go("clients", r.clientId, "payruns")} style={btnLink}>Open</button></td>
            </tr>
          ))}
        </Table>
      )}
    </div>
  )
}

export function BureauCompliancePage({ go }: { go: Go }) {
  const [from, setFrom] = useState(monthStart(-1))
  const [to, setTo] = useState(monthEnd(2))
  const key = `${from}|${to}`
  const [loaded, setLoaded] = useState<{ key: string; rows?: BureauDeadlineRow[]; error?: string } | null>(null)
  useEffect(() => {
    payrollBureauApi.getBureauDeadlines(from, to)
      .then(rows => setLoaded({ key, rows })).catch(e => setLoaded({ key, error: message(e, "Could not load the deadlines") }))
  }, [from, to, key])
  const current = loaded?.key === key ? loaded : null
  const rows = current?.rows ?? null
  const error = current?.error ?? ""

  const overdue = rows?.filter(r => r.status !== "FILED" && r.daysLeft < 0).length ?? 0
  const soon = rows?.filter(r => r.status !== "FILED" && r.daysLeft >= 0 && r.daysLeft <= 7).length ?? 0
  const filed = rows?.filter(r => r.status === "FILED").length ?? 0

  return (
    <div>
      <Header title="Compliance" sub="SARS deadlines for every client. Prepare and file from the client's SARS tab.">
        <Range from={from} to={to} setFrom={setFrom} setTo={setTo} />
      </Header>
      {error && <ErrorBox text={error} />}
      {rows && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(3, minmax(0, 1fr))", gap: 12, marginBottom: 14 }}>
          <div style={card}><div style={{ fontSize: 12, color: MUTED }}>Overdue</div><div style={{ fontSize: 24, fontWeight: 800, color: overdue > 0 ? "var(--hf-danger-text)" : INK }}>{overdue}</div></div>
          <div style={card}><div style={{ fontSize: 12, color: MUTED }}>Due in 7 days</div><div style={{ fontSize: 24, fontWeight: 800, color: soon > 0 ? "var(--hf-warning-text)" : INK }}>{soon}</div></div>
          <div style={card}><div style={{ fontSize: 12, color: MUTED }}>Filed</div><div style={{ fontSize: 24, fontWeight: 800 }}>{filed}</div></div>
        </div>
      )}
      {!rows ? (error ? null : <Empty text="Loading…" />) : rows.length === 0 ? <Empty text="No deadlines in this period. Generate them from a client's Deadlines tab." /> : (
        <Table headers={["Due", "Deadline", "Client", "Status", ""]}>
          {rows.map(r => {
            const late = r.status !== "FILED" && r.daysLeft < 0
            return (
              <tr key={r.id} style={rowStyle}>
                <td style={cellStyle}>{fmtD(r.dueDate)}<div style={{ fontSize: 11.5, color: late ? "var(--hf-danger-text)" : FAINT }}>{r.status === "FILED" ? "" : daysLabel(r.daysLeft)}</div></td>
                <td style={cellStyle}><strong>{deadlineLabel(r.type)}</strong><div style={{ fontSize: 11.5, color: FAINT }}>{r.periodMonth ? `${r.periodYear}-${String(r.periodMonth).padStart(2, "0")}` : r.periodYear}</div></td>
                <td style={cellStyle}>{r.clientName}</td>
                <td style={cellStyle}><StatusBadge status={late ? "OVERDUE" : r.status} /></td>
                <td style={cellStyle}><button onClick={() => go("clients", r.clientId, r.type === "EMP201" || r.type.startsWith("EMP501") ? "sars" : "deadlines")} style={btnLink}>Open</button></td>
              </tr>
            )
          })}
        </Table>
      )}
    </div>
  )
}

export function BureauBillingPage({ go }: { go: Go }) {
  const [part, setPart] = useState<"invoices" | "profit">("invoices")
  const [from, setFrom] = useState(monthStart(-2))
  const [to, setTo] = useState(monthEnd(0))
  const key = `${from}|${to}`
  const [loaded, setLoaded] = useState<{ key: string; rows?: BureauFeeNoteRow[]; error?: string } | null>(null)
  useEffect(() => {
    if (part !== "invoices") return
    payrollBureauApi.getBureauFeeNotes(from, to)
      .then(rows => setLoaded({ key, rows })).catch(e => setLoaded({ key, error: message(e, "Could not load the invoices") }))
  }, [from, to, part, key])
  const current = loaded?.key === key ? loaded : null
  const rows = current?.rows ?? null
  const error = current?.error ?? ""

  const live = rows?.filter(r => r.status !== "CANCELLED") ?? []
  const invoiced = live.reduce((s, r) => s + r.total, 0)
  const outstanding = live.reduce((s, r) => s + r.balance, 0)
  const overdueAmount = live.filter(r => r.overdue).reduce((s, r) => s + r.balance, 0)

  const seg = (id: "invoices" | "profit", label: string) => (
    <button onClick={() => setPart(id)} style={{ ...btnSecondary, background: part === id ? "var(--hf-info-soft)" : "var(--hf-surface)" }}>{label}</button>
  )

  return (
    <div>
      <Header title="Billing" sub="What you have invoiced your clients and what each client earns you.">
        {seg("invoices", "Invoices")}{seg("profit", "Profitability")}
      </Header>
      {part === "profit" ? <ProfitabilityPanel /> : (
        <>
          <div style={{ display: "flex", gap: 8, marginBottom: 14, alignItems: "flex-end" }}><Range from={from} to={to} setFrom={setFrom} setTo={setTo} /></div>
          {error && <ErrorBox text={error} />}
          {rows && (
            <div style={{ display: "grid", gridTemplateColumns: "repeat(3, minmax(0, 1fr))", gap: 12, marginBottom: 14 }}>
              <div style={card}><div style={{ fontSize: 12, color: MUTED }}>Invoiced</div><div style={{ fontSize: 22, fontWeight: 800 }}>{fmtR(invoiced)}</div></div>
              <div style={card}><div style={{ fontSize: 12, color: MUTED }}>Still owed</div><div style={{ fontSize: 22, fontWeight: 800 }}>{fmtR(outstanding)}</div></div>
              <div style={card}><div style={{ fontSize: 12, color: MUTED }}>Overdue</div><div style={{ fontSize: 22, fontWeight: 800, color: overdueAmount > 0 ? "var(--hf-danger-text)" : INK }}>{fmtR(overdueAmount)}</div></div>
            </div>
          )}
          {!rows ? (error ? null : <Empty text="Loading…" />) : rows.length === 0 ? <Empty text="No invoices in this period." /> : (
            <Table headers={["Invoice", "Client", "Date", "Due", "Total", "Balance", "Status", ""]}>
              {rows.map(r => (
                <tr key={r.id} style={{ ...rowStyle, opacity: r.status === "CANCELLED" ? 0.55 : 1 }}>
                  <td style={{ ...cellStyle, fontWeight: 700 }}>{r.invoiceNumber}</td>
                  <td style={cellStyle}>{r.clientName}</td>
                  <td style={cellStyle}>{fmtD(r.invoiceDate)}</td>
                  <td style={{ ...cellStyle, color: r.overdue ? "var(--hf-danger-text)" : INK }}>{fmtD(r.dueDate)}</td>
                  <td style={cellStyle}>{fmtR(r.total)}</td>
                  <td style={cellStyle}>{r.status === "CANCELLED" ? "—" : fmtR(r.balance)}</td>
                  <td style={cellStyle}><StatusBadge status={r.overdue ? "OVERDUE" : r.status} /></td>
                  <td style={cellStyle}><button onClick={() => go("clients", r.clientId, "feenotes")} style={{ ...btnLink, color: NAVY_TEXT }}>Open</button></td>
                </tr>
              ))}
            </Table>
          )}
        </>
      )}
    </div>
  )
}
