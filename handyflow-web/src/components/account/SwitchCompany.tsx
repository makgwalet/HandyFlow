// Opens another company of the same person. Nobody types a password again, but the other company can still ask for its own code.
import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { accountApi, sessionApi, type MyCompany } from '../../api/account.api'
import { companiesKey } from '../../api/queryKeys'
import { renewSession } from '../../api/session'
import { useAuthStore } from '../../store/auth.store'
import { errorMessage } from '../../store/toast.store'
import type { AuthResponse } from '../../types/auth.types'
import { Dialog } from '../ui/Dialog'
import { TextField } from '../ui/fields'
import { Fields, Form, FormActions } from '../ui/Form'
import { Skeleton } from '../ui/Skeleton'
import { useForm } from '../ui/useForm'

export const useCompanies = (enabled = true) => useQuery({ queryKey: companiesKey, queryFn: accountApi.companies, enabled, select: d => Array.isArray(d) ? d : [] })

export function SwitchCompany({ company, onClose }: { company: MyCompany; onClose: () => void }) {
  const navigate = useNavigate(), setAuth = useAuthStore(s => s.setAuth)
  const [challenge, setChallenge] = useState<string | null>(null), [problem, setProblem] = useState<string | null>(null), asked = useRef(false)

  /** The cache is cleared by App.tsx because the person changed, and the other tabs start again (session.ts). */
  const arrive = (s: AuthResponse) => {
    setAuth(s.accessToken, { userId: s.userId, tenantId: s.tenantId, email: s.email, firstName: s.firstName, lastName: s.lastName, permissions: s.permissions })
    onClose()
    navigate('/dashboard')
  }

  useEffect(() => {
    if (asked.current) return   // once, also when React runs the effect twice
    asked.current = true
    // A new token first: this address is under /auth, where an expired one is not renewed by itself.
    renewSession().then(() => sessionApi.switchTo(company.membershipId)).then(a => {
      if (a.session) arrive(a.session)
      else if (a.next === 'MFA_REQUIRED') setChallenge(a.challengeId)
      else setProblem(`${company.name} needs two-step sign-in for your role. Sign out, and sign in to ${company.name} to set it up.`)
    }).catch(e => setProblem(errorMessage(e)))
    // eslint-disable-next-line react-hooks/exhaustive-deps -- runs once for the company it was opened with
  }, [])

  const form = useForm({ initial: { code: '' }, check: v => ({ code: !v.code.trim() && 'Enter the code.' }), save: async v => arrive(await sessionApi.code(challenge!, v.code.trim())) })
  return (
    <Dialog title={`Switch to ${company.name}`} onClose={onClose} busy={form.saving}>
      {problem ? <p role="alert">{problem}</p> : !challenge ? <Skeleton shape="form" count={1} label={`Opening ${company.name}`} /> : (
        <Form form={form}>
          <Fields hint={`${company.name} asks for the code of your authenticator app.`}><TextField label="Six-digit code, or a recovery code" full autoComplete="one-time-code" {...form.field('code')} /></Fields>
          <FormActions form={form} always save="Continue" saving="Checking…" onCancel={onClose} />
        </Form>
      )}
    </Dialog>
  )
}
