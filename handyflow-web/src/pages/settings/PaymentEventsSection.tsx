// "Payment notifications": endpoints for payment providers, and the queue of events received (patches 1013 and 1014).
// The token and secret are shown once, in a window, and are dropped from memory when it is closed.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import {
  APPROVAL_NOTE, CLOSE_NOTE, BODY_CLEARED_NOTE, MAPPING_NOTE, PROPOSAL_NOTE, mappingBody, mappingForm, mappingProblem, proposalTone, APPLY_NOTE, canApplyEvent, type MappingForm, MATCH_NOTE, matchSummaryText, matchText, type MatchSummary, EMPTY_FORM, INTAKE_NOTE, PAYMENT_EVENTS_URL, QUEUE_VIEWS, ROTATE_NOTE, SECRET_NOTE, TIMESTAMPED, canApprove, canChange, canRevoke, closeProblem, endpointState, endpointBody, endpointProblem,
  eventsUrl, handlingLabel, handlingTone, isOpen, receivePath, schemeLabel, type CreatedEndpoint, type EndpointForm, type EndpointView, type EventDetail, type EventRow,
} from "./paymentEvents.logic"

const unwrap = <T,>(r: any): T => r?.data?.data ?? r?.data
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", width: "100%", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, fontSize: 12.5, fontWeight: 600, cursor: "pointer", border: "1px solid var(--hf-border)", background: "var(--hf-surface)" }
const primary: React.CSSProperties = { ...btn, background: "var(--hf-primary)", color: "#fff", borderColor: "var(--hf-primary)" }
const TONE = { ok: "var(--hf-success-text-strong)", warn: "var(--hf-warning-text)", bad: "var(--hf-danger-text)", muted: "var(--hf-text-muted)" } as const
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback
const day = (iso?: string | null) => iso ? new Date(iso).toLocaleString("en-ZA", { timeZone: "Africa/Johannesburg", dateStyle: "medium", timeStyle: "short" }) : "—"

type Panel = { kind: "rotate" | "revoke"; ep: EndpointView } | null

