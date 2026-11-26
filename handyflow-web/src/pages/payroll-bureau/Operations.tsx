// Operations: who looks after a client, the service level promised, onboarding, and the workload that results.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { PayClient, BureauStaff, ServiceTerms, OnboardingStatus, ClientSla, BureauWorkload, SlaState } from "../../types/payrollBureau.types"
import { Table, Empty, ErrorBox, Field } from "./ui"
import { fmtD, INK, MUTED, FAINT, NAVY_TEXT, inputStyle, btnPrimary, btnSecondary, btnLink, rowStyle, cellStyle, card, pageTitle } from "./uiStyles"
import type { BureauView } from "./BureauDashboard"
import { InputQueue } from "./Inputs"

const message = (e: unknown, fallback: string) =>
  (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

const SLA_LABEL: Record<SlaState, string> = {
  NOT_SET: "No target", NOT_TRACKED: "Not tracked yet", NOT_APPLICABLE: "Not needed", MET: "Met", BREACHED: "Breached", DUE_SOON: "Due soon", PENDING: "On track",
}
const SLA_COLOUR: Record<SlaState, string> = {
  NOT_SET: FAINT, NOT_TRACKED: FAINT, NOT_APPLICABLE: FAINT, MET: "var(--hf-success-text-strong)",
  BREACHED: "var(--hf-danger-text)", DUE_SOON: "var(--hf-warning-text)", PENDING: MUTED,
}
const SlaChip = ({ state }: { state: SlaState }) =>
  <span style={{ color: SLA_COLOUR[state], fontWeight: state === "BREACHED" || state === "MET" ? 700 : 500, fontSize: 12.5 }}>{SLA_LABEL[state]}</span>

const PACKAGES = ["Basic", "Standard", "Premium"]
const toInt = (v: string): number | null => (v.trim() === "" ? null : Number(v))
const validDays = (v: string) => v.trim() === "" || (/^\d+$/.test(v.trim()) && Number(v) >= 0 && Number(v) <= 60)

/** Service tab on the client workspace: assignment, service level, onboarding checklist. */
export function ServiceTab({ client, onChanged }: { client: PayClient; onChanged: () => void }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ key: string; staff?: BureauStaff[]; terms?: ServiceTerms; onboarding?: OnboardingStatus; sla?: ClientSla; error?: string } | null>(null)
  const key = `${client.id}|${version}`
  useEffect(() => {
    Promise.all([payrollBureauApi.getStaff(), payrollBureauApi.getServiceTerms(client.id), payrollBureauApi.getOnboarding(client.id), payrollBureauApi.getClientSla(client.id)])
      .then(([staff, terms, onboarding, sla]) => setLoaded({ key, staff, terms, onboarding, sla }))
      .catch(e => setLoaded({ key, error: message(e, "Could not load the service details") }))
  }, [client.id, key])
  const cur = loaded?.key === key ? loaded : null
  const reload = () => setVersion(v => v + 1)
  if (!cur) return <Empty text="Loading…" />
  if (cur.error || !cur.terms || !cur.staff || !cur.onboarding || !cur.sla) return <ErrorBox text={cur.error ?? "Could not load the service details"} />
  return (
    <div style={{ display: "grid", gap: 16 }}>
      <Onboarding key={`o-${key}`} client={client} status={cur.onboarding} onDone={() => { reload(); onChanged() }} />
      <Assignment key={`a-${key}`} client={client} staff={cur.staff} terms={cur.terms} onSaved={() => { reload(); onChanged() }} />
      <ServiceLevel key={`s-${key}`} client={client} terms={cur.terms} sla={cur.sla} onSaved={reload} />
    </div>
  )
}

