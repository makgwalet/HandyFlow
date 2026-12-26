// src/pages/auth/ResetPasswordPage.tsx — where the link of the email "Reset your password" lands. The server has no way to check the link beforehand, so an
// old one is only found out when the new password is sent.
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { PasswordField } from '../../components/ui/fields'
import { errorMessage } from '../../store/toast.store'
import { AuthPage, StepTitle, Wrong } from './parts'

const SHORT = 'Use at least 8 characters.'

export function ResetPasswordPage() {
  const token = useSearchParams()[0].get('token') ?? ''
  const [password, setPassword] = useState('')
  const [problem, setProblem] = useState<string | null>(null)
  const reset = useMutation({ mutationFn: () => apiClient.post('/api/v1/auth/reset-password', { token, newPassword: password }) })
  const wrong = password.length < 8 ? SHORT : null

  if (!token) return (
    <AuthPage>
      <div className="hf-form" role="alert">
        <h1>This link does not work</h1>
        <p>Part of the address is missing. Open the link in the email again, or ask for a new one.</p>
        <Link to="/forgot-password" className="hf-btn primary full">Ask for a new link</Link>
      </div>
    </AuthPage>
  )
  if (reset.isSuccess) return (
    <AuthPage>
      <div className="hf-form">
        <StepTitle>Your password is changed</StepTitle>
        <p>You are signed out on every device. Sign in with the new password.</p>
        <Link to="/login" className="hf-btn primary full">Sign in</Link>
      </div>
    </AuthPage>
  )
  return (
    <AuthPage>
      <form className="hf-form" noValidate onSubmit={e => { e.preventDefault(); setProblem(wrong); if (!wrong) reset.mutate() }}>
        <h1>Choose a new password</h1>
        <PasswordField label="New password" autoComplete="new-password" value={password} onChange={v => { setPassword(v); setProblem(null) }} onBlur={() => { if (password) setProblem(wrong) }} problem={problem} hint={SHORT} maxLength={72} required autoFocus />
        <Wrong error={reset.isError ? errorMessage(reset.error, 'This link has expired or was used already.') : null} />
        <button type="submit" className="hf-btn primary full" disabled={reset.isPending}>{reset.isPending ? 'One moment…' : 'Change my password'}</button>
        {reset.isError && <p className="hint"><Link to="/forgot-password">Ask for a new link</Link></p>}
      </form>
    </AuthPage>
  )
}
