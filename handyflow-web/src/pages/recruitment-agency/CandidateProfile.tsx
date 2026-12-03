// src/pages/recruitment-agency/CandidateProfile.tsx
//
// The candidate page. The point is that a recruiter can judge a person without opening their CV: where they are, what
// they do, how much experience, what they want, when they can start, whether they may work here, where they have been
// put forward and what they agreed to. The CV is on the same page, opened in place when it is a PDF.
import { useEffect, useRef, useState } from "react"
import { Card } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import type { CandidateProfileData, CvSuggestions, NoticePeriod, WorkAuthorisation } from "../../types/recruitmentAgency.types"
import { NOTICE_LABEL, WORK_AUTH_LABEL } from "../../types/recruitmentAgency.types"
import { CandidatePortalAccessModal, ConsentModal } from "./AgencyCompliance"
import { CandidateInterviewsCard, CandidateMessagesCard } from "./InterviewsPanel"
import { AssessmentsCard } from "./AssessmentsPanel"
import { ClientFeedbackCard } from "./ClientFeedbackPanel"
import { CandidateTimelineCard } from "./CandidateTimelinePanel"
import {
  BORDER, CANVAS, FAINT, INK, MUTED, NAVY, NAVY_TEXT, Empty, ErrorBox, Field, Modal, ModalActions, StatusBadge, Table,
  btnPrimary, btnSecondary, cellStyle, fmtD, fmtR, inputStyle, rowStyle,
} from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const PROVINCES = ["Eastern Cape", "Free State", "Gauteng", "KwaZulu-Natal", "Limpopo", "Mpumalanga", "Northern Cape", "North West", "Western Cape"]

/** The roles this candidate has applied for or been put forward for, once each, to link an assessment to one. */
const rolesOf = (p: CandidateProfileData) => {
  const seen = new Map<string, string>()
  for (const x of [...p.placements, ...p.applications]) seen.set(x.requisitionId, x.roleTitle)
  return [...seen.entries()].map(([id, title]) => ({ id, title }))
}

function Fact({ label, children, missing }: { label: string; children: React.ReactNode; missing?: boolean }) {
  return (
    <div style={{ background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: "10px 12px", flex: "1 1 150px", minWidth: 150 }}>
      <div style={{ fontSize: 10.5, fontWeight: 700, color: MUTED, textTransform: "uppercase", letterSpacing: "0.04em", marginBottom: 3 }}>{label}</div>
      <div style={{ fontSize: 13, color: missing ? FAINT : INK, fontWeight: missing ? 400 : 600 }}>{children}</div>
    </div>
  )
}

