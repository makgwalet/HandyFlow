// src/pages/recruitment-agency-portal/CandidatePortal.tsx
//
// The candidate's own portal: sign in, accept an invite, then look at their details, what they have agreed to, their applications,
// and download their data. Candidates never see screening scores, notes, or client names.
import { useEffect, useState } from "react"
import { useNavigate, useSearchParams } from "react-router-dom"
import { recruitmentAgencyCandidateApi as api, type AgencyLink, type MyApplication, type MyErasureRequest, type MyProfile, type MyProfileUpdate, type OpenRole } from "../../api/recruitmentAgencyCandidate.api"
import { usePortalAuthStore } from "../../store/portalAuth.store"
import { CONSENT_PURPOSES, NOTICE_LABEL, SA_PROVINCES, WORK_AUTH_LABEL, type Consent, type ConsentStatement } from "../../types/recruitmentAgency.types"
import { color, radius, shadow, space, type } from "../accountant-portal/portal-theme"

const HOME = "/recruitment-agency/candidate-portal"
const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const fmtD = (d?: string | null) => (d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—")

const labelStyle: React.CSSProperties = { display: "block", fontSize: 12.5, fontWeight: 600, color: color.slate, marginBottom: space(1.5) }
const inputStyle: React.CSSProperties = { width: "100%", padding: "11px 13px", border: `1.5px solid ${color.border}`, borderRadius: 8, fontSize: 14, boxSizing: "border-box", fontFamily: type.family, color: color.ink }
const primaryBtn: React.CSSProperties = { padding: "10px 18px", background: color.navy, color: "var(--hf-text-on-solid)", border: "none", borderRadius: radius.sm, fontSize: 14, fontWeight: 700, cursor: "pointer" }
const linkBtn: React.CSSProperties = { background: "none", border: "none", color: color.navyText, fontWeight: 600, cursor: "pointer", fontSize: 13, padding: 0, textDecoration: "underline" }
const errorBox = (text: string) => <div role="alert" style={{ margin: `${space(3)} 0`, padding: `${space(2.5)} ${space(3.5)}`, background: color.redBg, borderRadius: radius.sm, fontSize: 13, color: color.redText }}>{text}</div>

function Card({ title, subtitle, children }: { title: string; subtitle?: string; children: React.ReactNode }) {
  return (
    <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", background: color.canvas, fontFamily: type.family, padding: space(4) }}>
      <div style={{ width: 420, maxWidth: "100%", background: color.surface, borderRadius: radius.lg, padding: space(9), boxShadow: shadow.modal, border: `1px solid ${color.border}` }}>
        <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, margin: 0 }}>{title}</h1>
        {subtitle && <p style={{ fontSize: 13.5, color: color.muted, margin: `${space(1.5)} 0 ${space(6)}` }}>{subtitle}</p>}
        {children}
      </div>
    </div>
  )
}

export function CandidatePortalLoginPage() {
  const navigate = useNavigate()
  const setAuth = usePortalAuthStore(s => s.setAuth)
  const [email, setEmail] = useState(""), [password, setPassword] = useState("")
  const [error, setError] = useState(""), [loading, setLoading] = useState(false)
  const submit = async (e: React.FormEvent) => {
    e.preventDefault(); setError(""); setLoading(true)
    try {
      const r = await api.login({ email, password })
      setAuth(r.token, { portalUserId: r.portalUserId, email: r.email, fullName: r.fullName })
      navigate(HOME, { replace: true })
    } catch (err) { setError(msg(err, "Invalid email or password")) } finally { setLoading(false) }
  }
  return (
    <Card title="Candidate portal" subtitle="Sign in to see your details and applications">
      <form onSubmit={submit}>
        <div style={{ marginBottom: space(4) }}><label style={labelStyle}>Email</label><input type="email" required autoFocus value={email} onChange={e => setEmail(e.target.value)} style={inputStyle} /></div>
        <div style={{ marginBottom: space(5) }}><label style={labelStyle}>Password</label><input type="password" required value={password} onChange={e => setPassword(e.target.value)} style={inputStyle} /></div>
        {error && errorBox(error)}
        <button type="submit" disabled={loading} style={{ ...primaryBtn, width: "100%" }}>{loading ? "Signing in…" : "Sign in"}</button>
      </form>
    </Card>
  )
}

