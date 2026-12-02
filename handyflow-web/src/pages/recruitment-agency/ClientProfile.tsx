// src/pages/recruitment-agency/ClientProfile.tsx
//
// The client page, as a recruiter needs it: where the client is and what they do (summary strip), who to speak to
// (Contacts), how the relationship is going (Overview scorecard), and what has passed between us (Activity). The
// roles, agreements, invoices and portal access tabs stay in ClientsSection; this file adds the rest around them.
import { useEffect, useState } from "react"
import { Card, Tile, TileRow } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import type { ClientPlacementRow, ClientContact, ClientInteraction, ClientProfileData, ClientSignal, ContactRole, InteractionKind } from "../../types/recruitmentAgency.types"
import { CONTACT_ROLE_LABEL } from "../../types/recruitmentAgency.types"
import {
  BORDER, FAINT, INK, MUTED, NAVY_TEXT, Empty, ErrorBox, Field, Modal, ModalActions, btnPrimary, btnSecondary, fmtD, fmtR, inputStyle,
} from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const pct = (n: number | null) => (n == null ? "—" : `${n}%`)
const days = (n: number | null) => (n == null ? "—" : `${n} days`)

const PROVINCES = ["Eastern Cape", "Free State", "Gauteng", "KwaZulu-Natal", "Limpopo", "Mpumalanga", "Northern Cape", "North West", "Western Cape"]
const SIZES = ["1-10", "11-50", "51-200", "201-1000", "1000+"]
const CONTACT_METHODS = ["Email", "Phone", "WhatsApp", "In person"]
const KIND_LABEL: Record<InteractionKind, string> = { CALL: "Call", EMAIL: "Email", MEETING: "Meeting", NOTE: "Note", OTHER: "Other" }

const SIGNAL_TONE: Record<ClientSignal["level"], { c: string; bg: string; label: string }> = {
  GOOD: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Going well" },
  WATCH: { c: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)", label: "Keep an eye on" },
  RISK: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", label: "Needs action" },
  INFO: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)", label: "Note" },
}