export function CandidateProfilePage({ candidateId, onBack }: { candidateId: string; onBack: () => void }) {
  const [profile, setProfile] = useState<CandidateProfileData | null>(null)
  const [error, setError] = useState("")
  const [editing, setEditing] = useState(false)
  const [prefill, setPrefill] = useState<Record<string, string> | null>(null)
  const [consent, setConsent] = useState(false)
  const [portal, setPortal] = useState(false)

  const load = () => {
    recruitmentAgencyApi.getCandidateProfile(candidateId).then(p => { setProfile(p); setError("") })
      .catch(e => setError(msg(e, "Could not open this candidate")))
  }
  useEffect(() => { setProfile(null); load() }, [candidateId])

  if (error) return <div><button onClick={onBack} style={{ ...btnSecondary, marginBottom: 10 }}>← Candidates</button><ErrorBox text={error} /></div>
  if (!profile) return <Empty text="Loading…" />

  const c = profile.candidate
  const where = [c.city, c.province].filter(Boolean).join(", ")
  const none = <span>Not recorded</span>
  const erased = c.status === "ERASED"

  return (
    <div>
      <button onClick={onBack} style={{ ...btnSecondary, marginBottom: 12 }}>← Candidates</button>

      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 12, marginBottom: 12, flexWrap: "wrap" }}>
        <div>
          <div style={{ display: "flex", gap: 10, alignItems: "center" }}>
            <h1 style={{ fontSize: 20, fontWeight: 800, color: INK, margin: 0 }}>{c.fullName}</h1>
            <StatusBadge status={c.status} />
          </div>
          <div style={{ fontSize: 13, color: MUTED, marginTop: 2 }}>
            {c.currentTitle ?? "No title recorded"}{c.currentEmployer ? ` at ${c.currentEmployer}` : ""}
          </div>
          <div style={{ fontSize: 12.5, marginTop: 4, display: "flex", gap: 12, flexWrap: "wrap" }}>
            {c.phone && <a href={`tel:${c.phone.replace(/\s+/g, "")}`} style={{ color: NAVY_TEXT, textDecoration: "none" }}>{c.phone}</a>}
            {c.email && <a href={`mailto:${c.email}`} style={{ color: NAVY_TEXT, textDecoration: "none" }}>{c.email}</a>}
            {profile.linkedinUrl && <a href={profile.linkedinUrl.startsWith("http") ? profile.linkedinUrl : `https://${profile.linkedinUrl}`} target="_blank" rel="noreferrer" style={{ color: NAVY_TEXT }}>LinkedIn</a>}
            {!c.phone && !c.email && <span style={{ color: FAINT }}>No phone or email</span>}
          </div>
        </div>
        {!erased && (
          <div style={{ display: "flex", gap: 8 }}>
            <button onClick={() => setConsent(true)} style={btnSecondary}>Consent</button>
            <button onClick={() => setPortal(true)} style={btnSecondary}>Portal access</button>
            <button onClick={() => { setPrefill(null); setEditing(true) }} style={btnPrimary}>Edit details</button>
          </div>
        )}
      </div>

      {profile.warnings.map((w, i) => (
        <div key={i} style={{ background: "var(--hf-warning-soft)", color: "var(--hf-warning-text)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: "8px 12px", fontSize: 12.5, marginBottom: 8 }}>{w}</div>
      ))}

      {!erased && profile.completeness.pct < 100 && (
        <div style={{ background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: "10px 14px", marginBottom: 12 }}>
          <div style={{ display: "flex", justifyContent: "space-between", fontSize: 12, color: MUTED, marginBottom: 6 }}>
            <span>Profile {profile.completeness.pct}% complete</span>
            <span>Missing: {profile.completeness.missing.join(", ")}</span>
          </div>
          <div style={{ height: 6, background: CANVAS, borderRadius: 3 }}>
            <div style={{ width: `${profile.completeness.pct}%`, height: 6, background: NAVY, borderRadius: 3 }} />
          </div>
        </div>
      )}

      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 16 }}>
        <Fact label="Lives in" missing={!where}>{where || none}</Fact>
        <Fact label="Experience" missing={c.yearsExperience == null}>{c.yearsExperience == null ? none : `${c.yearsExperience} year${c.yearsExperience === 1 ? "" : "s"}`}</Fact>
        <Fact label="Highest qualification" missing={!c.highestQualification}>{c.highestQualification ?? none}</Fact>
        <Fact label="Can start" missing={!c.noticePeriod}>{c.noticePeriod ? NOTICE_LABEL[c.noticePeriod as NoticePeriod] : none}</Fact>
        <Fact label="Expects" missing={c.expectedSalary == null}>{c.expectedSalary == null ? none : `${fmtR(c.expectedSalary)} / month`}</Fact>
        <Fact label="Right to work" missing={!c.workAuthorisation}>
          {c.workAuthorisation ? WORK_AUTH_LABEL[c.workAuthorisation as WorkAuthorisation] : none}
          {c.workAuthorisation === "WORK_PERMIT" && profile.workPermitExpiresOn ? <div style={{ fontSize: 11, fontWeight: 400, color: MUTED }}>to {fmtD(profile.workPermitExpiresOn)}</div> : null}
        </Fact>
        <Fact label="Relocate" missing={false}>{profile.willingToRelocate ? "Willing to relocate" : "Not stated"}</Fact>
      </div>

      <Card title="About">
        <div style={{ fontSize: 12.5, color: profile.summary ? INK : FAINT, whiteSpace: "pre-wrap" }}>{profile.summary ?? "No summary yet."}</div>
        {c.skills && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 10 }}>
            {c.skills.split(",").map(s => s.trim()).filter(Boolean).map(s => (
              <span key={s} style={{ background: CANVAS, border: `1px solid ${BORDER}`, borderRadius: 20, padding: "2px 10px", fontSize: 11.5, color: INK }}>{s}</span>
            ))}
          </div>
        )}
        {c.notes && <div style={{ fontSize: 12, color: MUTED, marginTop: 10, whiteSpace: "pre-wrap" }}><b style={{ color: INK }}>Notes: </b>{c.notes}</div>}
        {c.source && <div style={{ fontSize: 11.5, color: FAINT, marginTop: 8 }}>Found through {c.source.toLowerCase().replace(/_/g, " ")} · in the pool since {fmtD(c.createdAt)}</div>}
      </Card>

      {!erased && <CvPanel candidateId={c.id} fileName={c.cvFileName} hasCv={c.hasCv} candidateName={c.fullName} onChanged={load} profile={profile} onApply={v => { setPrefill(v); setEditing(true) }} />}

      <Card title="Put forward">
        {profile.placements.length === 0 && profile.applications.length === 0 ? <Empty text="Not applied or submitted for any role yet." /> : (
          <Table headers={["Role", "Client", "Where it stands", "Date"]}>
            {profile.placements.map(p => (
              <tr key={p.id} style={rowStyle}>
                <td style={cellStyle}>{p.roleTitle}</td><td style={cellStyle}>{p.clientName}</td>
                <td style={cellStyle}><StatusBadge status={p.stage} /></td><td style={cellStyle}>{fmtD(p.placedAt ?? p.submittedAt)}</td>
              </tr>
            ))}
            {profile.applications.filter(a => !a.stage.includes("SUBMITTED")).map(a => (
              <tr key={a.id} style={rowStyle}>
                <td style={cellStyle}>{a.roleTitle}</td><td style={cellStyle}>{a.clientName}</td>
                <td style={cellStyle}><StatusBadge status={a.stage} />{a.rejectionReason && <div style={{ fontSize: 11, color: MUTED, marginTop: 2 }}>{a.rejectionReason}</div>}</td>
                <td style={cellStyle}>{fmtD(a.appliedAt)}</td>
              </tr>
            ))}
          </Table>
        )}
      </Card>

      <Card title="Consent to share their details">
        {profile.consents.length === 0 ? <div style={{ fontSize: 12.5, color: MUTED }}>No consent recorded. The candidate cannot be submitted to a client until it is.</div> : (
          <Table headers={["For", "Given", "Valid until", ""]}>
            {profile.consents.map((k, i) => (
              <tr key={i} style={rowStyle}>
                <td style={cellStyle}>{k.purpose.toLowerCase().replace(/_/g, " ")}</td><td style={cellStyle}>{fmtD(k.grantedOn)}</td>
                <td style={cellStyle}>{fmtD(k.expiresOn)}</td><td style={cellStyle}><StatusBadge status={k.status === "WITHDRAWN" ? "REVOKED" : k.status === "EXPIRED" ? "OVERDUE" : "ACTIVE"} /></td>
              </tr>
            ))}
          </Table>
        )}
      </Card>

      <CandidateInterviewsCard candidateId={c.id} />

      <AssessmentsCard candidateId={c.id} canEdit={!erased} roles={rolesOf(profile)} />

      <ClientFeedbackCard candidateId={c.id} canRecord={!erased} placements={profile.placements.map(p => ({ id: p.id, roleTitle: p.roleTitle, clientName: p.clientName }))} />

      <CandidateMessagesCard candidateId={c.id} canLog />

      <CandidateTimelineCard candidateId={c.id} />

      <Card title="Activity">
        {profile.activity.length === 0 ? <div style={{ fontSize: 12.5, color: MUTED }}>Nothing yet.</div> : (
          <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
            {profile.activity.map((a, i) => (
              <div key={i} style={{ display: "flex", gap: 12, fontSize: 12.5 }}>
                <span style={{ color: FAINT, minWidth: 90 }}>{fmtD(a.at)}</span><span style={{ color: INK }}>{a.text}</span>
              </div>
            ))}
          </div>
        )}
      </Card>

      {editing && <CandidateEditModal profile={profile} prefill={prefill} onClose={() => { setEditing(false); setPrefill(null) }} onSaved={p => { setEditing(false); setPrefill(null); setProfile(p) }} />}
      {consent && <ConsentModal candidateId={c.id} candidateName={c.fullName} onClose={() => { setConsent(false); load() }} />}
      {portal && <CandidatePortalAccessModal candidateId={c.id} candidateName={c.fullName} onClose={() => setPortal(false)} />}
    </div>
  )
}

