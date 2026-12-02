// src/pages/recruitment-agency/RequisitionForm.tsx
//
// The role form. Two jobs: collect enough about a role that a candidate or a recruiter never has to ask the basics (what, where,
// pay, hours, who is hiring), and keep the advert on the right side of South African law. The panel on the right re-checks the role
// as it is typed: what is still missing, wording that may be unlawful, and the advert text a candidate would read.
import { useEffect, useMemo, useRef, useState } from "react"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import type { AdvertCheck, ClientContact, Requisition, RequisitionBrief } from "../../types/recruitmentAgency.types"
import { CONTACT_ROLE_LABEL } from "../../types/recruitmentAgency.types"
import { BORDER, CANVAS, FAINT, INK, MUTED, NAVY, btnPrimary, btnSecondary, inputStyle } from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const PROVINCES = ["Eastern Cape", "Free State", "Gauteng", "KwaZulu-Natal", "Limpopo", "Mpumalanga", "Northern Cape", "North West", "Western Cape"]
const SUGGESTED_EE =
  "The client is an equal opportunity employer. Its employment equity plan will be taken into account in making this appointment, " +
  "and suitably qualified candidates from designated groups are encouraged to apply."

interface FormState {
  title: string; description: string; employmentType: string; contractMonths: string; headcount: string
  targetStartDate: string; closingDate: string
  location: string; province: string; workArrangement: string; workHours: string; reportsTo: string
  requirements: string; mustHaveSkills: string; niceToHaveSkills: string; minExperienceYears: string; minQualification: string
  salaryMin: string; salaryMax: string; salaryPeriod: string; benefits: string; probationMonths: string
  hiringContactId: string
  designatedGroupPreference: boolean; eeStatement: string; inherentRequirements: string; vettingChecks: string
  foreignNationalsConsidered: boolean; notes: string
}

const EMPTY: FormState = {
  title: "", description: "", employmentType: "PERMANENT", contractMonths: "", headcount: "1", targetStartDate: "", closingDate: "",
  location: "", province: "", workArrangement: "", workHours: "", reportsTo: "",
  requirements: "", mustHaveSkills: "", niceToHaveSkills: "", minExperienceYears: "", minQualification: "",
  salaryMin: "", salaryMax: "", salaryPeriod: "MONTH", benefits: "", probationMonths: "",
  hiringContactId: "", designatedGroupPreference: false, eeStatement: "", inherentRequirements: "", vettingChecks: "",
  foreignNationalsConsidered: true, notes: "",
}

const num = (s: string) => (s.trim() === "" ? null : Number(s))

function toBody(f: FormState, clientId: string, wordingConfirmed: boolean) {
  return {
    clientId, title: f.title, description: f.description, employmentType: f.employmentType,
    contractMonths: f.employmentType === "PERMANENT" ? null : num(f.contractMonths), headcount: num(f.headcount) ?? 1,
    targetStartDate: f.targetStartDate || null, closingDate: f.closingDate || null,
    location: f.location, province: f.province, workArrangement: f.workArrangement || null, workHours: f.workHours, reportsTo: f.reportsTo,
    requirements: f.requirements, mustHaveSkills: f.mustHaveSkills, niceToHaveSkills: f.niceToHaveSkills,
    minExperienceYears: num(f.minExperienceYears), minQualification: f.minQualification,
    salaryMin: num(f.salaryMin), salaryMax: num(f.salaryMax), salaryPeriod: f.salaryPeriod, benefits: f.benefits,
    probationMonths: num(f.probationMonths), hiringContactId: f.hiringContactId || null,
    designatedGroupPreference: f.designatedGroupPreference, eeStatement: f.designatedGroupPreference ? f.eeStatement : "",
    inherentRequirements: f.inherentRequirements, vettingChecks: f.vettingChecks,
    foreignNationalsConsidered: f.foreignNationalsConsidered, notes: f.notes, wordingConfirmed,
  }
}