function Pill({ tone, children }: { tone: "info" | "success" | "muted"; children: React.ReactNode }) {
  const t = tone === "success" ? { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" }
    : tone === "info" ? { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)" }
    : { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" }
  return <span style={{ background: t.bg, color: t.c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700, whiteSpace: "nowrap" }}>{children}</span>
}

function ContactLinks({ email, phone }: { email: string | null; phone: string | null }) {
  if (!email && !phone) return <span style={{ color: FAINT }}>No phone or email</span>
  return (
    <span style={{ display: "inline-flex", gap: 10, flexWrap: "wrap" }}>
      {phone && <a href={`tel:${phone.replace(/\s+/g, "")}`} style={{ color: NAVY_TEXT, textDecoration: "none" }}>{phone}</a>}
      {email && <a href={`mailto:${email}`} style={{ color: NAVY_TEXT, textDecoration: "none" }}>{email}</a>}
    </span>
  )
}

// ── Summary strip: the four things people ask first ──────────────────────────

export function ClientSummary({ profile, onEditDetails }: { profile: ClientProfileData; onEditDetails: () => void }) {
  const { client, details, contacts, scorecard } = profile
  const main = contacts.find(c => c.primary) ?? contacts[0]
  const where = [details.city, details.province].filter(Boolean).join(", ")
  const cell = { padding: "10px 14px", flex: "1 1 200px", minWidth: 0 } as const
  const label = { fontSize: 10.5, fontWeight: 700, color: MUTED, textTransform: "uppercase", letterSpacing: "0.04em", marginBottom: 3 } as const
  const missing = !where && !details.businessFocus && contacts.length === 0

  return (
    <div style={{ background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, marginBottom: 16 }}>
      <div style={{ display: "flex", flexWrap: "wrap" }}>
        <div style={cell}>
          <div style={label}>Where</div>
          <div style={{ fontSize: 13, color: INK }}>{where || <span style={{ color: FAINT }}>Not set</span>}</div>
          {details.physicalAddress && <div style={{ fontSize: 11.5, color: MUTED, marginTop: 2 }}>{details.physicalAddress}</div>}
          {details.website && <div style={{ fontSize: 11.5, marginTop: 2 }}><a href={details.website.startsWith("http") ? details.website : `https://${details.website}`} target="_blank" rel="noreferrer" style={{ color: NAVY_TEXT }}>{details.website}</a></div>}
        </div>
        <div style={cell}>
          <div style={label}>What they do</div>
          <div style={{ fontSize: 13, color: INK }}>{details.businessFocus || <span style={{ color: FAINT }}>Not set</span>}</div>
          <div style={{ fontSize: 11.5, color: MUTED, marginTop: 2 }}>
            {[details.companySize && `${details.companySize} staff`].filter(Boolean).join(" · ")}
          </div>
        </div>
        <div style={cell}>
          <div style={label}>Who to speak to</div>
          {main ? (
            <>
              <div style={{ fontSize: 13, color: INK, fontWeight: 600 }}>{main.fullName}</div>
              <div style={{ fontSize: 11.5, color: MUTED }}>{[main.jobTitle, CONTACT_ROLE_LABEL[main.role]].filter(Boolean).join(" · ")}</div>
              <div style={{ fontSize: 11.5, marginTop: 2 }}><ContactLinks email={main.email} phone={main.phone} /></div>
              {details.preferredContactMethod && <div style={{ fontSize: 11, color: FAINT, marginTop: 2 }}>Prefers {details.preferredContactMethod.toLowerCase()}</div>}
            </>
          ) : <span style={{ color: FAINT, fontSize: 13 }}>No contact added</span>}
        </div>
        <div style={cell}>
          <div style={label}>Relationship</div>
          <div style={{ display: "flex", gap: 6, alignItems: "center", marginBottom: 3 }}>
            <Pill tone={scorecard.isNew ? "info" : "success"}>{scorecard.isNew ? "NEW CLIENT" : "ESTABLISHED"}</Pill>
          </div>
          <div style={{ fontSize: 11.5, color: MUTED }}>Client since {fmtD(client.onboardedAt)}</div>
          <div style={{ fontSize: 11.5, color: MUTED }}>{details.accountOwnerName ? `Looked after by ${details.accountOwnerName}` : "No account owner set"}</div>
        </div>
      </div>
      {missing && (
        <div style={{ borderTop: `1px solid ${BORDER}`, padding: "8px 14px", fontSize: 12, color: MUTED, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <span>This client is missing the basics: where they are, what they do and who to contact.</span>
          <button onClick={onEditDetails} style={{ ...btnSecondary, padding: "3px 10px" }}>Add details</button>
        </div>
      )}
    </div>
  )
}

// ── Overview: how it is going ────────────────────────────────────────────────

export function ClientOverviewTab({ profile, onEditDetails, onOpenActivity }: { profile: ClientProfileData; onEditDetails: () => void; onOpenActivity: () => void }) {
  const s = profile.scorecard
  const d = profile.details
  return (
    <div>
      <TileRow>
        <Tile label="Open roles" value={s.rolesOpen} sub={`${s.rolesFilled} filled of ${s.rolesTotal}`} />
        <Tile label="Roles filled" value={pct(s.fillRatePct)} sub={`Avg ${days(s.avgDaysToFill)} to fill`} />
        <Tile label="Placements" value={s.placements} sub={`${s.submissions} candidates submitted`} />
        <Tile label="Reach interview" value={pct(s.interviewRatePct)} sub={`${s.interviews} of ${s.submissions} submitted`}
          tone={s.interviewRatePct != null && s.submissions >= 5 && s.interviewRatePct < 30 ? "warning" : undefined} />
      </TileRow>
      <TileRow>
        <Tile label="Failed guarantee" value={s.guaranteeFailures} sub={s.guaranteeFailurePct == null ? "No placements yet" : `${s.guaranteeFailurePct}% of placements`}
          tone={s.guaranteeFailurePct != null && s.guaranteeFailurePct >= 25 && s.placements >= 4 ? "danger" : undefined} />
        <Tile label="Billed" value={fmtR(s.billed)} sub={`${fmtR(s.collected)} collected`} />
        <Tile label="Outstanding" value={fmtR(s.outstanding)} sub={s.overdueInvoices > 0 ? `${s.overdueInvoices} overdue` : "Nothing overdue"} tone={s.overdueInvoices > 0 ? "danger" : undefined} />
        <Tile label="Pays in" value={days(s.avgDaysToPay)} sub="from invoice date" tone={s.avgDaysToPay != null && s.avgDaysToPay > 45 ? "warning" : undefined} />
      </TileRow>

      <Card title="How it is going">
        {s.signals.length === 0 ? <div style={{ fontSize: 12.5, color: MUTED }}>Nothing stands out yet. This fills in as roles, submissions and invoices build up.</div> : (
          <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
            {s.signals.map((sg, i) => {
              const t = SIGNAL_TONE[sg.level]
              return (
                <div key={i} style={{ display: "flex", gap: 10, alignItems: "baseline", fontSize: 12.5, color: INK }}>
                  <span style={{ background: t.bg, color: t.c, padding: "1px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700, whiteSpace: "nowrap" }}>{t.label}</span>
                  <span>{sg.text}</span>
                </div>
              )
            })}
          </div>
        )}
      </Card>

      <Card title="Why candidates were turned down">
        {s.topRejectionReasons.length === 0 ? <div style={{ fontSize: 12.5, color: MUTED }}>No rejections by this client recorded.</div> : (
          <div style={{ display: "flex", flexDirection: "column", gap: 4 }}>
            {s.topRejectionReasons.map(r => (
              <div key={r.reason} style={{ display: "flex", justifyContent: "space-between", fontSize: 12.5, color: INK }}>
                <span>{r.reason}</span><span style={{ color: MUTED }}>{r.count}</span>
              </div>
            ))}
            {s.topRejectionReasons.some(r => r.reason === "No reason recorded") && (
              <div style={{ fontSize: 11.5, color: FAINT, marginTop: 4 }}>Record the reason when a client turns a candidate down, so the next shortlist can fix it.</div>
            )}
          </div>
        )}
      </Card>

      <Card title="Last in touch">
        <div style={{ fontSize: 12.5, color: INK }}>
          {s.daysSinceContact == null ? "No contact logged yet." : s.daysSinceContact === 0 ? "Today." : `${s.daysSinceContact} day${s.daysSinceContact === 1 ? "" : "s"} ago.`}
          {s.followUpsDue > 0 && <span style={{ color: "var(--hf-warning-text)", fontWeight: 700 }}> A follow-up is due.</span>}
        </div>
        <button onClick={onOpenActivity} style={{ ...btnSecondary, marginTop: 8 }}>Log a call, email or meeting</button>
      </Card>

      <Card title="About this client">
        <dl style={{ display: "grid", gridTemplateColumns: "160px 1fr", gap: "6px 12px", margin: 0, fontSize: 12.5 }}>
          <dt style={{ color: MUTED }}>Registration number</dt><dd style={{ margin: 0, color: INK }}>{profile.client.registrationNumber ?? "—"}</dd>
          <dt style={{ color: MUTED }}>Address</dt><dd style={{ margin: 0, color: INK }}>{[d.physicalAddress, d.city, d.province, d.postalCode].filter(Boolean).join(", ") || "—"}</dd>
          <dt style={{ color: MUTED }}>Placement fee</dt><dd style={{ margin: 0, color: INK }}>{profile.client.effectivePlacementFeePct}%{profile.client.placementFeePct == null ? " (agency default)" : ""}</dd>
          <dt style={{ color: MUTED }}>Guarantee</dt><dd style={{ margin: 0, color: INK }}>{profile.client.guaranteePeriodDays != null ? `${profile.client.guaranteePeriodDays} days` : "—"}</dd>
          <dt style={{ color: MUTED }}>Notes</dt><dd style={{ margin: 0, color: INK, whiteSpace: "pre-wrap" }}>{profile.client.notes ?? "—"}</dd>
        </dl>
        <button onClick={onEditDetails} style={{ ...btnSecondary, marginTop: 10 }}>Edit details</button>
      </Card>
    </div>
  )
}

export function ClientDetailsModal({ profile, onClose, onSaved }: { profile: ClientProfileData; onClose: () => void; onSaved: () => void }) {
  const d = profile.details
  const [f, setF] = useState({
    physicalAddress: d.physicalAddress ?? "", city: d.city ?? "", province: d.province ?? "", postalCode: d.postalCode ?? "",
    website: d.website ?? "", businessFocus: d.businessFocus ?? "", companySize: d.companySize ?? "",
    preferredContactMethod: d.preferredContactMethod ?? "", accountOwnerName: d.accountOwnerName ?? "", notes: profile.client.notes ?? "",
  })
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) => setF(p => ({ ...p, [k]: e.target.value }))

  const submit = async () => {
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.updateClientDetails(profile.client.id, f); onSaved() }
    catch (e: any) { setError(msg(e, "Failed to save details")) }
    finally { setSaving(false) }
  }

  return (
    <Modal title="Client details" onClose={onClose}>
      <Field label="What does the business do?">
        <textarea value={f.businessFocus} onChange={set("businessFocus")} rows={3} placeholder="e.g. Cold-chain logistics for supermarkets across Gauteng" style={{ ...inputStyle, resize: "vertical" }} />
      </Field>
      <Field label="Street address"><input value={f.physicalAddress} onChange={set("physicalAddress")} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="City / town"><input value={f.city} onChange={set("city")} style={inputStyle} /></Field>
        <Field label="Province">
          <select value={f.province} onChange={set("province")} style={inputStyle}>
            <option value="">—</option>{PROVINCES.map(p => <option key={p}>{p}</option>)}
          </select>
        </Field>
        <Field label="Postal code"><input value={f.postalCode} onChange={set("postalCode")} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Website"><input value={f.website} onChange={set("website")} style={inputStyle} /></Field>
        <Field label="Company size">
          <select value={f.companySize} onChange={set("companySize")} style={inputStyle}>
            <option value="">—</option>{SIZES.map(p => <option key={p}>{p}</option>)}
          </select>
        </Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Prefers to be contacted by">
          <select value={f.preferredContactMethod} onChange={set("preferredContactMethod")} style={inputStyle}>
            <option value="">—</option>{CONTACT_METHODS.map(p => <option key={p}>{p}</option>)}
          </select>
        </Field>
        <Field label="Looked after by (our recruiter)"><input value={f.accountOwnerName} onChange={set("accountOwnerName")} style={inputStyle} /></Field>
      </div>
      <Field label="Notes"><textarea value={f.notes} onChange={set("notes")} rows={3} style={{ ...inputStyle, resize: "vertical" }} /></Field>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save details" />
    </Modal>
  )
}

// ── Contacts ─────────────────────────────────────────────────────────────────

export function ClientContactsTab({ clientId, contacts, onChanged }: { clientId: string; contacts: ClientContact[]; onChanged: () => void }) {
  const [editing, setEditing] = useState<ClientContact | "new" | null>(null)
  const [busy, setBusy] = useState<string | null>(null)

  const remove = async (c: ClientContact) => {
    if (!confirm(`Remove ${c.fullName} from this client?`)) return
    setBusy(c.id)
    try { await recruitmentAgencyApi.removeClientContact(clientId, c.id); onChanged() }
    catch (e: any) { alert(msg(e, "Could not remove contact")) }
    finally { setBusy(null) }
  }

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <div style={{ fontSize: 12.5, color: MUTED }}>The people to speak to. The main contact is shown at the top of the client page.</div>
        <button onClick={() => setEditing("new")} style={btnPrimary}>+ Add contact</button>
      </div>
      {contacts.length === 0 ? <Empty text="No contacts yet. Add the hiring manager, HR and whoever pays the invoices." /> : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {contacts.map(c => (
            <div key={c.id} style={{ background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: "12px 16px", display: "flex", justifyContent: "space-between", gap: 12 }}>
              <div style={{ minWidth: 0 }}>
                <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
                  <span style={{ fontWeight: 700, fontSize: 13.5, color: INK }}>{c.fullName}</span>
                  {c.primary && <Pill tone="info">MAIN CONTACT</Pill>}
                  <Pill tone="muted">{CONTACT_ROLE_LABEL[c.role].toUpperCase()}</Pill>
                  {c.receivesInvoices && <Pill tone="success">GETS INVOICES</Pill>}
                </div>
                {c.jobTitle && <div style={{ fontSize: 12, color: MUTED, marginTop: 2 }}>{c.jobTitle}</div>}
                <div style={{ fontSize: 12, marginTop: 4 }}><ContactLinks email={c.email} phone={c.phone} /></div>
              </div>
              <div style={{ display: "flex", gap: 6, alignItems: "flex-start" }}>
                <button onClick={() => setEditing(c)} style={{ ...btnSecondary, padding: "3px 8px", fontSize: 11 }}>Edit</button>
                <button onClick={() => remove(c)} disabled={busy === c.id}
                  style={{ ...btnSecondary, padding: "3px 8px", fontSize: 11, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>{busy === c.id ? "…" : "Remove"}</button>
              </div>
            </div>
          ))}
        </div>
      )}
      {editing && <ContactModal clientId={clientId} contact={editing === "new" ? null : editing} isFirst={contacts.length === 0}
        onClose={() => setEditing(null)} onSaved={() => { setEditing(null); onChanged() }} />}
    </div>
  )
}

function ContactModal({ clientId, contact, isFirst, onClose, onSaved }: { clientId: string; contact: ClientContact | null; isFirst: boolean; onClose: () => void; onSaved: () => void }) {
  const [fullName, setFullName] = useState(contact?.fullName ?? "")
  const [jobTitle, setJobTitle] = useState(contact?.jobTitle ?? "")
  const [email, setEmail] = useState(contact?.email ?? "")
  const [phone, setPhone] = useState(contact?.phone ?? "")
  const [role, setRole] = useState<ContactRole>(contact?.role ?? "HIRING_MANAGER")
  const [primary, setPrimary] = useState(contact?.primary ?? isFirst)
  const [receivesInvoices, setReceivesInvoices] = useState(contact?.receivesInvoices ?? false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    if (!fullName.trim()) { setError("Name is required"); return }
    setSaving(true); setError("")
    const body = { fullName, jobTitle, email, phone, role, primary, receivesInvoices }
    try {
      if (contact) await recruitmentAgencyApi.updateClientContact(clientId, contact.id, body)
      else await recruitmentAgencyApi.addClientContact(clientId, body)
      onSaved()
    } catch (e: any) { setError(msg(e, "Failed to save contact")) }
    finally { setSaving(false) }
  }

  return (
    <Modal title={contact ? "Edit contact" : "Add contact"} onClose={onClose}>
      <Field label="Full name"><input value={fullName} onChange={e => setFullName(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Job title"><input value={jobTitle} onChange={e => setJobTitle(e.target.value)} style={inputStyle} /></Field>
        <Field label="Their part in hiring">
          <select value={role} onChange={e => setRole(e.target.value as ContactRole)} style={inputStyle}>
            {(Object.keys(CONTACT_ROLE_LABEL) as ContactRole[]).map(r => <option key={r} value={r}>{CONTACT_ROLE_LABEL[r]}</option>)}
          </select>
        </Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Email"><input type="email" value={email} onChange={e => setEmail(e.target.value)} style={inputStyle} /></Field>
        <Field label="Phone"><input value={phone} onChange={e => setPhone(e.target.value)} style={inputStyle} /></Field>
      </div>
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 12.5, color: INK, marginBottom: 6 }}>
        <input type="checkbox" checked={primary} onChange={e => setPrimary(e.target.checked)} /> Main contact for this client
      </label>
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 12.5, color: INK, marginBottom: 10 }}>
        <input type="checkbox" checked={receivesInvoices} onChange={e => setReceivesInvoices(e.target.checked)} /> Receives our invoices
      </label>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel={contact ? "Save contact" : "Add contact"} />
    </Modal>
  )
}

// ── Activity: what has passed between us ─────────────────────────────────────

export function ClientActivityTab({ clientId, contacts, activity, onChanged }: { clientId: string; contacts: ClientContact[]; activity: ClientInteraction[]; onChanged: () => void }) {
  const [kind, setKind] = useState<InteractionKind>("CALL")
  const [contactId, setContactId] = useState("")
  const [summary, setSummary] = useState("")
  const [date, setDate] = useState("")
  const [followUpOn, setFollowUpOn] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const log = async () => {
    if (!summary.trim()) { setError("Say what was discussed or agreed"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.logClientInteraction(clientId, {
        kind, summary, contactId: contactId || undefined,
        occurredAt: date ? new Date(`${date}T12:00:00`).toISOString() : undefined,
        followUpOn: followUpOn || undefined,
      })
      setSummary(""); setDate(""); setFollowUpOn(""); setContactId("")
      onChanged()
    } catch (e: any) { setError(msg(e, "Failed to log")) }
    finally { setSaving(false) }
  }

  return (
    <div>
      <Card title="Log contact">
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
          <Field label="What">
            <select value={kind} onChange={e => setKind(e.target.value as InteractionKind)} style={inputStyle}>
              {(Object.keys(KIND_LABEL) as InteractionKind[]).map(k => <option key={k} value={k}>{KIND_LABEL[k]}</option>)}
            </select>
          </Field>
          <Field label="With">
            <select value={contactId} onChange={e => setContactId(e.target.value)} style={inputStyle}>
              <option value="">—</option>{contacts.map(c => <option key={c.id} value={c.id}>{c.fullName}</option>)}
            </select>
          </Field>
          <Field label="Date (blank = today)"><input type="date" value={date} onChange={e => setDate(e.target.value)} style={inputStyle} /></Field>
          <Field label="Follow up on"><input type="date" value={followUpOn} onChange={e => setFollowUpOn(e.target.value)} style={inputStyle} /></Field>
        </div>
        <Field label="What was discussed or agreed">
          <textarea value={summary} onChange={e => setSummary(e.target.value)} rows={3} style={{ ...inputStyle, resize: "vertical" }} />
        </Field>
        {error && <ErrorBox text={error} />}
        <div style={{ display: "flex", justifyContent: "flex-end" }}>
          <button onClick={log} disabled={saving} style={btnPrimary}>{saving ? "Saving…" : "Log it"}</button>
        </div>
      </Card>

      {activity.length === 0 ? <Empty text="Nothing logged yet. Log the first call or meeting above." /> : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {activity.map(a => (
            <div key={a.id} style={{ background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: "10px 14px" }}>
              <div style={{ display: "flex", justifyContent: "space-between", fontSize: 11.5, color: MUTED, marginBottom: 4 }}>
                <span><b style={{ color: INK }}>{KIND_LABEL[a.kind]}</b>{a.contactName ? ` with ${a.contactName}` : ""}{a.createdByName ? ` · ${a.createdByName}` : ""}</span>
                <span>{fmtD(a.occurredAt)}</span>
              </div>
              <div style={{ fontSize: 12.5, color: INK, whiteSpace: "pre-wrap" }}>{a.summary}</div>
              {a.followUpOn && <div style={{ fontSize: 11.5, color: "var(--hf-warning-text)", marginTop: 4 }}>Follow up on {fmtD(a.followUpOn)}</div>}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}


// ── Placements: everyone we have put forward to this client ──────────────────

const PLACEMENT_DONE = ["PLACED", "COMPLETED"]
const PLACEMENT_LOST = ["REJECTED_BY_CLIENT", "WITHDRAWN", "CANDIDATE_DECLINED", "FAILED_GUARANTEE"]

export function ClientPlacementsTab({ clientId }: { clientId: string }) {
  const [rows, setRows] = useState<ClientPlacementRow[] | null>(null)
  const [error, setError] = useState("")

  useEffect(() => {
    let live = true
    setRows(null); setError("")
    recruitmentAgencyApi.getClientPlacements(clientId)
      .then(r => { if (live) setRows(r) })
      .catch(e => { if (live) setError(msg(e, "Could not load placements")) })
    return () => { live = false }
  }, [clientId])

  if (error) return <ErrorBox text={error} />
  if (!rows) return <Empty text="Loading…" />
  if (rows.length === 0) return <Empty text="Nobody has been put forward to this client yet." />

  const placed = rows.filter(r => PLACEMENT_DONE.includes(r.stage)).length
  const open = rows.filter(r => !PLACEMENT_DONE.includes(r.stage) && !PLACEMENT_LOST.includes(r.stage)).length
  const owed = rows.reduce((sum, r) => sum + (r.outstanding ?? 0), 0)
  const th = { textAlign: "left", padding: "8px 10px", fontSize: 10.5, fontWeight: 700, color: MUTED, textTransform: "uppercase", letterSpacing: "0.04em", borderBottom: `1px solid ${BORDER}`, whiteSpace: "nowrap" } as const
  const td = { padding: "9px 10px", fontSize: 13, color: INK, borderBottom: `1px solid ${BORDER}`, verticalAlign: "top" } as const

  return (
    <div>
      <TileRow>
        <Tile label="Put forward" value={String(rows.length)} />
        <Tile label="Still open" value={String(open)} />
        <Tile label="Placed" value={String(placed)} />
        <Tile label="Still owed" value={fmtR(owed)} />
      </TileRow>
      <Card title="Placements">
        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr>
                <th style={th}>Candidate</th><th style={th}>Role</th><th style={th}>Stage</th>
                <th style={th}>Offered</th><th style={th}>Fee</th><th style={th}>Placed</th><th style={th}>Guarantee ends</th><th style={th}>Invoice</th>
              </tr>
            </thead>
            <tbody>
              {rows.map(r => (
                <tr key={r.placementId}>
                  <td style={{ ...td, fontWeight: 600 }}>{r.candidateName}</td>
                  <td style={td}>{r.roleTitle}</td>
                  <td style={td}><Pill tone={PLACEMENT_DONE.includes(r.stage) ? "success" : PLACEMENT_LOST.includes(r.stage) ? "muted" : "info"}>{r.stage.replace(/_/g, " ")}</Pill></td>
                  <td style={td}>{r.offeredSalary == null ? "—" : fmtR(r.offeredSalary)}</td>
                  <td style={td}>{r.feeAmount == null ? "—" : fmtR(r.feeAmount)}</td>
                  <td style={td}>{r.placedAt ? fmtD(r.placedAt) : "—"}</td>
                  <td style={td}>{r.guaranteeEndsAt ? fmtD(r.guaranteeEndsAt) : "—"}</td>
                  <td style={td}>
                    {r.invoiceNumber ? (
                      <span>{r.invoiceNumber} <Pill tone="muted">{(r.invoiceStatus ?? "").replace(/_/g, " ")}</Pill>
                        {r.outstanding != null && r.outstanding > 0 && <div style={{ fontSize: 11, color: MUTED, marginTop: 2 }}>{fmtR(r.outstanding)} owed</div>}
                      </span>
                    ) : <span style={{ color: FAINT }}>Not invoiced</span>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  )
}