// ── CV on the page ───────────────────────────────────────────────────────────

function CvPanel({ candidateId, candidateName, fileName, hasCv, onChanged, profile, onApply }: { candidateId: string; candidateName: string; fileName: string | null; hasCv: boolean; onChanged: () => void; profile: CandidateProfileData; onApply: (values: Record<string, string>) => void }) {
  const [url, setUrl] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const urlRef = useRef<string | null>(null)
  const [reading, setReading] = useState(false)

  useEffect(() => () => { if (urlRef.current) URL.revokeObjectURL(urlRef.current) }, [])
  useEffect(() => { if (urlRef.current) { URL.revokeObjectURL(urlRef.current); urlRef.current = null } setUrl(null) }, [candidateId, fileName])

  // Opening is a deliberate click, not automatic: every opening of a CV is written to the access trail.
  const open = async () => {
    setBusy(true); setError("")
    try {
      const blob = await recruitmentAgencyApi.downloadCv(candidateId)
      if (blob.type === "application/pdf") {
        const u = URL.createObjectURL(blob)
        urlRef.current = u; setUrl(u)
      } else {
        const u = URL.createObjectURL(blob)
        const a = document.createElement("a")
        a.href = u; a.download = fileName ?? `${candidateName.replace(/\s+/g, "_")}_CV`
        document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(u)
      }
    } catch (e: any) {
      setError(e?.response?.status === 403 ? "You do not have permission to open CVs." : "Could not open the CV")
    } finally { setBusy(false) }
  }

  const upload = async (file: File) => {
    setBusy(true); setError("")
    try { await recruitmentAgencyApi.uploadCv(candidateId, file); onChanged() }
    catch (e: any) { setError(msg(e, "Could not upload the CV")) }
    finally { setBusy(false) }
  }

  return (
    <Card title="CV and documents">
      <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
        {hasCv ? (
          <>
            <span style={{ fontSize: 12.5, color: INK }}>{fileName ?? "CV"}</span>
            {!url && <button onClick={open} disabled={busy} style={btnSecondary}>{busy ? "Opening…" : "Open CV here"}</button>}
            {url && <button onClick={() => { URL.revokeObjectURL(url); urlRef.current = null; setUrl(null) }} style={btnSecondary}>Close CV</button>}
            <button onClick={() => setReading(true)} disabled={busy} style={btnSecondary}>Read CV for details</button>
            <label style={{ ...btnSecondary, display: "inline-block" }}>
              Replace
              <input type="file" accept=".pdf,.doc,.docx" style={{ display: "none" }} onChange={e => { const f = e.target.files?.[0]; if (f) upload(f) }} />
            </label>
          </>
        ) : (
          <>
            <span style={{ fontSize: 12.5, color: MUTED }}>No CV on file.</span>
            <label style={{ ...btnPrimary, display: "inline-block" }}>
              Upload CV
              <input type="file" accept=".pdf,.doc,.docx" style={{ display: "none" }} onChange={e => { const f = e.target.files?.[0]; if (f) upload(f) }} />
            </label>
          </>
        )}
      </div>
      {hasCv && !url && <div style={{ fontSize: 11.5, color: FAINT, marginTop: 6 }}>PDFs open on this page. Word files download. Each opening is recorded.</div>}
      {error && <div style={{ marginTop: 8 }}><ErrorBox text={error} /></div>}
      {reading && <CvSuggestionsPanel candidateId={candidateId} profile={profile} onClose={() => setReading(false)} onApply={v => { setReading(false); onApply(v) }} />}
      {url && <iframe title="CV" src={url} style={{ width: "100%", height: 640, border: `1px solid ${BORDER}`, borderRadius: 6, marginTop: 10, background: "var(--hf-surface)" }} />}
    </Card>
  )
}

