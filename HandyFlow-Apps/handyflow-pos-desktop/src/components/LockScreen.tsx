import { useRef, useState } from 'react'
import { login, needsCode } from '../api/pos'
import { errorText } from '../api/client'
import { UnlockGuard, sameUser } from '../lib/lock'
import { useSession } from '../store/session'
import { useSettings } from '../store/settings'

/** Covers the whole till. The sale underneath is kept. The password is typed here, sent once, and not kept. */
export function LockScreen() {
  const user = useSession((s) => s.user)
  const unlock = useSession((s) => s.unlock)
  const signOut = useSession((s) => s.signOut)
  const slug = useSettings((s) => s.settings.tenantSlug)
  const guard = useRef(new UnlockGuard())
  const [password, setPassword] = useState(''); const [code, setCode] = useState(''); const [askCode, setAskCode] = useState(false); const [busy, setBusy] = useState(false); const [error, setError] = useState<string | null>(null)
  const [confirmSwitch, setConfirmSwitch] = useState(false)
  if (!user) return null

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    const wait = guard.current.waitSeconds(Date.now())
    if (wait > 0) { setError(`Too many tries. Wait ${wait} seconds.`); return }
    if (!password) { setError('Enter your password'); return }
    setBusy(true); setError(null)
    let keep = false
    try {
      const r = await login(user!.email, password, slug, code.trim())
      if (!sameUser(user!.userId, r.userId)) { guard.current.failed(Date.now()); setError('That is not the account that locked this till'); return }
      guard.current.succeeded(); unlock(r.accessToken)
    } catch (err) {
      // The password was right: not a wrong try, and it stays while the code is typed.
      if (needsCode(err)) { keep = true; setAskCode(true); setError(errorText(err)); return }
      guard.current.failed(Date.now())
      setError(errorText(err, 'Could not unlock. Check the password and the connection.'))
    } finally { if (!keep) setPassword(''); setCode(''); setBusy(false) }
  }

  return (
    <div role="dialog" aria-modal="true" aria-label="Till locked" style={{ position: 'fixed', inset: 0, zIndex: 1000, background: '#0b1b2b', display: 'grid', placeItems: 'center' }}>
      <form className="card" onSubmit={submit} style={{ width: 360 }}>
        <h2>Till locked</h2>
        <p>Locked by {user.name}. Enter the password to carry on.</p>
        <label htmlFor="lk">Password</label>
        <input id="lk" type="password" autoFocus autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
        {askCode && <><label htmlFor="lkc">Code from your authenticator app</label><input id="lkc" value={code} onChange={(e) => setCode(e.target.value)} inputMode="numeric" autoComplete="one-time-code" maxLength={14} /></>}
        {error && <div className="msg bad" role="alert">{error}</div>}
        <button className="primary" style={{ width: '100%', marginTop: 12 }} disabled={busy}>{busy ? 'Checking…' : 'Unlock'}</button>
        {!confirmSwitch
          ? <button type="button" style={{ width: '100%', marginTop: 8 }} onClick={() => setConfirmSwitch(true)}>Someone else is taking over</button>
          : <div className="msg warn" role="alert">
              The sale on screen will be cleared. Unsent offline sales and held sales are kept on this till.
              <button type="button" className="danger" style={{ width: '100%', marginTop: 8 }} onClick={signOut}>Clear and sign in as someone else</button>
            </div>}
      </form>
    </div>
  )
}
