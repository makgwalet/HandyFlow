// src/pages/recruitment-agency/AgencyCompliance.tsx
//
// Phase 1A screens: a client's agreements, a candidate's consent records, and the agency's submission settings.
// Self-contained so the main page file only needs a few lines to show them.
import { useEffect, useState } from "react"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import {
  AGREEMENT_TYPES, CONSENT_PURPOSES, CONSENT_SOURCES,
  type Agreement, type AgreementInput, type Consent, type ConsentStatement, type CandidateAccess,
} from "../../types/recruitmentAgency.types"

const BORDER = "var(--hf-border)"
const INK = "var(--hf-text)"
const MUTED = "var(--hf-text-muted)"
const FAINT = "var(--hf-text-faint)"
const NAVY = "var(--hf-primary)"
const NAVY_TEXT = "var(--hf-primary-text)"

const inputStyle: React.CSSProperties = { width: "100%", padding: "8px 10px", border: `1.5px solid ${BORDER}`, borderRadius: 6, fontSize: 13, boxSizing: "border-box" }
const btnPrimary: React.CSSProperties = { padding: "7px 14px", background: NAVY, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 6, fontSize: 12.5, fontWeight: 700, cursor: "pointer" }
const btnSecondary: React.CSSProperties = { padding: "6px 12px", background: "var(--hf-surface)", color: NAVY_TEXT, border: `1px solid ${NAVY}`, borderRadius: 6, fontSize: 12, fontWeight: 700, cursor: "pointer" }

const fmtD = (d?: string | null) => (d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—")
const today = () => new Date().toISOString().slice(0, 10)
const message = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

function Modal({ title, onClose, children, wide }: { title: string; onClose: () => void; children: React.ReactNode; wide?: boolean }) {
  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }} onClick={onClose}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 12, padding: 24, width: wide ? 560 : 440, maxHeight: "85vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }} onClick={e => e.stopPropagation()}>
        <h3 style={{ margin: "0 0 16px", fontSize: 15, fontWeight: 800, color: INK }}>{title}</h3>
        {children}
      </div>
    </div>
  )
}
const Field = ({ label, children }: { label: string; children: React.ReactNode }) =>
  <div style={{ marginBottom: 12, flex: 1 }}><label style={{ display: "block", fontSize: 12, fontWeight: 600, color: MUTED, marginBottom: 4 }}>{label}</label>{children}</div>
const ErrorBox = ({ text }: { text: string }) =>
  <div role="alert" style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 6, fontSize: 12.5, color: "var(--hf-danger-text)", marginBottom: 12 }}>{text}</div>

function Pill({ text, tone }: { text: string; tone: "good" | "warn" | "bad" | "neutral" }) {
  const c = { good: ["var(--hf-success-soft)", "var(--hf-success-text-strong)"], warn: ["var(--hf-warning-soft)", "var(--hf-warning-text)"],
    bad: ["var(--hf-danger-soft)", "var(--hf-danger-text)"], neutral: ["var(--hf-surface-sunken)", MUTED] }[tone]
  return <span style={{ fontSize: 11, fontWeight: 700, padding: "2px 8px", borderRadius: 10, background: c[0], color: c[1] }}>{text}</span>
}

// ── Agreements ────────────────────────────────────────────────────────────────

const typeLabel = (v: string) => AGREEMENT_TYPES.find(t => t.value === v)?.label ?? v

function agreementPill(a: Agreement) {
  if (a.status === "TERMINATED") return <Pill text="Terminated" tone="bad" />
  if (a.status === "DRAFT") return <Pill text="Draft" tone="neutral" />
  return a.inForce ? <Pill text="In force" tone="good" /> : <Pill text="Active, outside its dates" tone="warn" />
}

