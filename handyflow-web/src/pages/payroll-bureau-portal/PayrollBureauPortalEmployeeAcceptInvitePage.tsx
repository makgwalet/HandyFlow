// An employee opens the emailed invite, confirms the last four characters of their ID or passport number and chooses a password.
import { useState } from "react"
import { useNavigate, useSearchParams } from "react-router-dom"
import { payrollBureauPortalApi } from "../../api/payrollBureauPortal.api"
import { usePortalAuthStore } from "../../store/portalAuth.store"
import { color, radius, shadow, space, type } from "../accountant-portal/portal-theme"
import { MIN_PASSWORD, registerProblem } from "../payroll-bureau/selfServiceHelpers"

const labelStyle: React.CSSProperties = { display: "block", fontSize: 12.5, fontWeight: 600, color: color.slate, marginBottom: space(1.5) }
const inputStyle: React.CSSProperties = { width: "100%", padding: "11px 13px", border: `1.5px solid ${color.border}`, borderRadius: 8, fontSize: 14, boxSizing: "border-box", fontFamily: type.family, color: color.ink, outline: "none" }

export function PayrollBureauPortalEmployeeAcceptInvitePage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const token = searchParams.get("token") ?? ""
  const setAuth = usePortalAuthStore(s => s.setAuth)
  const [form, setForm] = useState({ idLast4: "", password: "", confirm: "" })
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(false)

  if (!token) {
    return (
      <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", background: color.canvas, fontFamily: type.family, padding: space(4) }}>
        <p style={{ color: color.slate, fontSize: 14, maxWidth: 340, textAlign: "center" }}>This invite link is missing its token. Please use the link from your invitation email.</p>
      </div>
    )
  }

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    const problem = registerProblem(form)
    if (problem) { setError(problem); return }
    setError(""); setLoading(true)
    try {
      const res = await payrollBureauPortalApi.registerEmployee({ inviteToken: token, idLast4: form.idLast4.trim(), password: form.password })
      setAuth(res.token, { portalUserId: res.portalUserId, email: res.email, fullName: res.fullName })
      navigate("/payroll-bureau/portal/employee", { replace: true })
    } catch (err) {
      setError((err as { response?: { data?: { message?: string } } }).response?.data?.message ?? "We could not set up your account. The link may have expired; ask your employer to send it again.")
    } finally { setLoading(false) }
  }

  return (
    <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", background: color.canvas, fontFamily: type.family, padding: space(4) }}>
      <div style={{ width: 420, maxWidth: "100%", background: color.surface, borderRadius: radius.lg, padding: space(9), boxShadow: shadow.modal, border: `1px solid ${color.border}` }}>
        <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, margin: 0 }}>Set up your payslip account</h1>
        <p style={{ fontSize: 13.5, color: color.muted, margin: `${space(1.5)} 0 ${space(6)}` }}>See your payslips, leave and tax certificates in one place.</p>
        <form onSubmit={submit}>
          <div style={{ marginBottom: space(4) }}>
            <label style={labelStyle} htmlFor="idLast4">Last 4 characters of your ID or passport number</label>
            <input id="idLast4" autoFocus maxLength={4} autoComplete="off" value={form.idLast4} onChange={e => setForm({ ...form, idLast4: e.target.value })} style={inputStyle} />
          </div>
          <div style={{ marginBottom: space(4) }}>
            <label style={labelStyle} htmlFor="password">Choose a password</label>
            <input id="password" type="password" autoComplete="new-password" value={form.password} onChange={e => setForm({ ...form, password: e.target.value })} style={inputStyle} />
            <div style={{ fontSize: 11.5, color: color.faint, marginTop: space(1) }}>At least {MIN_PASSWORD} characters</div>
          </div>
          <div style={{ marginBottom: space(5) }}>
            <label style={labelStyle} htmlFor="confirm">Confirm password</label>
            <input id="confirm" type="password" autoComplete="new-password" value={form.confirm} onChange={e => setForm({ ...form, confirm: e.target.value })} style={inputStyle} />
          </div>
          {error && <div role="alert" style={{ marginBottom: space(4), padding: `${space(2.5)} ${space(3.5)}`, background: color.redBg, borderRadius: radius.sm, fontSize: 13, color: color.redText }}>{error}</div>}
          <button type="submit" disabled={loading} style={{ width: "100%", padding: `${space(3)} 0`, background: color.navy, color: "var(--hf-text-on-solid)", border: "none", borderRadius: radius.sm, fontSize: 14, fontWeight: 700, cursor: loading ? "default" : "pointer" }}>
            {loading ? "Setting up…" : "Create my account"}
          </button>
        </form>
      </div>
    </div>
  )
}
