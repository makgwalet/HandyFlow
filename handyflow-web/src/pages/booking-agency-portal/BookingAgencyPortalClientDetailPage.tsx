// The client business owner's view of what the agency does for them: the diary, the invoices (with PDFs) and a monthly report.
import { useCallback, useEffect, useMemo, useState } from "react"
import { useParams } from "react-router-dom"
import { bookingAgencyPortalApi } from "../../api/bookingAgencyPortal.api"
import type { PortalActivity, PortalBooking, PortalClientSummary, PortalCreditNote, PortalInvoice, PortalMessage } from "../../types/bookingAgencyPortal.types"
import { PortalShell } from "../accountant-portal/PortalShell"
import { color, radius, space, statusTone } from "../accountant-portal/portal-theme"
import { summaryLine } from "../booking-agency/interactions.logic"
import type { InteractionSummary, Rulebook } from "../../types/bookingAgency.types"
import { busiestDay, dayBookings, dayLabel, daysLate, hourLabel, monthLabel, owing, shiftDay, shiftMonth, timeRange, ym, ymd } from "./portal.logic"

type Tab = "diary" | "messages" | "rulebook" | "invoices" | "report"
const TABS: [Tab, string][] = [["diary", "Diary"], ["messages", "Messages"], ["rulebook", "How we answer"], ["invoices", "Invoices"], ["report", "Monthly report"]]

const fmtR = (n: number) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const fmtD = (d: string | null | undefined) => (d ? new Date(`${d.slice(0, 10)}T00:00:00`).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "-")
const errText = (e: unknown, fallback: string) => ((e as { response?: { data?: { message?: string } } })?.response?.data?.message) || fallback

const card = { background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md } as const
const btn = { border: `1px solid ${color.border}`, background: color.surface, color: color.ink, borderRadius: radius.md, padding: "7px 14px", fontSize: 13, fontWeight: 600, cursor: "pointer" } as const

export function BookingAgencyPortalClientDetailPage() {
  const { clientId = "" } = useParams<{ clientId: string }>()
  const [clientName, setClientName] = useState("")
  const [tab, setTab] = useState<Tab>("diary")
  const [unread, setUnread] = useState(0)
  const [rbWaiting, setRbWaiting] = useState(false)
  const [diaryKey, setDiaryKey] = useState(0) // changes when a booking is decided, so the diary reloads

  useEffect(() => {
    bookingAgencyPortalApi.getMyClients().then((cs: PortalClientSummary[]) => setClientName(cs.find(c => c.clientId === clientId)?.tradingName ?? "")).catch(() => undefined)
  }, [clientId])
  const refreshUnread = useCallback(() => { bookingAgencyPortalApi.getMyUnreadMessages(clientId).then(n => setUnread(Number(n) || 0)).catch(() => undefined) }, [clientId])
  useEffect(() => { refreshUnread() }, [refreshUnread])
  const refreshRulebook = useCallback(() => { bookingAgencyPortalApi.getMyRulebook(clientId).then(d => setRbWaiting(d.open !== null)).catch(() => undefined) }, [clientId])
  useEffect(() => { refreshRulebook() }, [refreshRulebook])

  return (
    <PortalShell backTo="/booking-agency/portal">
      <div style={{ maxWidth: 820, margin: "0 auto", padding: `${space(8)} ${space(5)} ${space(12)}` }}>
        <h1 style={{ fontSize: 22, fontWeight: 800, color: color.ink, margin: `0 0 ${space(4)}` }}>{clientName || <span style={{ opacity: 0.3 }}>Loading…</span>}</h1>
        <div role="tablist" style={{ display: "flex", gap: space(1), borderBottom: `1px solid ${color.border}`, marginBottom: space(6) }}>
          {TABS.map(([id, label]) => (
            <button key={id} role="tab" aria-selected={tab === id} onClick={() => setTab(id)}
              style={{ background: "none", border: "none", borderBottom: `2px solid ${tab === id ? color.navy : "transparent"}`, padding: `${space(2.5)} ${space(4)}`, fontSize: 14, fontWeight: tab === id ? 700 : 500, color: tab === id ? color.ink : color.muted, cursor: "pointer" }}>
              {label}{id === "messages" && unread > 0 ? ` (${unread})` : ""}{id === "rulebook" && rbWaiting ? " (1)" : ""}
            </button>
          ))}
        </div>
        <WaitingPanel clientId={clientId} onDecided={() => setDiaryKey(k => k + 1)} />
        {tab === "diary" && <DiaryPanel key={diaryKey} clientId={clientId} />}
        {tab === "messages" && <MessagesPanel clientId={clientId} onChanged={refreshUnread} />}
        {tab === "rulebook" && <RulebookPanel clientId={clientId} onChanged={refreshRulebook} />}
        {tab === "invoices" && <InvoicesPanel clientId={clientId} />}
        {tab === "report" && <ReportPanel clientId={clientId} />}
      </div>
    </PortalShell>
  )
}