// ── Suggestions read from the CV ─────────────────────────────────────────────

type Row = { key: string; label: string; value: string; current: string }

function CvSuggestionsPanel({ candidateId, profile, onClose, onApply }: { candidateId: string; profile: CandidateProfileData; onClose: () => void; onApply: (values: Record<string, string>) => void }) {
  const [s, setS] = useState<CvSuggestions | null>(null)
  const [error, setError] = useState("")
  const [picked, setPicked] = useState<Record<string, boolean>>({})
  const c = profile.candidate

  useEffect(() => {
    recruitmentAgencyApi.getCvSuggestions(candidateId).then(r => {
      setS(r)
      const rows = rowsOf(r)
      // fields that are empty on the candidate start ticked; ones that would overwrite something start unticked
      setPicked(Object.fromEntries(rows.map(x => [x.key, !x.current])))
    }).catch(e => setError(e?.response?.status === 403 ? "You do not have permission to open CVs." : msg(e, "Could not read the CV")))
  }, [candidateId])

  const rowsOf = (r: CvSuggestions): Row[] => {
    const rows: Row[] = []
    const add = (key: string, label: string, value: string | number | null, current: string | null | undefined) => {
      if (value == null || value === "") return
      const v = String(value)
      if (v.trim().toLowerCase() === (current ?? "").trim().toLowerCase()) return
      rows.push({ key, label, value: v, current: current ?? "" })
    }
    add("fullName", "Name", r.fullName, c.fullName)
    add("currentTitle", "Current or last job title", r.currentTitle, c.currentTitle)
    add("currentEmployer", "Current or last employer", r.currentEmployer, c.currentEmployer)
    add("email", "Email", r.email, c.email)
    add("phone", "Phone", r.phone, c.phone)
    add("linkedinUrl", "LinkedIn", r.linkedinUrl, profile.linkedinUrl)
    add("city", "City", r.city, c.city)
    add("province", "Province", r.province, c.province)
    add("highestQualification", "Highest qualification", r.highestQualification, c.highestQualification)
    add("yearsExperience", "Years of experience", r.yearsExperience, c.yearsExperience != null ? String(c.yearsExperience) : "")
    const have = (c.skills ?? "").split(",").map(x => x.trim().toLowerCase()).filter(Boolean)
    const fresh = r.skills.filter(x => !have.includes(x.toLowerCase()))
    if (fresh.length) rows.push({ key: "skills", label: "Skills to add", value: fresh.join(", "), current: "" })
    return rows
  }

  const apply = () => {
    if (!s) return
    const out: Record<string, string> = {}
    for (const r of rowsOf(s)) {
      if (!picked[r.key]) continue
      out[r.key] = r.key === "skills" ? [c.skills ?? "", r.value].filter(Boolean).join(", ") : r.value
    }
    onApply(out)
  }

  const rows = s ? rowsOf(s) : []
  return (
    <div style={{ marginTop: 12, border: `1px solid ${BORDER}`, borderRadius: 8, padding: 12, background: CANVAS }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 6 }}>
        <div style={{ fontSize: 13, fontWeight: 700, color: INK }}>Details found in the CV</div>
        <button onClick={onClose} style={btnSecondary}>Close</button>
      </div>
      {error && <ErrorBox text={error} />}
      {!s && !error && <Empty text="Reading the CV…" />}
      {s?.note && <div style={{ fontSize: 12.5, color: MUTED }}>{s.note}</div>}
      {s && !s.note && rows.length === 0 && <div style={{ fontSize: 12.5, color: MUTED }}>Everything found in the CV is already on the candidate.</div>}
      {rows.map(r => (
        <label key={r.key} style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 12.5, color: INK, padding: "5px 0", borderTop: `1px solid ${BORDER}` }}>
          <input type="checkbox" checked={!!picked[r.key]} onChange={e => setPicked(p => ({ ...p, [r.key]: e.target.checked }))} style={{ marginTop: 2 }} />
          <span style={{ flex: 1 }}>
            <b>{r.label}:</b> {r.value}
            {r.current && <span style={{ color: FAINT }}> (now: {r.current}, ticking replaces it)</span>}
          </span>
        </label>
      ))}
      {rows.length > 0 && (
        <div style={{ marginTop: 8, display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
          <button onClick={apply} disabled={!Object.values(picked).some(Boolean)} style={btnPrimary}>Review and apply</button>
          <span style={{ fontSize: 11.5, color: FAINT }}>These are guesses from the CV. You check and save them on the next screen; nothing changes until you do.</span>
        </div>
      )}
    </div>
  )
}

