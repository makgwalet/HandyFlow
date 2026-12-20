// The owner portal (PR-21): sign in, accept an invite, and read statements, arrears and signed leases. View and download only.
import { useState } from "react"
import { useQuery, useMutation } from "@tanstack/react-query"
import { Link, Navigate, useNavigate, useSearchParams } from "react-router-dom"
import { usePortalAuthStore } from "../../store/portalAuth.store"
import { ownerPortal } from "../../api/propertyOwnerPortal.api"
import { portalDownload } from "../../api/propertyPortal.client"
import { toast, errorMessage } from "../../store/toast.store"
import { money, day } from "../property/format"

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
const inp: React.CSSProperties = { width: "100%", padding: "10px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "10px 14px", borderRadius: 8, border: "none", background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", fontSize: 14, fontWeight: 700, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "transparent", color: "var(--hf-accent-text)", border: "1px solid var(--hf-border)", fontWeight: 600 }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "14px 16px", marginBottom: 12 }
const h: React.CSSProperties = { fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase", letterSpacing: 0.4, margin: "24px 0 10px" }
const th: React.CSSProperties = { textAlign: "left", fontSize: 12, color: "var(--hf-text-muted)", padding: "6px 8px", borderBottom: "1px solid var(--hf-border)" }
const td: React.CSSProperties = { fontSize: 13, padding: "8px", borderBottom: "1px solid var(--hf-border)" }

function Shell({ title, sub, children }: { title: string; sub?: string; children: React.ReactNode }) {
  return (
    <div style={{ minHeight: "100vh", background: "var(--hf-surface-sunken)", display: "flex", alignItems: "center", justifyContent: "center", fontFamily: "'Inter', system-ui, sans-serif", padding: 16 }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 32, width: 380, maxWidth: "100%", boxShadow: "0 4px 24px rgba(0,0,0,0.06)" }}>
        <p style={{ fontSize: 16, fontWeight: 800, margin: 0 }}>{title}</p>
        {sub && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "2px 0 0" }}>{sub}</p>}
        <div style={{ marginTop: 16 }}>{children}</div>
      </div>
    </div>
  )
}
const Label = ({ t, children }: { t: string; children: React.ReactNode }) => <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 12 }}>{t}{children}</label>

export function OwnerPortalLoginPage() {
  const nav = useNavigate(); const [params] = useSearchParams(); const setAuth = usePortalAuthStore(s => s.setAuth)
  const [email, setEmail] = useState(""); const [password, setPassword] = useState(""); const [error, setError] = useState<string | null>(null)
  const invite = params.get("token")
  const go = useMutation({
    mutationFn: () => ownerPortal.login(email.trim(), password),
    onSuccess: r => { setAuth(r.token, { portalUserId: r.userId, email: r.email, fullName: r.fullName }); nav(invite ? `/property-owner/accept?token=${encodeURIComponent(invite)}` : "/property-owner") },
    onError: e => setError(errorMessage(e, "That email or password is not right.")),
  })
  return (
    <Shell title="Owner sign in" sub="Statements, rent owing and signed leases">
      <form onSubmit={e => { e.preventDefault(); setError(null); go.mutate() }}>
        <Label t="Email"><input style={inp} type="email" required value={email} onChange={e => setEmail(e.target.value)} /></Label>
        <Label t="Password"><input style={inp} type="password" required value={password} onChange={e => setPassword(e.target.value)} /></Label>
        {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</p>}
        <button style={{ ...btn, width: "100%" }} disabled={go.isPending}>{go.isPending ? "Signing in…" : "Sign in"}</button>
      </form>
    </Shell>
  )
}

