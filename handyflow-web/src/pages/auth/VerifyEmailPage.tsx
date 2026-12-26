// src/pages/auth/VerifyEmailPage.tsx — where the link "Verify your email address" lands. It confirms by itself and says what came of it.
import { useEffect, useRef } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { ATTENTION_KEY, CHECKLIST_KEY } from '../../api/account.api'
import { useAuthStore } from '../../store/auth.store'
import { errorMessage } from '../../store/toast.store'
import { AuthPage } from './parts'

export function VerifyEmailPage() {
  const token = useSearchParams()[0].get('token') ?? ''
  const signedIn = useAuthStore(s => s.isAuthenticated)
  const qc = useQueryClient()
  const asked = useRef(false)
  const { mutate, isSuccess, isError, error } = useMutation({
    mutationFn: () => apiClient.post('/api/v1/auth/verify-email', { token }),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ATTENTION_KEY }); void qc.invalidateQueries({ queryKey: CHECKLIST_KEY }) },
  })
  useEffect(() => { if (token && !asked.current) { asked.current = true; mutate() } }, [token, mutate])

  return (
    <AuthPage>
      <div className="hf-form" role={isError || !token ? 'alert' : 'status'}>
        <h1>{isSuccess ? 'Your address is confirmed' : isError || !token ? 'This link does not work' : 'Confirming your address…'}</h1>
        {isSuccess && <p>You can now invite people, send documents to customers and pay.</p>}
        {(isError || !token) && <p>{token ? errorMessage(error, 'The link has expired or was used already.') : 'Part of the address is missing. Open the link in the email again.'} {signedIn ? 'Ask for a new one on your profile page.' : 'Sign in and ask for a new one on your profile page.'}</p>}
        {(isSuccess || isError || !token) && <Link to={signedIn ? (isSuccess ? '/dashboard' : '/profile') : '/login'} className="hf-btn primary full">{signedIn ? (isSuccess ? 'Go to HandyFlow' : 'Go to my profile') : 'Sign in'}</Link>}
      </div>
    </AuthPage>
  )
}
