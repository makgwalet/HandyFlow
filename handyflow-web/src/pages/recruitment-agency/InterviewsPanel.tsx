// src/pages/recruitment-agency/InterviewsPanel.tsx
//
// Interviews booked for candidates on a role, and the plain log of what has been said to a candidate. Interviews are
// booked on the role (only for people already being considered), and show on the candidate's page too. The message log
// is a short note of each call, email or message, kept so anyone picking up the candidate knows where things stand.
import { useEffect, useState } from "react"
import { Card } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import {
  INTERVIEW_KIND_LABEL, MESSAGE_CHANNEL_LABEL,
  type Application, type CandidateMessage, type Interview, type InterviewKind, type MessageChannel,
} from "../../types/recruitmentAgency.types"
import {
  BORDER, FAINT, INK, MUTED, Empty, ErrorBox, Field, Modal, ModalActions, btnPrimary, btnSecondary, inputStyle,
} from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const when = (iso: string) => new Date(iso).toLocaleString("en-ZA", { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })

/** What a date-time box holds (local time, no zone) turned into the instant the server stores. */
const toInstant = (local: string) => (local ? new Date(local).toISOString() : "")
/** The instant turned back into what a date-time box wants to show. */
const toLocalInput = (iso: string) => {
  const d = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, "0")
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const STATUS_TONE: Record<string, { c: string; bg: string; label: string }> = {
  SCHEDULED: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)", label: "Booked" },
  DONE: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Done" },
  CANCELLED: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)", label: "Cancelled" },
  NO_SHOW: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", label: "No-show" },
}

function StatusPill({ status }: { status: string }) {
  const t = STATUS_TONE[status] ?? STATUS_TONE.SCHEDULED
  return <span style={{ background: t.bg, color: t.c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700, whiteSpace: "nowrap" }}>{t.label}</span>
}

// ── On a role ────────────────────────────────────────────────────────────────