export function OwnerPortalAcceptPage() {
  const nav = useNavigate(); const [params] = useSearchParams(); const token = params.get("token") ?? ""
  const signedIn = usePortalAuthStore(s => s.token); const setAuth = usePortalAuthStore(s => s.setAuth)
  const [name, setName] = useState(""); const [pw, setPw] = useState(""); const [pw2, setPw2] = useState(""); const [error, setError] = useState<string | null>(null)
  const register = useMutation({
    mutationFn: () => ownerPortal.register(token, pw, name.trim()),
    onSuccess: r => { setAuth(r.token, { portalUserId: r.userId, email: r.email, fullName: r.fullName }); nav("/property-owner") },
    onError: e => setError(errorMessage(e, "This invite link is invalid or has expired.")),
  })
  const accept = useMutation({
    mutationFn: () => ownerPortal.accept(token),
    onSuccess: () => { toast.success("Access added."); nav("/property-owner") },
    onError: e => setError(errorMessage(e, "This invite could not be accepted.")),
  })
  if (!token) return <Shell title="Owner invitation"><p style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>This link is missing its invite token. Please use the exact link from your email.</p></Shell>
  return (
    <Shell title="Accept your invitation" sub="Owner portal">
      {signedIn && <>
        <p style={{ fontSize: 13 }}>You are signed in. Add this owner to your account?</p>
        <button style={{ ...btn, width: "100%" }} disabled={accept.isPending} onClick={() => { setError(null); accept.mutate() }}>Add to my account</button>
        <p style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 14 }}>Not you? <Link to="/property-owner/login" style={{ color: "var(--hf-accent-text)" }}>Sign in with another account</Link></p>
      </>}
      {!signedIn && <form onSubmit={e => { e.preventDefault(); setError(null); if (pw !== pw2) { setError("The passwords do not match."); return } register.mutate() }}>
        <Label t="Your full name"><input style={inp} required value={name} onChange={e => setName(e.target.value)} /></Label>
        <Label t="Choose a password (at least 10 characters)"><input style={inp} type="password" required minLength={10} value={pw} onChange={e => setPw(e.target.value)} /></Label>
        <Label t="Confirm password"><input style={inp} type="password" required value={pw2} onChange={e => setPw2(e.target.value)} /></Label>
        {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</p>}
        <button style={{ ...btn, width: "100%" }} disabled={register.isPending}>{register.isPending ? "Creating…" : "Create my account"}</button>
        <p style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 14 }}>Already have an account? <Link to={`/property-owner/login?token=${encodeURIComponent(token)}`} style={{ color: "var(--hf-accent-text)" }}>Sign in</Link></p>
      </form>}
      {signedIn && error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</p>}
    </Shell>
  )
}

export function OwnerPortalHomePage() {
  const token = usePortalAuthStore(s => s.token); const logout = usePortalAuthStore(s => s.logout)
  const [picked, setPicked] = useState<string | null>(null)
  const mine = useQuery({ queryKey: ["owner-portal-mine"], queryFn: ownerPortal.mine, enabled: !!token })
  if (!token) return <Navigate to="/property-owner/login" replace />
  const owners = Array.isArray(mine.data) ? mine.data : []
  const current = picked ?? (owners.length === 1 ? owners[0].ownerId : null)
  return (
    <div style={{ minHeight: "100vh", background: "var(--hf-surface-sunken)", fontFamily: "'Inter', system-ui, sans-serif" }}>
      <div style={{ maxWidth: 820, margin: "0 auto", padding: "20px 16px 60px" }}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <strong style={{ fontSize: 18 }}>Owner portal</strong>
          <button style={ghost} onClick={() => { logout(); window.location.assign("/property-owner/login") }}>Sign out</button>
        </div>
        {mine.isLoading && <p style={{ fontSize: 13 }}>Loading…</p>}
        {!mine.isLoading && owners.length === 0 && <div style={{ ...card, marginTop: 16 }}><p style={{ margin: 0, fontSize: 14 }}>No owner access is set up for this account yet. Please use the link in your invitation email.</p></div>}
        {owners.length > 1 && !current && <div style={{ marginTop: 16 }}>{owners.map(o => <button key={o.ownerId} style={{ ...ghost, display: "block", width: "100%", textAlign: "left", marginBottom: 8 }} onClick={() => setPicked(o.ownerId)}>{o.name} · {o.agency}</button>)}</div>}
        {current && <OwnerView ownerId={current} onBack={owners.length > 1 ? () => setPicked(null) : undefined} />}
      </div>
    </div>
  )
}

