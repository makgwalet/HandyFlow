// src/pages/recruitment-agency/AgencyViews.tsx
//
// The views that look across the whole agency rather than at one client: the dashboard, the daily pipeline, every
// role, every invoice, and the reports. They are read from /dashboard, /pipeline, /roles, /invoices and /reports;
// the work itself (moving a candidate on, recording a payment, issuing a credit note) is done with the same
// screens used inside a client, so nothing here is a second way of doing the same thing.
import { useEffect, useMemo, useState } from "react"
import { Card, Tile, TileRow } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import type { Interview, AgencyDashboard, AttentionItem, ErasureRequestRow, InvoiceRow, PipelineCard, ReportInfo, ReportTable, RoleRow } from "../../types/recruitmentAgency.types"
import {
  BORDER, CANVAS, FAINT, INK, MUTED, NAVY, NAVY_TEXT, StatusBadge, Table, Empty, ErrorBox,
  btnPrimary, btnSecondary, cellStyle, fmtD, fmtR, inputStyle, rowStyle, CreditNoteModal, RecordPaymentModal, RefundModal, Modal, Field,
} from "./RecruitmentAgencyPage"

const money0 = (n: number) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { maximumFractionDigits: 0 })}`
const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

function Loading({ text = "Loading…" }: { text?: string }) { return <div style={{ padding: 24, color: FAINT, fontSize: 13 }}>{text}</div> }

function Chip({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button onClick={onClick} style={{
      padding: "5px 12px", borderRadius: 20, fontSize: 12.5, cursor: "pointer", fontWeight: active ? 700 : 500,
      border: `1px solid ${active ? NAVY : BORDER}`, background: active ? "var(--hf-info-soft)" : "var(--hf-surface)", color: active ? NAVY_TEXT : MUTED,
    }}>{children}</button>
  )
}

// ── Dashboard ────────────────────────────────────────────────────────────────

const SEVERITY: Record<string, { bar: string; label: string }> = {
  HIGH: { bar: "var(--hf-danger)", label: "Act now" },
  MEDIUM: { bar: "var(--hf-warning)", label: "Soon" },
  LOW: { bar: "var(--hf-info)", label: "Keep an eye on" },
}

function Jump({ onClick, children }: { onClick: () => void; children: React.ReactNode }) {
  return <div onClick={onClick} role="link" tabIndex={0} onKeyDown={e => { if (e.key === "Enter") onClick() }} style={{ flex: "1 1 150px", cursor: "pointer", display: "flex" }}>{children}</div>
}

export function AgencyDashboardView({ goTo, openClient }: { goTo: (section: string) => void; openClient: (clientId: string) => void }) {
  const [d, setD] = useState<AgencyDashboard | null>(null)
  const [error, setError] = useState("")
  const [interviews, setInterviews] = useState<Interview[]>([])
  useEffect(() => { recruitmentAgencyApi.getDashboard().then(setD).catch(e => setError(msg(e, "Could not load the dashboard"))) }, [])
  // The week's interviews are a convenience: if they cannot be loaded the rest of the dashboard still shows.
  useEffect(() => { recruitmentAgencyApi.getUpcomingInterviews(7).then(setInterviews).catch(() => setInterviews([])) }, [])

  if (error) return <ErrorBox text={error} />
  if (!d) return <Loading />

  const open = (a: AttentionItem) => (a.section === "clients" && a.refId ? openClient(a.refId) : goTo(a.section))
  const empty = d.openRoles === 0 && d.activeApplications === 0 && d.atClient === 0 && d.outstanding === 0

  return (
    <div>
      <h3 style={{ margin: "0 0 8px", fontSize: 14, fontWeight: 800, color: INK }}>Needs your attention</h3>
      {d.attention.length === 0 ? (
        <div style={{ padding: "14px 16px", border: `1px solid ${BORDER}`, borderRadius: 8, background: CANVAS, color: MUTED, fontSize: 13, marginBottom: 20 }}>
          {empty ? "Nothing is open right now. Open a role from a client to get started." : "Nothing is waiting on you. Invoices are on time, guarantees are safe and no agreements are about to lapse."}
        </div>
      ) : (
        <div style={{ border: `1px solid ${BORDER}`, borderRadius: 8, overflow: "hidden", marginBottom: 20 }}>
          {d.attention.map((a, i) => (
            <button key={`${a.kind}-${a.refId ?? i}`} onClick={() => open(a)} style={{
              display: "flex", width: "100%", textAlign: "left", gap: 12, alignItems: "stretch", padding: 0, background: "var(--hf-surface)",
              border: "none", borderTop: i ? `1px solid ${BORDER}` : "none", cursor: "pointer",
            }}>
              <span style={{ width: 4, background: (SEVERITY[a.severity] ?? SEVERITY.LOW).bar, flexShrink: 0 }} aria-hidden />
              <span style={{ padding: "10px 0", flex: 1 }}>
                <span style={{ display: "block", fontSize: 13, fontWeight: 700, color: INK }}>{a.title}</span>
                <span style={{ display: "block", fontSize: 12, color: MUTED, marginTop: 2 }}>{a.detail}</span>
              </span>
              <span style={{ padding: "10px 14px", fontSize: 11.5, color: MUTED, alignSelf: "center", whiteSpace: "nowrap" }}>{(SEVERITY[a.severity] ?? SEVERITY.LOW).label}</span>
            </button>
          ))}
        </div>
      )}

      {interviews.length > 0 && (
        <>
          <h3 style={{ margin: "0 0 8px", fontSize: 14, fontWeight: 800, color: INK }}>Interviews in the next 7 days <span style={{ fontWeight: 500, color: FAINT }}>({interviews.length})</span></h3>
          <div style={{ border: `1px solid ${BORDER}`, borderRadius: 8, overflow: "hidden", marginBottom: 20 }}>
            {interviews.map((i, n) => (
              <div key={i.id} style={{ display: "flex", gap: 12, padding: "9px 14px", background: "var(--hf-surface)", borderTop: n ? `1px solid ${BORDER}` : "none", fontSize: 12.5 }}>
                <span style={{ minWidth: 130, color: MUTED }}>{new Date(i.scheduledAt).toLocaleString("en-ZA", { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}</span>
                <span style={{ fontWeight: 700, color: INK }}>{i.candidateName}</span>
                <span style={{ color: MUTED }}>{i.roleTitle}</span>
              </div>
            ))}
          </div>
        </>
      )}

      <h3 style={{ margin: "0 0 8px", fontSize: 14, fontWeight: 800, color: INK }}>Work in progress</h3>
      <TileRow>
        <Jump onClick={() => goTo("roles")}><Tile label="Open roles" value={d.openRoles} sub={d.quietRoles ? `${d.quietRoles} quiet for 2+ weeks` : "All active"} tone={d.quietRoles ? "warning" : undefined} /></Jump>
        <Jump onClick={() => goTo("pipeline")}><Tile label="Waiting to be screened" value={d.applicationsToScreen} sub={`${d.activeApplications} applications in play`} tone={d.applicationsToScreen ? "warning" : undefined} /></Jump>
        <Jump onClick={() => goTo("pipeline")}><Tile label="With clients" value={d.atClient} sub="Submitted, interviewing or offered" /></Jump>
        <Jump onClick={() => goTo("reports")}><Tile label="In guarantee" value={d.inGuarantee} sub={d.guaranteesEndingSoon ? `${d.guaranteesEndingSoon} end within 2 weeks` : "None ending soon"} /></Jump>
      </TileRow>

      <h3 style={{ margin: "4px 0 8px", fontSize: 14, fontWeight: 800, color: INK }}>Money</h3>
      <TileRow>
        <Jump onClick={() => goTo("reports")}><Tile label="Fees this month" value={money0(d.feesThisMonth)} sub={`${d.placementsThisMonth} placement${d.placementsThisMonth === 1 ? "" : "s"}`} /></Jump>
        <Jump onClick={() => goTo("billing")}><Tile label="Owed to you" value={money0(d.outstanding)} sub="On sent invoices" /></Jump>
        <Jump onClick={() => goTo("billing")}><Tile label="Overdue" value={money0(d.overdue)} tone={d.overdue > 0 ? "danger" : undefined} sub={d.overdue > 0 ? "Past the due date" : "Nothing late"} /></Jump>
        <Jump onClick={() => goTo("billing")}><Tile label="Credit notes needed" value={d.invoicesNeedingCredit} tone={d.invoicesNeedingCredit ? "danger" : undefined} sub="After failed guarantees" /></Jump>
      </TileRow>

      <h3 style={{ margin: "4px 0 8px", fontSize: 14, fontWeight: 800, color: INK }}>Compliance</h3>
      <TileRow>
        <Jump onClick={() => goTo("candidates")}><Tile label="Candidate agreements ending" value={d.consentsExpiring} sub="Within 30 days" tone={d.consentsExpiring ? "warning" : undefined} /></Jump>
        <Jump onClick={() => goTo("clients")}><Tile label="Client agreements ending" value={d.agreementsExpiring} sub="Within 30 days" tone={d.agreementsExpiring ? "warning" : undefined} /></Jump>
        <Jump onClick={() => goTo("candidates")}><Tile label="Erasure requests" value={d.erasureRequests} sub="Candidates waiting for an answer" tone={d.erasureRequests ? "danger" : undefined} /></Jump>
        <Jump onClick={() => goTo("roles")}><Tile label="Replacements owed" value={d.replacementsOwed} sub="After failed guarantees" tone={d.replacementsOwed ? "danger" : undefined} /></Jump>
      </TileRow>
    </div>
  )
}

// ── Pipeline ─────────────────────────────────────────────────────────────────

const COLUMNS: { stage: string; kind: PipelineCard["kind"]; title: string; hint: string }[] = [
  { stage: "APPLIED", kind: "APPLICATION", title: "To screen", hint: "New applications" },
  { stage: "SCREENING", kind: "APPLICATION", title: "Screening", hint: "Being looked at" },
  { stage: "SHORTLISTED", kind: "APPLICATION", title: "Shortlisted", hint: "Ready to submit" },
  { stage: "SUBMITTED", kind: "PLACEMENT", title: "Submitted", hint: "Waiting on the client" },
  { stage: "CLIENT_REVIEW", kind: "PLACEMENT", title: "Client review", hint: "Client is reading" },
  { stage: "CLIENT_INTERVIEW", kind: "PLACEMENT", title: "Interview", hint: "Client interviewing" },
  { stage: "OFFERED", kind: "PLACEMENT", title: "Offered", hint: "Offer made" },
]

export function AgencyPipelineView({ openRole }: { openRole: (requisitionId: string) => void }) {
  const [cards, setCards] = useState<PipelineCard[] | null>(null)
  const [client, setClient] = useState("ALL")
  const [error, setError] = useState("")
  useEffect(() => { recruitmentAgencyApi.getPipeline().then(setCards).catch(e => setError(msg(e, "Could not load the pipeline"))) }, [])

  const clients = useMemo(() => Array.from(new Set((cards ?? []).map(c => c.clientName))).sort(), [cards])
  if (error) return <ErrorBox text={error} />
  if (!cards) return <Loading />
  const shown = cards.filter(c => client === "ALL" || c.clientName === client)

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, marginBottom: 12, flexWrap: "wrap" }}>
        <p style={{ margin: 0, fontSize: 12.5, color: MUTED }}>Every candidate in play across your open roles. Oldest first in each column. Open a card to move the candidate on.</p>
        <select value={client} onChange={e => setClient(e.target.value)} style={{ ...inputStyle, width: 220 }} aria-label="Filter by client">
          <option value="ALL">All clients</option>
          {clients.map(c => <option key={c} value={c}>{c}</option>)}
        </select>
      </div>
      {shown.length === 0 ? <Empty text="No candidates in play. Add candidates to an open role, or wait for applications to arrive." /> : (
        <div style={{ display: "grid", gridAutoFlow: "column", gridAutoColumns: "minmax(210px, 1fr)", gap: 10, overflowX: "auto", paddingBottom: 8 }}>
          {COLUMNS.map(col => {
            const items = shown.filter(c => c.kind === col.kind && c.stage === col.stage)
            return (
              <div key={col.stage} style={{ background: CANVAS, border: `1px solid ${BORDER}`, borderRadius: 8, padding: 10, minHeight: 200 }}>
                <div style={{ marginBottom: 8 }}>
                  <div style={{ display: "flex", justifyContent: "space-between", fontSize: 12.5, fontWeight: 800, color: INK }}><span>{col.title}</span><span style={{ color: MUTED }}>{items.length}</span></div>
                  <div style={{ fontSize: 11, color: FAINT }}>{col.hint}</div>
                </div>
                <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                  {items.map(c => (
                    <button key={c.id} onClick={() => openRole(c.requisitionId)} style={{
                      textAlign: "left", background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: "8px 10px", cursor: "pointer",
                    }}>
                      <div style={{ fontSize: 12.5, fontWeight: 700, color: INK }}>{c.candidateName}</div>
                      <div style={{ fontSize: 11.5, color: MUTED, marginTop: 1 }}>{c.roleTitle}</div>
                      <div style={{ fontSize: 11, color: FAINT }}>{c.clientName}</div>
                      <div style={{ display: "flex", gap: 8, marginTop: 6, fontSize: 11, color: c.daysInStage >= 7 ? "var(--hf-warning-text)" : MUTED, fontWeight: c.daysInStage >= 7 ? 700 : 400 }}>
                        <span>{c.daysInStage === 0 ? "Today" : `${c.daysInStage} day${c.daysInStage === 1 ? "" : "s"} here`}</span>
                        {c.score != null && <span>Score {c.score}</span>}
                      </div>
                      {c.warning && <div style={{ marginTop: 5, fontSize: 11, color: "var(--hf-danger-text)", fontWeight: 600 }}>{c.warning}</div>}
                    </button>
                  ))}
                </div>
              </div>
            )
          })}
        </div>
      )}
    </div>
  )
}

// ── Roles across every client ────────────────────────────────────────────────

export function AgencyRolesView({ openRole }: { openRole: (requisitionId: string) => void }) {
  const [rows, setRows] = useState<RoleRow[] | null>(null)
  const [status, setStatus] = useState("OPEN")
  const [q, setQ] = useState("")
  const [error, setError] = useState("")
  useEffect(() => { setRows(null); recruitmentAgencyApi.getAllRoles(status).then(setRows).catch(e => setError(msg(e, "Could not load roles"))) }, [status])

  const shown = (rows ?? []).filter(r => !q || `${r.title} ${r.clientName} ${r.number}`.toLowerCase().includes(q.toLowerCase()))
  return (
    <div>
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", marginBottom: 12 }}>
        {[["OPEN", "Open"], ["ON_HOLD", "On hold"], ["FILLED", "Filled"], ["CANCELLED", "Cancelled"], ["ALL", "All"]].map(([id, label]) => (
          <Chip key={id} active={status === id} onClick={() => setStatus(id)}>{label}</Chip>
        ))}
        <input placeholder="Search by role, client or number…" value={q} onChange={e => setQ(e.target.value)} style={{ ...inputStyle, width: 280, marginLeft: "auto" }} />
      </div>
      <p style={{ margin: "0 0 10px", fontSize: 12, color: MUTED }}>New roles are added from a client, on the Clients section.</p>
      {error ? <ErrorBox text={error} /> : !rows ? <Loading /> : shown.length === 0 ? <Empty text="No roles match." /> : (
        <Table headers={["Role", "Client", "Status", "Applications", "With client", "Placed", "Open for", "On job board"]}>
          {shown.map(r => (
            <tr key={r.id} style={{ ...rowStyle, cursor: "pointer" }} onClick={() => openRole(r.id)}>
              <td style={cellStyle}><div style={{ fontWeight: 700 }}>{r.title}</div><div style={{ fontSize: 11, color: FAINT }}>{r.number}{r.location ? ` · ${r.location}` : ""}</div></td>
              <td style={cellStyle}>{r.clientName}</td>
              <td style={cellStyle}><StatusBadge status={r.status} /></td>
              <td style={cellStyle}>{r.applications}</td>
              <td style={cellStyle}>{r.atClient}</td>
              <td style={cellStyle}>{r.placed}</td>
              <td style={{ ...cellStyle, color: r.status === "OPEN" && r.daysOpen >= 30 ? "var(--hf-warning-text)" : INK }}>{r.daysOpen} days</td>
              <td style={cellStyle}>{r.shownToCandidates ? "Yes" : "No"}</td>
            </tr>
          ))}
        </Table>
      )}
    </div>
  )
}

// ── Billing across every client ──────────────────────────────────────────────

const FILTERS: [string, string][] = [["outstanding", "Owed to you"], ["overdue", "Overdue"], ["credit-needed", "Credit note needed"], ["draft", "Drafts"], ["paid", "Paid"], ["all", "All"]]

export function AgencyBillingView({ openClient }: { openClient: (clientId: string) => void }) {
  const [filter, setFilter] = useState("outstanding")
  const [rows, setRows] = useState<InvoiceRow[] | null>(null)
  const [error, setError] = useState("")
  const [paying, setPaying] = useState<InvoiceRow | null>(null)
  const [crediting, setCrediting] = useState<InvoiceRow | null>(null)
  const [refunding, setRefunding] = useState<InvoiceRow | null>(null)
  const [actionError, setActionError] = useState("")

  const load = () => { setRows(null); recruitmentAgencyApi.getAllInvoices(filter).then(setRows).catch(e => setError(msg(e, "Could not load invoices"))) }
  useEffect(load, [filter])

  const total = (rows ?? []).reduce((n, r) => n + (r.balance ?? 0), 0)
  const send = async (id: string) => { setActionError(""); try { await recruitmentAgencyApi.sendInvoice(id); load() } catch (e) { setActionError(msg(e, "Could not send the invoice")) } }

  return (
    <div>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12 }}>
        {FILTERS.map(([id, label]) => <Chip key={id} active={filter === id} onClick={() => setFilter(id)}>{label}</Chip>)}
      </div>
      <p style={{ margin: "0 0 10px", fontSize: 12, color: MUTED }}>Invoices are created from a placement once it is placed (Clients, then the role). Everything you do to an invoice is done here.</p>
      {actionError && <ErrorBox text={actionError} />}
      {error ? <ErrorBox text={error} /> : !rows ? <Loading /> : rows.length === 0 ? <Empty text="No invoices in this view." /> : (
        <>
          <div style={{ fontSize: 12.5, color: MUTED, marginBottom: 8 }}>{rows.length} invoice{rows.length === 1 ? "" : "s"}, {fmtR(total)} still owing</div>
          <Table headers={["Invoice", "Client", "Due", "Total", "Balance", "Status", ""]}>
            {rows.map(inv => (
              <tr key={inv.id} style={rowStyle}>
                <td style={cellStyle}><div style={{ fontWeight: 700 }}>{inv.invoiceNumber}</div><div style={{ fontSize: 11, color: FAINT }}>{inv.description}</div></td>
                <td style={cellStyle}><button onClick={() => openClient(inv.clientId)} style={{ background: "none", border: "none", padding: 0, color: NAVY_TEXT, cursor: "pointer", fontSize: 12.5 }}>{inv.clientName}</button></td>
                <td style={{ ...cellStyle, color: inv.overdue ? "var(--hf-danger-text)" : INK, fontWeight: inv.overdue ? 700 : 400 }}>
                  {fmtD(inv.dueDate)}{inv.overdue && <div style={{ fontSize: 11 }}>{inv.daysLate} days late</div>}
                </td>
                <td style={cellStyle}>{fmtR(inv.total)}</td>
                <td style={cellStyle}>
                  {fmtR(inv.balance)}
                  {!!inv.creditedAmount && <div style={{ fontSize: 11, color: MUTED }}>Credited {fmtR(inv.creditedAmount)}</div>}
                  {!!inv.refundDue && <div style={{ fontSize: 11, fontWeight: 700 }}>Refund due to client {fmtR(inv.refundDue)}</div>}
                </td>
                <td style={cellStyle}>
                  <StatusBadge status={inv.status} />
                  {inv.creditNoteRequired && <div style={{ fontSize: 11, fontWeight: 700, marginTop: 3 }}>Credit note needed{inv.creditNoteReason ? `: ${inv.creditNoteReason}` : ""}</div>}
                </td>
                <td style={cellStyle}>
                  <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                    {inv.status === "DRAFT" && <button onClick={() => send(inv.id)} style={btnSecondary}>Send</button>}
                    {["SENT", "PARTIAL", "OVERDUE"].includes(inv.status) && inv.balance > 0 && <button onClick={() => setPaying(inv)} style={btnSecondary}>Record payment</button>}
                    {inv.status !== "CREDITED" && <button onClick={() => setCrediting(inv)} style={btnSecondary}>Credit note</button>}
                    {!!inv.refundDue && <button onClick={() => setRefunding(inv)} style={btnSecondary}>Record refund</button>}
                  </div>
                </td>
              </tr>
            ))}
          </Table>
        </>
      )}
      {paying && <RecordPaymentModal invoice={paying} onClose={() => setPaying(null)} onRecorded={() => { setPaying(null); load() }} />}
      {refunding && <RefundModal invoice={refunding} onClose={() => setRefunding(null)} onRecorded={() => { setRefunding(null); load() }} />}
      {crediting && <CreditNoteModal invoice={crediting} onClose={() => setCrediting(null)} onIssued={() => { setCrediting(null); load() }} />}
    </div>
  )
}

// ── Reports ──────────────────────────────────────────────────────────────────

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`
function presets() {
  const t = new Date()
  const ago = (n: number) => { const d = new Date(t); d.setDate(d.getDate() - n); return iso(d) }
  return [
    { id: "30", label: "Last 30 days", from: ago(30), to: iso(t) },
    { id: "90", label: "Last 90 days", from: ago(90), to: iso(t) },
    { id: "month", label: "This month", from: iso(new Date(t.getFullYear(), t.getMonth(), 1)), to: iso(t) },
    { id: "year", label: "This year", from: iso(new Date(t.getFullYear(), 0, 1)), to: iso(t) },
  ]
}