function Stepper({ label, onPrev, onNext, onReset, resetText }: { label: string; onPrev: () => void; onNext: () => void; onReset?: () => void; resetText?: string }) {
  return (
    <div style={{ display: "flex", alignItems: "center", gap: space(2), marginBottom: space(4) }}>
      <button style={btn} aria-label="Previous" onClick={onPrev}>‹</button>
      <button style={btn} aria-label="Next" onClick={onNext}>›</button>
      <div style={{ fontSize: 16, fontWeight: 700, color: color.ink, marginLeft: space(2) }}>{label}</div>
      <div style={{ flex: 1 }} />
      {onReset && <button style={btn} onClick={onReset}>{resetText}</button>}
    </div>
  )
}

function Notice({ children }: { children: React.ReactNode }) {
  return <div role="alert" style={{ padding: space(3), marginBottom: space(4), background: color.redBg, color: color.redText, borderRadius: radius.md, fontSize: 13 }}>{children}</div>
}

function Empty({ title, body }: { title: string; body: string }) {
  return (
    <div style={{ ...card, textAlign: "center", padding: `${space(10)} ${space(6)}`, borderStyle: "dashed" }}>
      <div style={{ fontSize: 14.5, fontWeight: 700, color: color.ink, marginBottom: space(1) }}>{title}</div>
      <div style={{ fontSize: 13, color: color.muted }}>{body}</div>
    </div>
  )
}

function Pill({ status }: { status: string }) {
  const tone = statusTone[status] ?? (status === "CONFIRMED" ? statusTone.SENT : status === "NO_SHOW" ? statusTone.OVERDUE : status === "VOID" ? statusTone.CANCELLED : statusTone.DRAFT)
  const text = status === "NO_SHOW" ? "No-show" : status.charAt(0) + status.slice(1).toLowerCase()
  return <span style={{ background: tone.bg, color: tone.color, padding: "2px 9px", borderRadius: radius.pill, fontSize: 10.5, fontWeight: 700 }}>{text}</span>
}

