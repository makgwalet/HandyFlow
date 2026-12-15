import { useCallback, useEffect, useState } from "react"
import { BookOpen, Plus, Trash2 } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Badge, Button, EmptyState, Field, Skeleton, errorText, fmtDT } from "./agencyUi"
import { useAgencyAccess } from "./access"
import {
  MAX_ANSWER, MAX_CLOSING, MAX_CONTACTS, MAX_FAQS, MAX_GREETING, MAX_QUESTION, MAX_RULES, canAgreeRulebook, canEditRulebook, canSendRulebook, canWithdrawRulebook,
  decisionLine, emptyContact, emptyFaq, formFrom, isChanged, rulebookError, rulebookRequest, rulebookSendError, statusLabel, type RulebookForm,
} from "./rulebook.logic"
import type { BookAgencyClient, Rulebook, RulebookOverview } from "../../types/bookingAgency.types"

/** How agents answer and handle bookings for this client. Staff write it; the client approves it in the portal; agents follow the approved version. */
export function RulebookTab({ client, onNotice }: { client: BookAgencyClient; onNotice: (m: string) => void }) {
  const { canSetup, canManage } = useAgencyAccess()
  const [data, setData] = useState<RulebookOverview | null>(null)
  const [error, setError] = useState("")
  const [form, setForm] = useState<RulebookForm | null>(null)
  const [saved, setSaved] = useState<RulebookForm | null>(null)
  const [busy, setBusy] = useState("")
  const [agreeing, setAgreeing] = useState(false)
  const [agreeNote, setAgreeNote] = useState("")

  const open = data?.open ?? null
  const approved = data?.approved ?? null

  const load = useCallback(() => {
    bookingAgencyApi.getRulebook(client.id).then(d => {
      setData(d)
      // Editing starts from the open version, or from a copy of the approved one.
      const f = formFrom(d.open ?? d.approved)
      setForm(f); setSaved(formFrom(d.open))
    }).catch(e => setError(errorText(e, "Could not load the rulebook")))
  }, [client.id])
  useEffect(() => { setData(null); setForm(null); setError(""); load() }, [load])

  if (!data || !form || !saved) return error ? <Alert>{error}</Alert> : <Skeleton rows={4} />

  const editable = canSetup && (!open || canEditRulebook(open.status))
  const changed = open ? isChanged(form, saved) : isChanged(form, formFrom(approved))
  const problem = rulebookError(form)
  const set = (patch: Partial<RulebookForm>) => setForm(f => ({ ...(f as RulebookForm), ...patch }))

  const run = async (what: string, fn: () => Promise<Rulebook>, done: (r: Rulebook) => string) => {
    setBusy(what); setError("")
    try { const r = await fn(); onNotice(done(r)); setAgreeing(false); setAgreeNote(""); load() }
    catch (e) { setError(errorText(e, "That did not work")) } finally { setBusy("") }
  }
  const save = () => run("save", () => bookingAgencyApi.saveRulebook(client.id, rulebookRequest(form)), r => `Draft saved (version ${r.version})`)
  const send = async () => {
    // A change not yet saved is saved first, so the client sees what is on the screen.
    setBusy("send"); setError("")
    try {
      if (!open || changed) await bookingAgencyApi.saveRulebook(client.id, rulebookRequest(form))
      const r = await bookingAgencyApi.sendRulebook(client.id)
      onNotice(r.emailed ? `Sent to ${client.contactEmail} for approval` : "Sent. This client has no contact email, so they were not emailed; they will see it in their portal.")
      load()
    } catch (e) { setError(errorText(e, "Could not send the rulebook")) } finally { setBusy("") }
  }

  return (
    <div style={{ maxWidth: 860 }}>
      <div className="ba-h2">Rulebook</div>
      <p className="ba-sub" style={{ marginBottom: 14 }}>
        How our team answers and handles bookings for {client.tradingName}. The client approves each version in their portal.
      </p>
      {error && <Alert>{error}</Alert>}

      {approved ? (
        <div className="ba-card" style={{ padding: 14, marginBottom: 14 }}>
          <div className="ba-row-flex" style={{ gap: 8 }}>
            <span className="ba-li-title">Version {approved.version} is what agents follow</span><Badge tone="success">Approved</Badge>
          </div>
          <div className="ba-li-sub">{decisionLine(approved, fmtDT)}{approved.decisionNote ? `: ${approved.decisionNote}` : ""}</div>
        </div>
      ) : (
        <Alert tone="info">No approved rulebook yet. Agents have nothing to follow for this client until the client approves one.</Alert>
      )}

      {open && (
        <div className="ba-card" style={{ padding: 14, margin: "14px 0" }}>
          <div className="ba-row-flex" style={{ gap: 8 }}>
            <span className="ba-li-title">Version {open.version}</span>
            <Badge tone={open.status === "SENT" ? "info" : open.status === "CHANGES_ASKED" ? "warning" : "neutral"}>{statusLabel(open.status)}</Badge>
          </div>
          {open.status === "SENT" && <div className="ba-li-sub">Sent {fmtDT(open.sentAt)}{open.sentByName ? ` by ${open.sentByName}` : ""}. It cannot be changed while the client decides.</div>}
          {open.status === "CHANGES_ASKED" && (
            <div style={{ marginTop: 6 }}>
              <div className="ba-li-sub">{open.decidedBy ?? "The client"} asked for changes, {fmtDT(open.decidedAt)}:</div>
              <p style={{ whiteSpace: "pre-wrap", margin: "4px 0 0", borderLeft: "3px solid var(--hf-border, #d1d5db)", paddingLeft: 10 }}>{open.decisionNote}</p>
            </div>
          )}
        </div>
      )}

      {editable ? (
        <div className="ba-card" style={{ padding: 16 }}>
          <Field label="Greeting" hint={`What agents say when they answer. ${form.greeting.trim().length} of ${MAX_GREETING}`}>
            <textarea className="ba-textarea" rows={2} value={form.greeting} onChange={e => set({ greeting: e.target.value })} placeholder="Good day, Glow Salon, how can I help?" />
          </Field>
          <Field label="Closing" hint={`How agents end the call. ${form.closing.trim().length} of ${MAX_CLOSING}`}>
            <textarea className="ba-textarea" rows={2} value={form.closing} onChange={e => set({ closing: e.target.value })} />
          </Field>
          <Field label="Booking rules" hint={`Who can be booked for what, how long, what to ask, what never to promise. ${form.bookingRules.trim().length} of ${MAX_RULES}`}>
            <textarea className="ba-textarea" rows={6} value={form.bookingRules} onChange={e => set({ bookingRules: e.target.value })} />
          </Field>

          <div className="ba-h3" style={{ margin: "14px 0 6px" }}>Questions callers ask</div>
          {form.faqs.map((q, i) => (
            <div key={i} className="ba-row-flex" style={{ gap: 8, alignItems: "flex-start", marginBottom: 8 }}>
              <div style={{ flex: 1 }}>
                <input className="ba-input" aria-label={`Question ${i + 1}`} placeholder="Question" maxLength={MAX_QUESTION} value={q.question}
                  onChange={e => set({ faqs: form.faqs.map((x, k) => k === i ? { ...x, question: e.target.value } : x) })} />
                <textarea className="ba-textarea" aria-label={`Answer ${i + 1}`} placeholder="Answer" rows={2} maxLength={MAX_ANSWER} value={q.answer} style={{ marginTop: 4 }}
                  onChange={e => set({ faqs: form.faqs.map((x, k) => k === i ? { ...x, answer: e.target.value } : x) })} />
              </div>
              <Button size="sm" variant="ghost" aria-label={`Remove question ${i + 1}`} onClick={() => set({ faqs: form.faqs.filter((_, k) => k !== i) })}><Trash2 size={14} /></Button>
            </div>
          ))}
          <Button size="sm" disabled={form.faqs.length >= MAX_FAQS} onClick={() => set({ faqs: [...form.faqs, emptyFaq()] })}><Plus size={14} /> Add a question</Button>

          <div className="ba-h3" style={{ margin: "18px 0 6px" }}>Who to call, and when</div>
          {form.contacts.map((c, i) => {
            const upd = (patch: Partial<typeof c>) => set({ contacts: form.contacts.map((x, k) => k === i ? { ...x, ...patch } : x) })
            return (
              <div key={i} className="ba-row-flex" style={{ gap: 8, alignItems: "flex-start", marginBottom: 10 }}>
                <div style={{ flex: 1, display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(170px, 1fr))", gap: 6 }}>
                  <input className="ba-input" aria-label={`Contact ${i + 1} name`} placeholder="Name" maxLength={100} value={c.name} onChange={e => upd({ name: e.target.value })} />
                  <input className="ba-input" aria-label={`Contact ${i + 1} role`} placeholder="Role" maxLength={100} value={c.role} onChange={e => upd({ role: e.target.value })} />
                  <input className="ba-input" aria-label={`Contact ${i + 1} phone`} placeholder="Phone" inputMode="tel" maxLength={50} value={c.phone} onChange={e => upd({ phone: e.target.value })} />
                  <input className="ba-input" aria-label={`Contact ${i + 1} email`} placeholder="Email" inputMode="email" maxLength={255} value={c.email} onChange={e => upd({ email: e.target.value })} />
                  <input className="ba-input" aria-label={`Contact ${i + 1} when`} placeholder="When to call (for example urgent, after hours)" maxLength={200} value={c.when} onChange={e => upd({ when: e.target.value })} />
                </div>
                <Button size="sm" variant="ghost" aria-label={`Remove contact ${i + 1}`} onClick={() => set({ contacts: form.contacts.filter((_, k) => k !== i) })}><Trash2 size={14} /></Button>
              </div>
            )
          })}
          <Button size="sm" disabled={form.contacts.length >= MAX_CONTACTS} onClick={() => set({ contacts: [...form.contacts, emptyContact()] })}><Plus size={14} /> Add a contact</Button>

          {problem && <p className="ba-hint" style={{ color: "var(--hf-danger-text)", marginTop: 12 }}>{problem}</p>}
          <div className="ba-row-flex" style={{ gap: 8, marginTop: 16, flexWrap: "wrap" }}>
            <Button busy={busy === "save"} disabled={problem !== null || !changed} onClick={save}>Save draft</Button>
            {(!open || canSendRulebook(open.status)) && (
              <Button variant="primary" busy={busy === "send"} disabled={rulebookSendError(form) !== null} onClick={send}>
                {changed || !open ? "Save and send to the client" : "Send to the client"}
              </Button>
            )}
          </div>
          {rulebookSendError(form) && !problem && <p className="ba-hint">To send: {rulebookSendError(form)}</p>}
        </div>
      ) : (
        <ReadOnly r={open ?? approved} />
      )}

      {canSetup && open && canWithdrawRulebook(open.status) && (
        <div style={{ marginTop: 12 }}><Button busy={busy === "withdraw"} onClick={() => run("withdraw", () => bookingAgencyApi.withdrawRulebook(client.id), () => "Taken back. You can change it again.")}>Take it back to change it</Button></div>
      )}

      {canManage && open && canAgreeRulebook(open.status) && (
        <div className="ba-card" style={{ padding: 14, marginTop: 14 }}>
          {!agreeing ? (
            <Button variant="ghost" onClick={() => setAgreeing(true)}>The client agreed outside the portal</Button>
          ) : (
            <>
              <Field label="How did they agree?" hint="For example: Agreed by phone with Thandi on 14 December. This is kept with the version.">
                <input className="ba-input" value={agreeNote} maxLength={1000} onChange={e => setAgreeNote(e.target.value)} />
              </Field>
              <p className="ba-hint">This makes version {open.version} the one agents follow, as saved. Unsaved changes on this screen are not included.</p>
              <div className="ba-row-flex" style={{ gap: 8 }}>
                <Button variant="primary" busy={busy === "agree"} disabled={agreeNote.trim().length < 3 || changed || rulebookSendError(saved) !== null}
                  onClick={() => run("agree", () => bookingAgencyApi.agreeRulebook(client.id, agreeNote.trim()), r => `Version ${r.version} is now the rulebook`)}>Record as agreed</Button>
                <Button variant="ghost" onClick={() => { setAgreeing(false); setAgreeNote("") }}>Cancel</Button>
              </div>
              {changed && <p className="ba-hint">Save your changes first.</p>}
            </>
          )}
        </div>
      )}

      {data.history.length > 1 && (
        <div style={{ marginTop: 18 }}>
          <div className="ba-h3">Earlier versions</div>
          <div className="ba-list">
            {data.history.map(h => (
              <div key={h.id} className="ba-li">
                <span className="ba-li-title">Version {h.version}</span>
                <Badge tone={h.status === "APPROVED" ? "success" : "neutral"}>{statusLabel(h.status)}</Badge>
                <span className="ba-li-sub">{h.decidedAt ? decisionLine(h, fmtDT) : `Updated ${fmtDT(h.updatedAt)}`}</span>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}

export function ReadOnly({ r }: { r: Rulebook | null }) {
  if (!r) return <div className="ba-card"><EmptyState icon={<BookOpen size={32} />} title="No rulebook yet" text="Write one so every agent greets and handles this client the same way." /></div>
  return (
    <div className="ba-card" style={{ padding: 16 }}>
      <Block title="Greeting" text={r.greeting} />
      <Block title="Closing" text={r.closing} />
      <Block title="Booking rules" text={r.bookingRules} />
      {r.faqs.length > 0 && <><div className="ba-h3" style={{ margin: "12px 0 4px" }}>Questions callers ask</div>
        {r.faqs.map((f, i) => <div key={i} style={{ marginBottom: 8 }}><b>{f.question}</b><div style={{ whiteSpace: "pre-wrap" }}>{f.answer}</div></div>)}</>}
      {r.contacts.length > 0 && <><div className="ba-h3" style={{ margin: "12px 0 4px" }}>Who to call, and when</div>
        {r.contacts.map((c, i) => <div key={i} style={{ marginBottom: 6 }}><b>{c.name}</b>{c.role ? `, ${c.role}` : ""}<div className="ba-li-sub">{[c.phone, c.email, c.when].filter(Boolean).join(" · ")}</div></div>)}</>}
    </div>
  )
}

function Block({ title, text }: { title: string; text: string }) {
  if (!text) return null
  return <div style={{ marginBottom: 10 }}><div className="ba-h3" style={{ marginBottom: 2 }}>{title}</div><div style={{ whiteSpace: "pre-wrap" }}>{text}</div></div>
}
