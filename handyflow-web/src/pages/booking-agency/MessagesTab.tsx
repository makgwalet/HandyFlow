import { useCallback, useEffect, useState } from "react"
import { MessageSquare } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Badge, Button, EmptyState, Field, Skeleton, errorText, fmtDT } from "./agencyUi"
import { useAgencyAccess } from "./access"
import { MAX_BODY, canCloseMessage, deliveryLine, emptyMessageForm, messageFormError, messageRequest, unreadOf, type MessageForm } from "./messages.logic"
import type { AgencyMessage, BookAgencyClient } from "../../types/bookingAgency.types"

/** Messages the agency takes for this client: take one, see whether the client has read it, close it when it has been dealt with. */
export function MessagesTab({ client, onNotice }: { client: BookAgencyClient; onNotice: (m: string) => void }) {
  const { canBook } = useAgencyAccess()
  const [rows, setRows] = useState<AgencyMessage[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [form, setForm] = useState<MessageForm>(emptyMessageForm())
  const [saving, setSaving] = useState(false)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [showClosed, setShowClosed] = useState(false)

  const load = useCallback(() => {
    bookingAgencyApi.getMessages(client.id, false).then(setRows).catch(e => setError(errorText(e, "Could not load the messages"))).finally(() => setLoading(false))
  }, [client.id])
  useEffect(() => { setLoading(true); load() }, [load])

  const problem = messageFormError(form)
  const touched = form.callerName.trim() !== "" || form.body.trim() !== ""
  const set = (patch: Partial<MessageForm>) => setForm(f => ({ ...f, ...patch }))

  const save = async () => {
    if (problem) return
    setSaving(true); setError("")
    try {
      const m = await bookingAgencyApi.takeMessage(client.id, messageRequest(form))
      onNotice(m.emailedAt ? `Message saved and emailed to ${client.contactEmail}` : "Message saved. This client has no contact email, so it was not emailed.")
      setForm(emptyMessageForm()); load()
    } catch (e) { setError(errorText(e, "Could not save the message")) } finally { setSaving(false) }
  }

  const act = async (m: AgencyMessage, what: "close" | "resend") => {
    setBusyId(m.id); setError("")
    try {
      if (what === "close") { await bookingAgencyApi.closeMessage(client.id, m.id); onNotice("Message closed") }
      else { await bookingAgencyApi.resendMessage(client.id, m.id); onNotice("Message emailed again") }
      load()
    } catch (e) { setError(errorText(e, what === "close" ? "Could not close the message" : "Could not email the message")) } finally { setBusyId(null) }
  }

  const open = rows.filter(r => r.status !== "CLOSED")
  const closed = rows.filter(r => r.status === "CLOSED")
  const unread = unreadOf(rows)

  return (
    <div style={{ maxWidth: 820 }}>
      <div className="ba-h2">Messages</div>
      <p className="ba-sub" style={{ marginBottom: 14 }}>
        Take a message for {client.tradingName}. It is emailed to {client.contactEmail || "their contact (add an email on the client first)"} and shown in their portal, where they mark it read.
        {unread > 0 ? ` ${unread} ${unread === 1 ? "is" : "are"} not read yet.` : ""}
      </p>
      {error && <Alert>{error}</Alert>}

      {canBook && (
        <div className="ba-card" style={{ padding: 16, marginBottom: 16 }}>
          <div className="ba-row-flex" style={{ gap: 12, flexWrap: "wrap" }}>
            <Field label="Caller's name"><input className="ba-input" value={form.callerName} maxLength={200} onChange={e => set({ callerName: e.target.value })} /></Field>
            <Field label="Phone"><input className="ba-input" inputMode="tel" value={form.callerPhone} maxLength={50} onChange={e => set({ callerPhone: e.target.value })} /></Field>
            <Field label="Email"><input className="ba-input" inputMode="email" value={form.callerEmail} maxLength={255} onChange={e => set({ callerEmail: e.target.value })} /></Field>
          </div>
          <Field label="Message" hint={`${form.body.trim().length} of ${MAX_BODY}`}>
            <textarea className="ba-textarea" value={form.body} onChange={e => set({ body: e.target.value })} />
          </Field>
          <label className="ba-row-flex" style={{ gap: 8, margin: "4px 0 10px" }}>
            <input type="checkbox" checked={form.urgent} onChange={e => set({ urgent: e.target.checked })} />
            <span>Urgent. The client is emailed again every hour until they read it.</span>
          </label>
          {touched && problem && <p className="ba-hint" style={{ color: "var(--hf-danger-text)" }}>{problem}</p>}
          <Button variant="primary" busy={saving} disabled={problem !== null} onClick={save}>Save and email the client</Button>
        </div>
      )}

      {loading ? <Skeleton rows={3} /> : rows.length === 0 ? (
        <div className="ba-card"><EmptyState icon={<MessageSquare size={32} />} title="No messages yet" text="Messages you take for this client will be listed here." /></div>
      ) : (
        <>
          {open.length === 0 && <p className="ba-hint">Nothing waiting. Every message has been closed.</p>}
          <div className="ba-list">{open.map(m => <MessageRow key={m.id} m={m} busy={busyId === m.id} canAct={canBook} onAct={act} />)}</div>
          {closed.length > 0 && (
            <div style={{ marginTop: 14 }}>
              <Button size="sm" variant="ghost" onClick={() => setShowClosed(v => !v)}>{showClosed ? "Hide" : "Show"} closed messages ({closed.length})</Button>
              {showClosed && <div className="ba-list" style={{ marginTop: 8 }}>{closed.map(m => <MessageRow key={m.id} m={m} busy={false} canAct={false} onAct={act} />)}</div>}
            </div>
          )}
        </>
      )}
    </div>
  )
}

function MessageRow({ m, busy, canAct, onAct }: { m: AgencyMessage; busy: boolean; canAct: boolean; onAct: (m: AgencyMessage, what: "close" | "resend") => void }) {
  return (
    <div className="ba-li" style={{ alignItems: "flex-start" }}>
      <div style={{ flex: 1 }}>
        <div className="ba-row-flex" style={{ gap: 8 }}>
          <span className="ba-li-title">{m.callerName}</span>
          {m.urgency === "URGENT" && <Badge tone="danger">Urgent</Badge>}
          <Badge tone={m.status === "NEW" ? "warning" : m.status === "READ" ? "success" : "neutral"}>{m.status === "NEW" ? "Not read" : m.status === "READ" ? "Read" : "Closed"}</Badge>
        </div>
        <div className="ba-li-sub">{[m.callerPhone, m.callerEmail].filter(Boolean).join(" · ")} · taken {fmtDT(m.takenAt)}{m.takenByName ? ` by ${m.takenByName}` : ""}</div>
        <p style={{ whiteSpace: "pre-wrap", margin: "6px 0" }}>{m.body}</p>
        <div className="ba-li-sub">{deliveryLine(m, fmtDT)}{m.nudgeCount > 0 ? ` · reminded ${m.nudgeCount} ${m.nudgeCount === 1 ? "time" : "times"}` : ""}</div>
      </div>
      {canAct && canCloseMessage(m) && (
        <div className="ba-row-flex" style={{ gap: 6 }}>
          {m.status === "NEW" && <Button size="sm" busy={busy} onClick={() => onAct(m, "resend")}>Email again</Button>}
          <Button size="sm" variant="ghost" busy={busy} onClick={() => onAct(m, "close")}>Close</Button>
        </div>
      )}
    </div>
  )
}