function cell(v: string | number | null, type: string): string {
  if (v == null || v === "") return type === "TEXT" ? "" : "—"
  switch (type) {
    case "MONEY": return fmtR(v)
    case "PERCENT": return `${v}%`
    case "DATE": return fmtD(v)
    case "NUMBER": return typeof v === "number" ? v.toLocaleString("en-ZA") : String(v)
    default: return String(v)
  }
}

/** A spreadsheet runs a cell that starts with = + - @ as a formula, so those are made plain text. Plain negative numbers stay numbers. */
function csvCell(v: string | number | null): string {
  let s = v == null ? "" : String(v)
  if (s && "=+-@\t\r".includes(s[0]) && !/^-?\d+(\.\d+)?$/.test(s)) s = `'${s}`
  return `"${s.replace(/"/g, '""')}"`
}

function downloadCsv(t: ReportTable) {
  const lines = [t.columns.map(c => csvCell(c.label)).join(",")]
  t.rows.forEach(r => lines.push(r.map(csvCell).join(",")))
  if (t.totals) lines.push(t.totals.map(csvCell).join(","))
  const blob = new Blob(["﻿" + lines.join("\r\n") + "\r\n"], { type: "text/csv;charset=utf-8" })
  const url = URL.createObjectURL(blob)
  const a = document.createElement("a")
  a.href = url; a.download = `recruitment-${t.type}.csv`; a.click()
  URL.revokeObjectURL(url)
}