function fromBrief(r: Requisition, b: RequisitionBrief): FormState {
  const s = (v: string | null | undefined) => v ?? ""
  const n = (v: number | null | undefined) => (v == null ? "" : String(v))
  return {
    title: r.title, description: s(r.description), employmentType: r.employmentType ?? "PERMANENT", contractMonths: n(b.contractMonths),
    headcount: String(b.headcount ?? 1), targetStartDate: s(r.targetStartDate), closingDate: s(b.closingDate),
    location: s(r.location), province: s(b.province), workArrangement: s(b.workArrangement), workHours: s(b.workHours), reportsTo: s(b.reportsTo),
    requirements: s(b.requirements), mustHaveSkills: s(b.mustHaveSkills), niceToHaveSkills: s(b.niceToHaveSkills),
    minExperienceYears: n(b.minExperienceYears), minQualification: s(b.minQualification),
    salaryMin: n(r.salaryMin), salaryMax: n(r.salaryMax), salaryPeriod: b.salaryPeriod ?? "MONTH", benefits: s(b.benefits), probationMonths: n(b.probationMonths),
    hiringContactId: s(b.hiringContactId), designatedGroupPreference: b.designatedGroupPreference, eeStatement: s(b.eeStatement),
    inherentRequirements: s(b.inherentRequirements), vettingChecks: s(b.vettingChecks), foreignNationalsConsidered: b.foreignNationalsConsidered,
    notes: s(r.notes),
  }
}

function Section({ title, hint, children }: { title: string; hint?: string; children: React.ReactNode }) {
  return (
    <div style={{ marginBottom: 20 }}>
      <div style={{ fontSize: 12.5, fontWeight: 800, color: INK, marginBottom: hint ? 2 : 8 }}>{title}</div>
      {hint && <div style={{ fontSize: 11.5, color: MUTED, marginBottom: 8 }}>{hint}</div>}
      {children}
    </div>
  )
}

function L({ label, children, grow = 1 }: { label: string; children: React.ReactNode; grow?: number }) {
  return (
    <label style={{ display: "block", flex: `${grow} 1 0`, minWidth: 0, marginBottom: 10 }}>
      <span style={{ display: "block", fontSize: 11.5, fontWeight: 600, color: MUTED, marginBottom: 3 }}>{label}</span>
      {children}
    </label>
  )
}

const row = { display: "flex", gap: 10 } as const
const area = { ...inputStyle, resize: "vertical" as const }