export function CandidatePortalAcceptInvitePage() {
  const navigate = useNavigate()
  const token = useSearchParams()[0].get("token") ?? ""
  const setAuth = usePortalAuthStore(s => s.setAuth)
  const [existing, setExisting] = useState(false)
  const [fullName, setFullName] = useState(""), [email, setEmail] = useState("")
  const [password, setPassword] = useState(""), [confirm, setConfirm] = useState("")
  const [error, setError] = useState(""), [loading, setLoading] = useState(false)

  if (!token) return <Card title="Invite link"><p style={{ color: color.slate, fontSize: 14 }}>This link is missing its token. Please use the link from your invitation email.</p></Card>

  const submit = async (e: React.FormEvent) => {
    e.preventDefault(); setError("")
    if (!existing && password !== confirm) { setError("The two passwords don't match"); return }
    if (!existing && password.length < 8) { setError("Use at least 8 characters"); return }
    setLoading(true)
    try {
      if (existing) {
        const r = await api.login({ email, password })
        setAuth(r.token, { portalUserId: r.portalUserId, email: r.email, fullName: r.fullName })
        await api.acceptInvite(token)
      } else {
        const r = await api.register({ inviteToken: token, password, fullName })
        setAuth(r.token, { portalUserId: r.portalUserId, email: r.email, fullName: r.fullName })
      }
      navigate(HOME, { replace: true })
    } catch (err: any) {
      if (err?.response?.data?.errorCode === "ACCOUNT_EXISTS") setExisting(true)
      setError(msg(err, "That didn't work. The invite may have expired."))
    } finally { setLoading(false) }
  }

  return (
    <Card title={existing ? "Sign in to accept" : "Set up your account"} subtitle={existing ? "Use the account you already have" : "Create a password to open your candidate portal"}>
      <form onSubmit={submit}>
        {!existing && <div style={{ marginBottom: space(4) }}><label style={labelStyle}>Your full name</label><input required autoFocus value={fullName} onChange={e => setFullName(e.target.value)} style={inputStyle} /></div>}
        {existing && <div style={{ marginBottom: space(4) }}><label style={labelStyle}>Email</label><input type="email" required value={email} onChange={e => setEmail(e.target.value)} style={inputStyle} /></div>}
        <div style={{ marginBottom: space(4) }}><label style={labelStyle}>Password</label><input type="password" required value={password} onChange={e => setPassword(e.target.value)} style={inputStyle} /></div>
        {!existing && <div style={{ marginBottom: space(5) }}><label style={labelStyle}>Confirm password</label><input type="password" required value={confirm} onChange={e => setConfirm(e.target.value)} style={inputStyle} /></div>}
        {error && errorBox(error)}
        <button type="submit" disabled={loading} style={{ ...primaryBtn, width: "100%" }}>{loading ? "Please wait…" : existing ? "Sign in and accept" : "Create account"}</button>
        <p style={{ textAlign: "center", marginTop: space(4) }}>
          <button type="button" style={linkBtn} onClick={() => { setExisting(!existing); setError("") }}>{existing ? "I'm new, create an account" : "I already have an account"}</button>
        </p>
      </form>
    </Card>
  )
}

type Tab = "details" | "consent" | "roles" | "applications" | "data"

