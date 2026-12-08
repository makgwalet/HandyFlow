// src/pages/accountant-portal/PortalPasswordPages.tsx — "forgot password" and "set a new password" for the client portal
import { useState } from "react"
import { Link, useNavigate, useSearchParams } from "react-router-dom"
import { portalApi } from "../../api/portal.api"
import { color, radius, shadow, space, type } from "./portal-theme"
import { newPasswordProblem } from "./portalPassword"

function Frame({ title, intro, children }: { title: string; intro: string; children: React.ReactNode }) {
  return (
    <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", background: color.canvas, fontFamily: type.family, padding: space(4) }}>
      <div style={{ width: 400, maxWidth: "100%", background: color.surface, borderRadius: radius.lg, padding: space(9), boxShadow: shadow.modal, border: `1px solid ${color.border}` }}>
        <h1 style={{ fontSize: 20, fontWeight: 800, color: color.ink, margin: 0 }}>{title}</h1>
        <p style={{ fontSize: 13.5, color: color.muted, margin: `${space(1.5)} 0 ${space(6)}`, lineHeight: 1.5 }}>{intro}</p>
        {children}
      </div>
    </div>
  )
}

const label: React.CSSProperties = { display: "block", fontSize: 12.5, fontWeight: 600, color: color.slate, marginBottom: space(1.5) }
const input: React.CSSProperties = { width: "100%", padding: "11px 13px", border: `1.5px solid ${color.border}`, borderRadius: 8, fontSize: 14, boxSizing: "border-box", fontFamily: type.family, color: color.ink }
const button: React.CSSProperties = { width: "100%", padding: `${space(3)} 0`, background: color.navy, color: "var(--hf-text-on-solid)", border: "none", borderRadius: radius.sm, fontSize: 14, fontWeight: 700, cursor: "pointer" }
const errorBox: React.CSSProperties = { marginBottom: space(4), padding: `${space(2.5)} ${space(3.5)}`, background: color.redBg, borderRadius: radius.sm, fontSize: 13, color: color.redText }

export function PortalForgotPasswordPage() {
  const [email, setEmail] = useState("")
  const [sent, setSent] = useState(false)
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(false)

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError("")
    setLoading(true)
    try {
      await portalApi.forgotPassword(email)
      setSent(true)
    } catch (err: any) {
      setError(err.response?.data?.message ?? "Something went wrong — please try again")
    } finally {
      setLoading(false)
    }
  }

  if (sent) {
    return (
      <Frame title="Check your email" intro="If that address has a portal account, we have sent a link to set a new password. It works for 15 minutes.">
        <Link to="/accountant/portal/login" style={{ color: color.navy, fontWeight: 600, fontSize: 13.5 }}>Back to sign in</Link>
      </Frame>
    )
  }
  return (
    <Frame title="Forgot your password?" intro="Enter your email and we will send you a link to choose a new one.">
      <form onSubmit={submit}>
        <label style={label} htmlFor="fp-email">Email</label>
        <input id="fp-email" type="email" required autoFocus value={email} onChange={e => setEmail(e.target.value)} style={{ ...input, marginBottom: space(5) }} />
        {error && <div style={errorBox}>{error}</div>}
        <button type="submit" disabled={loading} style={button}>{loading ? "Sending…" : "Send reset link"}</button>
      </form>
      <div style={{ marginTop: space(4), textAlign: "center" as const }}>
        <Link to="/accountant/portal/login" style={{ color: color.muted, fontSize: 13 }}>Back to sign in</Link>
      </div>
    </Frame>
  )
}

export function PortalResetPasswordPage() {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const token = params.get("token") ?? ""
  const [password, setPassword] = useState("")
  const [confirm, setConfirm] = useState("")
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(false)
  const [done, setDone] = useState(false)

  if (!token) {
    return (
      <Frame title="Link not complete" intro="This reset link is missing its token. Please use the link from your email, or ask for a new one.">
        <Link to="/accountant/portal/forgot-password" style={{ color: color.navy, fontWeight: 600, fontSize: 13.5 }}>Ask for a new link</Link>
      </Frame>
    )
  }

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    const problem = newPasswordProblem(password, confirm)
    if (problem) { setError(problem); return }
    setError("")
    setLoading(true)
    try {
      await portalApi.resetPassword(token, password)
      setDone(true)
      setTimeout(() => navigate("/accountant/portal/login", { replace: true }), 2500)
    } catch (err: any) {
      setError(err.response?.data?.message ?? "This link is invalid or has expired — please ask for a new one")
    } finally {
      setLoading(false)
    }
  }

  if (done) {
    return (
      <Frame title="Password changed" intro="You can now sign in with your new password.">
        <Link to="/accountant/portal/login" style={{ color: color.navy, fontWeight: 600, fontSize: 13.5 }}>Go to sign in</Link>
      </Frame>
    )
  }
  return (
    <Frame title="Choose a new password" intro="At least 8 characters.">
      <form onSubmit={submit}>
        <label style={label} htmlFor="rp-pw">New password</label>
        <input id="rp-pw" type="password" required autoFocus value={password} onChange={e => setPassword(e.target.value)} style={{ ...input, marginBottom: space(4) }} />
        <label style={label} htmlFor="rp-pw2">Confirm new password</label>
        <input id="rp-pw2" type="password" required value={confirm} onChange={e => setConfirm(e.target.value)} style={{ ...input, marginBottom: space(5) }} />
        {error && <div style={errorBox}>{error}</div>}
        <button type="submit" disabled={loading} style={button}>{loading ? "Saving…" : "Change password"}</button>
      </form>
      {error.includes("expired") && (
        <div style={{ marginTop: space(4), textAlign: "center" as const }}>
          <Link to="/accountant/portal/forgot-password" style={{ color: color.navy, fontSize: 13 }}>Ask for a new link</Link>
        </div>
      )}
    </Frame>
  )
}