function Onboarding({ client, status, onDone }: { client: PayClient; status: OnboardingStatus; onDone: () => void }) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const [confirming, setConfirming] = useState(false)
  const [note, setNote] = useState("")
  const activate = async (acknowledge: boolean) => {
    setSaving(true); setError("")
    try { await payrollBureauApi.activateClient(client.id, acknowledge, note.trim() || null); onDone() }
    catch (e) { setError(message(e, "Could not activate the client")) }
    finally { setSaving(false) }
  }
  return (
    <div style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, flexWrap: "wrap" as const }}>
        <div>
          <h2 style={{ margin: 0, fontSize: 16, color: INK }}>Onboarding</h2>
          <p style={{ margin: "2px 0 0", fontSize: 12.5, color: MUTED }}>
            {status.onboarding ? status.summary : "Onboarding finished. This client is live."}
          </p>
        </div>
        {status.onboarding && !confirming && (
          <button style={status.complete ? btnPrimary : btnSecondary} onClick={() => (status.complete ? activate(false) : setConfirming(true))} disabled={saving}>
            {saving ? "Activating…" : "Activate client"}
          </button>
        )}
      </div>
      {error && <div style={{ marginTop: 10 }}><ErrorBox text={error} /></div>}
      <ul style={{ listStyle: "none", margin: "12px 0 0", padding: 0, display: "grid", gap: 6 }}>
        {status.steps.map(s => (
          <li key={s.key} style={{ display: "flex", gap: 10, alignItems: "baseline", fontSize: 13 }}>
            <span aria-hidden style={{ color: s.done ? "var(--hf-success-text-strong)" : s.required ? "var(--hf-warning-text)" : FAINT, fontWeight: 700, width: 16 }}>{s.done ? "✓" : s.required ? "!" : "–"}</span>
            <span style={{ color: s.done ? MUTED : INK, fontWeight: s.done ? 400 : 600 }}>{s.label}{!s.required && <span style={{ color: FAINT, fontWeight: 400 }}> (optional)</span>}</span>
            {!s.done && <span style={{ color: FAINT, fontSize: 12 }}>{s.hint}</span>}
          </li>
        ))}
      </ul>
      {confirming && status.onboarding && !status.complete && (
        <div style={{ marginTop: 14, padding: 12, border: "1px solid var(--hf-warning-text)", borderRadius: 8 }}>
          <p style={{ margin: "0 0 8px", fontSize: 13, color: INK }}>
            Some required steps are not done. Only an administrator can activate a client like this. Say why, for the record.
          </p>
          <input aria-label="Reason for activating early" value={note} onChange={e => setNote(e.target.value)} maxLength={500} placeholder="Reason" style={inputStyle} />
          <div style={{ display: "flex", gap: 8, marginTop: 10 }}>
            <button style={btnPrimary} disabled={saving || note.trim() === ""} onClick={() => activate(true)}>{saving ? "Activating…" : "Activate anyway"}</button>
            <button style={btnSecondary} onClick={() => setConfirming(false)}>Cancel</button>
          </div>
        </div>
      )}
    </div>
  )
}

function Assignment({ client, staff, terms, onSaved }: { client: PayClient; staff: BureauStaff[]; terms: ServiceTerms; onSaved: () => void }) {
  const [consultant, setConsultant] = useState(terms.consultantUserId ?? "")
  const [reviewer, setReviewer] = useState(terms.reviewerUserId ?? "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const same = consultant !== "" && consultant === reviewer
  const dirty = consultant !== (terms.consultantUserId ?? "") || reviewer !== (terms.reviewerUserId ?? "")
  const save = async () => {
    setSaving(true); setError("")
    try { await payrollBureauApi.assignClient(client.id, consultant || null, reviewer || null); onSaved() }
    catch (e) { setError(message(e, "Could not save the assignment")) }
    finally { setSaving(false) }
  }
  const options = (
    <>
      <option value="">Not assigned</option>
      {staff.map(s => <option key={s.userId} value={s.userId}>{s.name}</option>)}
    </>
  )
  return (
    <div style={card}>
      <h2 style={{ margin: 0, fontSize: 16, color: INK }}>Who looks after this client</h2>
      <p style={{ margin: "2px 0 12px", fontSize: 12.5, color: MUTED }}>The consultant runs the payroll. A different person reviews each run.</p>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 12 }}>
        <Field label="Consultant"><select aria-label="Consultant" value={consultant} onChange={e => setConsultant(e.target.value)} style={inputStyle}>{options}</select></Field>
        <Field label="Reviewer"><select aria-label="Reviewer" value={reviewer} onChange={e => setReviewer(e.target.value)} style={inputStyle}>{options}</select></Field>
      </div>
      {same && <div style={{ marginTop: 8 }}><ErrorBox text="The consultant and the reviewer must be different people." /></div>}
      {error && <div style={{ marginTop: 8 }}><ErrorBox text={error} /></div>}
      <div style={{ marginTop: 12 }}><button style={btnPrimary} disabled={!dirty || same || saving} onClick={save}>{saving ? "Saving…" : "Save assignment"}</button></div>
    </div>
  )
}