export function CandidatePortalHomePage() {
  const navigate = useNavigate()
  const user = usePortalAuthStore(s => s.user)
  const logout = usePortalAuthStore(s => s.logout)
  const [agencies, setAgencies] = useState<AgencyLink[] | null>(null)
  const [grantId, setGrantId] = useState<string>("")
  const [tab, setTab] = useState<Tab>("details")
  const [error, setError] = useState("")

  useEffect(() => {
    api.agencies().then(a => { setAgencies(a); if (a[0]) setGrantId(a[0].grantId) }).catch(e => setError(msg(e, "Could not load your portal")))
  }, [])

  const signOut = () => { logout(); navigate(`${HOME}/login`, { replace: true }) }
  const tabBtn = (t: Tab, label: string) => (
    <button key={t} onClick={() => setTab(t)} style={{ padding: "8px 14px", border: "none", background: "none", cursor: "pointer", fontSize: 13.5, fontWeight: 700,
      color: tab === t ? color.navyText : color.muted, borderBottom: `2px solid ${tab === t ? color.navy : "transparent"}` }}>{label}</button>
  )

  return (
    <div style={{ minHeight: "100vh", background: color.canvas, fontFamily: type.family }}>
      <div style={{ maxWidth: 760, margin: "0 auto", padding: space(6) }}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: space(4) }}>
          <div>
            <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, margin: 0 }}>Candidate portal</h1>
            <div style={{ fontSize: 13, color: color.muted }}>{user?.fullName}</div>
          </div>
          <button style={linkBtn} onClick={signOut}>Sign out</button>
        </div>
        {error && errorBox(error)}
        {agencies && agencies.length === 0 && (
          <div style={{ background: color.surface, padding: space(6), borderRadius: radius.md }}>
            You don't have access to an agency yet. Use the link in your invitation email to join one.
          </div>
        )}
        {agencies && agencies.length > 1 && (
          <select value={grantId} onChange={e => setGrantId(e.target.value)} style={{ ...inputStyle, width: "auto", marginBottom: space(3) }}>
            {agencies.map(a => <option key={a.grantId} value={a.grantId}>{a.agencyName}</option>)}
          </select>
        )}
        {grantId && (
          <div style={{ background: color.surface, borderRadius: radius.md, border: `1px solid ${color.border}`, padding: space(5) }}>
            <div style={{ borderBottom: `1px solid ${color.border}`, marginBottom: space(4), display: "flex", flexWrap: "wrap" }}>
              {tabBtn("details", "My details")}{tabBtn("consent", "What I've agreed to")}{tabBtn("roles", "Open roles")}{tabBtn("applications", "My applications")}{tabBtn("data", "My data")}
            </div>
            {tab === "details" && <DetailsTab grantId={grantId} />}
            {tab === "consent" && <ConsentTab grantId={grantId} />}
            {tab === "roles" && <RolesTab grantId={grantId} />}
            {tab === "applications" && <ApplicationsTab grantId={grantId} />}
            {tab === "data" && <DataTab grantId={grantId} />}
          </div>
        )}
      </div>
    </div>
  )
}

const toForm = (r: MyProfile) => ({
  phone: r.phone ?? "", currentTitle: r.currentTitle ?? "", currentEmployer: r.currentEmployer ?? "", skills: r.skills ?? "",
  summary: r.summary ?? "", city: r.city ?? "", province: r.province ?? "", willingToRelocate: r.willingToRelocate,
  noticePeriod: r.noticePeriod ?? "", expectedSalary: r.expectedSalary == null ? "" : String(r.expectedSalary),
  workAuthorisation: r.workAuthorisation ?? "", workPermitExpiresOn: r.workPermitExpiresOn ?? "",
  highestQualification: r.highestQualification ?? "", yearsExperience: r.yearsExperience == null ? "" : String(r.yearsExperience),
  linkedinUrl: r.linkedinUrl ?? "",
})

