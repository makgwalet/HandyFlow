// src/pages/auth/TwoStep.tsx — setting up two-step sign-in: at the sign-in for someone whose role needs it, and on the profile page.
import { useEffect, useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import QRCode from 'qrcode'
import type { TwoStepSecret } from '../../api/account.api'
import { TextField } from '../../components/ui/fields'
import { StepTitle, Wrong } from './parts'

/** Scan, or type the key, then prove that it works with the first code. */
export function ScanAndConfirm({ secret, confirm, busy, error, level = 1 }: { secret: TwoStepSecret; confirm: (code: string) => void; busy: boolean; error: unknown; level?: 1 | 2 }) {
  const [code, setCode] = useState('')
  const [picture, setPicture] = useState<string | null>(null)
  useEffect(() => { let here = true; QRCode.toDataURL(secret.uri, { width: 368, margin: 1 }).then(p => { if (here) setPicture(p) }, () => { /* the key below does the same */ }); return () => { here = false } }, [secret.uri])
  return (
    <form className="hf-form" onSubmit={e => { e.preventDefault(); confirm(code) }}>
      <StepTitle level={level}>Connect your authenticator app</StepTitle>
      <p>Open an app such as Google Authenticator or Microsoft Authenticator on your phone, add an account, and scan this.</p>
      {picture && <img className="hf-qr" src={picture} alt="QR code for your authenticator app" />}
      <p className="hint">Cannot scan? Type this key in the app: <span className="hf-secret">{secret.secret.replace(/(.{4})/g, '$1 ').trim()}</span></p>
      <TextField label="Six-digit code from the app" className="code-box" value={code} onChange={setCode} inputMode="numeric" autoComplete="one-time-code" maxLength={7} required />
      <Wrong error={error} />
      <button type="submit" className="hf-btn primary full" disabled={busy || code.replace(/\D/g, '').length !== 6}>{busy ? 'Checking…' : 'Turn on'}</button>
    </form>
  )
}

/** The only time the codes are shown. */
export function RecoveryCodes({ codes, done, level = 1 }: { codes: string[]; done: () => void; level?: 1 | 2 }) {
  const [kept, setKept] = useState(false)
  const copy = useMutation({ mutationFn: () => navigator.clipboard.writeText(codes.join('\n')) })
  const file = `data:text/plain;charset=utf-8,${encodeURIComponent(`HandyFlow recovery codes\nEach works once, when you do not have your phone.\n\n${codes.join('\n')}\n`)}`
  return (
    <div className="hf-form">
      <StepTitle level={level}>Keep these recovery codes</StepTitle>
      <p>If you lose your phone, one of these gets you in. Each works once. We cannot show them again.</p>
      <ul className="hf-codes" aria-label="Recovery codes">{codes.map(c => <li key={c}>{c}</li>)}</ul>
      <div className="hf-form-actions">
        <button type="button" className="hf-btn secondary" onClick={() => copy.mutate()}>Copy</button>
        <a className="hf-btn secondary" href={file} download="handyflow-recovery-codes.txt">Save as a file</a>
        <span role="status" className="hint">{copy.isSuccess ? 'Copied' : copy.isError ? 'Could not copy. Save them as a file.' : ''}</span>
      </div>
      <label className="hf-tick"><input type="checkbox" checked={kept} onChange={e => setKept(e.target.checked)} /><span>I have put them somewhere safe</span></label>
      <button type="button" className="hf-btn primary full" disabled={!kept} onClick={done}>Continue</button>
    </div>
  )
}