/** Bookings the agency made that wait for this client's approval. Shows nothing when there are none. */
function WaitingPanel({ clientId, onDecided }: { clientId: string; onDecided: () => void }) {
  const [rows, setRows] = useState<PortalBooking[]>([])
  const [error, setError] = useState("")
  const [busyId, setBusyId] = useState("")
  const [declining, setDeclining] = useState("")
  const [reason, setReason] = useState("")
  const load = useCallback(() => { bookingAgencyPortalApi.getMyWaiting(clientId).then(setRows).catch(() => undefined) }, [clientId])
  useEffect(() => { load() }, [load])

  const decide = async (id: string, approve: boolean) => {
    setBusyId(id); setError("")
    try {
      if (approve) await bookingAgencyPortalApi.approveBooking(clientId, id)
      else await bookingAgencyPortalApi.declineBooking(clientId, id, reason)
      setDeclining(""); setReason(""); load(); onDecided()
    } catch (e) { setError(errText(e, "That did not work. Please try again.")); load() } finally { setBusyId("") }
  }

  if (rows.length === 0 && !error) return null
  return (
    <section aria-label="Waiting for your approval" style={{ ...card, padding: `${space(4)} ${space(5)}`, marginBottom: space(6), borderColor: color.navy }}>
      <div style={{ fontSize: 14.5, fontWeight: 800, color: color.ink, marginBottom: space(1) }}>{rows.length} {rows.length === 1 ? "booking is" : "bookings are"} waiting for you</div>
      <div style={{ fontSize: 12.5, color: color.muted, marginBottom: space(3) }}>The time is held. Your customer is told only after you approve.</div>
      {error && <Notice>{error}</Notice>}
      <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
        {rows.map(b => (
          <div key={b.id} style={{ borderTop: `1px solid ${color.border}`, paddingTop: space(3) }}>
            <div style={{ display: "flex", gap: space(4), alignItems: "center", flexWrap: "wrap" }}>
              <div style={{ minWidth: 150 }}>
                <div style={{ fontWeight: 700, fontSize: 14, color: color.ink }}>{dayLabel(b.startDatetime.slice(0, 10), ymd(new Date()))}</div>
                <div style={{ fontSize: 12.5, color: color.muted }}>{timeRange(b)}</div>
              </div>
              <div style={{ flex: 1, minWidth: 160 }}>
                <div style={{ fontWeight: 600, fontSize: 14, color: color.ink }}>{b.customerName}{b.customerPhone ? ` · ${b.customerPhone}` : ""}</div>
                <div style={{ fontSize: 12.5, color: color.muted }}>{b.offeringName} with {b.resourceName}</div>
              </div>
              <button style={{ ...btn, background: color.navy, color: "#fff", borderColor: color.navy }} disabled={busyId === b.id} onClick={() => decide(b.id, true)}>Approve</button>
              <button style={btn} disabled={busyId === b.id} onClick={() => { setDeclining(declining === b.id ? "" : b.id); setReason("") }}>Decline</button>
            </div>
            {declining === b.id && (
              <div style={{ display: "flex", gap: space(2), marginTop: space(2.5), flexWrap: "wrap" }}>
                <input aria-label="Reason for declining (optional)" placeholder="Reason (optional)" maxLength={400} value={reason} onChange={e => setReason(e.target.value)}
                  style={{ flex: 1, minWidth: 180, border: `1px solid ${color.border}`, borderRadius: radius.md, padding: "7px 10px", fontSize: 13 }} />
                <button style={btn} disabled={busyId === b.id} onClick={() => decide(b.id, false)}>Confirm decline</button>
              </div>
            )}
          </div>
        ))}
      </div>
    </section>
  )
}