// ── Editing ──────────────────────────────────────────────────────────────────

function CandidateEditModal({ profile, prefill, onClose, onSaved }: { profile: CandidateProfileData; prefill?: Record<string, string> | null; onClose: () => void; onSaved: (p: CandidateProfileData) => void }) {
  const c = profile.candidate
  const [f, setF] = useState({
    fullName: c.fullName, email: c.email ?? "", phone: c.phone ?? "", currentTitle: c.currentTitle ?? "", currentEmployer: c.currentEmployer ?? "",
    skills: c.skills ?? "", notes: c.notes ?? "", summary: profile.summary ?? "", city: c.city ?? "", province: c.province ?? "",
    noticePeriod: c.noticePeriod ?? "", expectedSalary: c.expectedSalary != null ? String(c.expectedSalary) : "",
    workAuthorisation: c.workAuthorisation ?? "", workPermitExpiresOn: profile.workPermitExpiresOn ?? "",
    highestQualification: c.highestQualification ?? "", yearsExperience: c.yearsExperience != null ? String(c.yearsExperience) : "",
    linkedinUrl: profile.linkedinUrl ?? "",
    ...(prefill ?? {}),
  })
  const [relocate, setRelocate] = useState(profile.willingToRelocate)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) => setF(p => ({ ...p, [k]: e.target.value }))

  const submit = async () => {
    if (!f.fullName.trim()) { setError("Name is required"); return }
    setSaving(true); setError("")
    try {
      const saved = await recruitmentAgencyApi.updateCandidateProfile(c.id, {
        ...f, willingToRelocate: relocate,
        expectedSalary: f.expectedSalary ? Number(f.expectedSalary) : null,
        yearsExperience: f.yearsExperience ? Number(f.yearsExperience) : null,
        workPermitExpiresOn: f.workAuthorisation === "WORK_PERMIT" && f.workPermitExpiresOn ? f.workPermitExpiresOn : null,
      })
      onSaved(saved)
    } catch (e: any) { setError(msg(e, "Failed to save")) }
    finally { setSaving(false) }
  }

  return (
    <Modal title="Candidate details" onClose={onClose}>
      <Field label="Full name"><input value={f.fullName} onChange={set("fullName")} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Email"><input type="email" value={f.email} onChange={set("email")} style={inputStyle} /></Field>
        <Field label="Phone"><input value={f.phone} onChange={set("phone")} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Current or last job title"><input value={f.currentTitle} onChange={set("currentTitle")} style={inputStyle} /></Field>
        <Field label="Current or last employer"><input value={f.currentEmployer} onChange={set("currentEmployer")} style={inputStyle} /></Field>
      </div>
      <Field label="Summary (two or three lines a client could read)">
        <textarea value={f.summary} onChange={set("summary")} rows={3} style={{ ...inputStyle, resize: "vertical" }} />
      </Field>
      <Field label="Skills (comma-separated)"><input value={f.skills} onChange={set("skills")} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="City / town"><input value={f.city} onChange={set("city")} style={inputStyle} /></Field>
        <Field label="Province">
          <select value={f.province} onChange={set("province")} style={inputStyle}><option value="">—</option>{PROVINCES.map(p => <option key={p}>{p}</option>)}</select>
        </Field>
      </div>
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 12.5, color: INK, marginBottom: 10 }}>
        <input type="checkbox" checked={relocate} onChange={e => setRelocate(e.target.checked)} /> Willing to relocate
      </label>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Years of experience"><input type="number" min={0} max={60} value={f.yearsExperience} onChange={set("yearsExperience")} style={inputStyle} /></Field>
        <Field label="Highest qualification"><input value={f.highestQualification} onChange={set("highestQualification")} placeholder="e.g. BCom Accounting" style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Notice period">
          <select value={f.noticePeriod} onChange={set("noticePeriod")} style={inputStyle}>
            <option value="">—</option>{(Object.keys(NOTICE_LABEL) as NoticePeriod[]).map(k => <option key={k} value={k}>{NOTICE_LABEL[k]}</option>)}
          </select>
        </Field>
        <Field label="Expected salary (rand per month)"><input type="number" min={0} value={f.expectedSalary} onChange={set("expectedSalary")} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Right to work in South Africa">
          <select value={f.workAuthorisation} onChange={set("workAuthorisation")} style={inputStyle}>
            <option value="">—</option>{(Object.keys(WORK_AUTH_LABEL) as WorkAuthorisation[]).map(k => <option key={k} value={k}>{WORK_AUTH_LABEL[k]}</option>)}
          </select>
        </Field>
        {f.workAuthorisation === "WORK_PERMIT" && (
          <Field label="Permit expires"><input type="date" value={f.workPermitExpiresOn} onChange={set("workPermitExpiresOn")} style={inputStyle} /></Field>
        )}
      </div>
      <Field label="LinkedIn or portfolio link"><input value={f.linkedinUrl} onChange={set("linkedinUrl")} style={inputStyle} /></Field>
      <Field label="Recruiter notes"><textarea value={f.notes} onChange={set("notes")} rows={3} style={{ ...inputStyle, resize: "vertical" }} /></Field>
      <div style={{ fontSize: 11.5, color: FAINT, marginBottom: 8 }}>
        We do not ask for ID number, age, race, gender or marital status. They are not needed to match a candidate, and holding them without need goes against POPIA.
      </div>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save" />
    </Modal>
  )
}