function ServiceLevel({ client, terms, sla, onSaved }: { client: PayClient; terms: ServiceTerms; sla: ClientSla; onSaved: () => void }) {
  const [pkg, setPkg] = useState(terms.servicePackage ?? "")
  const [inputs, setInputs] = useState(terms.inputsDays?.toString() ?? "")
  const [review, setReview] = useState(terms.reviewDays?.toString() ?? "")
  const [approval, setApproval] = useState(terms.approvalDays?.toString() ?? "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const valid = validDays(inputs) && validDays(review) && validDays(approval)
  const save = async () => {
    setSaving(true); setError("")
    try {
      await payrollBureauApi.setClientSla(client.id, { servicePackage: pkg.trim() || null, inputsDays: toInt(inputs), reviewDays: toInt(review), approvalDays: toInt(approval) })
      onSaved()
    } catch (e) { setError(message(e, "Could not save the service level")) }
    finally { setSaving(false) }
  }
  const days = (label: string, v: string, set: (x: string) => void) => (
    <Field label={label}><input aria-label={label} inputMode="numeric" value={v} onChange={e => set(e.target.value)} placeholder="Days before pay date" style={inputStyle} /></Field>
  )
  return (
    <div style={card}>
      <h2 style={{ margin: 0, fontSize: 16, color: INK }}>Service level</h2>
      <p style={{ margin: "2px 0 12px", fontSize: 12.5, color: MUTED }}>Cut-offs are counted in days before the pay date. Leave a box empty for no target.</p>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 12 }}>
        <Field label="Service package">
          <input aria-label="Service package" list="bureau-packages" value={pkg} onChange={e => setPkg(e.target.value)} maxLength={60} style={inputStyle} />
          <datalist id="bureau-packages">{PACKAGES.map(p => <option key={p} value={p} />)}</datalist>
        </Field>
        {days("Inputs received", inputs, setInputs)}
        {days("Bureau review done", review, setReview)}
        {days("Client approval done", approval, setApproval)}
      </div>
      {!valid && <div style={{ marginTop: 8 }}><ErrorBox text="Days must be whole numbers from 0 to 60." /></div>}
      {error && <div style={{ marginTop: 8 }}><ErrorBox text={error} /></div>}
      <div style={{ marginTop: 12 }}><button style={btnPrimary} disabled={!valid || saving} onClick={save}>{saving ? "Saving…" : "Save service level"}</button></div>
      <h3 style={{ margin: "18px 0 8px", fontSize: 14, color: INK }}>Open and recent runs</h3>
      {sla.runs.length === 0 ? <Empty text="No open or recent runs." /> : (
        <Table headers={["Run", "Pay date", "Inputs", "Bureau review", "Client approval"]}>
          {sla.runs.map(r => (
            <tr key={r.runId} style={rowStyle}>
              <td style={cellStyle}>{r.runNumber}</td>
              <td style={cellStyle}>{fmtD(r.payDate)}</td>
              <td style={cellStyle}><SlaChip state={r.inputs} /></td>
              <td style={cellStyle}><SlaChip state={r.review} />{r.reviewCutoff && <div style={{ fontSize: 11.5, color: FAINT }}>by {fmtD(r.reviewCutoff)}</div>}</td>
              <td style={cellStyle}><SlaChip state={r.approval} />{r.approvalCutoff && r.approval !== "NOT_APPLICABLE" && <div style={{ fontSize: 11.5, color: FAINT }}>by {fmtD(r.approvalCutoff)}</div>}</td>
            </tr>
          ))}
        </Table>
      )}
    </div>
  )
}