function DiaryPanel({ clientId }: { clientId: string }) {
  const today = ymd(new Date())
  const [date, setDate] = useState(today)
  const [rows, setRows] = useState<PortalBooking[] | null>(null)
  const [error, setError] = useState("")

  useEffect(() => {
    setRows(null); setError("")
    bookingAgencyPortalApi.getMyDiary(clientId, date, date).then(setRows).catch(e => setError(errText(e, "Could not load the diary")))
  }, [clientId, date])

  const day = useMemo(() => (rows ? dayBookings(rows, date) : []), [rows, date])
  const working = day.filter(b => b.status !== "CANCELLED").length
  const [asking, setAsking] = useState("") // id of the booking whose change form is open
  const [kind, setKind] = useState<"CANCEL" | "RESCHEDULE">("CANCEL")
  const [note, setNote] = useState("")
  const [sending, setSending] = useState(false)
  const [formError, setFormError] = useState("")
  const [sentFor, setSentFor] = useState("")
  const nowText = `${ymd(new Date())}T${String(new Date().getHours()).padStart(2, "0")}:${String(new Date().getMinutes()).padStart(2, "0")}`
  const send = async (id: string) => {
    if (kind === "RESCHEDULE" && !note.trim()) { setFormError("Please say when you would like it moved to."); return }
    setSending(true); setFormError("")
    try {
      const updated = await bookingAgencyPortalApi.requestChange(clientId, id, kind, note)
      setRows(r => (r ? r.map(b => (b.id === id ? { ...b, changeRequestType: updated.changeRequestType ?? kind } : b)) : r))
      setAsking(""); setNote(""); setSentFor(id)
    } catch (e) { setFormError(errText(e, "That did not work. Please try again.")) } finally { setSending(false) }
  }

  return (
    <div>
      <Stepper label={dayLabel(date, today)} onPrev={() => setDate(shiftDay(date, -1))} onNext={() => setDate(shiftDay(date, 1))} onReset={date === today ? undefined : () => setDate(today)} resetText="Today" />
      {error && <Notice>{error}</Notice>}
      {!rows && !error ? <div style={{ ...card, height: 90, opacity: 0.5 }} /> : rows && day.length === 0 ? (
        <Empty title="Nothing booked" body="No bookings on this day." />
      ) : (
        <>
          <div style={{ fontSize: 13, color: color.muted, marginBottom: space(3) }}>{working} {working === 1 ? "booking" : "bookings"}</div>
          <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
            {day.map(b => (
              <div key={b.id} style={{ ...card, padding: `${space(3.5)} ${space(5)}`, opacity: b.status === "CANCELLED" ? 0.6 : 1 }}>
              <div style={{ display: "flex", gap: space(4), alignItems: "center" }}>
                <div style={{ minWidth: 112, fontWeight: 700, fontSize: 14, color: color.ink }}>{timeRange(b)}</div>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontWeight: 600, fontSize: 14, color: color.ink }}>{b.customerName}{b.customerPhone ? ` · ${b.customerPhone}` : ""}</div>
                  <div style={{ fontSize: 12.5, color: color.muted }}>{b.offeringName} with {b.resourceName}{b.status === "CANCELLED" && b.cancelReason ? ` · ${b.cancelReason}` : ""}</div>
                </div>
                <Pill status={b.status} />
              </div>
              {b.changeRequestType ? (
                <div style={{ fontSize: 12.5, color: color.amberText, marginTop: space(2) }}>{sentFor === b.id ? "Sent. " : ""}You asked your agency to {b.changeRequestType === "CANCEL" ? "cancel" : "move"} this booking. They will be in touch.</div>
              ) : b.status === "CONFIRMED" && b.startDatetime.slice(0, 16) > nowText ? (
                asking === b.id ? (
                  <div style={{ marginTop: space(3), display: "flex", flexDirection: "column", gap: space(2) }}>
                    <div style={{ display: "flex", gap: space(4), fontSize: 13 }}>
                      <label><input type="radio" name={`kind-${b.id}`} checked={kind === "CANCEL"} onChange={() => setKind("CANCEL")} /> Cancel it</label>
                      <label><input type="radio" name={`kind-${b.id}`} checked={kind === "RESCHEDULE"} onChange={() => setKind("RESCHEDULE")} /> Move it</label>
                    </div>
                    <input aria-label={kind === "CANCEL" ? "Message (optional)" : "When would you like it moved to?"} maxLength={400} value={note} onChange={e => setNote(e.target.value)}
                      placeholder={kind === "CANCEL" ? "Message (optional)" : "When would you like it moved to?"}
                      style={{ border: `1px solid ${color.border}`, borderRadius: radius.md, padding: "7px 10px", fontSize: 13 }} />
                    {formError && <Notice>{formError}</Notice>}
                    <div style={{ display: "flex", gap: space(2) }}>
                      <button style={{ ...btn, background: color.navy, color: "#fff", borderColor: color.navy }} disabled={sending} onClick={() => send(b.id)}>Send request</button>
                      <button style={btn} disabled={sending} onClick={() => { setAsking(""); setFormError("") }}>Never mind</button>
                    </div>
                    <div style={{ fontSize: 12, color: color.muted }}>This only asks your agency. The booking stays as it is until they change it.</div>
                  </div>
                ) : (
                  <button style={{ ...btn, marginTop: space(2.5), padding: "5px 12px", fontSize: 12.5 }} onClick={() => { setAsking(b.id); setKind("CANCEL"); setNote(""); setFormError("") }}>Ask to change</button>
                )
              ) : null}
              </div>
            ))}
          </div>
        </>
      )}
    </div>
  )
}