export default function PaymentEventsSection() {
  const canManage = usePermission("PAYMENT_EVENTS_MANAGE")
  const canApproveRight = usePermission("PAYMENT_EVENTS_APPROVE")
  const qc = useQueryClient()
  const epKey = ["payment-event-endpoints"]
  const [view, setView] = useState("")
  const endpoints = useQuery<EndpointView[]>({ queryKey: epKey, retry: false, enabled: canManage, queryFn: async () => unwrap<EndpointView[]>(await apiClient.get(`${PAYMENT_EVENTS_URL}/endpoints`)) })
  const events = useQuery<EventRow[]>({ queryKey: ["payment-events", view], retry: false, enabled: canManage, queryFn: async () => unwrap<EventRow[]>(await apiClient.get(eventsUrl(view))) })
  const [form, setForm] = useState<EndpointForm | null>(null)
  const [panel, setPanel] = useState<Panel>(null)
  const [mapEp, setMapEp] = useState<EndpointView | null>(null)
  const [secret, setSecret] = useState<CreatedEndpoint | null>(null)
  const [openId, setOpenId] = useState<string | null>(null)
  const [error, setError] = useState("")
  const refresh = () => { qc.invalidateQueries({ queryKey: epKey }); qc.invalidateQueries({ queryKey: ["payment-events"] }) }

  const create = useMutation({
    mutationFn: async (f: EndpointForm) => unwrap<CreatedEndpoint>(await apiClient.post(`${PAYMENT_EVENTS_URL}/endpoints`, endpointBody(f))),
    onSuccess: c => { setError(""); setForm(null); setSecret(c); refresh() }, onError: e => setError(errText(e, "The endpoint could not be made.")),
  })
  const rotate = useMutation({
    mutationFn: async (ep: EndpointView) => unwrap<CreatedEndpoint>(await apiClient.post(`${PAYMENT_EVENTS_URL}/endpoints/${ep.id}/rotate-secret`)),
    onSuccess: c => { setError(""); setPanel(null); setSecret(c); refresh() }, onError: e => setError(errText(e, "The new secret could not be asked for.")),
  })
  const approve = useMutation({
    mutationFn: async (ep: EndpointView) => apiClient.post(`${PAYMENT_EVENTS_URL}/endpoints/${ep.id}/approve`),
    onSuccess: () => { setError(""); refresh() }, onError: e => setError(errText(e, "It could not be approved.")),
  })
  const [matchMsg, setMatchMsg] = useState("")
  const matchNow = useMutation({
    mutationFn: async () => unwrap<MatchSummary>(await apiClient.post(`${PAYMENT_EVENTS_URL}/events/match`)),
    onSuccess: r => { setError(""); setMatchMsg(matchSummaryText(r)); refresh() }, onError: e => { setMatchMsg(""); setError(errText(e, "Matching could not be run.")) },
  })
  const revoke = useMutation({
    mutationFn: async (ep: EndpointView) => apiClient.post(`${PAYMENT_EVENTS_URL}/endpoints/${ep.id}/revoke`),
    onSuccess: () => { setError(""); setPanel(null); refresh() }, onError: e => setError(errText(e, "The endpoint could not be revoked.")),
  })

  if (!canManage) return null
  const eps = Array.isArray(endpoints.data) ? endpoints.data : []
  const evs = Array.isArray(events.data) ? events.data : []
  const problem = form ? endpointProblem(form) : null
  const ts = form?.scheme === TIMESTAMPED
  return (
    <section aria-label="Payment notifications">
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>{INTAKE_NOTE}</div>
      {error && <div role="alert" style={{ fontSize: 12, color: TONE.bad, marginBottom: 6 }}>{error}</div>}

      <div style={{ fontSize: 13, fontWeight: 700, margin: "6px 0" }}>Endpoints</div>
      {endpoints.isError && <div role="alert" style={{ fontSize: 12, color: TONE.bad }}>The endpoints could not be loaded.</div>}
      {eps.length === 0 && !endpoints.isLoading && !endpoints.isError && <div style={{ fontSize: 13 }}>No endpoints yet.</div>}
      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
        {eps.map(ep => (
          <div key={ep.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 12px", fontSize: 13 }}>
            <div style={{ display: "flex", justifyContent: "space-between", gap: 8, flexWrap: "wrap" }}>
              <span><strong>{ep.label}</strong> · {ep.provider} · <code>{ep.tokenPrefix}</code></span>
              <span style={{ color: TONE[endpointState(ep).tone], fontWeight: 600 }}>{endpointState(ep).label}</span>
            </div>
            <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "4px 0" }}>
              {schemeLabel(ep.scheme)} · signature in {ep.signatureHeader}{ep.timestampHeader ? `, time in ${ep.timestampHeader}` : ""} · event ID at {ep.eventIdPath}
              {" · "}Last received: {ep.lastReceivedAt ? day(ep.lastReceivedAt) : "never"}
              {" · "}Refused calls: {ep.rejectedCount}{ep.rejectedCount > 0 && ep.lastRejectedAt ? ` (last ${day(ep.lastRejectedAt)})` : ""}
            </div>
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
              {canApproveRight && canApprove(ep) && <button type="button" style={btn} disabled={approve.isPending} aria-label={`Approve ${ep.label}`} onClick={() => approve.mutate(ep)}>Approve</button>}
              {canChange(ep) && <button type="button" style={btn} aria-label={`Replace the secret of ${ep.label}`} onClick={() => { setError(""); setPanel({ kind: "rotate", ep }) }}>New secret</button>}
              {ep.status !== "REVOKED" && <button type="button" style={btn} aria-label={`Fields of ${ep.label}`} onClick={() => { setError(""); setMapEp(ep) }}>Fields</button>}
              {canRevoke(ep) && <button type="button" style={btn} aria-label={`Revoke ${ep.label}`} onClick={() => { setError(""); setPanel({ kind: "revoke", ep }) }}>Revoke</button>}
            </div>
          </div>))}
      </div>
      <div style={{ marginTop: 10 }}><button type="button" style={primary} onClick={() => { setError(""); setForm({ ...EMPTY_FORM }) }}>Add an endpoint</button></div>

      {form && (
        <div role="dialog" aria-label="Add an endpoint" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 10 }}>
          <label htmlFor="pe-provider" style={{ fontSize: 12 }}>Provider code (capitals, like PAYFAST)</label>
          <input id="pe-provider" style={field} value={form.provider} onChange={e => setForm({ ...form, provider: e.target.value.toUpperCase() })} />
          <label htmlFor="pe-label" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Name</label>
          <input id="pe-label" style={field} value={form.label} onChange={e => setForm({ ...form, label: e.target.value })} />
          <label htmlFor="pe-scheme" style={{ fontSize: 12, display: "block", marginTop: 8 }}>How the provider signs its calls</label>
          <select id="pe-scheme" style={field} value={form.scheme} onChange={e => setForm({ ...form, scheme: e.target.value })}>
            <option value="HMAC_SHA256_BODY">The body is signed</option><option value="HMAC_SHA256_TIMESTAMPED">The time and the body are signed</option></select>
          <label htmlFor="pe-sig" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Header that carries the signature</label>
          <input id="pe-sig" style={field} value={form.signatureHeader} onChange={e => setForm({ ...form, signatureHeader: e.target.value })} />
          {ts && <><label htmlFor="pe-time" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Header that carries the time</label>
            <input id="pe-time" style={field} value={form.timestampHeader} onChange={e => setForm({ ...form, timestampHeader: e.target.value })} /></>}
          <label htmlFor="pe-id" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Field with the provider's event ID (like data.id)</label>
          <input id="pe-id" style={field} value={form.eventIdPath} onChange={e => setForm({ ...form, eventIdPath: e.target.value })} />
          <label htmlFor="pe-type" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Field with the event type (optional)</label>
          <input id="pe-type" style={field} value={form.typePath} onChange={e => setForm({ ...form, typePath: e.target.value })} />
          <label htmlFor="pe-ref" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Field with the payment reference (optional)</label>
          <input id="pe-ref" style={field} value={form.referencePath} onChange={e => setForm({ ...form, referencePath: e.target.value })} />
          <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>Notifications must be JSON. Form-encoded notifications are not read yet.</div>
          {problem && <div style={{ fontSize: 12, color: TONE.bad, marginTop: 6 }}>{problem}</div>}
          <div style={{ display: "flex", gap: 6, marginTop: 10 }}>
            <button type="button" style={btn} onClick={() => setForm(null)}>Cancel</button>
            <button type="button" style={primary} disabled={!!problem || create.isPending} onClick={() => create.mutate(form)}>{create.isPending ? "Adding…" : "Add the endpoint"}</button>
          </div>
        </div>)}

      {mapEp && <MappingPanel ep={mapEp} onClose={() => setMapEp(null)} onSaved={() => { setMapEp(null); refresh() }} />}

      {panel && (
        <div role="dialog" aria-label={panel.kind === "rotate" ? "Ask for a new secret" : "Revoke an endpoint"} style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 10 }}>
          <div style={{ fontSize: 13, marginBottom: 6 }}>{panel.kind === "rotate" ? `Ask for a new signing secret for ${panel.ep.label}. ${ROTATE_NOTE}` : `Revoke ${panel.ep.label} for good. Its token stops working at once.`}</div>
          <div style={{ display: "flex", gap: 6, marginTop: 10 }}>
            <button type="button" style={btn} onClick={() => setPanel(null)}>Cancel</button>
            {panel.kind === "rotate"
              ? <button type="button" style={primary} disabled={rotate.isPending} onClick={() => rotate.mutate(panel.ep)}>Ask for a new secret</button>
              : <button type="button" style={primary} disabled={revoke.isPending} onClick={() => revoke.mutate(panel.ep)}>Revoke the endpoint</button>}
          </div>
        </div>)}

      {secret && (
        <div role="dialog" aria-label="Your endpoint details" style={{ border: "2px solid var(--hf-warning-text)", borderRadius: 10, padding: 12, marginTop: 10 }}>
          <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 4 }}>{secret.endpoint.label}: copy these now</div>
          <div style={{ fontSize: 12, marginBottom: 6 }}>{SECRET_NOTE}</div>
          <div style={{ fontSize: 12, marginBottom: 6, color: TONE.warn }}>{APPROVAL_NOTE}</div>
          {secret.callbackToken && <><label htmlFor="pe-token" style={{ fontSize: 12 }}>Token</label>
            <input id="pe-token" readOnly style={{ ...field, fontFamily: "monospace" }} value={secret.callbackToken} onFocus={e => e.currentTarget.select()} />
            <label htmlFor="pe-path" style={{ fontSize: 12 }}>Address to give the provider (put your server's name in front)</label>
            <input id="pe-path" readOnly style={{ ...field, fontFamily: "monospace" }} value={receivePath(secret.callbackToken)} onFocus={e => e.currentTarget.select()} /></>}
          <label htmlFor="pe-secret" style={{ fontSize: 12, display: "block", marginTop: 6 }}>Signing secret</label>
          <input id="pe-secret" readOnly style={{ ...field, fontFamily: "monospace" }} value={secret.signingSecret} onFocus={e => e.currentTarget.select()} />
          <div style={{ marginTop: 10 }}><button type="button" style={primary} onClick={() => { setSecret(null); create.reset(); rotate.reset() }}>I have copied them</button></div>
        </div>)}

      <div style={{ fontSize: 13, fontWeight: 700, margin: "16px 0 6px" }}>Events received</div>
      <label htmlFor="pe-view" style={{ fontSize: 12 }}>Show </label>
      <select id="pe-view" style={{ ...field, width: "auto" }} value={view} onChange={e => { setView(e.target.value); setOpenId(null) }}>
        {QUEUE_VIEWS.map(v => <option key={v.value} value={v.value}>{v.label}</option>)}</select>
      {" "}<button type="button" style={btn} disabled={matchNow.isPending} onClick={() => matchNow.mutate()}>Run matching</button>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 4 }}>{MATCH_NOTE}</div>
      {matchMsg && <div role="status" style={{ fontSize: 12, marginTop: 4 }}>{matchMsg}</div>}
      {events.isError && <div role="alert" style={{ fontSize: 12, color: TONE.bad, marginTop: 6 }}>The events could not be loaded.</div>}
      {evs.length === 0 && !events.isLoading && !events.isError && <div style={{ fontSize: 13, marginTop: 6 }}>{view === "" ? "Nothing needs a person." : "No events here."}</div>}
      <div style={{ display: "flex", flexDirection: "column", gap: 6, marginTop: 6 }}>
        {evs.map(ev => (
          <div key={ev.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: "6px 12px", fontSize: 12.5, display: "flex", justifyContent: "space-between", gap: 8, flexWrap: "wrap" }}>
            <span>{day(ev.receivedAt)} · {ev.provider} · <code>{ev.providerEventId}</code>{ev.eventType ? ` · ${ev.eventType}` : ""}{ev.paymentReference ? ` · ref ${ev.paymentReference}` : ""}{matchText(ev) ? ` · ${matchText(ev)}` : ""}
              {ev.conflictCount > 0 ? ` · ${ev.conflictCount} contradicting` : ""}</span>
            <span><span style={{ color: TONE[handlingTone(ev.handling)], fontWeight: 600 }}>{handlingLabel(ev.handling)}</span>{" "}
              <button type="button" style={btn} aria-label={`Open event ${ev.providerEventId}`} onClick={() => setOpenId(ev.id)}>Open</button></span>
          </div>))}
      </div>
      {openId && <EventPanel id={openId} onClose={() => setOpenId(null)} onClosed={refresh} />}
    </section>)
}

