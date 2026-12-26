// src/pages/auth/AcceptInvitePage.tsx — joining a company from the link in the email. Someone who already uses HandyFlow for another company keeps their password.
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { legalApi } from '../../api/account.api'
import type { AuthResponse } from '../../types/auth.types'
import { errorMessage } from '../../store/toast.store'
import { AuthPage, PasswordField, StepTitle, Wrong } from './parts'
import { useStartSession } from './useSession'

interface Invitation { firstName: string; lastName: string; email: string; roleName: string; hasAccount?: boolean | null }

export function AcceptInvitePage() {
  const token = useSearchParams()[0].get('token') ?? ''
  const start = useStartSession()
  const [password, setPassword] = useState('')
  const [agreed, setAgreed] = useState(false)
  const [tried, setTried] = useState(false)
  const [fresh, setFresh] = useState(false)

  const invitation = useQuery<Invitation>({ queryKey: ['invitation-validate', token], queryFn: async () => (await apiClient.get(`/api/v1/identity/invitations/validate/${encodeURIComponent(token)}`)).data, enabled: !!token, retry: false })
  const documents = useQuery({ queryKey: ['legal-documents'], queryFn: legalApi.documents, enabled: !!invitation.data })
  const known = !!invitation.data?.hasAccount && !fresh
  const accept = useMutation({
    mutationFn: async () => (await apiClient.post('/api/v1/identity/invitations/accept', { token, password, existingAccount: known, acceptedDocuments: documents.data?.map(d => d.id) ?? [] })).data as AuthResponse,
    onSuccess: start,
  })

  if (!token || invitation.isError) return (
    <AuthPage>
      <div className="hf-form">
        <h1>This link does not work</h1>
        <p>{token ? errorMessage(invitation.error, 'The invitation has expired or was used already.') : 'Part of the address is missing. Open the link in the email again.'}</p>
        <p>Ask the person who invited you to send a new one.</p>
        <Link to="/login" className="hf-btn secondary full">Go to sign in</Link>
      </div>
    </AuthPage>
  )
  if (!invitation.data) return <AuthPage><p role="status">Checking your invitation…</p></AuthPage>

  const short = password.length < 8
  return (
    <AuthPage>
      <form key={String(known)} className="hf-form" noValidate onSubmit={e => { e.preventDefault(); setTried(true); if (!short && agreed) accept.mutate() }}>
        <StepTitle>{known ? 'Accept with your existing account' : `Welcome, ${invitation.data.firstName}`}</StepTitle>
        <p className="lead">You were invited as {invitation.data.roleName.toLowerCase()}. You sign in with <strong>{invitation.data.email}</strong>.</p>
        {known && <p>You already use HandyFlow with this address. Enter the password you have; you do not need a second one.</p>}
        <input type="hidden" autoComplete="username" value={invitation.data.email} readOnly />
        <PasswordField label={known ? 'Your HandyFlow password' : 'Choose a password'} autoComplete={known ? 'current-password' : 'new-password'} value={password} onChange={setPassword} maxLength={72} required
          hint={known ? undefined : 'At least 8 characters.'} bad={tried && short ? (known ? 'Enter your password.' : 'Use at least 8 characters.') : null} />
        <label className="hf-tick"><input type="checkbox" checked={agreed} onChange={e => setAgreed(e.target.checked)} required aria-describedby={tried && !agreed ? 'agree-bad' : undefined} />
          <span>I accept the <Link to="/terms" target="_blank">Terms of Service</Link> and the <Link to="/privacy" target="_blank">Privacy Policy</Link>.</span></label>
        {tried && !agreed && <span className="hf-ask"><span className="bad" id="agree-bad" role="alert">You need to accept both to continue.</span></span>}
        <Wrong error={accept.error} />
        <button type="submit" className="hf-btn primary full" disabled={accept.isPending}>{accept.isPending ? 'One moment…' : known ? 'Accept and sign in' : 'Create my account'}</button>
        {known && <p className="hint">Forgot it? <Link to="/forgot-password">Reset your password</Link> and open the link in the email again, or <button type="button" className="hf-btn secondary" onClick={() => { setFresh(true); setPassword(''); setTried(false); accept.reset() }}>use a separate password here</button></p>}
      </form>
    </AuthPage>
  )
}