function DetailsTab({ grantId }: { grantId: string }) {
  const [p, setP] = useState<MyProfile | null>(null)
  const [form, setForm] = useState<ReturnType<typeof toForm> | null>(null)
  const [note, setNote] = useState(""), [error, setError] = useState(""), [saving, setSaving] = useState(false)
  useEffect(() => {
    api.profile(grantId).then(r => { setP(r); setForm(toForm(r)) })
      .catch(e => setError(msg(e, "Could not load your details")))
  }, [grantId])
  const save = async () => {
    if (!form) return
    setSaving(true); setError(""); setNote("")
    const body: MyProfileUpdate = {
      ...form,
      expectedSalary: form.expectedSalary.trim() === "" ? null : Number(form.expectedSalary),
      yearsExperience: form.yearsExperience.trim() === "" ? null : Number(form.yearsExperience),
      workPermitExpiresOn: form.workAuthorisation === "WORK_PERMIT" && form.workPermitExpiresOn ? form.workPermitExpiresOn : null,
    }
    try { const saved = await api.updateProfile(grantId, body); setP(saved); setForm(toForm(saved)); setNote("Saved") }
    catch (e) { setError(msg(e, "Could not save")) } finally { setSaving(false) }
  }
  const [cvBusy, setCvBusy] = useState(false)
  const uploadCv = async (file: File | undefined) => {
    if (!file) return
    setCvBusy(true); setError(""); setNote("")
    try { await api.uploadCv(grantId, file); setP(await api.profile(grantId)); setNote("CV saved") } catch (e) { setError(msg(e, "Could not upload your CV")) } finally { setCvBusy(false) }
  }
  if (!p || !form) return error ? errorBox(error) : <p>Loading…</p>
  const set = (patch: Partial<typeof form>) => setForm({ ...form, ...patch })
  const text = (key: "phone" | "currentTitle" | "currentEmployer" | "skills" | "city" | "highestQualification" | "linkedinUrl", label: string, hint?: string) => (
    <div style={{ marginBottom: space(3) }}><label style={labelStyle}>{label}</label>
      <input value={form[key]} onChange={e => set({ [key]: e.target.value })} style={inputStyle} />
      {hint && <div style={{ fontSize: 12, color: color.muted, marginTop: 4 }}>{hint}</div>}</div>
  )
  const select = (key: "province" | "noticePeriod" | "workAuthorisation", label: string, options: [string, string][]) => (
    <div style={{ marginBottom: space(3) }}><label style={labelStyle}>{label}</label>
      <select value={form[key]} onChange={e => set({ [key]: e.target.value })} style={inputStyle}>
        <option value="">Not sure / prefer not to say</option>
        {options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
      </select></div>
  )
  return (
    <div>
      <p style={{ fontSize: 13, color: color.muted, marginTop: 0 }}>{p.fullName} · {p.email} · {p.hasCv ? "CV on file" : "No CV on file yet"}. To change your name or email, ask {p.agencyName}.</p>
      <p style={{ fontSize: 13, color: color.muted }}>Keeping these up to date helps {p.agencyName} match you to the right roles. Everything is optional, and you can change it whenever you like.</p>
      {text("phone", "Phone")}{text("currentTitle", "Current job title")}{text("currentEmployer", "Current employer")}
      {text("highestQualification", "Highest qualification", "For example: Matric, National Diploma in Logistics, BCom Accounting")}
      <div style={{ marginBottom: space(3) }}><label style={labelStyle}>Years of experience</label>
        <input type="number" min={0} max={60} value={form.yearsExperience} onChange={e => set({ yearsExperience: e.target.value })} style={inputStyle} /></div>
      {text("skills", "Skills", "Separate them with commas, for example: Excel, Pastel, Forklift licence")}
      <div style={{ marginBottom: space(3) }}><label style={labelStyle}>About you</label>
        <textarea value={form.summary} maxLength={2000} rows={4} onChange={e => set({ summary: e.target.value })} style={{ ...inputStyle, resize: "vertical" }} /></div>
      {text("city", "Town or city")}
      {select("province", "Province", SA_PROVINCES.map(x => [x, x]))}
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, color: color.ink, marginBottom: space(3) }}>
        <input type="checkbox" checked={form.willingToRelocate} onChange={e => set({ willingToRelocate: e.target.checked })} /> I would move for the right role
      </label>
      {select("noticePeriod", "How soon can you start", Object.entries(NOTICE_LABEL))}
      <div style={{ marginBottom: space(3) }}><label style={labelStyle}>Expected pay per month (rand, before tax)</label>
        <input type="number" min={0} value={form.expectedSalary} onChange={e => set({ expectedSalary: e.target.value })} style={inputStyle} /></div>
      {select("workAuthorisation", "Right to work in South Africa", Object.entries(WORK_AUTH_LABEL))}
      {form.workAuthorisation === "WORK_PERMIT" && (
        <div style={{ marginBottom: space(3) }}><label style={labelStyle}>When does your work permit end</label>
          <input type="date" value={form.workPermitExpiresOn} onChange={e => set({ workPermitExpiresOn: e.target.value })} style={inputStyle} /></div>
      )}
      {text("linkedinUrl", "Profile link (optional)", "A web address starting with https://")}
      <div style={{ marginBottom: space(3) }}>
        <label style={labelStyle}>{p.hasCv ? "Replace your CV" : "Upload your CV"} (PDF or Word, up to 10 MB)</label>
        <input type="file" accept=".pdf,.doc,.docx" disabled={cvBusy} onChange={e => { uploadCv(e.target.files?.[0]); e.target.value = "" }} />
        {cvBusy && <span style={{ marginLeft: space(3), fontSize: 13 }}>Uploading…</span>}
      </div>
      {error && errorBox(error)}
      <button style={primaryBtn} disabled={saving} onClick={save}>{saving ? "Saving…" : "Save changes"}</button>
      {note && <span style={{ marginLeft: space(3), fontSize: 13, color: color.greenText }}>{note}</span>}
    </div>
  )
}