export function AgreementsTab({ clientId }: { clientId: string }) {
  const [items, setItems] = useState<Agreement[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [editing, setEditing] = useState<Agreement | "new" | null>(null)
  const [terminating, setTerminating] = useState<Agreement | null>(null)
  const [busy, setBusy] = useState<string | null>(null)

  const refetch = () => {
    setLoading(true); setError("")
    recruitmentAgencyApi.getAgreements(clientId).then(setItems).catch(e => setError(message(e, "Could not load the agreements"))).finally(() => setLoading(false))
  }
  useEffect(refetch, [clientId])

  const activate = async (a: Agreement) => {
    setBusy(a.id); setError("")
    try { await recruitmentAgencyApi.activateAgreement(a.id); refetch() }
    catch (e: any) { setError(message(e, "Could not activate the agreement")) }
    finally { setBusy(null) }
  }

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <p style={{ fontSize: 12, color: MUTED, margin: 0, maxWidth: 520 }}>
          The terms you work to with this client. Fill it in as a draft, activate it once it is signed, and it is kept as evidence on every candidate you submit under it.
        </p>
        <button onClick={() => setEditing("new")} style={btnPrimary}>+ New agreement</button>
      </div>
      {error && <ErrorBox text={error} />}
      {loading ? <div style={{ color: FAINT, fontSize: 13, padding: 16 }}>Loading…</div> : items.length === 0 ? (
        <div style={{ padding: 32, textAlign: "center", color: FAINT, fontSize: 13 }}>No agreements yet.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {items.map(a => (
            <div key={a.id} style={{ padding: "12px 16px", background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                <div>
                  <span style={{ fontWeight: 700, fontSize: 13.5, color: INK }}>{a.title}</span>
                  <span style={{ fontSize: 12, color: MUTED }}> · {typeLabel(a.agreementType)}{a.exclusive ? " · exclusive" : ""}</span>
                </div>
                {agreementPill(a)}
              </div>
              <div style={{ fontSize: 12, color: MUTED, marginTop: 4 }}>
                {fmtD(a.validFrom)} to {a.validTo ? fmtD(a.validTo) : "no end date"}
                {a.feePct != null && ` · Fee ${a.feePct}%`}
                {a.guaranteeDays != null && ` · Guarantee ${a.guaranteeDays} days`}
                {a.paymentTermsDays != null && ` · Pay within ${a.paymentTermsDays} days`}
              </div>
              {a.signedOn && <div style={{ fontSize: 11.5, color: FAINT, marginTop: 2 }}>Signed {fmtD(a.signedOn)}{a.signedByName ? ` by ${a.signedByName}` : ""}</div>}
              {a.status === "TERMINATED" && <div style={{ fontSize: 11.5, color: FAINT, marginTop: 2 }}>Terminated {fmtD(a.terminatedAt)}: {a.terminationReason}</div>}
              <SignedCopy agreement={a} onChanged={refetch} onError={setError} />
              <div style={{ marginTop: 8, display: "flex", gap: 8 }}>
                {a.status === "DRAFT" && <button onClick={() => setEditing(a)} style={btnSecondary}>Edit</button>}
                {a.status === "DRAFT" && <button onClick={() => activate(a)} disabled={busy === a.id} style={btnPrimary}>{busy === a.id ? "…" : "Activate"}</button>}
                {a.status === "ACTIVE" && <button onClick={() => setTerminating(a)} style={{ ...btnSecondary, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>Terminate</button>}
              </div>
            </div>
          ))}
        </div>
      )}
      {editing && <AgreementForm clientId={clientId} existing={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); refetch() }} />}
      {terminating && <TerminateForm agreement={terminating} onClose={() => setTerminating(null)} onDone={() => { setTerminating(null); refetch() }} />}
    </div>
  )
}

/** The signed copy of an agreement, kept as evidence. A file can be added or replaced at any time, and opened by anyone who can see the agreement. */
function SignedCopy({ agreement, onChanged, onError }: { agreement: Agreement; onChanged: () => void; onError: (m: string) => void }) {
  const [busy, setBusy] = useState(false)
  const upload = async (file: File | undefined) => {
    if (!file) return
    setBusy(true); onError("")
    try { await recruitmentAgencyApi.uploadSignedCopy(agreement.id, file); onChanged() }
    catch (e: any) { onError(message(e, "Could not upload the signed copy")) }
    finally { setBusy(false) }
  }
  const open = async () => {
    setBusy(true); onError("")
    try {
      const blob = await recruitmentAgencyApi.downloadSignedCopy(agreement.id)
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement("a"); a.href = url; a.download = agreement.signedFileName ?? "signed-agreement"; a.click()
      setTimeout(() => window.URL.revokeObjectURL(url), 60000)
    } catch (e: any) { onError(message(e, "Could not open the signed copy")) } finally { setBusy(false) }
  }
  return (
    <div style={{ marginTop: 6, fontSize: 12, color: MUTED, display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
      {agreement.signedFileName
        ? <><span>Signed copy: {agreement.signedFileName}</span><button onClick={open} disabled={busy} style={{ ...btnSecondary, padding: "3px 10px" }}>Open</button></>
        : <span>No signed copy uploaded yet.</span>}
      {agreement.status !== "TERMINATED" && (
        <label style={{ cursor: busy ? "default" : "pointer", color: NAVY_TEXT, fontWeight: 700 }}>
          {busy ? "Working…" : agreement.signedFileName ? "Replace" : "Upload signed copy"}
          <input type="file" accept=".pdf,.doc,.docx,.png,.jpg,.jpeg" disabled={busy} style={{ display: "none" }}
            onChange={e => { upload(e.target.files?.[0]); e.target.value = "" }} />
        </label>
      )}
    </div>
  )
}

const num = (v: string) => (v.trim() === "" ? null : Number(v))

function AgreementForm({ clientId, existing, onClose, onSaved }: { clientId: string; existing: Agreement | null; onClose: () => void; onSaved: () => void }) {
  const [type, setType] = useState(existing?.agreementType ?? "TERMS_OF_BUSINESS")
  const [title, setTitle] = useState(existing?.title ?? "")
  const [feePct, setFeePct] = useState(existing?.feePct != null ? String(existing.feePct) : "")
  const [guaranteeDays, setGuaranteeDays] = useState(existing?.guaranteeDays != null ? String(existing.guaranteeDays) : "")
  const [paymentTermsDays, setPaymentTermsDays] = useState(existing?.paymentTermsDays != null ? String(existing.paymentTermsDays) : "")
  const [exclusive, setExclusive] = useState(existing?.exclusive ?? false)
  const [replacementTerms, setReplacementTerms] = useState(existing?.replacementTerms ?? "")
  const [validFrom, setValidFrom] = useState(existing?.validFrom ?? today())
  const [validTo, setValidTo] = useState(existing?.validTo ?? "")
  const [signedOn, setSignedOn] = useState(existing?.signedOn ?? "")
  const [signedByName, setSignedByName] = useState(existing?.signedByName ?? "")
  const [notes, setNotes] = useState(existing?.notes ?? "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const save = async () => {
    if (!title.trim()) { setError("Give the agreement a title"); return }
    const body: AgreementInput = {
      agreementType: type, title: title.trim(), feePct: num(feePct), guaranteeDays: num(guaranteeDays), paymentTermsDays: num(paymentTermsDays),
      exclusive, replacementTerms: replacementTerms || null, validFrom, validTo: validTo || null, signedOn: signedOn || null,
      signedByName: signedByName || null, notes: notes || null,
    }
    setSaving(true); setError("")
    try {
      if (existing) await recruitmentAgencyApi.updateAgreement(existing.id, body)
      else await recruitmentAgencyApi.createAgreement(clientId, body)
      onSaved()
    } catch (e: any) { setError(message(e, "Could not save the agreement")) }
    finally { setSaving(false) }
  }

  return (
    <Modal title={existing ? "Edit agreement" : "New agreement"} onClose={onClose} wide>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Type *">
          <select value={type} onChange={e => setType(e.target.value)} style={inputStyle}>
            {AGREEMENT_TYPES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}
          </select>
        </Field>
        <Field label="Title *"><input value={title} onChange={e => setTitle(e.target.value)} style={inputStyle} placeholder="e.g. Terms of business 2026" /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Fee %"><input type="number" value={feePct} onChange={e => setFeePct(e.target.value)} style={inputStyle} /></Field>
        <Field label="Guarantee (days)"><input type="number" value={guaranteeDays} onChange={e => setGuaranteeDays(e.target.value)} style={inputStyle} /></Field>
        <Field label="Pay within (days)"><input type="number" value={paymentTermsDays} onChange={e => setPaymentTermsDays(e.target.value)} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Starts *"><input type="date" value={validFrom} onChange={e => setValidFrom(e.target.value)} style={inputStyle} /></Field>
        <Field label="Ends (leave empty if open-ended)"><input type="date" value={validTo} onChange={e => setValidTo(e.target.value)} style={inputStyle} /></Field>
      </div>
      <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 12.5, color: INK, marginBottom: 12 }}>
        <input type="checkbox" checked={exclusive} onChange={e => setExclusive(e.target.checked)} /> Exclusive: only this agency fills the client's roles
      </label>
      <Field label="Replacement terms (what happens if a placement leaves early)">
        <textarea value={replacementTerms} onChange={e => setReplacementTerms(e.target.value)} style={{ ...inputStyle, minHeight: 50, fontFamily: "inherit", resize: "vertical" }} />
      </Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Signed on"><input type="date" value={signedOn} onChange={e => setSignedOn(e.target.value)} style={inputStyle} /></Field>
        <Field label="Signed by (client)"><input value={signedByName} onChange={e => setSignedByName(e.target.value)} style={inputStyle} /></Field>
      </div>
      <Field label="Notes"><textarea value={notes} onChange={e => setNotes(e.target.value)} style={{ ...inputStyle, minHeight: 40, fontFamily: "inherit", resize: "vertical" }} /></Field>
      {error && <ErrorBox text={error} />}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button onClick={onClose} style={btnSecondary}>Cancel</button>
        <button onClick={save} disabled={saving} style={btnPrimary}>{saving ? "Saving…" : "Save as draft"}</button>
      </div>
    </Modal>
  )
}

function TerminateForm({ agreement, onClose, onDone }: { agreement: Agreement; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const go = async () => {
    if (!reason.trim()) { setError("Say why it is being terminated"); return }
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.terminateAgreement(agreement.id, reason.trim()); onDone() }
    catch (e: any) { setError(message(e, "Could not terminate the agreement")) }
    finally { setSaving(false) }
  }
  return (
    <Modal title={`Terminate "${agreement.title}"`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: MUTED, marginTop: 0 }}>It stops counting as an agreement in force straight away. This cannot be undone; you would add a new agreement instead.</p>
      <Field label="Reason *"><textarea value={reason} onChange={e => setReason(e.target.value)} style={{ ...inputStyle, minHeight: 60, fontFamily: "inherit" }} /></Field>
      {error && <ErrorBox text={error} />}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button onClick={onClose} style={btnSecondary}>Cancel</button>
        <button onClick={go} disabled={saving} style={{ ...btnPrimary, background: "var(--hf-danger)" }}>{saving ? "…" : "Terminate"}</button>
      </div>
    </Modal>
  )
}

// ── Candidate consent ─────────────────────────────────────────────────────────

const purposeLabel = (v: string) => CONSENT_PURPOSES.find(p => p.value === v)?.label ?? v
const sourceLabel = (v: string) => CONSENT_SOURCES.find(s => s.value === v)?.label ?? v

function consentPill(c: Consent) {
  switch (c.state) {
    case "VALID": return <Pill text="Valid" tone="good" />
    case "EXPIRED": return <Pill text="Expired" tone="warn" />
    case "WITHDRAWN": return <Pill text="Withdrawn" tone="bad" />
    default: return <Pill text="Not yet valid" tone="neutral" />
  }
}

export function ConsentModal({ candidateId, candidateName, onClose }: { candidateId: string; candidateName: string; onClose: () => void }) {
  const [items, setItems] = useState<Consent[]>([])
  const [statement, setStatement] = useState<ConsentStatement | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [purpose, setPurpose] = useState("SUBMISSION_TO_CLIENTS")
  const [source, setSource] = useState("EMAIL")
  const [grantedOn, setGrantedOn] = useState(today())
  const [expiresOn, setExpiresOn] = useState("")
  const [reference, setReference] = useState("")
  const [saving, setSaving] = useState(false)
  const [withdrawing, setWithdrawing] = useState<Consent | null>(null)
  const [reason, setReason] = useState("")

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getConsents(candidateId).then(setItems).catch(e => setError(message(e, "Could not load the consent records"))).finally(() => setLoading(false))
  }
  useEffect(() => { refetch(); recruitmentAgencyApi.getConsentStatement().then(setStatement).catch(() => {}) }, [candidateId])

  const record = async () => {
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.recordConsent(candidateId, { purpose, source, grantedOn, expiresOn: expiresOn || null, reference: reference || null })
      setReference(""); setExpiresOn(""); refetch()
    } catch (e: any) { setError(message(e, "Could not record the consent")) }
    finally { setSaving(false) }
  }

  const withdraw = async () => {
    if (!withdrawing) return
    if (!reason.trim()) { setError("Say why it is being withdrawn"); return }
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.withdrawConsent(withdrawing.id, reason.trim()); setWithdrawing(null); setReason(""); refetch() }
    catch (e: any) { setError(message(e, "Could not withdraw the consent")) }
    finally { setSaving(false) }
  }

  return (
    <Modal title={`Consent: ${candidateName}`} onClose={onClose} wide>
      {statement && (
        <div style={{ background: "var(--hf-surface-muted)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: 10, marginBottom: 14 }}>
          <div style={{ fontSize: 11, fontWeight: 700, color: FAINT, marginBottom: 4 }}>WORDING THE CANDIDATE AGREES TO (version {statement.version})</div>
          <div style={{ fontSize: 12.5, color: INK, lineHeight: 1.5 }}>{statement.statement}</div>
        </div>
      )}
      {error && <ErrorBox text={error} />}
      {loading ? <div style={{ color: FAINT, fontSize: 13 }}>Loading…</div> : items.length === 0 ? (
        <div style={{ color: FAINT, fontSize: 13, marginBottom: 14 }}>No consent on record for this candidate.</div>
      ) : (
        <div style={{ marginBottom: 14 }}>
          {items.map(c => (
            <div key={c.id} style={{ padding: "8px 0", borderBottom: `1px solid ${BORDER}` }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <span style={{ fontSize: 13, fontWeight: 700, color: INK }}>{purposeLabel(c.purpose)}</span>
                {consentPill(c)}
              </div>
              <div style={{ fontSize: 11.5, color: MUTED, marginTop: 2 }}>
                {sourceLabel(c.source)}, given {fmtD(c.grantedOn)}, runs to {fmtD(c.expiresOn)}{c.recordedByName ? `, recorded by ${c.recordedByName}` : ""}
                {c.reference ? ` · ${c.reference}` : ""}
              </div>
              {c.state === "WITHDRAWN" && <div style={{ fontSize: 11.5, color: FAINT }}>Withdrawn {fmtD(c.withdrawnAt)}: {c.withdrawalReason}</div>}
              {(c.state === "VALID" || c.state === "NOT_YET_VALID") && (
                <button onClick={() => { setWithdrawing(c); setError("") }} style={{ fontSize: 11, color: "var(--hf-danger-text)", background: "none", border: "none", cursor: "pointer", textDecoration: "underline", padding: 0, marginTop: 4 }}>Withdraw</button>
              )}
            </div>
          ))}
        </div>
      )}
      {withdrawing && (
        <div style={{ border: `1px solid var(--hf-danger-border)`, borderRadius: 8, padding: 10, marginBottom: 14 }}>
          <Field label={`Why is "${purposeLabel(withdrawing.purpose)}" being withdrawn? *`}>
            <input value={reason} onChange={e => setReason(e.target.value)} style={inputStyle} />
          </Field>
          <div style={{ display: "flex", gap: 8 }}>
            <button onClick={withdraw} disabled={saving} style={{ ...btnPrimary, background: "var(--hf-danger)" }}>Withdraw consent</button>
            <button onClick={() => { setWithdrawing(null); setReason("") }} style={btnSecondary}>Keep it</button>
          </div>
        </div>
      )}
      <div style={{ borderTop: `1px solid ${BORDER}`, paddingTop: 12 }}>
        <div style={{ fontSize: 12.5, fontWeight: 800, color: INK, marginBottom: 8 }}>Record a new consent</div>
        <Field label="The candidate agreed to">
          <select value={purpose} onChange={e => setPurpose(e.target.value)} style={inputStyle}>
            {CONSENT_PURPOSES.map(p => <option key={p.value} value={p.value}>{p.label}</option>)}
          </select>
        </Field>
        <div style={{ display: "flex", gap: 10 }}>
          <Field label="How">
            <select value={source} onChange={e => setSource(e.target.value)} style={inputStyle}>
              {CONSENT_SOURCES.map(s => <option key={s.value} value={s.value}>{s.label}</option>)}
            </select>
          </Field>
          <Field label="Given on"><input type="date" value={grantedOn} max={today()} onChange={e => setGrantedOn(e.target.value)} style={inputStyle} /></Field>
          <Field label={`Ends (default ${statement?.defaultMonths ?? 24} months)`}><input type="date" value={expiresOn} onChange={e => setExpiresOn(e.target.value)} style={inputStyle} /></Field>
        </div>
        <Field label="Reference (e.g. which email, or who took it verbally)"><input value={reference} onChange={e => setReference(e.target.value)} style={inputStyle} /></Field>
        <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
          <button onClick={onClose} style={btnSecondary}>Close</button>
          <button onClick={record} disabled={saving} style={btnPrimary}>{saving ? "Saving…" : "Record consent"}</button>
        </div>
      </div>
    </Modal>
  )
}

// ── Submission settings (shown inside the agency profile) ─────────────────────

export function SubmissionSettings() {
  const [consent, setConsent] = useState(false)
  const [agreement, setAgreement] = useState(false)
  const [hasProfile, setHasProfile] = useState(false)
  const [saving, setSaving] = useState(false)
  const [note, setNote] = useState("")
  const [error, setError] = useState("")

  useEffect(() => {
    recruitmentAgencyApi.getProfile().then((p: any) => {
      setHasProfile(true); setConsent(!!p.requireSubmissionConsent); setAgreement(!!p.requireClientAgreement)
    }).catch(() => setHasProfile(false))
  }, [])

  const save = async () => {
    setSaving(true); setError(""); setNote("")
    try {
      await recruitmentAgencyApi.updateSubmissionRules({ requireSubmissionConsent: consent, requireClientAgreement: agreement })
      setNote("Saved")
    } catch (e: any) { setError(message(e, "Could not save")) }
    finally { setSaving(false) }
  }

  return (
    <div style={{ borderTop: `1px solid ${BORDER}`, marginTop: 8, paddingTop: 12 }}>
      <div style={{ fontSize: 12.5, fontWeight: 800, color: INK, marginBottom: 6 }}>Before a candidate is sent to a client</div>
      {!hasProfile ? (
        <div style={{ fontSize: 12, color: FAINT }}>Save the profile above first, then these settings can be turned on.</div>
      ) : (
        <>
          <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 12.5, color: INK, marginBottom: 6 }}>
            <input type="checkbox" checked={consent} onChange={e => { setConsent(e.target.checked); setNote("") }} />
            Require the candidate's consent to be on record
          </label>
          <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 12.5, color: INK, marginBottom: 8 }}>
            <input type="checkbox" checked={agreement} onChange={e => { setAgreement(e.target.checked); setNote("") }} />
            Require the client to have an agreement in force
          </label>
          <p style={{ fontSize: 11.5, color: FAINT, margin: "0 0 8px" }}>Both are off until you switch them on, so nothing you do today stops working. Switch them on once your candidates' consents and clients' agreements are recorded.</p>
          {error && <ErrorBox text={error} />}
          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            <button onClick={save} disabled={saving} style={btnSecondary}>{saving ? "Saving…" : "Save these settings"}</button>
            {note && <span style={{ fontSize: 12, color: "var(--hf-success-text-strong)" }}>{note}</span>}
          </div>
        </>
      )}
    </div>
  )
}


