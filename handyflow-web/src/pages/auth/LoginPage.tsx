// src/pages/auth/LoginPage.tsx — email and password; then, only when needed, which company, and the code of the authenticator app.
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { sessionApi, type SignInAnswer, type TwoStepSecret } from '../../api/account.api'
import { forgetSignedOutReason, signedOutReason } from '../../api/session'
import type { AuthResponse } from '../../types/auth.types'
import { PasswordField, TextField } from '../../components/ui/fields'
import { codeOf } from './errorCode'
import { AuthPage, StepTitle, Wrong } from './parts'
import { RecoveryCodes, ScanAndConfirm } from './TwoStep'
import { useStartSession } from './useSession'

type Step = { at: 'password' } | { at: 'company'; companies: SignInAnswer['companies'] } | { at: 'code'; challenge: string } | { at: 'setup'; challenge: string; secret: TwoStepSecret | null } | { at: 'codes'; session: AuthResponse; codes: string[] }

export function LoginPage() {
  const start = useStartSession()
  const [step, setStep] = useState<Step>({ at: 'password' })
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const [withRecovery, setWithRecovery] = useState(false)
  const [notice, setNotice] = useState<string | null>(signedOutReason)
  useEffect(forgetSignedOutReason, [])

  const again = (e: unknown) => {
    if (codeOf(e) !== 'MFA_START_AGAIN') return
    setStep({ at: 'password' }); setPassword(''); setCode(''); setNotice('That took too long. Please sign in again.')
  }
  const signIn = useMutation({
    mutationFn: (slug?: string) => sessionApi.signIn(email.trim(), password, slug),
    onMutate: () => setNotice(null),
    onSuccess: async a => {
      if (a.next === 'SIGNED_IN' && a.session) await start(a.session)
      else if (a.next === 'CHOOSE_COMPANY') setStep({ at: 'company', companies: a.companies })
      else if (a.next === 'MFA_REQUIRED') { setCode(''); setStep({ at: 'code', challenge: a.challengeId! }) }
      else setStep({ at: 'setup', challenge: a.challengeId!, secret: null })
    },
  })
  const check = useMutation({ mutationFn: (challenge: string) => sessionApi.code(challenge, code), onSuccess: start, onError: again })
  const setup = useMutation({ mutationFn: (challenge: string) => sessionApi.setup(challenge), onSuccess: (secret, challenge) => setStep({ at: 'setup', challenge, secret }), onError: again })
  const confirm = useMutation({
    mutationFn: (v: { challenge: string; code: string }) => sessionApi.confirm(v.challenge, v.code),
    onSuccess: r => setStep({ at: 'codes', session: r.session, codes: r.recoveryCodes }), onError: again,
  })
  const back = <button type="button" className="hf-btn secondary" onClick={() => { signIn.reset(); check.reset(); setup.reset(); setStep({ at: 'password' }) }}>Back</button>

  return (
    <AuthPage>
      {step.at === 'password' && (
        <form className="hf-form" onSubmit={e => { e.preventDefault(); signIn.mutate(undefined) }}>
          <h1>Sign in</h1>
          {notice && <div role="status" className="hf-say info">{notice}</div>}
          <TextField label="Email address" type="email" autoComplete="username" value={email} onChange={setEmail} required autoFocus />
          <PasswordField autoComplete="current-password" value={password} onChange={setPassword} required />
          <Wrong error={signIn.error} />
          <button type="submit" className="hf-btn primary full" disabled={signIn.isPending}>{signIn.isPending ? 'Signing in…' : 'Sign in'}</button>
          <p className="hint"><Link to="/forgot-password">Forgot your password?</Link></p>
          <p className="hint">New to HandyFlow? <Link to="/register">Start a free trial</Link></p>
        </form>
      )}

      {step.at === 'company' && (
        <div className="hf-form">
          <StepTitle>Which company?</StepTitle>
          <p className="lead">You work for more than one. You can sign in to another one later.</p>
          {step.companies.map(c => <button key={c.slug} type="button" className="hf-btn secondary full" disabled={signIn.isPending} onClick={() => signIn.mutate(c.slug)}>{c.name}</button>)}
          <Wrong error={signIn.error} />
          <div>{back}</div>
        </div>
      )}

      {step.at === 'code' && (
        <form className="hf-form" key={String(withRecovery)} onSubmit={e => { e.preventDefault(); check.mutate(step.challenge) }}>
          <StepTitle>{withRecovery ? 'Enter a recovery code' : 'Enter your code'}</StepTitle>
          <p>{withRecovery ? 'One of the ten codes you kept when you turned on two-step sign-in. Each works once.' : 'Open the authenticator app on your phone and type the six digits it shows for HandyFlow.'}</p>
          <TextField label={withRecovery ? 'Recovery code' : 'Six-digit code'} className="code-box" value={code} onChange={setCode} inputMode={withRecovery ? 'text' : 'numeric'} autoComplete="one-time-code" maxLength={withRecovery ? 14 : 7} required />
          <Wrong error={check.error} />
          <div className="hf-form-actions">{back}<button type="submit" className="hf-btn primary" disabled={check.isPending || !code.trim()}>{check.isPending ? 'Checking…' : 'Sign in'}</button></div>
          <button type="button" className="hf-btn secondary full" onClick={() => { check.reset(); setCode(''); setWithRecovery(r => !r) }}>{withRecovery ? 'Use the app instead' : 'I do not have my phone'}</button>
          {withRecovery && <p className="hint">No codes either? Ask an administrator of your company to reset two-step sign-in. If you are the only one, email <a href="mailto:support@handyflow.co.za">support@handyflow.co.za</a>.</p>}
        </form>
      )}

      {step.at === 'setup' && (step.secret
        ? <ScanAndConfirm secret={step.secret} busy={confirm.isPending} error={confirm.error} confirm={c => confirm.mutate({ challenge: step.challenge, code: c })} />
        : (
          <div className="hf-form">
            <StepTitle>Turn on two-step sign-in</StepTitle>
            <p>You can manage people or money in your company, so a password alone is no longer enough. It takes about two minutes and you need your phone.</p>
            <Wrong error={setup.error} />
            <div className="hf-form-actions">{back}<button type="button" className="hf-btn primary" disabled={setup.isPending} onClick={() => setup.mutate(step.challenge)}>{setup.isPending ? 'One moment…' : 'Set it up'}</button></div>
          </div>
        ))}

      {step.at === 'codes' && <RecoveryCodes codes={step.codes} done={() => void start(step.session)} />}
    </AuthPage>
  )
}
