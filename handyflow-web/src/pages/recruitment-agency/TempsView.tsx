// src/pages/recruitment-agency/TempsView.tsx
//
// Temp staffing: who is out on a temp assignment, their weekly hours, which weeks wait for approval, and what approved hours
// are worth to bill. Capturing hours needs placement rights; approving and invoicing need billing rights. Invoicing takes every
// approved week not yet billed for a client and puts it on one invoice (which then shows with the agency's other invoices).
import { useInvoiceVat } from "../../components/vat/useInvoiceVat"
import { useEffect, useState } from "react"
import { Card } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import type { AgencyClient, Candidate, ClientBillable, PendingTimesheet, TempAssignment, TempAssignmentInput, TempInvoiceRow, Timesheet } from "../../types/recruitmentAgency.types"
import {
  BORDER, FAINT, INK, MUTED, Empty, ErrorBox, Field, Modal, ModalActions, Table, btnPrimary, btnSecondary, cellStyle, fmtD, fmtR, inputStyle, rowStyle,
} from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`
const parse = (s: string) => { const [y, m, d] = s.split("-").map(Number); return new Date(y, m - 1, d) }
const mondayOf = (d: Date) => { const x = new Date(d); x.setDate(x.getDate() - ((x.getDay() + 6) % 7)); return x }
const addDays = (s: string, n: number) => { const d = parse(s); d.setDate(d.getDate() + n); return iso(d) }
/** Saves a downloaded file under the given name. */
const saveBlob = (blob: Blob, name: string) => {
  const u = URL.createObjectURL(blob)
  const a = document.createElement("a")
  a.href = u; a.download = name
  document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(u)
}
const hrs = (n: number) => (Math.round(n * 100) / 100).toString()

const STATUS_TONE: Record<string, { c: string; bg: string; label: string }> = {
  DRAFT: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)", label: "Draft" },
  SUBMITTED: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)", label: "Waiting for approval" },
  APPROVED: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Approved" },
  REJECTED: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", label: "Sent back" },
  ACTIVE: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Active" },
  ENDED: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)", label: "Ended" },
}
function Pill({ status }: { status: string }) {
  const t = STATUS_TONE[status] ?? STATUS_TONE.DRAFT
  return <span style={{ background: t.bg, color: t.c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700, whiteSpace: "nowrap" }}>{t.label}</span>
}

export function TempsView() {
  const [version, setVersion] = useState(0)
  const [showAll, setShowAll] = useState(false)
  const [assignments, setAssignments] = useState<TempAssignment[] | null>(null)
  const [pending, setPending] = useState<PendingTimesheet[]>([])
  const [billable, setBillable] = useState<ClientBillable[]>([])
  const [tempInvoices, setTempInvoices] = useState<TempInvoiceRow[]>([])
  const [error, setError] = useState("")
  const [creating, setCreating] = useState(false)
  const [open, setOpen] = useState<TempAssignment | null>(null)
  const [rejecting, setRejecting] = useState<PendingTimesheet | null>(null)
  const [invoicing, setInvoicing] = useState<ClientBillable | null>(null)
  const [notice, setNotice] = useState("")
  const [busy, setBusy] = useState("")
  const reload = () => setVersion(v => v + 1)

  useEffect(() => {
    Promise.all([recruitmentAgencyApi.getTempAssignments(showAll ? "" : "ACTIVE"), recruitmentAgencyApi.getPendingTimesheets(), recruitmentAgencyApi.getBillable(), recruitmentAgencyApi.getTempInvoices()])
      .then(([a, p, b, i]) => { setAssignments(a); setPending(p); setBillable(b); setTempInvoices(i); setError("") })
      .catch(e => setError(msg(e, "Could not load temp staffing")))
  }, [version, showAll])

  const approve = async (p: PendingTimesheet) => {
    setBusy(p.timesheet.id); setError("")
    try { await recruitmentAgencyApi.approveTimesheet(p.timesheet.assignmentId, p.timesheet.weekStart); reload() }
    catch (e: any) { setError(e?.response?.status === 403 ? "You do not have permission to approve timesheets." : msg(e, "Could not approve")) }
    finally { setBusy("") }
  }

  return (
    <div>
      {error && <ErrorBox text={error} />}
      {notice && <div style={{ background: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)", padding: "8px 12px", borderRadius: 8, fontSize: 12.5, marginBottom: 10 }}>{notice}</div>}

      <Card title="Waiting for approval">
        {pending.length === 0 ? <Empty text="No timesheets are waiting." /> : (
          <Table headers={["Temp", "Client", "Week from", "Hours", "Client says", "Pay", "Bill", ""]}>
            {pending.map(p => (
              <tr key={p.timesheet.id} style={rowStyle}>
                <td style={cellStyle}><b>{p.candidateName}</b><div style={{ color: MUTED, fontSize: 11 }}>{p.roleTitle}</div></td>
                <td style={cellStyle}>{p.clientName}</td>
                <td style={cellStyle}>{fmtD(p.timesheet.weekStart)}</td>
                <td style={cellStyle}>{hrs(p.timesheet.totalHours)}{p.timesheet.overtimeHours > 0 && <span style={{ color: MUTED }}> ({hrs(p.timesheet.overtimeHours)} overtime)</span>}</td>
                <td style={cellStyle}>
                  {p.timesheet.clientResponse === "CONFIRMED" && <span style={{ color: "var(--hf-success-text-strong)", fontWeight: 600 }}>Confirmed</span>}
                  {p.timesheet.clientResponse === "DISPUTED" && <span style={{ color: "var(--hf-danger-text-strong, #b42318)", fontWeight: 600 }}>Disputed</span>}
                  {!p.timesheet.clientResponse && <span style={{ color: FAINT }}>Not answered</span>}
                  {p.timesheet.clientResponse && <div style={{ color: MUTED, fontSize: 11 }}>{p.timesheet.clientResponseName}, {fmtD(p.timesheet.clientResponseAt!.slice(0, 10))}</div>}
                  {p.timesheet.clientComment && <div style={{ color: MUTED, fontSize: 11, maxWidth: 220 }}>"{p.timesheet.clientComment}"</div>}
                </td>
                <td style={cellStyle}>{fmtR(p.timesheet.payAmount)}</td>
                <td style={cellStyle}>{fmtR(p.timesheet.billAmount)}</td>
                <td style={{ ...cellStyle, whiteSpace: "nowrap" }}>
                  <button disabled={busy === p.timesheet.id || p.timesheet.clientResponse === "DISPUTED"} title={p.timesheet.clientResponse === "DISPUTED" ? "The client disputes these hours: send the week back to be corrected" : undefined} onClick={() => approve(p)} style={btnPrimary}>Approve</button>{" "}
                  <button onClick={() => setRejecting(p)} style={btnSecondary}>Send back</button>
                </td>
              </tr>
            ))}
          </Table>
        )}
      </Card>

      <div style={{ height: 12 }} />
      <Card title="Approved and ready to bill">
        {billable.length === 0 ? <Empty text="Nothing approved yet." /> : (
          <>
            <Table headers={["Client", "Weeks", "Hours", "To bill (ex VAT)", "Owed to temps", "Margin", ""]}>
              {billable.map(b => (
                <tr key={b.clientId} style={rowStyle}>
                  <td style={cellStyle}><b>{b.clientName}</b></td>
                  <td style={cellStyle}>{b.weeks}</td>
                  <td style={cellStyle}>{hrs(b.hours)}</td>
                  <td style={cellStyle}>{fmtR(b.billAmount)}</td>
                  <td style={cellStyle}>{fmtR(b.payAmount)}</td>
                  <td style={cellStyle}>{fmtR(b.margin)}</td>
                  <td style={cellStyle}><button onClick={() => setInvoicing(b)} style={btnPrimary}>Invoice</button></td>
                </tr>
              ))}
            </Table>
            <div style={{ fontSize: 11.5, color: FAINT, marginTop: 6 }}>Invoicing puts all of a client's approved weeks on one invoice; the invoice then appears with the rest under Billing. Pay amounts are before PAYE, UIF and other deductions.</div>
          </>
        )}
      </Card>

      <div style={{ height: 12 }} />
      <Card title="Temp invoices">
        {tempInvoices.length === 0 ? <Empty text="No temp invoices yet." /> : (
          <Table headers={["Invoice", "Client", "Date", "Total", "Weeks", "", ""]}>
            {tempInvoices.map(i => (
              <tr key={i.invoiceId} style={rowStyle}>
                <td style={cellStyle}><b>{i.invoiceNumber}</b></td>
                <td style={cellStyle}>{i.clientName}</td>
                <td style={cellStyle}>{fmtD(i.invoiceDate)}</td>
                <td style={cellStyle}>{fmtR(i.total)}</td>
                <td style={cellStyle}>{i.weeks}</td>
                <td style={cellStyle}><Pill status={i.status === "DRAFT" ? "DRAFT" : i.status === "PAID" ? "APPROVED" : "SUBMITTED"} /></td>
                <td style={cellStyle}><button onClick={async () => {
                  try { saveBlob(await recruitmentAgencyApi.downloadTempSchedule(i.invoiceId), `timesheet-schedule-${i.invoiceNumber}.pdf`) }
                  catch (e: any) { setError(msg(e, "Could not make the schedule")) }
                }} style={btnSecondary}>Timesheet schedule (PDF)</button></td>
              </tr>
            ))}
          </Table>
        )}
        <div style={{ fontSize: 11.5, color: FAINT, marginTop: 6 }}>Send the schedule with the invoice: it lists each temp's hours day by day for every week billed.</div>
      </Card>

      <div style={{ height: 12 }} />
      <PayrollExport onError={setError} />

      <div style={{ height: 12 }} />
      <Card title="Temp assignments">
        <div style={{ display: "flex", gap: 10, alignItems: "center", marginBottom: 8, flexWrap: "wrap" }}>
          <button onClick={() => setCreating(true)} style={btnPrimary}>New assignment</button>
          <label style={{ fontSize: 12.5, color: INK, display: "flex", gap: 6, alignItems: "center" }}>
            <input type="checkbox" checked={showAll} onChange={e => setShowAll(e.target.checked)} /> Show ended ones
          </label>
        </div>
        {!assignments ? <Empty text="Loading…" /> : assignments.length === 0 ? <Empty text="No temp assignments yet." /> : (
          <Table headers={["Temp", "Client", "Dates", "Pay / bill per hour", "", ""]}>
            {assignments.map(a => (
              <tr key={a.id} style={rowStyle}>
                <td style={cellStyle}><b>{a.candidateName}</b><div style={{ color: MUTED, fontSize: 11 }}>{a.roleTitle}</div></td>
                <td style={cellStyle}>{a.clientName}</td>
                <td style={cellStyle}>{fmtD(a.startDate)} to {a.endDate ? fmtD(a.endDate) : "open"}</td>
                <td style={cellStyle}>{fmtR(a.payRate)} / {fmtR(a.billRate)}</td>
                <td style={cellStyle}><Pill status={a.status} /></td>
                <td style={cellStyle}><button onClick={() => setOpen(a)} style={btnSecondary}>Hours</button></td>
              </tr>
            ))}
          </Table>
        )}
      </Card>

      {creating && <AssignmentForm onClose={() => setCreating(false)} onSaved={() => { setCreating(false); reload() }} />}
      {open && <AssignmentModal assignment={open} onClose={() => { setOpen(null); reload() }} />}
      {invoicing && <InvoiceModal item={invoicing} onClose={() => setInvoicing(null)} onDone={n => { setInvoicing(null); setNotice(`Invoice ${n} created. It is a draft: send it from Billing.`); reload() }} />}
      {rejecting && <RejectModal item={rejecting} onClose={() => setRejecting(null)} onDone={() => { setRejecting(null); reload() }} />}
    </div>
  )
}

// ── Payroll export ───────────────────────────────────────────────────────────

function PayrollExport({ onError }: { onError: (m: string) => void }) {
  const today = new Date()
  const [from, setFrom] = useState(iso(mondayOf(new Date(today.getFullYear(), today.getMonth() - 1, 1))))
  const [to, setTo] = useState(iso(today))
  const [busy, setBusy] = useState(false)
  const go = async () => {
    setBusy(true); onError("")
    try { saveBlob(await recruitmentAgencyApi.downloadTempPayroll(from, to), `temp-payroll-${from}-to-${to}.csv`) }
    catch (e: any) {
      // a download error body is a blob, so the server's message is not readable here
      onError(e?.response?.status === 403 ? "You do not have permission to export pay." : e?.response?.status === 400 ? "Check the dates: the last date must not be before the first, and the period must be a year or less." : "Could not make the export")
    } finally { setBusy(false) }
  }
  return (
    <Card title="Payroll export">
      <div style={{ display: "flex", gap: 10, alignItems: "flex-end", flexWrap: "wrap" }}>
        <Field label="Weeks starting from"><input type="date" value={from} onChange={e => setFrom(e.target.value)} style={inputStyle} /></Field>
        <Field label="to"><input type="date" value={to} onChange={e => setTo(e.target.value)} style={inputStyle} /></Field>
        <button onClick={go} disabled={busy} style={{ ...btnPrimary, marginBottom: 10 }}>{busy ? "Preparing…" : "Download CSV"}</button>
      </div>
      <div style={{ fontSize: 11.5, color: FAINT }}>One row per temp per approved week: hours (regular, overtime, Sunday, public holiday) and gross pay before PAYE, UIF and other deductions. It is a report, not a payment: the same dates give the same rows, so pay each week once.</div>
    </Card>
  )
}

// ── Reject ───────────────────────────────────────────────────────────────────

function RejectModal({ item, onClose, onDone }: { item: PendingTimesheet; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState("")
  const [error, setError] = useState("")
  const [saving, setSaving] = useState(false)
  const send = async () => {
    if (!reason.trim()) { setError("Say what needs correcting"); return }
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.rejectTimesheet(item.timesheet.assignmentId, item.timesheet.weekStart, reason.trim()); onDone() }
    catch (e: any) { setError(e?.response?.status === 403 ? "You do not have permission to send timesheets back." : msg(e, "Could not send back")); setSaving(false) }
  }
  return (
    <Modal title={`Send back: ${item.candidateName}, week of ${fmtD(item.timesheet.weekStart)}`} onClose={onClose}>
      <Field label="What needs correcting"><textarea value={reason} onChange={e => setReason(e.target.value)} rows={3} maxLength={500} style={{ ...inputStyle, resize: "vertical" }} /></Field>
      {error && <ErrorBox text={error} />}
      <ModalActions><button onClick={onClose} style={btnSecondary}>Cancel</button><button onClick={send} disabled={saving} style={btnPrimary}>{saving ? "Sending…" : "Send back"}</button></ModalActions>
    </Modal>
  )
}

// ── Invoice a client's approved weeks ────────────────────────────────────────

function InvoiceModal({ item, onClose, onDone }: { item: ClientBillable; onClose: () => void; onDone: (invoiceNumber: string) => void }) {
  const [date, setDate] = useState(iso(new Date()))
  const [due, setDue] = useState("")
  const [tick, setTick] = useState(true)
  const vat = useInvoiceVat({ day: date, lines: ["Temp staff"], supplies: ["TEMP_STAFF"] })
  const [error, setError] = useState("")
  const [saving, setSaving] = useState(false)
  const create = async () => {
    setSaving(true); setError("")
    try {
      const inv = await recruitmentAgencyApi.invoiceTempClient(item.clientId, { invoiceDate: date, dueDate: due || null, includeVat: tick, throughWeekStart: null, ...vat.body })
      onDone(inv.invoiceNumber)
    } catch (e: any) { setError(e?.response?.status === 403 ? "You do not have permission to invoice." : msg(e, "Could not create the invoice")); setSaving(false) }
  }
  return (
    <Modal title={`Invoice ${item.clientName}`} onClose={onClose}>
      <div style={{ fontSize: 12.5, color: INK, marginBottom: 8 }}>{item.weeks} approved week{item.weeks === 1 ? "" : "s"}, {hrs(item.hours)} hours, <b>{fmtR(item.billAmount)}</b> before VAT. Every approved week for this client goes on the one invoice.</div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Invoice date"><input type="date" value={date} onChange={e => setDate(e.target.value)} style={inputStyle} /></Field>
        <Field label="Due date (empty: the client's payment terms)"><input type="date" value={due} onChange={e => setDue(e.target.value)} style={inputStyle} /></Field>
      </div>
      {vat.view}
      {!vat.on && <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 12.5, color: INK, marginBottom: 8 }}><input type="checkbox" checked={tick} onChange={e => setTick(e.target.checked)} /> Add VAT</label>}
      <div style={{ fontSize: 11.5, color: FAINT, marginBottom: 8 }}>The invoice is a draft until you send it. It names each temp and their hours. A credit note later does not put weeks back to be invoiced again.</div>
      {error && <ErrorBox text={error} />}
      <ModalActions><button onClick={onClose} style={btnSecondary}>Cancel</button><button onClick={create} disabled={saving || !!vat.problem} style={btnPrimary}>{saving ? "Creating…" : "Create invoice"}</button></ModalActions>
    </Modal>
  )
}

// ── Create or edit an assignment ─────────────────────────────────────────────

function AssignmentForm({ existing, onClose, onSaved }: { existing?: TempAssignment; onClose: () => void; onSaved: () => void }) {
  const [clients, setClients] = useState<AgencyClient[]>([])
  const [found, setFound] = useState<Candidate[]>([])
  const [search, setSearch] = useState("")
  const [f, setF] = useState({
    clientId: existing?.clientId ?? "", candidateId: existing?.candidateId ?? "", roleTitle: existing?.roleTitle ?? "",
    startDate: existing?.startDate ?? iso(new Date()), endDate: existing?.endDate ?? "",
    payRate: existing ? String(existing.payRate) : "", billRate: existing ? String(existing.billRate) : "",
    overtimeAfterHours: existing ? String(existing.overtimeAfterHours) : "45",
    overtimePayMultiplier: existing ? String(existing.overtimePayMultiplier) : "1.5",
    overtimeBillMultiplier: existing ? String(existing.overtimeBillMultiplier) : "1.5",
    sundayPayMultiplier: existing ? String(existing.sundayPayMultiplier) : "1.5", sundayBillMultiplier: existing ? String(existing.sundayBillMultiplier) : "1.5",
    holidayPayMultiplier: existing ? String(existing.holidayPayMultiplier) : "2", holidayBillMultiplier: existing ? String(existing.holidayBillMultiplier) : "2",
    notes: existing?.notes ?? "",
  })
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) => setF(p => ({ ...p, [k]: e.target.value }))

  useEffect(() => { if (!existing) recruitmentAgencyApi.getClients(0, 200).then(r => setClients(r.content)).catch(() => {}) }, [existing])
  useEffect(() => {
    if (existing || search.trim().length < 2) { setFound([]); return }
    const t = setTimeout(() => recruitmentAgencyApi.searchCandidates(search.trim()).then(r => setFound(r.content.filter(c => c.status !== "ERASED" && c.status !== "DO_NOT_CONTACT"))).catch(() => {}), 300)
    return () => clearTimeout(t)
  }, [search, existing])

  const submit = async () => {
    if (!existing && (!f.clientId || !f.candidateId)) { setError("Choose a client and a candidate"); return }
    if (!f.roleTitle.trim()) { setError("Role title is required"); return }
    if (!f.payRate || !f.billRate) { setError("Enter the pay rate and the bill rate per hour"); return }
    setSaving(true); setError("")
    const body: TempAssignmentInput = {
      clientId: f.clientId, candidateId: f.candidateId, roleTitle: f.roleTitle.trim(), startDate: f.startDate, endDate: f.endDate || null,
      payRate: Number(f.payRate), billRate: Number(f.billRate), overtimeAfterHours: Number(f.overtimeAfterHours),
      overtimePayMultiplier: Number(f.overtimePayMultiplier), overtimeBillMultiplier: Number(f.overtimeBillMultiplier),
      sundayPayMultiplier: Number(f.sundayPayMultiplier), sundayBillMultiplier: Number(f.sundayBillMultiplier),
      holidayPayMultiplier: Number(f.holidayPayMultiplier), holidayBillMultiplier: Number(f.holidayBillMultiplier), notes: f.notes.trim() || null,
    }
    try { existing ? await recruitmentAgencyApi.updateTempAssignment(existing.id, body) : await recruitmentAgencyApi.createTempAssignment(body); onSaved() }
    catch (e: any) { setError(e?.response?.status === 403 ? "You do not have permission to change temp assignments." : msg(e, "Could not save")); setSaving(false) }
  }

  return (
    <Modal title={existing ? "Change assignment" : "New temp assignment"} onClose={onClose}>
      {!existing && (
        <>
          <Field label="Client">
            <select value={f.clientId} onChange={set("clientId")} style={inputStyle}><option value="">Choose…</option>{clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select>
          </Field>
          <Field label="Temp (search the candidates by name)">
            <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Type at least two letters" style={inputStyle} />
          </Field>
          {found.length > 0 && (
            <select size={Math.min(5, found.length)} value={f.candidateId} onChange={set("candidateId")} style={{ ...inputStyle, marginBottom: 10 }}>
              {found.map(c => <option key={c.id} value={c.id}>{c.fullName}{c.currentTitle ? ` (${c.currentTitle})` : ""}</option>)}
            </select>
          )}
          {f.candidateId && <div style={{ fontSize: 12, color: MUTED, marginBottom: 8 }}>Chosen: {found.find(c => c.id === f.candidateId)?.fullName ?? "selected candidate"}</div>}
        </>
      )}
      {existing && <div style={{ fontSize: 12.5, color: INK, marginBottom: 8 }}><b>{existing.candidateName}</b> at {existing.clientName}</div>}
      <Field label="Role"><input value={f.roleTitle} onChange={set("roleTitle")} maxLength={150} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Starts"><input type="date" value={f.startDate} onChange={set("startDate")} style={inputStyle} /></Field>
        <Field label="Ends (leave empty if open)"><input type="date" value={f.endDate} onChange={set("endDate")} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Pay the temp (rand per hour)"><input type="number" min={0} step="0.01" value={f.payRate} onChange={set("payRate")} style={inputStyle} /></Field>
        <Field label="Bill the client (rand per hour)"><input type="number" min={0} step="0.01" value={f.billRate} onChange={set("billRate")} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Overtime after (hours a week)"><input type="number" min={1} max={168} step="0.25" value={f.overtimeAfterHours} onChange={set("overtimeAfterHours")} style={inputStyle} /></Field>
        <Field label="Overtime pay x"><input type="number" min={1} max={3} step="0.05" value={f.overtimePayMultiplier} onChange={set("overtimePayMultiplier")} style={inputStyle} /></Field>
        <Field label="Overtime bill x"><input type="number" min={1} max={3} step="0.05" value={f.overtimeBillMultiplier} onChange={set("overtimeBillMultiplier")} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Sunday pay x"><input type="number" min={1} max={3} step="0.05" value={f.sundayPayMultiplier} onChange={set("sundayPayMultiplier")} style={inputStyle} /></Field>
        <Field label="Sunday bill x"><input type="number" min={1} max={3} step="0.05" value={f.sundayBillMultiplier} onChange={set("sundayBillMultiplier")} style={inputStyle} /></Field>
        <Field label="Public holiday pay x"><input type="number" min={1} max={3} step="0.05" value={f.holidayPayMultiplier} onChange={set("holidayPayMultiplier")} style={inputStyle} /></Field>
        <Field label="Public holiday bill x"><input type="number" min={1} max={3} step="0.05" value={f.holidayBillMultiplier} onChange={set("holidayBillMultiplier")} style={inputStyle} /></Field>
      </div>
      <Field label="Notes"><textarea value={f.notes} onChange={set("notes")} rows={2} maxLength={1000} style={{ ...inputStyle, resize: "vertical" }} /></Field>
      <div style={{ fontSize: 11.5, color: FAINT, marginBottom: 8 }}>
        Rate changes apply to weeks approved from now on; approved weeks keep the amounts they were approved at. Hours worked on a Sunday or a public holiday are paid and
        billed at their own multiplier (1 means no premium; the Basic Conditions of Employment Act sets 1.5 for Sundays worked and 2 for public holidays, with exceptions,
        so agree them with the client and check your own contracts) and are not counted towards the weekly overtime. Check the pay rate is not below the national minimum wage.
      </div>
      {error && <ErrorBox text={error} />}
      <ModalActions><button onClick={onClose} style={btnSecondary}>Cancel</button><button onClick={submit} disabled={saving} style={btnPrimary}>{saving ? "Saving…" : "Save"}</button></ModalActions>
    </Modal>
  )
}

// ── One assignment: its weeks ────────────────────────────────────────────────

function AssignmentModal({ assignment, onClose }: { assignment: TempAssignment; onClose: () => void }) {
  const [a, setA] = useState(assignment)
  const [sheets, setSheets] = useState<Timesheet[]>([])
  const [week, setWeek] = useState(iso(mondayOf(new Date())))
  const [hours, setHours] = useState<string[]>(Array(7).fill(""))
  const [notes, setNotes] = useState("")
  const [marked, setMarked] = useState<boolean[]>(Array(7).fill(false))
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [editing, setEditing] = useState(false)
  const [ending, setEnding] = useState(false)
  const [endDate, setEndDate] = useState(iso(new Date()))

  const current = sheets.find(s => s.weekStart === week) ?? null
  const locked = current ? current.status === "SUBMITTED" || current.status === "APPROVED" : false
  const loadSheets = () => recruitmentAgencyApi.getTimesheets(a.id).then(setSheets).catch(e => setError(msg(e, "Could not load the timesheets")))
  useEffect(() => { loadSheets() }, [a.id])
  useEffect(() => {
    setHours((current?.hours ?? Array(7).fill(0)).map(h => (h ? String(h) : "")))
    setNotes(current?.notes ?? "")
    setMarked(current?.extraHolidays ?? Array(7).fill(false))
  }, [week, sheets])

  const numbers = hours.map(h => Number(h) || 0)
  const run = async (fn: () => Promise<unknown>, fallback: string) => {
    setBusy(true); setError("")
    try { await fn(); await loadSheets() }
    catch (e: any) { setError(e?.response?.status === 403 ? "You do not have permission to do that." : msg(e, fallback)) }
    finally { setBusy(false) }
  }
  const save = () => run(() => recruitmentAgencyApi.saveTimesheet(a.id, week, numbers, notes.trim() || null, marked), "Could not save the hours")
  const submit = () => run(async () => {
    await recruitmentAgencyApi.saveTimesheet(a.id, week, numbers, notes.trim() || null, marked)
    await recruitmentAgencyApi.submitTimesheet(a.id, week)
  }, "Could not submit")

  return (
    <Modal title={`${a.candidateName}: ${a.roleTitle} at ${a.clientName}`} onClose={onClose}>
      <div style={{ fontSize: 12.5, color: MUTED, marginBottom: 8 }}>
        {fmtD(a.startDate)} to {a.endDate ? fmtD(a.endDate) : "open"} · pay {fmtR(a.payRate)} / bill {fmtR(a.billRate)} an hour · overtime after {a.overtimeAfterHours} hours a week <Pill status={a.status} />
        {a.status === "ACTIVE" && (
          <div style={{ marginTop: 6, display: "flex", gap: 8 }}>
            <button onClick={() => setEditing(true)} style={btnSecondary}>Change terms</button>
            <button onClick={() => setEnding(true)} style={btnSecondary}>End assignment</button>
          </div>
        )}
      </div>

      <div style={{ display: "flex", gap: 8, alignItems: "center", margin: "10px 0" }}>
        <button onClick={() => setWeek(addDays(week, -7))} style={btnSecondary}>←</button>
        <b style={{ fontSize: 13, color: INK }}>Week of {fmtD(week)}</b>
        <button onClick={() => setWeek(addDays(week, 7))} disabled={addDays(week, 7) > iso(new Date())} style={btnSecondary}>→</button>
        {current && <Pill status={current.status} />}
      </div>

      {current?.status === "REJECTED" && current.rejectReason && <div style={{ fontSize: 12.5, color: "var(--hf-danger-text)", marginBottom: 8 }}>Sent back by {current.decidedByName}: {current.rejectReason}</div>}

      <div style={{ display: "grid", gridTemplateColumns: "repeat(7, 1fr)", gap: 6 }}>
        {DAYS.map((d, i) => {
          const day = addDays(week, i)
          const outside = day < a.startDate || (a.endDate != null && day > a.endDate)
          const kind = current?.dayKinds?.[i]
          return (
            <label key={d} style={{ fontSize: 11, color: MUTED, textAlign: "center" }}>
              {d}<div style={{ fontSize: 10, color: kind === "HOLIDAY" ? "var(--hf-danger-text)" : FAINT }}>{parse(day).getDate()}{kind === "HOLIDAY" ? " PH" : kind === "SUNDAY" ? " Sun" : ""}</div>
              <input type="number" min={0} max={24} step="0.25" value={hours[i]} disabled={locked || outside}
                onChange={e => setHours(h => h.map((x, j) => (j === i ? e.target.value : x)))} style={{ ...inputStyle, textAlign: "center", padding: "6px 2px" }} />
              <span style={{ display: "block", fontSize: 9.5, color: FAINT, marginTop: 2 }}>
                <input type="checkbox" checked={marked[i]} disabled={locked || outside} onChange={e => setMarked(m => m.map((x, j) => (j === i ? e.target.checked : x)))} /> holiday
              </span>
            </label>
          )
        })}
      </div>
      <div style={{ fontSize: 11, color: FAINT, marginTop: 4 }}>Public holidays are marked automatically; tick "holiday" only for a one-off day the President declared. Premium days show after you save.</div>
      <Field label="Notes (who signed the hours…)"><input value={notes} disabled={locked} onChange={e => setNotes(e.target.value)} maxLength={500} style={inputStyle} /></Field>

      <div style={{ fontSize: 12.5, color: INK, margin: "6px 0" }}>
        {current ? (
          <>
            <b>{hrs(current.totalHours)} hours</b>
            {current.overtimeHours > 0 && <> ({hrs(current.overtimeHours)} overtime)</>}
            {current.sundayHours > 0 && <> ({hrs(current.sundayHours)} Sunday)</>}
            {current.holidayHours > 0 && <> ({hrs(current.holidayHours)} public holiday)</>}
            {" · "}pay {fmtR(current.payAmount)} · bill {fmtR(current.billAmount)}
            {current.amountsFinal ? <span style={{ color: FAINT }}> (final, approved by {current.decidedByName})</span> : <span style={{ color: FAINT }}> (as last saved)</span>}
          </>
        ) : <span style={{ color: FAINT }}>Save the hours to see what the week is worth.</span>}
      </div>

      {error && <ErrorBox text={error} />}
      {!locked && (
        <ModalActions>
          <button onClick={save} disabled={busy} style={btnSecondary}>Save draft</button>
          <button onClick={submit} disabled={busy || numbers.every(n => n === 0)} style={btnPrimary}>Submit for approval</button>
        </ModalActions>
      )}
      {locked && <div style={{ fontSize: 12, color: FAINT, marginTop: 6 }}>{current?.status === "APPROVED" ? (current.invoiceId ? "This week is approved and has been invoiced." : "Approved weeks are locked.") : "Waiting for approval; it cannot be changed until it is approved or sent back."}
      {current?.status === "SUBMITTED" && current.clientResponse && <div style={{ fontSize: 12, color: current.clientResponse === "DISPUTED" ? "var(--hf-danger-text-strong, #b42318)" : MUTED, marginTop: 4 }}>Client {current.clientResponse === "CONFIRMED" ? "confirmed" : "disputed"} these hours{current.clientComment ? `: "${current.clientComment}"` : ""}.</div>}</div>}

      {sheets.length > 0 && (
        <div style={{ marginTop: 12, borderTop: `1px solid ${BORDER}`, paddingTop: 8 }}>
          <div style={{ fontSize: 11.5, fontWeight: 700, color: MUTED, marginBottom: 4 }}>Weeks on record</div>
          {sheets.map(s => (
            <div key={s.id} onClick={() => setWeek(s.weekStart)} style={{ display: "flex", justifyContent: "space-between", fontSize: 12.5, padding: "3px 0", cursor: "pointer", color: INK }}>
              <span>{fmtD(s.weekStart)}</span><span>{hrs(s.totalHours)} h · {fmtR(s.billAmount)}</span><Pill status={s.status} />
            </div>
          ))}
        </div>
      )}

      {editing && <AssignmentForm existing={a} onClose={() => setEditing(false)} onSaved={() => { setEditing(false); recruitmentAgencyApi.getTempAssignments("").then(l => { const n = l.find(x => x.id === a.id); if (n) setA(n) }) }} />}
      {ending && (
        <Modal title="End assignment" onClose={() => setEnding(false)}>
          <Field label="Last day"><input type="date" value={endDate} onChange={e => setEndDate(e.target.value)} style={inputStyle} /></Field>
          <ModalActions>
            <button onClick={() => setEnding(false)} style={btnSecondary}>Cancel</button>
            <button style={btnPrimary} onClick={async () => {
              try { setA(await recruitmentAgencyApi.endTempAssignment(a.id, endDate)); setEnding(false) } catch (e: any) { setError(msg(e, "Could not end the assignment")); setEnding(false) }
            }}>End assignment</button>
          </ModalActions>
        </Modal>
      )}
    </Modal>
  )
}