function EventPanel({ id, onClose, onClosed }: { id: string; onClose: () => void; onClosed: () => void }) {
  const qc = useQueryClient()
  const detail = useQuery<EventDetail>({ queryKey: ["payment-event", id], retry: false, queryFn: async () => unwrap<EventDetail>(await apiClient.get(`${PAYMENT_EVENTS_URL}/events/${id}`)) })
  const [outcome, setOutcome] = useState(""), [note, setNote] = useState(""), [error, setError] = useState("")
  const canApplyRight = usePermission("PAYMENT_EVENTS_APPLY")
  const [sure, setSure] = useState(false), [applyError, setApplyError] = useState("")
  const apply = useMutation({
    mutationFn: async () => apiClient.post(`${PAYMENT_EVENTS_URL}/events/${id}/apply`, {}),
    onSuccess: () => { setApplyError(""); setSure(false); qc.invalidateQueries({ queryKey: ["payment-event", id] }); onClosed() },
    onError: e => { setSure(false); setApplyError(errText(e, "The payment could not be applied.")) },
  })
  const close = useMutation({
    mutationFn: async () => apiClient.post(`${PAYMENT_EVENTS_URL}/events/${id}/resolve`, { outcome, note: note.trim() }),
    onSuccess: () => { setError(""); setOutcome(""); setNote(""); qc.invalidateQueries({ queryKey: ["payment-event", id] }); onClosed() }, onError: e => setError(errText(e, "The event could not be closed.")),
  })
  const d = detail.data
  const ev = d?.event
  const problem = ev ? closeProblem(ev.handling, outcome, note) : null
  return (
    <div role="dialog" aria-label="Payment event" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 10 }}>
      {detail.isError && <div role="alert" style={{ fontSize: 12, color: TONE.bad }}>The event could not be loaded.</div>}
      {ev && d && (<>
        <div style={{ fontWeight: 700, fontSize: 13 }}>{ev.provider} · {ev.providerEventId}</div>
        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "4px 0" }}>{handlingLabel(ev.handling)} · received {day(ev.receivedAt)}{ev.handledAt ? ` · closed ${day(ev.handledAt)}` : ""}{ev.handledNote ? ` · ${ev.handledNote}` : ""}{matchText(ev) ? ` · ${matchText(ev)}` : ""}</div>
        {d.proposal && (<div role="note" style={{ fontSize: 12.5, margin: "6px 0", padding: "6px 10px", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
          <span style={{ color: TONE[proposalTone(d.proposal.kind)], fontWeight: 700 }}>What this would mean: </span>{d.proposal.text}
          <div style={{ color: "var(--hf-text-muted)", marginTop: 2 }}>{PROPOSAL_NOTE}</div></div>)}
        {canApplyEvent(ev, d.proposal, canApplyRight) && (<div style={{ margin: "6px 0" }}>
          <div style={{ fontSize: 12, marginBottom: 4 }}>{APPLY_NOTE}</div>
          {!sure
            ? <button type="button" style={primary} onClick={() => { setApplyError(""); setSure(true) }}>Apply: mark the payment as paid</button>
            : <span><button type="button" style={primary} disabled={apply.isPending} onClick={() => apply.mutate()}>{apply.isPending ? "Applying…" : "Yes, mark it as paid"}</button>
              <button type="button" style={btn} disabled={apply.isPending} onClick={() => setSure(false)}>No, go back</button></span>}
          {applyError && <div role="alert" style={{ fontSize: 12, color: TONE.bad, marginTop: 4 }}>{applyError}</div>}
        </div>)}
        {d.lastConflictSha256 && <div style={{ fontSize: 12, color: TONE.bad }}>A later copy with the same event ID had different contents.</div>}
        {d.redactedBody == null
          ? <div role="note" style={{ fontSize: 12, marginTop: 6 }}>{BODY_CLEARED_NOTE}{ev.bodyClearedAt ? ` Cleared ${day(ev.bodyClearedAt)}.` : ""}</div>
          : (<>
        <div style={{ fontSize: 12, fontWeight: 600, marginTop: 6 }}>What was received (card and ID numbers hidden)</div>
          <pre aria-label="Received body" style={{ fontSize: 11.5, background: "var(--hf-surface-alt, #f5f5f5)", padding: 8, borderRadius: 8, maxHeight: 220, overflow: "auto", whiteSpace: "pre-wrap", wordBreak: "break-word" }}>{d.redactedBody}</pre>
          </>)}
        {isOpen(ev.handling) && (<div style={{ marginTop: 8 }}>
          <div style={{ fontSize: 12, marginBottom: 4 }}>{CLOSE_NOTE}</div>
          <label htmlFor="pe-outcome" style={{ fontSize: 12 }}>How it was dealt with</label>
          <select id="pe-outcome" style={field} value={outcome} onChange={e => setOutcome(e.target.value)}>
            <option value="">Choose…</option><option value="DONE">Handled by hand</option><option value="IGNORED">Ignored</option></select>
          <label htmlFor="pe-note" style={{ fontSize: 12, display: "block", marginTop: 8 }}>What was done</label>
          <textarea id="pe-note" style={{ ...field, minHeight: 60 }} value={note} onChange={e => setNote(e.target.value)} />
          {error && <div role="alert" style={{ fontSize: 12, color: TONE.bad, marginTop: 4 }}>{error}</div>}
          <div style={{ marginTop: 8 }}><button type="button" style={primary} disabled={!!problem || close.isPending} title={problem ?? undefined} onClick={() => close.mutate()}>Close the event</button></div>
        </div>)}
      </>)}
      <div style={{ marginTop: 10 }}><button type="button" style={btn} onClick={onClose}>Close this window</button></div>
    </div>)
}