/** Messages the agency took for this business. "Mark as read" tells the agency it arrived. */
function MessagesPanel({ clientId, onChanged }: { clientId: string; onChanged: () => void }) {
  const [rows, setRows] = useState<PortalMessage[] | null>(null)
  const [error, setError] = useState("")
  const [busyId, setBusyId] = useState("")
  const load = useCallback(() => { bookingAgencyPortalApi.getMyMessages(clientId).then(setRows).catch(e => setError(errText(e, "Could not load the messages"))) }, [clientId])
  useEffect(() => { setRows(null); load() }, [load])

  const markRead = async (m: PortalMessage) => {
    setBusyId(m.id); setError("")
    try { await bookingAgencyPortalApi.markMessageRead(clientId, m.id); load(); onChanged() }
    catch (e) { setError(errText(e, "Could not mark the message as read")) } finally { setBusyId("") }
  }

  const visible = (rows ?? []).filter(m => m.status !== "CLOSED")
  return (
    <div>
      {error && <Notice>{error}</Notice>}
      {!rows && !error ? <div style={{ ...card, height: 90, opacity: 0.5 }} /> : rows && visible.length === 0 ? (
        <Empty title="No messages" body="Messages your booking agency takes for you will appear here." />
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
          {visible.map(m => (
            <div key={m.id} style={{ ...card, padding: `${space(4)} ${space(5)}`, borderLeft: m.status === "NEW" ? `4px solid ${m.urgency === "URGENT" ? color.redText : color.navy}` : undefined }}>
              <div style={{ display: "flex", alignItems: "center", gap: space(2), marginBottom: space(1), flexWrap: "wrap" }}>
                <span style={{ fontWeight: 700, fontSize: 14.5, color: color.ink }}>{m.callerName}</span>
                {m.urgency === "URGENT" && <span style={{ background: color.redBg, color: color.redText, padding: "2px 9px", borderRadius: radius.pill, fontSize: 10.5, fontWeight: 700 }}>Urgent</span>}
                {m.status === "NEW" && <span style={{ fontSize: 11.5, fontWeight: 700, color: color.navy }}>New</span>}
              </div>
              <div style={{ fontSize: 12.5, color: color.faint, marginBottom: space(2) }}>
                {[m.callerPhone, m.callerEmail].filter(Boolean).join(" · ")} · {new Date(m.takenAt).toLocaleString("en-ZA", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}
              </div>
              <div style={{ whiteSpace: "pre-wrap", fontSize: 14, color: color.ink, marginBottom: space(3) }}>{m.body}</div>
              {m.status === "NEW"
                ? <button style={btn} disabled={busyId === m.id} onClick={() => markRead(m)}>Mark as read</button>
                : <span style={{ fontSize: 12.5, color: color.muted }}>Read</span>}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

/** How the agency answers for this business. A version waiting here needs a yes, or a note saying what to change. */
function RulebookPanel({ clientId, onChanged }: { clientId: string; onChanged: () => void }) {
  const [data, setData] = useState<{ approved: Rulebook | null; open: Rulebook | null } | null>(null)
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [asking, setAsking] = useState(false)
  const [note, setNote] = useState("")
  const load = useCallback(() => { bookingAgencyPortalApi.getMyRulebook(clientId).then(setData).catch(e => setError(errText(e, "Could not load this"))) }, [clientId])
  useEffect(() => { setData(null); load() }, [load])

  const decide = async (what: "approve" | "changes", v: Rulebook) => {
    setBusy(true); setError("")
    try {
      if (what === "approve") await bookingAgencyPortalApi.approveRulebook(clientId, v.id)
      else await bookingAgencyPortalApi.askRulebookChanges(clientId, v.id, note.trim())
      setAsking(false); setNote(""); load(); onChanged()
    } catch (e) { setError(errText(e, "That did not work. Please try again.")); load() } finally { setBusy(false) }
  }

  if (!data) return error ? <Notice>{error}</Notice> : <div style={{ ...card, height: 90, opacity: 0.5 }} />
  const { approved, open } = data
  return (
    <div style={{ display: "flex", flexDirection: "column", gap: space(4) }}>
      {error && <Notice>{error}</Notice>}
      {open && (
        <div style={{ ...card, padding: `${space(4)} ${space(5)}`, borderLeft: `4px solid ${color.navy}` }}>
          <div style={{ fontWeight: 700, fontSize: 15, color: color.ink, marginBottom: space(1) }}>Please check how we will answer for you</div>
          <div style={{ fontSize: 13, color: color.muted, marginBottom: space(3) }}>
            Our team follows this only after you approve it{approved ? `. It replaces version ${approved.version}.` : "."}
          </div>
          <RulebookContent r={open} />
          {!asking ? (
            <div style={{ display: "flex", gap: space(2), marginTop: space(4) }}>
              <button style={{ ...btn, background: color.navy, color: "#fff", borderColor: color.navy }} disabled={busy} onClick={() => decide("approve", open)}>Approve</button>
              <button style={btn} disabled={busy} onClick={() => setAsking(true)}>Ask for changes</button>
            </div>
          ) : (
            <div style={{ marginTop: space(4) }}>
              <label style={{ fontSize: 13, fontWeight: 600, color: color.ink, display: "block", marginBottom: space(1) }} htmlFor="rb-note">What would you like changed?</label>
              <textarea id="rb-note" rows={4} value={note} maxLength={1000} onChange={e => setNote(e.target.value)} style={{ width: "100%", boxSizing: "border-box", border: `1px solid ${color.border}`, borderRadius: radius.md, padding: space(2), fontSize: 14 }} />
              <div style={{ display: "flex", gap: space(2), marginTop: space(2) }}>
                <button style={btn} disabled={busy || note.trim().length < 3} onClick={() => decide("changes", open)}>Send to the agency</button>
                <button style={btn} disabled={busy} onClick={() => { setAsking(false); setNote("") }}>Cancel</button>
              </div>
            </div>
          )}
        </div>
      )}
      {approved ? (
        <div style={{ ...card, padding: `${space(4)} ${space(5)}` }}>
          <div style={{ fontWeight: 700, fontSize: 15, color: color.ink }}>What our team follows now (version {approved.version})</div>
          <div style={{ fontSize: 12.5, color: color.faint, marginBottom: space(3) }}>
            Approved{approved.decidedBy ? ` by ${approved.decidedBy}` : ""}{approved.decidedAt ? `, ${new Date(approved.decidedAt).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })}` : ""}
          </div>
          <RulebookContent r={approved} />
        </div>
      ) : !open ? (
        <Empty title="Nothing to show yet" body="Your booking agency will send you a short guide to approve, describing how they answer and handle bookings for you." />
      ) : null}
    </div>
  )
}

function RulebookContent({ r }: { r: Rulebook }) {
  const part = (title: string, text: string) => text ? (
    <div style={{ marginBottom: space(3) }}>
      <div style={{ fontSize: 12, fontWeight: 700, color: color.muted, textTransform: "uppercase", letterSpacing: 0.4 }}>{title}</div>
      <div style={{ whiteSpace: "pre-wrap", fontSize: 14, color: color.ink }}>{text}</div>
    </div>
  ) : null
  return (
    <div>
      {part("Greeting", r.greeting)}
      {part("Closing", r.closing)}
      {part("Booking rules", r.bookingRules)}
      {r.faqs.length > 0 && (
        <div style={{ marginBottom: space(3) }}>
          <div style={{ fontSize: 12, fontWeight: 700, color: color.muted, textTransform: "uppercase", letterSpacing: 0.4 }}>Questions callers ask</div>
          {r.faqs.map((f, i) => <div key={i} style={{ marginTop: space(2) }}><div style={{ fontWeight: 600, fontSize: 14, color: color.ink }}>{f.question}</div><div style={{ whiteSpace: "pre-wrap", fontSize: 14, color: color.ink }}>{f.answer}</div></div>)}
        </div>
      )}
      {r.contacts.length > 0 && (
        <div>
          <div style={{ fontSize: 12, fontWeight: 700, color: color.muted, textTransform: "uppercase", letterSpacing: 0.4 }}>Who we call, and when</div>
          {r.contacts.map((c, i) => <div key={i} style={{ marginTop: space(2), fontSize: 14, color: color.ink }}><b>{c.name}</b>{c.role ? `, ${c.role}` : ""}<div style={{ fontSize: 12.5, color: color.faint }}>{[c.phone, c.email, c.when].filter(Boolean).join(" · ")}</div></div>)}
        </div>
      )}
    </div>
  )
}

function InvoicesPanel({ clientId }: { clientId: string }) {
  const today = ymd(new Date())
  const [rows, setRows] = useState<PortalInvoice[] | null>(null)
  const [credits, setCredits] = useState<PortalCreditNote[]>([])
  const [error, setError] = useState("")
  useEffect(() => { bookingAgencyPortalApi.getMyCreditNotes(clientId).then(setCredits).catch(() => setCredits([])) }, [clientId])
  const load = useCallback(() => { bookingAgencyPortalApi.getMyInvoices(clientId).then(setRows).catch(e => setError(errText(e, "Could not load the invoices"))) }, [clientId])
  useEffect(() => { setRows(null); load() }, [load])

  const run = async (fn: () => Promise<void>) => { setError(""); try { await fn() } catch (e) { setError(errText(e, "Could not make the PDF")) } }
  const total = rows ? owing(rows) : 0

  return (
    <div>
      {error && <Notice>{error}</Notice>}
      {rows && rows.length > 0 && (
        <div style={{ ...card, padding: `${space(4)} ${space(5)}`, marginBottom: space(4), display: "flex", alignItems: "center", gap: space(4) }}>
          <div>
            <div style={{ fontSize: 12, color: color.muted }}>Owing now</div>
            <div style={{ fontSize: 22, fontWeight: 800, color: total > 0 ? color.ink : color.greenText }}>{fmtR(total)}</div>
          </div>
          <div style={{ flex: 1 }} />
          <button style={btn} onClick={() => run(() => bookingAgencyPortalApi.downloadStatement(clientId))}>Download statement</button>
        </div>
      )}
      {!rows && !error ? <div style={{ ...card, height: 90, opacity: 0.5 }} /> : rows && rows.length === 0 ? (
        <Empty title="No invoices yet" body="Invoices from your booking agency will appear here." />
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
          {(rows ?? []).map(inv => {
            const late = inv.balance > 0 && inv.status !== "VOID" ? daysLate(inv.dueDate, today) : 0
            return (
              <div key={inv.id} style={{ ...card, padding: `${space(4)} ${space(5)}`, display: "flex", justifyContent: "space-between", alignItems: "center", gap: space(3) }}>
                <div>
                  <div style={{ display: "flex", alignItems: "center", gap: space(2), marginBottom: space(1) }}>
                    <span style={{ fontWeight: 700, fontSize: 14.5, color: color.ink }}>{inv.invoiceNumber}</span>
                    <Pill status={inv.status} />
                  </div>
                  <div style={{ fontSize: 12.5, color: color.faint }}>
                    {fmtD(inv.periodStart)} to {fmtD(inv.periodEnd)} · Due {fmtD(inv.dueDate)}{late > 0 ? ` · ${late} days overdue` : ""}
                  </div>
                </div>
                <div style={{ display: "flex", alignItems: "center", gap: space(4) }}>
                  <div style={{ textAlign: "right" }}>
                    <div style={{ fontWeight: 700, fontSize: 15, color: color.ink }}>{fmtR(inv.total)}</div>
                    {inv.balance > 0 && inv.status !== "VOID" && <div style={{ fontSize: 11.5, color: color.redText, fontWeight: 600 }}>{fmtR(inv.balance)} owing</div>}
                  </div>
                  <button style={btn} aria-label={`Download PDF for ${inv.invoiceNumber}`} onClick={() => run(() => bookingAgencyPortalApi.downloadInvoice(inv.id, inv.invoiceNumber))}>PDF</button>
                </div>
              </div>
            )
          })}
        </div>
      )}
      {credits.length > 0 && (
        <div style={{ marginTop: space(6) }}>
          <div style={{ fontSize: 13, fontWeight: 700, color: color.ink, marginBottom: space(2) }}>Credit notes</div>
          <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
            {credits.map(c => (
              <div key={c.id} style={{ ...card, padding: `${space(3.5)} ${space(5)}`, display: "flex", justifyContent: "space-between", alignItems: "center", gap: space(3) }}>
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14, color: color.ink }}>{c.creditNumber} · {fmtR(c.total)}</div>
                  <div style={{ fontSize: 12.5, color: color.faint }}>{fmtD(c.issueDate)} · against {c.invoiceNumber} · {c.reason}</div>
                </div>
                <button style={btn} aria-label={`Download PDF for ${c.creditNumber}`} onClick={() => run(() => bookingAgencyPortalApi.downloadCreditNote(c.id, c.creditNumber))}>PDF</button>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}

function ReportPanel({ clientId }: { clientId: string }) {
  const thisMonth = ym(new Date())
  const [month, setMonth] = useState(thisMonth)
  const [data, setData] = useState<PortalActivity | null>(null)
  const [error, setError] = useState("")
  useEffect(() => {
    setData(null); setError("")
    bookingAgencyPortalApi.getMyActivity(clientId, month).then(setData).catch(e => setError(errText(e, "Could not load the report")))
  }, [clientId, month])

  const [handled, setHandled] = useState<InteractionSummary | null>(null)
  useEffect(() => {
    setHandled(null)
    bookingAgencyPortalApi.getMyInteractionSummary(clientId, month).then(setHandled).catch(() => setHandled(null))
  }, [clientId, month])

  const stat = (n: string | number, label: string) => (
    <div style={{ ...card, padding: `${space(4)} ${space(5)}`, flex: "1 1 140px" }}>
      <div style={{ fontSize: 24, fontWeight: 800, color: color.ink }}>{n}</div>
      <div style={{ fontSize: 12, color: color.muted }}>{label}</div>
    </div>
  )
  const list = (title: string, items: { name: string; count: number }[]) => (
    <div style={{ ...card, padding: `${space(4)} ${space(5)}`, flex: "1 1 260px" }}>
      <div style={{ fontSize: 13, fontWeight: 700, color: color.ink, marginBottom: space(2) }}>{title}</div>
      {items.length === 0 ? <div style={{ fontSize: 13, color: color.muted }}>None</div> : items.map(i => (
        <div key={i.name} style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "3px 0", color: color.ink }}><span>{i.name}</span><b>{i.count}</b></div>
      ))}
    </div>
  )

  return (
    <div>
      <Stepper label={monthLabel(month)} onPrev={() => setMonth(shiftMonth(month, -1))} onNext={() => setMonth(shiftMonth(month, 1))} onReset={month === thisMonth ? undefined : () => setMonth(thisMonth)} resetText="This month" />
      {error && <Notice>{error}</Notice>}
      {handled && handled.total > 0 && (
        <div style={{ ...card, padding: `${space(4)} ${space(5)}`, marginBottom: space(3) }}>
          <div style={{ fontSize: 13, fontWeight: 700, color: color.ink, marginBottom: space(1) }}>Calls and messages handled for you</div>
          <div style={{ fontSize: 13.5, color: color.ink }}>{summaryLine(handled)}</div>
        </div>
      )}
      {!data && !error ? <div style={{ ...card, height: 90, opacity: 0.5 }} /> : data && data.total === 0 ? (
        <Empty title="No bookings this month" body="Try another month." />
      ) : data && (
        <div style={{ display: "flex", flexDirection: "column", gap: space(3) }}>
          <div style={{ display: "flex", gap: space(3), flexWrap: "wrap" }}>
            {stat(data.total, "Bookings made")}
            {stat(data.completed, "Completed")}
            {stat(data.cancelled, "Cancelled")}
            {stat(`${data.noShowRatePercent}%`, "No-show rate")}
          </div>
          <div style={{ display: "flex", gap: space(3), flexWrap: "wrap" }}>
            {list("By service", data.byService)}
            {list("By staff member", data.byStaff)}
          </div>
          <div style={{ ...card, padding: `${space(4)} ${space(5)}`, fontSize: 13.5, color: color.ink }}>
            Busiest day: <b>{busiestDay(data) ?? "-"}</b> · Busiest hour: <b>{hourLabel(data.busiestHour)}</b>
            {data.confirmed > 0 && <> · Still to come: <b>{data.confirmed}</b></>}
          </div>
          <div style={{ fontSize: 12, color: color.faint }}>No-show rate is out of bookings that were due to happen. Cancelled bookings are not counted in the lists.</div>
        </div>
      )}
    </div>
  )
}