export function RequisitionForm({ clientId, requisition, onClose, onSaved }: { clientId: string; requisition?: Requisition; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<FormState>(EMPTY)
  const [loaded, setLoaded] = useState(!requisition)
  const [contacts, setContacts] = useState<ClientContact[]>([])
  const [check, setCheck] = useState<AdvertCheck | null>(null)
  const [preview, setPreview] = useState("")
  const [confirmed, setConfirmed] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const seq = useRef(0)

  useEffect(() => { recruitmentAgencyApi.getClientContacts(clientId).then(setContacts).catch(() => setContacts([])) }, [clientId])
  useEffect(() => {
    if (!requisition) return
    recruitmentAgencyApi.getRequisitionBrief(requisition.id)
      .then(d => { setF(fromBrief(d.requisition, d.brief)); setCheck(d.check); setPreview(d.advertPreview); setLoaded(true) })
      .catch(e => { setError(msg(e, "Could not open this role")); setLoaded(true) })
  }, [requisition?.id])

  // Re-check a moment after typing stops. Only the latest answer is kept, so a slow reply cannot overwrite a newer one.
  useEffect(() => {
    if (!loaded) return
    const mine = ++seq.current
    const t = setTimeout(() => {
      recruitmentAgencyApi.checkAdvert({ ...toBody(f, clientId, false), title: f.title.trim() || "Untitled role" }, requisition?.id)
        .then(r => { if (mine === seq.current) { setCheck(r.check); setPreview(r.advertPreview) } })
        .catch(() => { /* the check is a help, not a gate; saving has its own checks */ })
    }, 600)
    return () => clearTimeout(t)
  }, [f, loaded])

  const set = (k: keyof FormState) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) =>
    setF(p => ({ ...p, [k]: e.target.value }))
  const flag = (k: keyof FormState) => (e: React.ChangeEvent<HTMLInputElement>) => setF(p => ({ ...p, [k]: e.target.checked }))

  const blocks = useMemo(() => (check?.findings ?? []).filter(x => x.level === "BLOCK"), [check])
  const others = useMemo(() => (check?.findings ?? []).filter(x => x.level !== "BLOCK"), [check])
  const fixedTerm = f.employmentType !== "PERMANENT"
  const mustConfirm = blocks.length > 0

  const submit = async () => {
    if (!f.title.trim()) { setError("Give the role a title"); return }
    if (mustConfirm && !confirmed) { setError("The wording flagged in red needs to be changed, or confirmed as checked"); return }
    setSaving(true); setError("")
    try {
      const body = toBody(f, clientId, confirmed)
      if (requisition) await recruitmentAgencyApi.updateRequisitionBrief(requisition.id, body)
      else await recruitmentAgencyApi.createRequisitionBrief(body)
      onSaved()
    } catch (e: any) { setError(msg(e, "Failed to save the role")) }
    finally { setSaving(false) }
  }

  const levelStyle = (level: string) =>
    level === "BLOCK" ? { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", tag: "Fix" }
    : level === "WARN" ? { c: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)", tag: "Check" }
    : { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)", tag: "Note" }

  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }} onClick={onClose}>
      <div onClick={e => e.stopPropagation()} style={{ background: "var(--hf-surface)", borderRadius: 12, width: "min(1080px, 95vw)", height: "90vh", display: "flex", flexDirection: "column", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
        <div style={{ padding: "16px 24px", borderBottom: `1px solid ${BORDER}`, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <h3 style={{ margin: 0, fontSize: 15, fontWeight: 800, color: INK }}>{requisition ? `Edit role ${requisition.requisitionNumber}` : "New role"}</h3>
          <button onClick={onClose} style={{ ...btnSecondary, border: "none", fontSize: 18, padding: "0 8px" }} aria-label="Close">×</button>
        </div>

        {!loaded ? <div style={{ padding: 24, color: FAINT }}>Loading…</div> : (
          <div style={{ flex: 1, display: "flex", minHeight: 0 }}>
            <div style={{ flex: "1 1 60%", overflowY: "auto", padding: "20px 24px" }}>
              <Section title="The role">
                <L label="Job title *"><input value={f.title} onChange={set("title")} style={inputStyle} /></L>
                <div style={row}>
                  <L label="Type">
                    <select value={f.employmentType} onChange={set("employmentType")} style={inputStyle}>
                      <option value="PERMANENT">Permanent</option><option value="CONTRACT">Contract</option><option value="TEMP">Temporary</option>
                    </select>
                  </L>
                  {fixedTerm && <L label="Runs for (months) *"><input type="number" min={1} value={f.contractMonths} onChange={set("contractMonths")} style={inputStyle} /></L>}
                  <L label="Positions to fill"><input type="number" min={1} value={f.headcount} onChange={set("headcount")} style={inputStyle} /></L>
                </div>
                <div style={row}>
                  <L label="Start date"><input type="date" value={f.targetStartDate} onChange={set("targetStartDate")} style={inputStyle} /></L>
                  <L label="Applications close"><input type="date" value={f.closingDate} onChange={set("closingDate")} style={inputStyle} /></L>
                </div>
                <L label="What the person will do">
                  <textarea rows={4} value={f.description} onChange={set("description")} placeholder="Main duties and what a normal week looks like" style={area} />
                </L>
              </Section>

              <Section title="Where and when">
                <div style={row}>
                  <L label="Town or suburb"><input value={f.location} onChange={set("location")} style={inputStyle} /></L>
                  <L label="Province">
                    <select value={f.province} onChange={set("province")} style={inputStyle}><option value="">—</option>{PROVINCES.map(p => <option key={p}>{p}</option>)}</select>
                  </L>
                  <L label="Work is">
                    <select value={f.workArrangement} onChange={set("workArrangement")} style={inputStyle}>
                      <option value="">—</option><option value="ONSITE">On-site</option><option value="HYBRID">Hybrid</option><option value="REMOTE">Remote</option>
                    </select>
                  </L>
                </div>
                <div style={row}>
                  <L label="Working hours" grow={2}><input value={f.workHours} onChange={set("workHours")} placeholder="e.g. Mon–Fri 08:00–17:00, one Saturday a month" style={inputStyle} /></L>
                  <L label="Reports to"><input value={f.reportsTo} onChange={set("reportsTo")} placeholder="e.g. Finance Manager" style={inputStyle} /></L>
                </div>
              </Section>

              <Section title="What the person needs" hint="Ask for what the job needs, not for the kind of person. Keep it to skills, experience and qualifications.">
                <L label="Requirements"><textarea rows={3} value={f.requirements} onChange={set("requirements")} style={area} /></L>
                <div style={row}>
                  <L label="Must-have skills"><input value={f.mustHaveSkills} onChange={set("mustHaveSkills")} placeholder="comma-separated" style={inputStyle} /></L>
                  <L label="Nice to have"><input value={f.niceToHaveSkills} onChange={set("niceToHaveSkills")} placeholder="comma-separated" style={inputStyle} /></L>
                </div>
                <div style={row}>
                  <L label="Years of experience (at least)"><input type="number" min={0} value={f.minExperienceYears} onChange={set("minExperienceYears")} style={inputStyle} /></L>
                  <L label="Qualification (at least)" grow={2}><input value={f.minQualification} onChange={set("minQualification")} placeholder="e.g. Matric, or a BCom in Accounting" style={inputStyle} /></L>
                </div>
              </Section>

              <Section title="Pay and benefits">
                <div style={row}>
                  <L label="From (rand)"><input type="number" min={0} value={f.salaryMin} onChange={set("salaryMin")} style={inputStyle} /></L>
                  <L label="To (rand)"><input type="number" min={0} value={f.salaryMax} onChange={set("salaryMax")} style={inputStyle} /></L>
                  <L label="Per">
                    <select value={f.salaryPeriod} onChange={set("salaryPeriod")} style={inputStyle}>
                      <option value="MONTH">Month</option><option value="YEAR">Year</option><option value="HOUR">Hour</option>
                    </select>
                  </L>
                  <L label="Probation (months)"><input type="number" min={0} max={12} value={f.probationMonths} onChange={set("probationMonths")} style={inputStyle} /></L>
                </div>
                <L label="Benefits"><textarea rows={2} value={f.benefits} onChange={set("benefits")} placeholder="Medical aid, retirement fund, leave, bonus, transport…" style={area} /></L>
              </Section>

              <Section title="Who is hiring" hint="The person at the client who decides. Add people on the client's Contacts tab.">
                <L label="Hiring contact">
                  <select value={f.hiringContactId} onChange={set("hiringContactId")} style={inputStyle}>
                    <option value="">—</option>
                    {contacts.map(c => <option key={c.id} value={c.id}>{c.fullName} ({CONTACT_ROLE_LABEL[c.role]})</option>)}
                  </select>
                </L>
              </Section>

              <Section title="Fair hiring" hint="South African law protects job seekers from unfair discrimination. These fields keep the advert lawful.">
                <label style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 12.5, color: INK, marginBottom: 8 }}>
                  <input type="checkbox" checked={f.designatedGroupPreference} onChange={flag("designatedGroupPreference")} style={{ marginTop: 2 }} />
                  <span>The client is applying its employment equity plan to this appointment</span>
                </label>
                {f.designatedGroupPreference && (
                  <L label="Equity statement for the advert">
                    <textarea rows={3} value={f.eeStatement} onChange={set("eeStatement")} style={area} />
                    <button type="button" onClick={() => setF(p => ({ ...p, eeStatement: SUGGESTED_EE }))} style={{ ...btnSecondary, marginTop: 4, padding: "3px 10px" }}>Use suggested wording</button>
                    <div style={{ fontSize: 11, color: FAINT, marginTop: 4 }}>Encourage designated groups to apply, but do not say anyone else will not be considered.</div>
                  </L>
                )}
                <L label="Inherent requirements (only if the job really needs them)">
                  <textarea rows={2} value={f.inherentRequirements} onChange={set("inherentRequirements")}
                    placeholder="e.g. Must be able to lift 25 kg: loading is part of the job. Code 10 licence: drives a company vehicle." style={area} />
                </L>
                <label style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 12.5, color: INK, marginBottom: 10 }}>
                  <input type="checkbox" checked={f.foreignNationalsConsidered} onChange={flag("foreignNationalsConsidered")} style={{ marginTop: 2 }} />
                  <span>People who are not South African citizens can be considered, if they have the right to work here</span>
                </label>
                <L label="Checks the client will run (criminal record, qualifications, references…)">
                  <textarea rows={2} value={f.vettingChecks} onChange={set("vettingChecks")} style={area} />
                </L>
              </Section>

              <Section title="Internal notes (not shown to candidates)">
                <textarea rows={2} value={f.notes} onChange={set("notes")} style={area} />
              </Section>
            </div>

            <div style={{ flex: "1 1 40%", borderLeft: `1px solid ${BORDER}`, background: CANVAS, overflowY: "auto", padding: "20px 20px" }}>
              <div style={{ fontSize: 12.5, fontWeight: 800, color: INK, marginBottom: 6 }}>Is it ready to advertise?</div>
              {check ? (
                <>
                  <div style={{ display: "flex", justifyContent: "space-between", fontSize: 12, color: MUTED, marginBottom: 4 }}>
                    <span>{check.readinessPct}% of what candidates ask about</span>
                  </div>
                  <div style={{ height: 6, background: "var(--hf-surface)", borderRadius: 3, marginBottom: 8 }}>
                    <div style={{ width: `${check.readinessPct}%`, height: 6, background: NAVY, borderRadius: 3 }} />
                  </div>
                  {check.missing.length > 0 && (
                    <div style={{ fontSize: 12, color: MUTED, marginBottom: 12 }}>Still missing: {check.missing.join("; ")}.</div>
                  )}
                  {[...blocks, ...others].map((x, i) => {
                    const t = levelStyle(x.level)
                    return (
                      <div key={i} style={{ background: t.bg, color: t.c, borderRadius: 8, padding: "8px 10px", fontSize: 12, marginBottom: 8 }}>
                        <b>{t.tag}.</b> {x.text}
                      </div>
                    )
                  })}
                  {mustConfirm && (
                    <label style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 12, color: INK, margin: "6px 0 12px" }}>
                      <input type="checkbox" checked={confirmed} onChange={e => setConfirmed(e.target.checked)} style={{ marginTop: 2 }} />
                      <span>I have checked the wording flagged in red and it is lawful for this role. My name will be recorded.</span>
                    </label>
                  )}
                </>
              ) : <div style={{ fontSize: 12, color: FAINT }}>Checking…</div>}

              <div style={{ fontSize: 12.5, fontWeight: 800, color: INK, margin: "14px 0 6px" }}>Advert text</div>
              <pre style={{ whiteSpace: "pre-wrap", fontFamily: "inherit", fontSize: 12, color: INK, background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, padding: 10, margin: 0 }}>
                {preview || "Fill in the role and the advert text appears here."}
              </pre>
              <div style={{ fontSize: 11, color: FAINT, marginTop: 6 }}>
                Copy this into "Candidates" for the role to show it in the candidate portal. The client is not named and pay is left out.
              </div>

              <div style={{ fontSize: 11, color: FAINT, marginTop: 16, borderTop: `1px solid ${BORDER}`, paddingTop: 10 }}>
                This check catches common problems. It is guidance, not legal advice: it can miss things and can flag harmless wording. Never charge a candidate a fee.
                Confirm unusual requirements with an employment lawyer.
              </div>
            </div>
          </div>
        )}

        <div style={{ padding: "12px 24px", borderTop: `1px solid ${BORDER}`, display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12 }}>
          <div style={{ flex: 1, fontSize: 12.5, color: "var(--hf-danger-text)" }}>{error}</div>
          <button onClick={onClose} style={btnSecondary}>Cancel</button>
          <button onClick={submit} disabled={saving || !loaded} style={btnPrimary}>{saving ? "Saving…" : requisition ? "Save role" : "Create role"}</button>
        </div>
      </div>
    </div>
  )
}
