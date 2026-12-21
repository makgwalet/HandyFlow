// src/pages/cs-portal/CsPortalResetPages.tsx
import { useState } from "react"
import { Link, useSearchParams } from "react-router-dom"
import { csPortalApi } from "../../api/csPortal.api"
import { color, radius, shadow, space, type } from "../accountant-portal/portal-theme"
import { errText } from "../fm-portal/portalKit"
import { passwordProblem } from "./csPortalRules"

function Shell({ title, intro, children }: { title: string; intro: string; children: React.ReactNode }) {
  return (
    <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", background: color.canvas, fontFamily: type.family, padding: space(4) }}>
      <div style={{ width: 400, maxWidth: "100%", background: color.surface, borderRadius: radius.lg, padding: space(8), boxShadow: shadow.modal, border: `1px solid ${color.border}` }}>
        <h1 style={{ fontSize: 22, fontWeight: 800, color: color.ink, margin: 0, letterSpacing: "-0.02em" }}>{title}</h1>
        <p style={{ fontSize: 13.5, color: color.muted, margin: `${space(1.5)} 0 ${space(6)}`, lineHeight: 1.5 }}>{intro}</p>
        {children}
        <p style={{ fontSize: 12.5, margin: `${space(5)} 0 0`, textAlign: "center" }}><Link to="/compliance-services/portal/login" style={{ color: color.navy, fontWeight: 600 }}>Back to sign in</Link></p>
      </div>
    </div>
  )
}

export function CsPortalForgotPasswordPage() {
  const [email, setEmail] = useState("")
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(false)
  const [sent, setSent] = useState(false)

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(""); setLoading(true)
    try { await csPortalApi.forgotPassword({ email: email.trim() }); setSent(true) }
    catch (err) { setError(errText(err, "Something went wrong. Please try again.")) }
    finally { setLoading(false) }
  }

  return (
    <Shell title="Forgot your password?" intro="Enter your email and we will send you a link to choose a new one.">
      {sent ? (
        <div role="status" style={note}>If that email has a portal account, a reset link is on its way. The link works for 15 minutes.</div>
      ) : (
        <form onSubmit={submit}>
          <label htmlFor="csf-email" style={label}>Email address</label>
          <input id="csf-email" type="email" required autoFocus value={email} onChange={e => setEmail(e.target.value)} style={{ ...field, marginBottom: space(5) }} />
          {error && <div role="alert" style={alert}>{error}</div>}
          <button type="submit" disabled={loading} style={submitStyle(loading)}>{loading ? "Sending…" : "Send reset link"}</button>
        </form>
      )}
    </Shell>
  )
}

export function CsPortalResetPasswordPage() {
  const [params] = useSearchParams()
  const token = params.get("token") ?? ""
  const [password, setPassword] = useState("")
  const [confirm, setConfirm] = useState("")
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(false)
  const [done, setDone] = useState(false)

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    const problem = passwordProblem(password, confirm)
    if (problem) { setError(problem); return }
    setError(""); setLoading(true)
    try { await csPortalApi.resetPassword({ token, newPassword: password }); setDone(true) }
    catch (err) { setError(errText(err, "This reset link is invalid or has expired. Please ask for a new one.")) }
    finally { setLoading(false) }
  }

  if (!token) {
    return <Shell title="Choose a new password" intro="This link is missing its code."><div role="alert" style={alert}>Open the link from your email again, or <Link to="/compliance-services/portal/auth/forgot-password">ask for a new one</Link>.</div></Shell>
  }
  return (
    <Shell title="Choose a new password" intro="Pick a password you have not used before.">
      {done ? (
        <div role="status" style={note}>Password changed. <Link to="/compliance-services/portal/login" style={{ color: color.navy, fontWeight: 600 }}>Sign in</Link></div>
      ) : (
        <form onSubmit={submit}>
          <label htmlFor="csr-password" style={label}>New password</label>
          <input id="csr-password" type="password" required autoFocus value={password} onChange={e => setPassword(e.target.value)} style={{ ...field, marginBottom: space(4) }} />
          <label htmlFor="csr-confirm" style={label}>Confirm new password</label>
          <input id="csr-confirm" type="password" required value={confirm} onChange={e => setConfirm(e.target.value)} style={{ ...field, marginBottom: space(5) }} />
          {error && <div role="alert" style={alert}>{error}</div>}
          <button type="submit" disabled={loading} style={submitStyle(loading)}>{loading ? "Saving…" : "Change password"}</button>
        </form>
      )}
    </Shell>
  )
}

const label: React.CSSProperties = { display: "block", fontSize: 12.5, fontWeight: 600, color: color.slate, marginBottom: space(1.5) }
const field: React.CSSProperties = { width: "100%", padding: "11px 13px", border: `1.5px solid ${color.border}`, borderRadius: 8, fontSize: 14, boxSizing: "border-box", fontFamily: type.family, color: color.ink }
const alert: React.CSSProperties = { marginBottom: space(4), padding: `${space(2.5)} ${space(3.5)}`, background: color.redBg, border: "1px solid var(--hf-danger-border)", borderRadius: radius.sm, fontSize: 13, color: color.redText }
const note: React.CSSProperties = { padding: `${space(3)} ${space(3.5)}`, background: color.canvas, border: `1px solid ${color.border}`, borderRadius: radius.sm, fontSize: 13.5, color: color.ink, lineHeight: 1.5 }
const submitStyle = (loading: boolean): React.CSSProperties => ({ width: "100%", padding: `${space(3)} 0`, background: loading ? color.navyDark : color.navy, color: "var(--hf-text-on-solid)", border: "none", borderRadius: radius.sm, fontSize: 14, fontWeight: 700, cursor: loading ? "default" : "pointer" })