export function AgencyReportsView() {
  const [catalogue, setCatalogue] = useState<ReportInfo[]>([])
  const [type, setType] = useState("funnel")
  const [range, setRange] = useState(presets()[1])
  const [from, setFrom] = useState(range.from)
  const [to, setTo] = useState(range.to)
  const [table, setTable] = useState<ReportTable | null>(null)
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(false)

  useEffect(() => { recruitmentAgencyApi.getReportCatalogue().then(setCatalogue).catch(e => setError(msg(e, "Could not load the reports"))) }, [])
  const info = catalogue.find(c => c.type === type)

  useEffect(() => {
    if (!catalogue.length) return
    setLoading(true); setError("")
    recruitmentAgencyApi.getReport(type, info?.usesDates ? from : undefined, info?.usesDates ? to : undefined)
      .then(setTable).catch(e => { setTable(null); setError(msg(e, "Could not run the report")) }).finally(() => setLoading(false))
  }, [type, from, to, catalogue.length])

  const groups = Array.from(new Set(catalogue.map(c => c.group)))

  return (
    <div style={{ display: "flex", gap: 20, alignItems: "flex-start", flexWrap: "wrap" }}>
      <nav aria-label="Reports" style={{ width: 250, flexShrink: 0 }}>
        {groups.map(g => (
          <div key={g} style={{ marginBottom: 14 }}>
            <div style={{ fontSize: 11, fontWeight: 800, color: FAINT, textTransform: "uppercase", letterSpacing: "0.04em", marginBottom: 4 }}>{g}</div>
            {catalogue.filter(c => c.group === g).map(c => (
              <button key={c.type} onClick={() => setType(c.type)} aria-current={type === c.type} style={{
                display: "block", width: "100%", textAlign: "left", padding: "7px 10px", borderRadius: 6, border: "none", cursor: "pointer", fontSize: 13,
                background: type === c.type ? "var(--hf-info-soft)" : "none", color: type === c.type ? NAVY_TEXT : INK, fontWeight: type === c.type ? 700 : 500,
              }}>{c.title}</button>
            ))}
          </div>
        ))}
      </nav>

      <div style={{ flex: 1, minWidth: 320 }}>
        {info && <p style={{ margin: "0 0 10px", fontSize: 12.5, color: MUTED }}>{info.description}</p>}
        {info?.usesDates && (
          <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", marginBottom: 12 }}>
            {presets().map(p => <Chip key={p.id} active={range.id === p.id && from === p.from && to === p.to} onClick={() => { setRange(p); setFrom(p.from); setTo(p.to) }}>{p.label}</Chip>)}
            <input type="date" value={from} max={to} onChange={e => setFrom(e.target.value)} style={{ ...inputStyle, width: 150 }} aria-label="From" />
            <span style={{ color: MUTED, fontSize: 12 }}>to</span>
            <input type="date" value={to} min={from} onChange={e => setTo(e.target.value)} style={{ ...inputStyle, width: 150 }} aria-label="To" />
          </div>
        )}
        {error && <ErrorBox text={error} />}
        {loading && !table ? <Loading text="Running the report…" /> : table && (
          <Card title={table.title}>
            <div style={{ display: "flex", justifyContent: "space-between", gap: 12, alignItems: "flex-start", marginBottom: 10 }}>
              <div style={{ fontSize: 12, color: MUTED }}>{table.note}</div>
              <button onClick={() => downloadCsv(table)} style={{ ...btnSecondary, whiteSpace: "nowrap" }} disabled={table.rows.length === 0}>Download CSV</button>
            </div>
            {table.rows.length === 0 ? <Empty text="Nothing to show for this period." /> : (
              <div style={{ overflowX: "auto" }}>
                <table style={{ width: "100%", borderCollapse: "collapse" }}>
                  <thead><tr style={{ background: CANVAS }}>
                    {table.columns.map(c => <th key={c.key} style={{ textAlign: ["MONEY", "NUMBER", "PERCENT"].includes(c.type) ? "right" : "left", padding: "8px 10px", fontSize: 11, fontWeight: 700, color: MUTED, textTransform: "uppercase", letterSpacing: "0.03em", whiteSpace: "nowrap" }}>{c.label}</th>)}
                  </tr></thead>
                  <tbody>
                    {table.rows.map((r, i) => (
                      <tr key={i} style={rowStyle}>
                        {table.columns.map((c, j) => <td key={c.key} style={{ ...cellStyle, textAlign: ["MONEY", "NUMBER", "PERCENT"].includes(c.type) ? "right" : "left" }}>{cell(r[j], c.type)}</td>)}
                      </tr>
                    ))}
                    {table.totals && (
                      <tr style={{ borderTop: `2px solid ${BORDER}`, background: CANVAS }}>
                        {table.columns.map((c, j) => <td key={c.key} style={{ ...cellStyle, fontWeight: 800, textAlign: ["MONEY", "NUMBER", "PERCENT"].includes(c.type) ? "right" : "left" }}>{table.totals![j] == null ? "" : cell(table.totals![j], c.type)}</td>)}
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>
            )}
          </Card>
        )}
      </div>
    </div>
  )
}

// ── Erasure requests (shown above the candidate pool) ────────────────────────

/** Candidates who asked for their details to be erased. They are entitled to an answer, so unanswered ones stay at the top of Candidates. */
export function ErasureRequestsPanel({ onChanged }: { onChanged: () => void }) {
  const [rows, setRows] = useState<ErasureRequestRow[] | null>(null)
  const [showAnswered, setShowAnswered] = useState(false)
  const [error, setError] = useState("")
  const [acting, setActing] = useState<{ row: ErasureRequestRow; kind: "erase" | "refuse" } | null>(null)
  const [note, setNote] = useState("")
  const [busy, setBusy] = useState(false)
  const [modalError, setModalError] = useState("")

  const load = () => recruitmentAgencyApi.getErasureRequests().then(setRows).catch(e => setError(msg(e, "Could not load erasure requests")))
  useEffect(() => { load() }, [])

  if (error) return <ErrorBox text={error} />
  if (!rows) return null
  const pending = rows.filter(r => r.status === "PENDING")
  const answered = rows.filter(r => r.status !== "PENDING")
  if (pending.length === 0 && answered.length === 0) return null

  const decide = async () => {
    if (!acting) return
    setBusy(true); setModalError("")
    try {
      if (acting.kind === "erase") await recruitmentAgencyApi.completeErasure(acting.row.id, note)
      else await recruitmentAgencyApi.refuseErasure(acting.row.id, note)
      setActing(null); setNote(""); await load(); onChanged()
    } catch (e) { setModalError(msg(e, "Could not save the decision")) } finally { setBusy(false) }
  }

  const list = showAnswered ? rows : pending
  return (
    <div style={{ marginBottom: 20, border: `1px solid ${pending.length ? "var(--hf-warning)" : BORDER}`, borderRadius: 8, background: "var(--hf-surface)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "10px 14px", borderBottom: list.length ? `1px solid ${BORDER}` : "none" }}>
        <div style={{ fontSize: 13, fontWeight: 800, color: INK }}>
          {pending.length ? `${pending.length} erasure request${pending.length === 1 ? "" : "s"} waiting for an answer` : "Erasure requests"}
        </div>
        {answered.length > 0 && <button onClick={() => setShowAnswered(v => !v)} style={{ background: "none", border: "none", color: NAVY_TEXT, cursor: "pointer", fontSize: 12.5, fontWeight: 600 }}>{showAnswered ? "Hide answered" : `Show answered (${answered.length})`}</button>}
      </div>
      {list.map(r => (
        <div key={r.id} style={{ padding: "10px 14px", borderTop: `1px solid ${BORDER}`, display: "flex", gap: 12, justifyContent: "space-between", alignItems: "flex-start", flexWrap: "wrap" }}>
          <div style={{ flex: 1, minWidth: 260 }}>
            <div style={{ fontSize: 13, fontWeight: 700, color: INK }}>{r.candidateName} <StatusBadge status={r.status} /></div>
            <div style={{ fontSize: 12, color: MUTED }}>Asked {fmtD(r.requestedAt)}{r.reason ? `: "${r.reason}"` : ""}</div>
            {r.status === "PENDING" && r.blocker && <div style={{ fontSize: 12, color: "var(--hf-warning-text)", marginTop: 3 }}>{r.blocker}</div>}
            {r.status !== "PENDING" && <div style={{ fontSize: 12, color: MUTED }}>{r.status === "COMPLETED" ? "Erased" : "Refused"} {fmtD(r.decidedAt)}{r.decidedByName ? ` by ${r.decidedByName}` : ""}{r.decisionNote ? `: ${r.decisionNote}` : ""}</div>}
          </div>
          {r.status === "PENDING" && (
            <div style={{ display: "flex", gap: 8 }}>
              <button disabled={!!r.blocker} title={r.blocker ?? ""} onClick={() => { setActing({ row: r, kind: "erase" }); setNote(""); setModalError("") }}
                style={{ ...btnSecondary, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)", opacity: r.blocker ? 0.5 : 1 }}>Erase details</button>
              <button onClick={() => { setActing({ row: r, kind: "refuse" }); setNote(""); setModalError("") }} style={btnSecondary}>Refuse</button>
            </div>
          )}
        </div>
      ))}
      {acting && (
        <Modal title={acting.kind === "erase" ? `Erase ${acting.row.candidateName}'s details?` : `Refuse ${acting.row.candidateName}'s request`} onClose={() => setActing(null)}>
          {acting.kind === "erase" ? (
            <p style={{ fontSize: 12.5, color: MUTED, marginTop: 0 }}>This cannot be undone. The name, contact details, skills, notes and CV are removed, every agreement the candidate gave is withdrawn, and their portal login ends. Placements and invoices stay, shown as "Erased candidate".</p>
          ) : (
            <p style={{ fontSize: 12.5, color: MUTED, marginTop: 0 }}>The candidate is shown your reason. Refuse only where you must keep the details, for example a legal record.</p>
          )}
          <Field label={acting.kind === "erase" ? "Note (optional)" : "Reason (required)"}>
            <textarea value={note} onChange={e => setNote(e.target.value)} maxLength={1000} style={{ ...inputStyle, minHeight: 60, fontFamily: "inherit" }} />
          </Field>
          {modalError && <ErrorBox text={modalError} />}
          <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
            <button onClick={() => setActing(null)} style={btnSecondary}>Cancel</button>
            <button onClick={decide} disabled={busy || (acting.kind === "refuse" && !note.trim())} style={acting.kind === "erase" ? { ...btnPrimary, background: "var(--hf-danger)" } : btnPrimary}>
              {busy ? "Saving…" : acting.kind === "erase" ? "Erase details" : "Refuse request"}
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