/** Invite a candidate to their own portal, see whether they have joined, and take access away. */
export function CandidatePortalAccessModal({ candidateId, candidateName, onClose }: { candidateId: string; candidateName: string; onClose: () => void }) {
  const [items, setItems] = useState<CandidateAccess[]>([])
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getCandidateAccess(candidateId).then(setItems).catch(e => setError(message(e, "Could not load portal access"))).finally(() => setLoading(false))
  }
  useEffect(refetch, [candidateId])

  const live = items.find(i => i.status === "PENDING" || i.status === "ACTIVE")
  const run = async (fn: () => Promise<unknown>, failure: string) => {
    setBusy(true); setError("")
    try { await fn(); refetch() } catch (e: any) { setError(message(e, failure)) } finally { setBusy(false) }
  }

  return (
    <Modal title={`Candidate portal: ${candidateName}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: MUTED, marginTop: 0 }}>
        The candidate gets a login where they can check their details, choose what they agree to, and follow their applications.
        The invite goes to the email address on their record and lasts 7 days.
      </p>
      {loading ? <p style={{ fontSize: 12.5, color: MUTED }}>Loading…</p> : items.length === 0 ? (
        <p style={{ fontSize: 12.5, color: MUTED }}>Not invited yet.</p>
      ) : items.map(i => (
        <div key={i.id} style={{ padding: "8px 0", borderBottom: `1px solid ${BORDER}`, fontSize: 12.5, color: INK }}>
          <b>{i.status === "ACTIVE" ? "Has access" : i.status === "PENDING" ? "Invite sent, not yet accepted" : "Access removed"}</b>
          <div style={{ fontSize: 11.5, color: MUTED }}>
            {i.inviteEmail} · invited {fmtD(i.invitedAt)}{i.acceptedAt ? ` · joined ${fmtD(i.acceptedAt)}` : ""}{i.revokedAt ? ` · removed ${fmtD(i.revokedAt)}` : ""}
          </div>
          {(i.status === "PENDING" || i.status === "ACTIVE") && (
            <button disabled={busy} onClick={() => run(() => recruitmentAgencyApi.revokeCandidateAccess(i.id), "Could not remove access")}
              style={{ fontSize: 11, color: "var(--hf-danger-text)", background: "none", border: "none", cursor: "pointer", textDecoration: "underline", padding: 0, marginTop: 4 }}>
              {i.status === "PENDING" ? "Cancel invite" : "Remove access"}
            </button>
          )}
        </div>
      ))}
      {error && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", margin: "10px 0" }}>{error}</div>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}>
        <button onClick={onClose} style={btnSecondary}>Close</button>
        {!live && <button disabled={busy} onClick={() => run(() => recruitmentAgencyApi.inviteCandidate(candidateId), "Could not send the invite")} style={btnPrimary}>{busy ? "Sending…" : "Send invite"}</button>}
      </div>
    </Modal>
  )
}


/** Choose whether invited candidates can see and apply for a role, and what they read about it. */
export function RoleVisibilityModal({ requisitionId, title, onClose }: { requisitionId: string; title: string; onClose: () => void }) {
  const [visible, setVisible] = useState(false)
  const [summary, setSummary] = useState("")
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => {
    recruitmentAgencyApi.getRoleVisibility(requisitionId)
      .then(v => { setVisible(v.visible); setSummary(v.summary ?? "") })
      .catch(e => setError(message(e, "Could not load")))
      .finally(() => setLoading(false))
  }, [requisitionId])

  const save = async () => {
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.setRoleVisibility(requisitionId, { visible, summary }); onClose() }
    catch (e: any) { setError(message(e, "Could not save")) } finally { setSaving(false) }
  }

  return (
    <Modal title={`Show to candidates: ${title}`} onClose={onClose}>
      {loading ? <p style={{ fontSize: 12.5, color: MUTED }}>Loading…</p> : (
        <>
          <p style={{ fontSize: 12.5, color: MUTED, marginTop: 0 }}>
            Only candidates you have invited to the portal can see this, and only while the role is open. They see the title, location,
            type and the text below. They never see the client, the salary, or your own description and notes.
          </p>
          <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, fontWeight: 700, color: INK, marginBottom: 10 }}>
            <input type="checkbox" checked={visible} onChange={e => setVisible(e.target.checked)} /> Show this role to candidates
          </label>
          <textarea value={summary} onChange={e => setSummary(e.target.value)} rows={6} placeholder="What candidates read about the role"
            style={{ ...inputStyle, resize: "vertical" }} />
        </>
      )}
      {error && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", margin: "10px 0" }}>{error}</div>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}>
        <button onClick={onClose} style={btnSecondary}>Cancel</button>
        <button onClick={save} disabled={saving || loading} style={btnPrimary}>{saving ? "Saving…" : "Save"}</button>
      </div>
    </Modal>
  )
}
