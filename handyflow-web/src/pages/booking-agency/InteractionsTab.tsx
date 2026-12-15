import { useCallback, useEffect, useState } from "react"
import { PhoneCall } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Badge, Button, EmptyState, Field, Skeleton, errorText, fmtDT } from "./agencyUi"
import { useAgencyAccess } from "./access"
import {
  CHANNELS, MAX_NOTES, OUTCOMES, channelLabel, durationLabel, emptyInteractionForm, interactionFormError, interactionRequest, outcomeLabel, summaryLine,
  type InteractionForm,
} from "./interactions.logic"
import type { AgencyInteraction, BookAgencyClient, InteractionSummary } from "../../types/bookingAgency.types"

const thisMonth = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}` }

/** Every contact the agency handled for this client. It cannot be edited afterwards, so what is logged is what is billed and reported. */
export function InteractionsTab({ client, onNotice, startWith }: { client: BookAgencyClient; onNotice: (m: string) => void; /** Opens the form with these values already filled in (the console passes the booking just made). */ startWith?: Partial<InteractionForm> }) {
  const { canBook } = useAgencyAccess()
  const [month, setMonth] = useState(thisMonth())
  const [rows, setRows] = useState<AgencyInteraction[]>([])
  const [summary, setSummary] = useState<InteractionSummary | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [form, setForm] = useState<InteractionForm>(() => ({ ...emptyInteractionForm(), ...startWith }))
  const [saving, setSaving] = useState(false)
  const [open, setOpen] = useState(!!startWith)

  const load = useCallback(() => {
    Promise.all([bookingAgencyApi.getInteractions(client.id, month), bookingAgencyApi.getInteractionSummary(client.id, month)])
      .then(([r, s]) => { setRows(r); setSummary(s); setError("") })
      .catch(e => setError(errorText(e, "Could not load the log")))
      .finally(() => setLoading(false))
  }, [client.id, month])
  useEffect(() => { setLoading(true); load() }, [load])

  const set = (patch: Partial<InteractionForm>) => setForm(f => ({ ...f, ...patch }))
  const problem = interactionFormError(form)

  const save = async () => {
    if (problem) return
    setSaving(true); setError("")
    try {
      await bookingAgencyApi.logInteraction(client.id, interactionRequest(form))
      onNotice("Logged")
      setForm(emptyInteractionForm()); setOpen(false)
      if (month !== thisMonth()) setMonth(thisMonth()); else load()
    } catch (e) { setError(errorText(e, "Could not log the contact")) } finally { setSaving(false) }
  }

  return (
    <div style={{ maxWidth: 900 }}>
      <div className="ba-h2">Interaction log</div>
      <p className="ba-sub" style={{ marginBottom: 12 }}>
        Log each call, chat or email you handle for {client.tradingName}. An entry cannot be changed or deleted afterwards, because it is what the client is billed and reported on.
      </p>
      {error && <Alert>{error}</Alert>}

      <div className="ba-row-flex" style={{ gap: 12, marginBottom: 12, flexWrap: "wrap" }}>
        <Field label="Month" grow={false}><input className="ba-input" type="month" value={month} max={thisMonth()} onChange={e => e.target.value && setMonth(e.target.value)} /></Field>
        <div style={{ flex: 1 }} />
        {canBook && !open && <Button variant="primary" onClick={() => setOpen(true)}>Log a contact</Button>}
      </div>
      {summary && <p className="ba-hint" style={{ marginBottom: 12 }}>{summaryLine(summary)}</p>}

      {canBook && open && (
        <div className="ba-card" style={{ padding: 16, marginBottom: 16 }}>
          <div className="ba-row-flex" style={{ gap: 12, flexWrap: "wrap" }}>
            <Field label="How it came in">
              <select className="ba-select" value={form.channel} onChange={e => set({ channel: e.target.value as InteractionForm["channel"] })}>
                {CHANNELS.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
              </select>
            </Field>
            <Field label="Direction">
              <select className="ba-select" value={form.direction} onChange={e => set({ direction: e.target.value as "IN" | "OUT" })}>
                <option value="IN">Incoming</option><option value="OUT">Outgoing</option>
              </select>
            </Field>
            <Field label="What came of it">
              <select className="ba-select" value={form.outcome} onChange={e => set({ outcome: e.target.value as InteractionForm["outcome"] })}>
                <option value="">Choose</option>
                {OUTCOMES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
              </select>
            </Field>
          </div>
          <div className="ba-row-flex" style={{ gap: 12, flexWrap: "wrap" }}>
            <Field label="Caller's name (optional)"><input className="ba-input" value={form.callerName} maxLength={200} onChange={e => set({ callerName: e.target.value })} /></Field>
            <Field label="Phone (optional)"><input className="ba-input" inputMode="tel" value={form.callerPhone} maxLength={50} onChange={e => set({ callerPhone: e.target.value })} /></Field>
          </div>
          <div className="ba-row-flex" style={{ gap: 12, flexWrap: "wrap" }}>
            <Field label="Started"><input className="ba-input" type="datetime-local" value={form.startedLocal} onChange={e => set({ startedLocal: e.target.value })} /></Field>
            <Field label="Minutes (optional)"><input className="ba-input" inputMode="numeric" value={form.minutes} onChange={e => set({ minutes: e.target.value })} /></Field>
          </div>
          <Field label="Notes (optional)" hint={`${form.notes.trim().length} of ${MAX_NOTES}`}>
            <textarea className="ba-textarea" value={form.notes} onChange={e => set({ notes: e.target.value })} />
          </Field>
          {problem && form.outcome !== "" && <p className="ba-hint" style={{ color: "var(--hf-danger-text)" }}>{problem}</p>}
          <div className="ba-row-flex" style={{ gap: 8 }}>
            <Button variant="primary" busy={saving} disabled={problem !== null} onClick={save}>Log it</Button>
            <Button variant="ghost" onClick={() => { setOpen(false); setForm(emptyInteractionForm()) }}>Cancel</Button>
          </div>
        </div>
      )}

      {loading ? <Skeleton rows={3} /> : rows.length === 0 ? (
        <div className="ba-card"><EmptyState icon={<PhoneCall size={32} />} title="Nothing logged this month" text="Contacts you log for this client will be listed here." /></div>
      ) : (
        <div className="ba-list">
          {rows.map(r => (
            <div className="ba-li" key={r.id} style={{ alignItems: "flex-start" }}>
              <div style={{ flex: 1 }}>
                <div className="ba-row-flex" style={{ gap: 8, flexWrap: "wrap" }}>
                  <span className="ba-li-title">{channelLabel(r.channel)} {r.direction === "IN" ? "in" : "out"}</span>
                  <Badge tone={r.outcome === "SPAM" ? "neutral" : r.outcome === "BOOKED" ? "success" : "info"}>{outcomeLabel(r.outcome)}</Badge>
                  <span className="ba-li-sub">{durationLabel(r.durationSeconds)}</span>
                </div>
                <div className="ba-li-sub">
                  {fmtDT(r.startedAt)}{r.callerName ? ` · ${r.callerName}` : ""}{r.callerPhone ? ` · ${r.callerPhone}` : ""}{r.agentName ? ` · logged by ${r.agentName}` : ""}
                </div>
                {r.notes && <p style={{ whiteSpace: "pre-wrap", margin: "6px 0 0" }}>{r.notes}</p>}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
