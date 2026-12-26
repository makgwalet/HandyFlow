// src/pages/auth/ForgotPasswordPage.tsx — ask for a link by email. The answer is the same whether or not we know the address, so that nobody can find out who
// uses HandyFlow. A person who works for several companies gets a link for each.
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { TextField } from '../../components/ui/fields'
import { AuthPage, StepTitle, Wrong } from './parts'
import { emailLooksRight } from './signupModules'

const statusOf = (e: unknown) => (e as { response?: { status?: number } })?.response?.status

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const [tried, setTried] = useState(false)
  const ask = useMutation({ mutationFn: () => apiClient.post('/api/v1/auth/forgot-password', { email: email.trim() }) })
  if (ask.isSuccess) return (
    <AuthPage>
      <div className="hf-form">
        <StepTitle>Look in your mailbox</StepTitle>
        <p>If <strong>{email.trim()}</strong> is known to us, a link is on its way. It works for one hour. Look in your spam folder too.</p>
        <Link to="/login" className="hf-btn secondary full">Back to sign in</Link>
      </div>
    </AuthPage>
  )
  return (
    <AuthPage>
      <form className="hf-form" noValidate onSubmit={e => { e.preventDefault(); setTried(true); if (emailLooksRight(email)) ask.mutate() }}>
        <h1>Reset your password</h1>
        <p className="lead">We send you a link to choose a new one.</p>
        <TextField label="Email address" type="email" autoComplete="username" value={email} onChange={setEmail} required autoFocus problem={tried && !emailLooksRight(email) ? 'Enter your email address.' : null} />
        {/* A refused address would tell something; being offline or asking too often does not. */}
        <Wrong error={ask.isError ? (statusOf(ask.error) === 429 ? 'You asked too often. Please wait a while and try again.' : 'We could not send your request. Check your connection and try again.') : null} />
        <button type="submit" className="hf-btn primary full" disabled={ask.isPending}>{ask.isPending ? 'Sending…' : 'Send me a link'}</button>
        <p className="hint"><Link to="/login">Back to sign in</Link></p>
      </form>
    </AuthPage>
  )
}
