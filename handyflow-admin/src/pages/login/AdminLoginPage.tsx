// src/pages/login/AdminLoginPage.tsx
import { useState } from 'react'
import QRCode from 'qrcode'
import { signIn, type SignInStep } from './signIn'
import { authStore } from '../../store/auth'
import { Shield, Eye, EyeOff, AlertTriangle, Smartphone } from 'lucide-react'

const inp: React.CSSProperties = {
  width: '100%', padding: '11px 14px', border: '1.5px solid #2D3748',
  borderRadius: 10, fontSize: 14, background: '#1A202C', color: '#F7FAFC',
  outline: 'none', boxSizing: 'border-box' as const, fontFamily: 'inherit',
}
const lbl: React.CSSProperties = {
  display: 'block', fontSize: 12, fontWeight: 600, color: '#A0AEC0',
  marginBottom: 6, letterSpacing: '0.04em',
}

export function AdminLoginPage({ onLogin }: { onLogin: () => void }) {
  const [step,     setStep]     = useState<'password' | 'totp' | 'setup' | 'newPassword'>('password')
  const [email,    setEmail]    = useState('')
  const [password, setPassword] = useState('')
  const [showPw,   setShowPw]   = useState(false)
  const [totpCode, setTotpCode] = useState('')
  const [token,    setToken]    = useState('')   // the five-minute token of the current step; kept in memory only
  const [qrImage,  setQrImage]  = useState('')
  const [secret,   setSecret]   = useState('')
  const [newPw,    setNewPw]    = useState('')
  const [newPw2,   setNewPw2]   = useState('')
  const [loading,  setLoading]  = useState(false)
  const [error,    setError]    = useState('')

  const startAgain = (message = '') => {
    setStep('password'); setToken(''); setPassword(''); setTotpCode(''); setSecret(''); setQrImage(''); setNewPw(''); setNewPw2('')
    setError(message)
  }

  const go = async (next: SignInStep) => {
    setTotpCode('')
    if (next.step === 'done') { authStore.set(next.user); onLogin(); return }
    if (next.step === 'setup') {
      const s = await signIn.startSetup(next.token)
      setSecret(s.secret)
      // Drawn here in the browser: the secret is the second factor and must not be sent to an outside image service.
      setQrImage(await QRCode.toDataURL(s.otpAuthUri, { width: 180, margin: 2 }))
    }
    setToken(next.token)
    setStep(next.step)
  }

  const run = async (action: () => Promise<SignInStep>, fallback: string) => {
    setLoading(true); setError('')
    try {
      await go(await action())
    } catch (e: any) {
      const code = e.response?.data?.errorCode, status = e.response?.status
      const message = e.response?.data?.message || (e.response ? fallback : e.message || fallback)
      setTotpCode('')
      // The step's token has run out, or the account is locked: only a fresh start helps.
      if (step !== 'password' && (status === 403 || status === 429 || (status === 401 && code !== 'INVALID_TOTP'))) startAgain(message)
      else setError(message)
    } finally { setLoading(false) }
  }

  const handlePassword = async () => {
    if (!email || !password) return
    await run(() => signIn.password(email, password), 'Invalid credentials')
  }
  const handleTotp = async () => {
    if (totpCode.length < 6) return
    await run(() => signIn.code(token, totpCode), 'Invalid TOTP code')
  }
  const handleConfirmSetup = async () => {
    if (totpCode.length < 6) return
    await run(() => signIn.confirmSetup(token, totpCode), 'TOTP confirmation failed')
  }
  const newPwProblem = newPw.length < 12 ? 'Use at least 12 characters.' : newPw !== newPw2 ? 'The two passwords are not the same.' : ''
  const handleNewPassword = async () => {
    if (newPwProblem) { setError(newPwProblem); return }
    await run(() => signIn.newPassword(token, newPw), 'The password was not changed')
  }

  return (
    <div style={{ minHeight: '100vh', background: 'linear-gradient(135deg, #0F1117 0%, #1A202C 100%)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
      <div style={{ width: '100%', maxWidth: 400 }}>
        {/* Logo */}
        <div style={{ textAlign: 'center', marginBottom: 32 }}>
          <div style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center', width: 52, height: 52, background: 'linear-gradient(135deg, #1B3A6B, #0D9488)', borderRadius: 14, marginBottom: 14, boxShadow: '0 8px 24px rgba(13,148,136,0.3)' }}>
            <Shield size={24} color="#fff" />
          </div>
          <div style={{ fontSize: 22, fontWeight: 800, color: '#F7FAFC', marginBottom: 4 }}>HandyFlow Admin</div>
          <div style={{ fontSize: 13, color: '#718096' }}>Superadmin portal — staff only</div>
        </div>

        <div style={{ background: '#1A202C', border: '1px solid #2D3748', borderRadius: 16, padding: 28, boxShadow: '0 20px 60px rgba(0,0,0,0.4)' }}>

          {step === 'password' && (
            <>
              <h2 style={{ fontSize: 16, fontWeight: 700, color: '#F7FAFC', marginBottom: 22 }}>Sign in</h2>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
                <div>
                  <label style={lbl}>Email address</label>
                  <input autoFocus type="email" value={email} onChange={e => setEmail(e.target.value)}
                    onKeyDown={e => e.key === 'Enter' && handlePassword()}
                    placeholder="admin@handyflow.co.za" style={inp} />
                </div>
                <div>
                  <label style={lbl}>Password</label>
                  <div style={{ position: 'relative' as const }}>
                    <input type={showPw ? 'text' : 'password'} value={password}
                      onChange={e => setPassword(e.target.value)}
                      onKeyDown={e => e.key === 'Enter' && handlePassword()}
                      placeholder="••••••••••••" style={{ ...inp, paddingRight: 44 }} />
                    <button onClick={() => setShowPw(p => !p)}
                      style={{ position: 'absolute' as const, right: 12, top: '50%', transform: 'translateY(-50%)', background: 'none', border: 'none', cursor: 'pointer', color: '#718096', display: 'flex' }}>
                      {showPw ? <EyeOff size={16} /> : <Eye size={16} />}
                    </button>
                  </div>
                </div>
              </div>
              {error && (
                <div style={{ marginTop: 12, display: 'flex', gap: 8, padding: '10px 12px', background: '#742A2A', border: '1px solid #FC8181', borderRadius: 8, fontSize: 13, color: '#FEB2B2' }}>
                  <AlertTriangle size={15} style={{ flexShrink: 0, marginTop: 1 }} />{error}
                </div>
              )}
              <button onClick={handlePassword} disabled={!email || !password || loading}
                style={{ width: '100%', marginTop: 18, padding: '12px', background: loading ? '#2D3748' : 'linear-gradient(135deg, #1B3A6B, #2563EB)', color: '#fff', border: 'none', borderRadius: 10, fontSize: 14, fontWeight: 700, cursor: loading ? 'not-allowed' : 'pointer', transition: 'opacity 0.15s' }}>
                {loading ? 'Signing in...' : 'Continue'}
              </button>
            </>
          )}

          {step === 'totp' && (
            <>
              <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 22 }}>
                <div style={{ width: 36, height: 36, borderRadius: 9, background: '#2D3748', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                  <Smartphone size={18} color="#0D9488" />
                </div>
                <div>
                  <h2 style={{ fontSize: 15, fontWeight: 700, color: '#F7FAFC', margin: 0 }}>Two-factor authentication</h2>
                  <div style={{ fontSize: 12, color: '#718096', marginTop: 2 }}>Open your authenticator app</div>
                </div>
              </div>
              <label style={lbl}>6-digit code</label>
              <input autoFocus type="text" inputMode="numeric" maxLength={6} value={totpCode}
                onChange={e => setTotpCode(e.target.value.replace(/\D/g,''))}
                onKeyDown={e => e.key === 'Enter' && handleTotp()}
                placeholder="000000"
                style={{ ...inp, fontSize: 24, letterSpacing: '0.3em', textAlign: 'center' as const }} />
              {error && (
                <div style={{ marginTop: 12, display: 'flex', gap: 8, padding: '10px 12px', background: '#742A2A', border: '1px solid #FC8181', borderRadius: 8, fontSize: 13, color: '#FEB2B2' }}>
                  <AlertTriangle size={15} />{error}
                </div>
              )}
              <button onClick={handleTotp} disabled={totpCode.length < 6 || loading}
                style={{ width: '100%', marginTop: 18, padding: '12px', background: totpCode.length < 6 ? '#2D3748' : 'linear-gradient(135deg, #065F46, #0D9488)', color: '#fff', border: 'none', borderRadius: 10, fontSize: 14, fontWeight: 700, cursor: totpCode.length < 6 ? 'not-allowed' : 'pointer' }}>
                {loading ? 'Verifying...' : 'Verify and sign in'}
              </button>
              <button onClick={() => startAgain()} style={{ width: '100%', marginTop: 10, padding: '10px', background: 'none', border: 'none', color: '#718096', fontSize: 13, cursor: 'pointer' }}>
                ← Back to password
              </button>
            </>
          )}

          {step === 'setup' && (
            <>
              <div style={{ marginBottom: 20 }}>
                <h2 style={{ fontSize: 15, fontWeight: 700, color: '#F7FAFC', marginBottom: 6 }}>Set up two-factor authentication</h2>
                <div style={{ fontSize: 13, color: '#718096', lineHeight: 1.6 }}>Scan this QR code with Google Authenticator, Authy, or any TOTP app.</div>
              </div>
              <div style={{ textAlign: 'center', marginBottom: 18 }}>
                {qrImage && <img src={qrImage}
                  alt="TOTP QR Code" style={{ borderRadius: 10, width: 180, height: 180 }} />}
                <div style={{ marginTop: 10, fontSize: 11, color: '#718096' }}>Can't scan? Manual key:</div>
                <div style={{ fontFamily: 'monospace', fontSize: 12, color: '#0D9488', background: '#2D3748', padding: '6px 12px', borderRadius: 6, marginTop: 4, letterSpacing: '0.1em' }}>{secret}</div>
              </div>
              <label style={lbl}>Enter the 6-digit code from your app to confirm</label>
              <input autoFocus type="text" inputMode="numeric" maxLength={6} value={totpCode}
                onChange={e => setTotpCode(e.target.value.replace(/\D/g,''))}
                onKeyDown={e => e.key === 'Enter' && handleConfirmSetup()}
                placeholder="000000"
                style={{ ...inp, fontSize: 20, letterSpacing: '0.25em', textAlign: 'center' as const }} />
              {error && (
                <div style={{ marginTop: 12, display: 'flex', gap: 8, padding: '10px 12px', background: '#742A2A', border: '1px solid #FC8181', borderRadius: 8, fontSize: 13, color: '#FEB2B2' }}>
                  <AlertTriangle size={15} />{error}
                </div>
              )}
              <button onClick={handleConfirmSetup} disabled={totpCode.length < 6 || loading}
                style={{ width: '100%', marginTop: 16, padding: '12px', background: totpCode.length < 6 ? '#2D3748' : 'linear-gradient(135deg, #065F46, #0D9488)', color: '#fff', border: 'none', borderRadius: 10, fontSize: 14, fontWeight: 700, cursor: totpCode.length < 6 ? 'not-allowed' : 'pointer' }}>
                {loading ? 'Confirming...' : 'Confirm and sign in'}
              </button>
            </>
          )}

          {step === 'newPassword' && (
            <>
              <h2 style={{ fontSize: 15, fontWeight: 700, color: '#F7FAFC', marginBottom: 6 }}>Choose a new password</h2>
              <div style={{ fontSize: 13, color: '#718096', lineHeight: 1.6, marginBottom: 18 }}>The password you were given works only once. Use at least 12 characters.</div>
              <label style={lbl} htmlFor="new-password">New password</label>
              <input id="new-password" autoFocus type="password" autoComplete="new-password" value={newPw} onChange={e => setNewPw(e.target.value)} style={inp} />
              <label style={{ ...lbl, marginTop: 14 }} htmlFor="new-password-again">New password again</label>
              <input id="new-password-again" type="password" autoComplete="new-password" value={newPw2} onChange={e => setNewPw2(e.target.value)}
                onKeyDown={e => e.key === 'Enter' && handleNewPassword()} style={inp} />
              {error && (
                <div role="alert" style={{ marginTop: 12, display: 'flex', gap: 8, padding: '10px 12px', background: '#742A2A', border: '1px solid #FC8181', borderRadius: 8, fontSize: 13, color: '#FEB2B2' }}>
                  <AlertTriangle size={15} />{error}
                </div>
              )}
              <button onClick={handleNewPassword} disabled={!newPw || !newPw2 || loading}
                style={{ width: '100%', marginTop: 16, padding: '12px', background: !newPw || !newPw2 ? '#2D3748' : 'linear-gradient(135deg, #065F46, #0D9488)', color: '#fff', border: 'none', borderRadius: 10, fontSize: 14, fontWeight: 700, cursor: !newPw || !newPw2 ? 'not-allowed' : 'pointer' }}>
                {loading ? 'Saving...' : 'Save and sign in'}
              </button>
            </>
          )}
        </div>

        <div style={{ textAlign: 'center', marginTop: 20, fontSize: 12, color: '#4A5568' }}>
          HandyFlow Admin Portal · Restricted access · All actions are logged
        </div>
      </div>
    </div>
  )
}