export function RoleInterviewsPanel({ requisitionId, open }: { requisitionId: string; open: boolean }) {
  const [items, setItems] = useState<Interview[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [booking, setBooking] = useState<Interview | "new" | null>(null)
  const [closing, setClosing] = useState<{ interview: Interview; outcome: "done" | "cancel" | "no-show" } | null>(null)

  const [inviting, setInviting] = useState<string | null>(null)
  const [notice, setNotice] = useState("")

  const sendInvite = async (i: Interview) => {
    setInviting(i.id); setError(""); setNotice("")
    try { await recruitmentAgencyApi.sendInterviewInvite(i.id); setNotice(`Invite emailed to ${i.candidateName}.`); refetch() }
    catch (e: any) { setError(msg(e, "Could not send the invite")) }
    finally { setInviting(null) }
  }

  const sendSms = async (i: Interview) => {
    setInviting(i.id); setError(""); setNotice("")
    try { await recruitmentAgencyApi.sendInterviewSms(i.id); setNotice(`Text sent to ${i.candidateName}.`); refetch() }
    catch (e: any) { setError(msg(e, "Could not send the text")) }
    finally { setInviting(null) }
  }

  const refetch = () => {
    recruitmentAgencyApi.getRoleInterviews(requisitionId).then(setItems).catch(e => setError(msg(e, "Could not load the interviews"))).finally(() => setLoading(false))
  }
  useEffect(() => { setLoading(true); refetch() }, [requisitionId])

  return (
    <div style={{ marginBottom: 22 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
        <h3 style={{ fontSize: 13.5, fontWeight: 800, color: INK, margin: 0 }}>Interviews <span style={{ fontWeight: 500, color: FAINT }}>({items.filter(i => i.status === "SCHEDULED").length} booked)</span></h3>
        <button onClick={() => setBooking("new")} disabled={!open} style={btnPrimary}>+ Book interview</button>
      </div>
      {error && <ErrorBox text={error} />}
      {notice && <div role="status" style={{ fontSize: 12.5, color: "var(--hf-success-text-strong)", marginBottom: 8 }}>{notice}</div>}
      {loading ? <Empty text="Loading…" /> : items.length === 0 ? (
        <div style={{ color: FAINT, fontSize: 12.5, padding: "8px 0" }}>No interviews yet. Book one for anyone being considered for this role.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
          {items.map(i => <InterviewRow key={i.id} interview={i} showRole={false}
            onMove={() => setBooking(i)} onClose={outcome => setClosing({ interview: i, outcome })}
            onInvite={() => sendInvite(i)} onSms={() => sendSms(i)} inviting={inviting === i.id} />)}
        </div>
      )}
      {booking && <BookInterviewModal requisitionId={requisitionId} existing={booking === "new" ? null : booking} onClose={() => setBooking(null)} onSaved={() => { setBooking(null); refetch() }} />}
      {closing && <CloseInterviewModal interview={closing.interview} outcome={closing.outcome} onClose={() => setClosing(null)} onSaved={() => { setClosing(null); refetch() }} />}
    </div>
  )
}

function InterviewRow({ interview: i, showRole, onMove, onClose, onInvite, onSms, inviting }: {
  interview: Interview; showRole: boolean; onMove?: () => void; onClose?: (outcome: "done" | "cancel" | "no-show") => void
  onInvite?: () => void; onSms?: () => void; inviting?: boolean
}) {
  const booked = i.status === "SCHEDULED"
  return (
    <div style={{ padding: "10px 14px", background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, opacity: booked || i.status === "DONE" ? 1 : 0.65 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
        <div>
          <span style={{ fontWeight: 700, fontSize: 13, color: INK }}>{showRole ? i.roleTitle : i.candidateName}</span>
          <span style={{ fontSize: 12, color: MUTED }}> · {when(i.scheduledAt)} · {i.durationMinutes} min · {INTERVIEW_KIND_LABEL[i.kind]}{i.round > 1 ? ` · round ${i.round}` : ""}</span>
        </div>
        <StatusPill status={i.status} />
      </div>
      {(i.location || i.interviewer) && (
        <div style={{ fontSize: 12, color: MUTED, marginTop: 3 }}>{[i.interviewer && `With ${i.interviewer}`, i.location].filter(Boolean).join(" · ")}</div>
      )}
      {i.outcomeNotes && <div style={{ fontSize: 12, color: INK, marginTop: 3 }}>{i.outcomeNotes}</div>}
      {booked && (
        <div style={{ fontSize: 11.5, color: FAINT, marginTop: 3 }}>
          {i.inviteSentAt ? `Invite emailed ${when(i.inviteSentAt)}${i.reminderSentAt ? ` · reminder sent ${when(i.reminderSentAt)}` : " · a reminder goes the day before"}` : i.candidateHasEmail ? "The candidate has not been emailed" : "No email address for this candidate"}
        </div>
      )}
      {booked && (i.candidateResponse || i.smsSentAt) && (
        <div style={{ fontSize: 11.5, marginTop: 3, color: i.candidateResponse === "DECLINED" ? "var(--hf-danger-text)" : FAINT, fontWeight: i.candidateResponse ? 600 : 400 }}>
          {i.candidateResponse === "CONFIRMED" && `Candidate confirmed ${when(i.candidateResponseAt!)}`}
          {i.candidateResponse === "DECLINED" && `Candidate cannot make it (${when(i.candidateResponseAt!)})${i.candidateResponseNote ? `: "${i.candidateResponseNote}"` : ""}. Move or cancel the interview.`}
          {!i.candidateResponse && i.smsSentAt && `Texted ${when(i.smsSentAt)} · no answer yet`}
        </div>
      )}
      {booked && !i.candidateResponse && i.inviteSentAt && !i.smsSentAt && (
        <div style={{ fontSize: 11.5, color: FAINT, marginTop: 3 }}>No answer from the candidate yet</div>
      )}
      {booked && onMove && onClose && (
        <div style={{ display: "flex", gap: 6, marginTop: 8, flexWrap: "wrap" }}>
          {onInvite && i.candidateHasEmail && <button onClick={onInvite} disabled={inviting} style={btnSecondary}>{inviting ? "Sending…" : i.inviteSentAt ? "Resend invite" : "Email invite"}</button>}
          {onSms && i.candidateHasPhone && <button onClick={onSms} disabled={inviting} style={btnSecondary}>{i.smsSentAt ? "Text again" : "Send text"}</button>}
          <button onClick={onMove} style={btnSecondary}>Move</button>
          <button onClick={() => onClose("done")} style={btnSecondary}>Done</button>
          <button onClick={() => onClose("no-show")} style={{ ...btnSecondary, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>No-show</button>
          <button onClick={() => onClose("cancel")} style={{ ...btnSecondary, color: MUTED, borderColor: BORDER }}>Cancel</button>
        </div>
      )}
    </div>
  )
}

function BookInterviewModal({ requisitionId, existing, onClose, onSaved }: { requisitionId: string; existing: Interview | null; onClose: () => void; onSaved: () => void }) {
  const [people, setPeople] = useState<Application[]>([])
  const [candidateId, setCandidateId] = useState(existing?.candidateId ?? "")
  const [kind, setKind] = useState<InterviewKind>(existing?.kind ?? "VIDEO")
  const [at, setAt] = useState(existing ? toLocalInput(existing.scheduledAt) : "")
  const [minutes, setMinutes] = useState(String(existing?.durationMinutes ?? 60))
  const [round, setRound] = useState("1")
  const [location, setLocation] = useState(existing?.location ?? "")
  const [interviewer, setInterviewer] = useState(existing?.interviewer ?? "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const [clashes, setClashes] = useState<string[]>([])
  const [emailNote, setEmailNote] = useState("")
  const [email, setEmail] = useState(true)

  useEffect(() => {
    if (existing) return
    recruitmentAgencyApi.getApplications(requisitionId)
      .then(a => setPeople(a.filter(x => !["REJECTED", "WITHDRAWN"].includes(x.stage))))
      .catch(() => setPeople([]))
  }, [requisitionId, existing])

  const save = async () => {
    if (!existing && !candidateId) { setError("Pick who the interview is for"); return }
    if (!at) { setError("Say when the interview is"); return }
    setSaving(true); setError("")
    try {
      const common = { kind, scheduledAt: toInstant(at), durationMinutes: Number(minutes) || undefined, location: location || undefined, interviewer: interviewer || undefined }
      const res = existing
        ? await recruitmentAgencyApi.rescheduleInterview(existing.id, { ...common, notifyCandidate: email })
        : await recruitmentAgencyApi.bookInterview(requisitionId, { ...common, candidateId, round: Number(round) || 1, sendInvite: email })
      if (res.clashes.length > 0 || res.emailNote) { setClashes(res.clashes); setEmailNote(res.emailNote ?? ""); setSaving(false); return }
      onSaved()
    } catch (e: any) { setError(msg(e, "Could not save the interview")); setSaving(false) }
  }

  if (clashes.length > 0 || emailNote) {
    return (
      <Modal title={clashes.length > 0 ? "Saved, with a clash" : "Saved"} onClose={onSaved}>
        <p style={{ fontSize: 13, color: INK, marginTop: 0 }}>The interview is saved.</p>
        {emailNote && <p style={{ fontSize: 13, color: INK }}>{emailNote}.</p>}
        {clashes.length > 0 && <p style={{ fontSize: 13, color: INK }}>This person already has another interview at the same time:</p>}
        <ul style={{ fontSize: 12.5, color: MUTED, paddingLeft: 18 }}>{clashes.map((c, i) => <li key={i}>{c}</li>)}</ul>
        <div style={{ display: "flex", justifyContent: "flex-end" }}><button onClick={onSaved} style={btnPrimary}>OK</button></div>
      </Modal>
    )
  }

  return (
    <Modal title={existing ? `Move interview: ${existing.candidateName}` : "Book an interview"} onClose={onClose}>
      {error && <ErrorBox text={error} />}
      {!existing && (
        <Field label="Who is it for">
          <select value={candidateId} onChange={e => setCandidateId(e.target.value)} style={inputStyle}>
            <option value="">Choose a candidate…</option>
            {people.map(p => <option key={p.id} value={p.candidateId}>{p.candidateName}{p.candidateTitle ? ` · ${p.candidateTitle}` : ""}</option>)}
          </select>
          {people.length === 0 && <div style={{ fontSize: 11.5, color: FAINT, marginTop: 4 }}>Add a candidate to this role first.</div>}
        </Field>
      )}
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="When"><input type="datetime-local" value={at} onChange={e => setAt(e.target.value)} style={inputStyle} /></Field>
        <Field label="Minutes"><input type="number" min={15} max={480} step={15} value={minutes} onChange={e => setMinutes(e.target.value)} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="How">
          <select value={kind} onChange={e => setKind(e.target.value as InterviewKind)} style={inputStyle}>
            {(Object.keys(INTERVIEW_KIND_LABEL) as InterviewKind[]).map(k => <option key={k} value={k}>{INTERVIEW_KIND_LABEL[k]}</option>)}
          </select>
        </Field>
        {!existing && <Field label="Round"><input type="number" min={1} max={10} value={round} onChange={e => setRound(e.target.value)} style={inputStyle} /></Field>}
      </div>
      <Field label={kind === "VIDEO" ? "Meeting link" : kind === "PHONE" ? "Number to call" : "Address"}>
        <input value={location} onChange={e => setLocation(e.target.value)} style={inputStyle} maxLength={300} />
      </Field>
      <Field label="Interviewer (optional)"><input value={interviewer} onChange={e => setInterviewer(e.target.value)} style={inputStyle} maxLength={200} /></Field>
      <label style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 12.5, color: INK, marginBottom: 12 }}>
        <input type="checkbox" checked={email} onChange={e => setEmail(e.target.checked)} style={{ marginTop: 2 }} />
        <span>{existing ? "Email the candidate the new time" : "Email the candidate an invite"}
          <span style={{ display: "block", fontSize: 11.5, color: MUTED }}>It includes a calendar file, and a reminder goes the day before. The client is not named.</span></span>
      </label>
      <ModalActions onClose={onClose} onSubmit={save} saving={saving} submitLabel={existing ? "Move interview" : "Book interview"} />
    </Modal>
  )
}

const OUTCOME_COPY = {
  done: { title: "Mark interview as done", label: "How did it go? (optional)", submit: "Mark done" },
  "no-show": { title: "Mark as no-show", label: "Anything to note? (optional)", submit: "Mark no-show" },
  cancel: { title: "Cancel interview", label: "Why was it cancelled? (optional)", submit: "Cancel interview" },
} as const

function CloseInterviewModal({ interview, outcome, onClose, onSaved }: { interview: Interview; outcome: "done" | "cancel" | "no-show"; onClose: () => void; onSaved: () => void }) {
  const [notes, setNotes] = useState("")
  const [tell, setTell] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const copy = OUTCOME_COPY[outcome]

  const save = async () => {
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.finishInterview(interview.id, outcome, notes || undefined, tell); onSaved() }
    catch (e: any) { setError(msg(e, "That did not work")); setSaving(false) }
  }

  return (
    <Modal title={`${copy.title}: ${interview.candidateName}`} onClose={onClose}>
      {error && <ErrorBox text={error} />}
      <Field label={copy.label}><textarea value={notes} onChange={e => setNotes(e.target.value)} rows={4} style={{ ...inputStyle, resize: "vertical" }} /></Field>
      {outcome === "cancel" && interview.inviteSentAt && (
        <label style={{ display: "flex", gap: 8, fontSize: 12.5, color: INK, marginBottom: 12 }}>
          <input type="checkbox" checked={tell} onChange={e => setTell(e.target.checked)} /> Email the candidate that it is cancelled
        </label>
      )}
      <ModalActions onClose={onClose} onSubmit={save} saving={saving} submitLabel={copy.submit} />
    </Modal>
  )
}

// ── On a candidate ───────────────────────────────────────────────────────────

export function CandidateInterviewsCard({ candidateId }: { candidateId: string }) {
  const [items, setItems] = useState<Interview[] | null>(null)
  const [error, setError] = useState("")

  useEffect(() => {
    let live = true
    recruitmentAgencyApi.getCandidateInterviews(candidateId)
      .then(r => { if (live) setItems(r) })
      .catch(e => { if (live) setError(msg(e, "Could not load the interviews")) })
    return () => { live = false }
  }, [candidateId])

  return (
    <Card title="Interviews">
      {error ? <ErrorBox text={error} /> : !items ? <Empty text="Loading…" /> : items.length === 0
        ? <div style={{ fontSize: 12.5, color: MUTED }}>No interviews yet. Book one from the role.</div>
        : <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>{items.map(i => <InterviewRow key={i.id} interview={i} showRole />)}</div>}
    </Card>
  )
}

export function CandidateMessagesCard({ candidateId, canLog }: { candidateId: string; canLog: boolean }) {
  const [items, setItems] = useState<CandidateMessage[] | null>(null)
  const [error, setError] = useState("")
  const [adding, setAdding] = useState(false)

  const load = () => {
    recruitmentAgencyApi.getCandidateMessages(candidateId).then(setItems).catch(e => setError(msg(e, "Could not load the messages")))
  }
  useEffect(load, [candidateId])

  return (
    <Card title="Messages and calls">
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
        <span style={{ fontSize: 12, color: MUTED }}>A short note of each call, email or message, so anyone can pick up where you left off.</span>
        {canLog && <button onClick={() => setAdding(true)} style={btnPrimary}>+ Log</button>}
      </div>
      {error ? <ErrorBox text={error} /> : !items ? <Empty text="Loading…" /> : items.length === 0
        ? <div style={{ fontSize: 12.5, color: MUTED }}>Nothing logged yet.</div>
        : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {items.map(m => (
              <div key={m.id} style={{ fontSize: 12.5, borderLeft: `3px solid ${m.direction === "SENT" ? "var(--hf-primary)" : BORDER}`, paddingLeft: 10 }}>
                <div style={{ color: MUTED, fontSize: 11.5 }}>
                  {when(m.occurredAt)} · {m.direction === "SENT" ? "To them" : "From them"} · {MESSAGE_CHANNEL_LABEL[m.channel]}
                  {m.roleTitle && ` · ${m.roleTitle}`}{m.loggedBy && ` · ${m.loggedBy}`}
                </div>
                <div style={{ color: INK, marginTop: 2, whiteSpace: "pre-wrap" }}>{m.summary}</div>
              </div>
            ))}
          </div>
        )}
      {adding && <LogMessageModal candidateId={candidateId} onClose={() => setAdding(false)} onSaved={() => { setAdding(false); load() }} />}
    </Card>
  )
}

function LogMessageModal({ candidateId, onClose, onSaved }: { candidateId: string; onClose: () => void; onSaved: () => void }) {
  const [channel, setChannel] = useState<MessageChannel>("PHONE")
  const [direction, setDirection] = useState<"SENT" | "RECEIVED">("SENT")
  const [summary, setSummary] = useState("")
  const [at, setAt] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const save = async () => {
    if (!summary.trim()) { setError("Say what was discussed"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.logCandidateMessage(candidateId, { channel, direction, summary, occurredAt: at ? toInstant(at) : undefined })
      onSaved()
    } catch (e: any) { setError(msg(e, "Could not log this")); setSaving(false) }
  }

  return (
    <Modal title="Log a call or message" onClose={onClose}>
      {error && <ErrorBox text={error} />}
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="How">
          <select value={channel} onChange={e => setChannel(e.target.value as MessageChannel)} style={inputStyle}>
            {(Object.keys(MESSAGE_CHANNEL_LABEL) as MessageChannel[]).map(c => <option key={c} value={c}>{MESSAGE_CHANNEL_LABEL[c]}</option>)}
          </select>
        </Field>
        <Field label="Which way">
          <select value={direction} onChange={e => setDirection(e.target.value as "SENT" | "RECEIVED")} style={inputStyle}>
            <option value="SENT">We contacted them</option>
            <option value="RECEIVED">They contacted us</option>
          </select>
        </Field>
      </div>
      <Field label="What was said"><textarea value={summary} onChange={e => setSummary(e.target.value)} rows={4} maxLength={2000} style={{ ...inputStyle, resize: "vertical" }} /></Field>
      <Field label="When (leave empty for now)"><input type="datetime-local" value={at} onChange={e => setAt(e.target.value)} style={inputStyle} /></Field>
      <ModalActions onClose={onClose} onSubmit={save} saving={saving} submitLabel="Log" />
    </Modal>
  )
}