/** Bureau-wide workload per consultant, with the SLA breaches behind the numbers. */
export function BureauWorkloadPage({ go }: { go: (view: BureauView, clientId?: string, tab?: string) => void }) {
  const [loaded, setLoaded] = useState<{ data?: BureauWorkload; error?: string } | null>(null)
  useEffect(() => {
    payrollBureauApi.getWorkload().then(data => setLoaded({ data })).catch(e => setLoaded({ error: message(e, "Could not load the workload") }))
  }, [])
  const w = loaded?.data
  return (
    <div>
      <div style={{ marginBottom: 16 }}>
        <h1 style={pageTitle}>Workload</h1>
        <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>Clients, open runs and missed cut-offs for each consultant.</p>
      </div>
      {loaded?.error && <ErrorBox text={loaded.error} />}
      {!w ? (loaded?.error ? null : <Empty text="Loading…" />) : (
        <>
          {(w.unassignedClients > 0 || w.onboardingClients > 0) && (
            <p style={{ fontSize: 13, color: MUTED, margin: "0 0 12px" }}>
              {w.unassignedClients > 0 && <>{w.unassignedClients} client(s) have no consultant. </>}
              {w.onboardingClients > 0 && <>{w.onboardingClients} client(s) are still onboarding.</>}
            </p>
          )}
          {w.consultants.length === 0 ? <Empty text="No clients are assigned to a consultant yet. Assign them on each client's Service tab." /> : (
            <Table headers={["Consultant", "Clients", "Employees", "Open runs", "Missed cut-offs", "Overdue deadlines", "Onboarding"]}>
              {w.consultants.map(c => (
                <tr key={c.userId} style={rowStyle}>
                  <td style={{ ...cellStyle, fontWeight: 700 }}>{c.name}</td>
                  <td style={cellStyle}>{c.clients}</td>
                  <td style={cellStyle}>{c.employees}</td>
                  <td style={cellStyle}>{c.openRuns}</td>
                  <td style={{ ...cellStyle, color: c.slaBreaches > 0 ? "var(--hf-danger-text)" : INK, fontWeight: c.slaBreaches > 0 ? 700 : 400 }}>{c.slaBreaches}</td>
                  <td style={{ ...cellStyle, color: c.overdueDeadlines > 0 ? "var(--hf-danger-text)" : INK, fontWeight: c.overdueDeadlines > 0 ? 700 : 400 }}>{c.overdueDeadlines}</td>
                  <td style={cellStyle}>{c.onboardingClients}</td>
                </tr>
              ))}
            </Table>
          )}
          <h2 style={{ margin: "22px 0 8px", fontSize: 16, color: INK }}>Client inputs waiting</h2>
          <InputQueue onOpen={id => go("clients", id, "inputs")} />
          <h2 style={{ margin: "22px 0 8px", fontSize: 16, color: INK }}>Missed cut-offs</h2>
          {w.breaches.length === 0 ? <Empty text="No missed cut-offs on open runs or runs from the last five weeks." /> : (
            <Table headers={["Client", "Consultant", "Run", "Pay date", "Step", "Cut-off", ""]}>
              {w.breaches.map((b, i) => (
                <tr key={`${b.runId}-${b.step}-${i}`} style={rowStyle}>
                  <td style={{ ...cellStyle, fontWeight: 700 }}>{b.clientName}</td>
                  <td style={cellStyle}>{b.consultantName ?? <span style={{ color: FAINT }}>Unassigned</span>}</td>
                  <td style={cellStyle}>{b.runNumber}</td>
                  <td style={cellStyle}>{fmtD(b.payDate)}</td>
                  <td style={cellStyle}>{b.step}</td>
                  <td style={cellStyle}>{fmtD(b.cutoff)}</td>
                  <td style={cellStyle}><button style={{ ...btnLink, color: NAVY_TEXT }} onClick={() => go("clients", b.clientId, "payruns")}>Open</button></td>
                </tr>
              ))}
            </Table>
          )}
        </>
      )}
    </div>
  )
}