function ConsentTab({ grantId }: { grantId: string }) {
  const [items, setItems] = useState<Consent[]>([])
  const [statement, setStatement] = useState<ConsentStatement | null>(null)
  const [error, setError] = useState(""), [busy, setBusy] = useState(false)
  const load = () => api.consents(grantId).then(setItems).catch(e => setError(msg(e, "Could not load")))
  useEffect(() => { load(); api.statement().then(setStatement).catch(() => {}) }, [grantId])
  const run = async (fn: () => Promise<unknown>, failure: string) => {
    setBusy(true); setError("")
    try { await fn(); await load() } catch (e) { setError(msg(e, failure)) } finally { setBusy(false) }
  }
  const active = (purpose: string) => items.find(c => c.purpose === purpose && (c.state === "VALID" || c.state === "NOT_YET_VALID"))
  return (
    <div>
      {statement && <p style={{ fontSize: 13, color: color.slate, marginTop: 0 }}>{statement.statement}</p>}
      {error && errorBox(error)}
      {CONSENT_PURPOSES.map(({ value, label }) => {
        const c = active(value)
        return (
          <div key={value} style={{ padding: `${space(3)} 0`, borderTop: `1px solid ${color.border}`, display: "flex", justifyContent: "space-between", alignItems: "center", gap: space(3) }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: 14, color: color.ink }}>{label}</div>
              <div style={{ fontSize: 12.5, color: color.muted }}>{c ? `Agreed ${fmtD(c.grantedOn)}, runs to ${fmtD(c.expiresOn)}` : "Not agreed"}</div>
            </div>
            {c
              ? <button style={linkBtn} disabled={busy} onClick={() => run(() => api.withdrawConsent(grantId, c.id, ""), "Could not withdraw")}>Withdraw</button>
              : <button style={primaryBtn} disabled={busy} onClick={() => run(() => api.giveConsent(grantId, value), "Could not record your agreement")}>I agree</button>}
          </div>
        )
      })}
    </div>
  )
}

function RolesTab({ grantId }: { grantId: string }) {
  const [roles, setRoles] = useState<OpenRole[] | null>(null)
  const [error, setError] = useState(""), [busy, setBusy] = useState<string | null>(null)
  const load = () => api.roles(grantId).then(setRoles).catch(e => setError(msg(e, "Could not load roles")))
  useEffect(() => { load() }, [grantId])
  const apply = async (id: string) => {
    setBusy(id); setError("")
    try { await api.apply(grantId, id); await load() } catch (e) { setError(msg(e, "Could not apply")) } finally { setBusy(null) }
  }
  if (!roles) return error ? errorBox(error) : <p>Loading…</p>
  return (
    <div>
      {error && errorBox(error)}
      {roles.length === 0 && <p style={{ color: color.muted }}>There are no open roles for you to apply for right now.</p>}
      {roles.map(r => (
        <div key={r.id} style={{ padding: `${space(3)} 0`, borderTop: `1px solid ${color.border}` }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: space(3) }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: 14, color: color.ink }}>{r.title}</div>
              <div style={{ fontSize: 12.5, color: color.muted }}>{[r.location, r.employmentType].filter(Boolean).join(" · ")}</div>
            </div>
            {r.applied
              ? <span style={{ fontSize: 13, fontWeight: 700, color: color.greenText }}>Applied</span>
              : <button style={primaryBtn} disabled={busy === r.id} onClick={() => apply(r.id)}>{busy === r.id ? "Applying…" : "Apply"}</button>}
          </div>
          {r.summary && <p style={{ fontSize: 13, color: color.slate, whiteSpace: "pre-wrap", margin: `${space(2)} 0 0` }}>{r.summary}</p>}
        </div>
      ))}
    </div>
  )
}

