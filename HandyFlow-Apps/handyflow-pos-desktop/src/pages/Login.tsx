import { useState } from 'react'
import { login, needsCode } from '../api/pos'
import { errorText } from '../api/client'
import { useSession } from '../store/session'
import { useSettings } from '../store/settings'

export function Login({ expired, held, onDone }: { expired: boolean; held: number; onDone: () => void }) {
  const { settings, save } = useSettings()
  const signIn = useSession((s) => s.signIn)
  const [email, setEmail] = useState(''); const [password, setPassword] = useState('')
  const [server, setServer] = useState(settings.serverUrl); const [slug, setSlug] = useState(settings.tenantSlug)
  const [code, setCode] = useState(''); const [askCode, setAskCode] = useState(false)
  const [busy, setBusy] = useState(false); const [error, setError] = useState<string | null>(null)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!email.trim() || !password || !server.trim()) { setError('Fill in the server, email and password'); return }
    setBusy(true); setError(null)
    save({ serverUrl: server.trim(), tenantSlug: slug.trim() })
    try {
      const r = await login(email.trim(), password, slug.trim(), code.trim())
      signIn({ userId: r.userId, email: r.email, name: `${r.firstName ?? ''} ${r.lastName ?? ''}`.trim() || r.email, permissions: r.permissions ?? [] }, r.accessToken)
      setPassword(''); setCode(''); setAskCode(false)
      onDone()
    } catch (err) { if (needsCode(err)) setAskCode(true); setError(errorText(err, 'Sign-in failed. Check the details.')) } finally { setBusy(false) }
  }

  return (
    <form className="panel card" onSubmit={submit} aria-label="Sign in">
      <h2>HandyFlow POS</h2>
      {expired && <div className="msg warn" role="status">Your sign-in ran out. Sign in again to carry on.{held > 0 ? ` ${held} unsent offline sale${held === 1 ? ' is' : 's are'} kept safe and will be sent.` : ''}</div>}
      <label htmlFor="srv">Server</label><input id="srv" value={server} onChange={(e) => setServer(e.target.value)} autoComplete="off" />
      <label htmlFor="slug">Business code (only if you work for more than one)</label><input id="slug" value={slug} onChange={(e) => setSlug(e.target.value)} autoComplete="off" />
      <label htmlFor="em">Email</label><input id="em" type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="username" />
      <label htmlFor="pw">Password</label><input id="pw" type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" />
      {askCode && <><label htmlFor="code">Code from your authenticator app</label><input id="code" value={code} onChange={(e) => setCode(e.target.value)} inputMode="numeric" autoComplete="one-time-code" maxLength={14} autoFocus /></>}
      {error && <div className="msg bad" role="alert">{error}</div>}
      <button className="primary" style={{ width: '100%', marginTop: 12 }} disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
    </form>
  )
}