function MappingPanel({ ep, onClose, onSaved }: { ep: EndpointView; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<MappingForm>(mappingForm(ep))
  const [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: async () => apiClient.put(`${PAYMENT_EVENTS_URL}/endpoints/${ep.id}/mapping`, mappingBody(f)),
    onSuccess: () => { setErr(""); onSaved() }, onError: e => setErr(errText(e, "The fields could not be saved.")),
  })
  const set = (k: keyof MappingForm) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value })
  const problem = mappingProblem(f)
  return (
    <div role="dialog" aria-label={`Fields of ${ep.label}`} style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 10 }}>
      <div style={{ fontSize: 13, marginBottom: 6 }}>{MAPPING_NOTE}</div>
      <label htmlFor="pe-sp" style={{ fontSize: 12 }}>Status field (like data.status)</label>
      <input id="pe-sp" style={field} value={f.statusPath} onChange={set("statusPath")} />
      <label htmlFor="pe-ap" style={{ fontSize: 12 }}>Amount field (like data.amount)</label>
      <input id="pe-ap" style={field} value={f.amountPath} onChange={set("amountPath")} />
      <label style={{ fontSize: 12, display: "block", margin: "6px 0" }}><input type="checkbox" checked={f.amountInCents} onChange={e => setF({ ...f, amountInCents: e.target.checked })} /> The amount is in cents</label>
      <label htmlFor="pe-pv" style={{ fontSize: 12 }}>Status words that mean paid (separate with commas)</label>
      <input id="pe-pv" style={field} value={f.paidValues} onChange={set("paidValues")} />
      <label htmlFor="pe-fv" style={{ fontSize: 12 }}>Status words that mean failed</label>
      <input id="pe-fv" style={field} value={f.failedValues} onChange={set("failedValues")} />
      <label htmlFor="pe-rv" style={{ fontSize: 12 }}>Status words that mean refund or reversal</label>
      <input id="pe-rv" style={field} value={f.refundValues} onChange={set("refundValues")} />
      {(err || problem) && <div role="alert" style={{ fontSize: 12, color: TONE.bad, marginTop: 6 }}>{err || problem}</div>}
      <div style={{ display: "flex", gap: 6, marginTop: 10 }}>
        <button type="button" style={btn} onClick={onClose}>Cancel</button>
        <button type="button" style={primary} disabled={save.isPending || !!problem} onClick={() => save.mutate()}>Save fields</button>
      </div>
    </div>)
}