function ApplicationsTab({ grantId }: { grantId: string }) {
  const [items, setItems] = useState<MyApplication[] | null>(null)
  const [error, setError] = useState(""), [busy, setBusy] = useState<string | null>(null)
  const load = () => api.applications(grantId).then(setItems).catch(e => setError(msg(e, "Could not load")))
  useEffect(() => { load() }, [grantId])
  const withdraw = async (a: MyApplication) => {
    if (!window.confirm(`Withdraw your application for ${a.jobTitle}?`)) return
    setBusy(a.id); setError("")
    try { await api.withdrawApplication(grantId, a.id, ""); await load() } catch (e) { setError(msg(e, "Could not withdraw")) } finally { setBusy(null) }
  }
  if (!items) return error ? errorBox(error) : <p>Loading…</p>
  if (items.length === 0) return <p style={{ color: color.muted }}>No applications yet.</p>
  return (
    <div>
      {error && errorBox(error)}
      {items.map(a => (
        <div key={a.id} style={{ padding: `${space(3)} 0`, borderTop: `1px solid ${color.border}`, display: "flex", justifyContent: "space-between", gap: space(3) }}>
          <div><div style={{ fontWeight: 700, fontSize: 14, color: color.ink }}>{a.jobTitle}</div><div style={{ fontSize: 12.5, color: color.muted }}>Since {fmtD(a.appliedAt)}</div></div>
          <div style={{ textAlign: "right" }}>
            <div style={{ fontSize: 13, fontWeight: 700, color: color.navyText }}>{a.status}</div>
            {a.canWithdraw && <button style={linkBtn} disabled={busy === a.id} onClick={() => withdraw(a)}>Withdraw</button>}
          </div>
        </div>
      ))}
    </div>
  )
}

function DataTab({ grantId }: { grantId: string }) {
  const [error, setError] = useState("")
  const [erasure, setErasure] = useState<MyErasureRequest | null>(null)
  const [asking, setAsking] = useState(false), [reason, setReason] = useState(""), [busy, setBusy] = useState(false)
  useEffect(() => { api.myErasure(grantId).then(setErasure).catch(() => {}) }, [grantId])
  const ask = async () => {
    setBusy(true); setError("")
    try { setErasure(await api.askErasure(grantId, reason.trim())); setAsking(false) } catch (e) { setError(msg(e, "Could not send your request")) } finally { setBusy(false) }
  }
  const download = async () => {
    setError("")
    try {
      const d = await api.myData(grantId)
      const url = URL.createObjectURL(new Blob([JSON.stringify(d, null, 2)], { type: "application/json" }))
      const a = document.createElement("a"); a.href = url; a.download = "my-data.json"; a.click()
      setTimeout(() => URL.revokeObjectURL(url), 60000)
    } catch (e) { setError(msg(e, "Could not prepare your data")) }
  }
  return (
    <div>
      <p style={{ fontSize: 13.5, color: color.slate, marginTop: 0 }}>You can download a copy of the details, agreements and applications this agency holds for you.</p>
      {error && errorBox(error)}
      <button style={primaryBtn} onClick={download}>Download my data</button>

      <h3 style={{ fontSize: 15, fontWeight: 800, color: color.ink, margin: `${space(8)} 0 ${space(2)}` }}>Delete my details</h3>
      <p style={{ fontSize: 13.5, color: color.slate, marginTop: 0 }}>You can ask the agency to erase your details. Your agreements are withdrawn and your login ends. The agency cannot do it while you have an open application or a placement in progress, and will tell you if it cannot.</p>
      {erasure?.status === "PENDING" && <p style={{ fontSize: 13.5, color: color.ink }}>You asked on {fmtD(erasure.requestedAt)}. The agency has not answered yet.</p>}
      {erasure?.status === "REFUSED" && <p style={{ fontSize: 13.5, color: color.redText }}>Your request on {fmtD(erasure.requestedAt)} was refused{erasure.decisionNote ? `: ${erasure.decisionNote}` : "."}</p>}
      {(!erasure || erasure.status === "REFUSED") && !asking && <button style={linkBtn} onClick={() => setAsking(true)}>Ask the agency to delete my details</button>}
      {asking && (
        <div>
          <label style={labelStyle}>Why (optional)</label>
          <textarea value={reason} onChange={e => setReason(e.target.value)} maxLength={1000} style={{ ...inputStyle, minHeight: 70, marginBottom: space(3) }} />
          <button style={primaryBtn} disabled={busy} onClick={ask}>{busy ? "Sending…" : "Send request"}</button>
          <button style={{ ...linkBtn, marginLeft: space(4) }} onClick={() => setAsking(false)}>Cancel</button>
        </div>
      )}
    </div>
  )
}