function OwnerView({ ownerId, onBack }: { ownerId: string; onBack?: () => void }) {
  const sum = useQuery({ queryKey: ["owner-portal-summary", ownerId], queryFn: () => ownerPortal.summary(ownerId) })
  const st = useQuery({ queryKey: ["owner-portal-statements", ownerId], queryFn: () => ownerPortal.statements(ownerId) })
  const ls = useQuery({ queryKey: ["owner-portal-leases", ownerId], queryFn: () => ownerPortal.leases(ownerId) })
  const get = (path: string, name: string) => portalDownload(path, name).catch(e => toast.error(errorMessage(e, "The file could not be downloaded.")))
  const s = sum.data, statements = Array.isArray(st.data) ? st.data : [], leases = Array.isArray(ls.data) ? ls.data : []
  if (!s) return <p style={{ fontSize: 13 }}>Loading…</p>
  return (
    <>
      {onBack && <button style={{ ...ghost, margin: "12px 0" }} onClick={onBack}>All my accounts</button>}
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "12px 0 0" }}>{s.agency}</p>
      <h2 style={{ margin: "2px 0 12px" }}>{s.name}</h2>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
        <div style={{ ...card, flex: 1, minWidth: 180 }}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Rent owing by tenants</div><div style={{ fontSize: 22, fontWeight: 800 }}>{money(s.arrearsTotal)}</div></div>
        <div style={{ ...card, flex: 1, minWidth: 180 }}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Held back for you</div><div style={{ fontSize: 22, fontWeight: 800 }}>{money(s.reserveHeld)}</div></div>
      </div>

      <div style={h}>Your properties</div>
      <div style={card}>{s.properties.length === 0 ? <p style={{ margin: 0, fontSize: 13 }}>No properties yet.</p> : s.properties.map(p => <div key={p.name} style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "4px 0" }}><span>{p.name}</span><span>{p.occupied} of {p.units} units let</span></div>)}</div>

      <div style={h}>Rent owing</div>
      {s.arrears.length === 0 ? <div style={card}><p style={{ margin: 0, fontSize: 13 }}>Nothing is owing right now.</p></div> : (
        <div style={card}><table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={th}>Property</th><th style={th}>Unit</th><th style={th}>Tenant</th><th style={{ ...th, textAlign: "right" }}>Owing</th></tr></thead>
          <tbody>{s.arrears.map((a, i) => <tr key={i}><td style={td}>{a.property}</td><td style={td}>{a.unit}</td><td style={td}>{a.lessee}</td><td style={{ ...td, textAlign: "right" }}>{money(a.owing)}</td></tr>)}</tbody></table></div>)}

      <div style={h}>Statements</div>
      {statements.length === 0 ? <div style={card}><p style={{ margin: 0, fontSize: 13 }}>No statements yet.</p></div> : (
        <div style={card}><table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={th}>Month</th><th style={{ ...th, textAlign: "right" }}>Collected</th><th style={{ ...th, textAlign: "right" }}>Paid to you</th><th style={th}>Status</th><th style={th} /></tr></thead>
          <tbody>{statements.map(x => <tr key={x.id}><td style={td}>{MONTHS[x.month - 1]} {x.year}{x.number ? ` · ${x.number}` : ""}</td><td style={{ ...td, textAlign: "right" }}>{money(x.collected)}</td><td style={{ ...td, textAlign: "right" }}>{money(x.payout)}</td>
            <td style={td}>{x.status === "PAID" ? `Paid ${day(x.paidOn)}` : "Issued"}</td><td style={td}><button style={{ ...ghost, padding: "4px 10px" }} onClick={() => get(ownerPortal.statementPath(ownerId, x.id), "Owner statement.pdf")}>PDF</button></td></tr>)}</tbody></table></div>)}

      <div style={h}>Signed leases</div>
      {leases.length === 0 ? <div style={card}><p style={{ margin: 0, fontSize: 13 }}>No signed leases yet.</p></div> : (
        <div style={card}>{leases.map(l => <div key={l.leaseId} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "6px 0", fontSize: 13 }}>
          <span>{l.property}, unit {l.unit} · {l.lessee} · signed {day(l.executedAt)}</span>
          <button style={{ ...ghost, padding: "4px 10px" }} onClick={() => get(ownerPortal.leasePath(ownerId, l.leaseId), "Signed lease.pdf")}>Download</button></div>)}</div>)}
    </>
  )
}
