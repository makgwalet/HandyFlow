// src/pages/auth/AccountLockedPage.tsx — for a company that may not open its records at the moment. A trial that ended and an invoice that was not paid are
// different worries with different ways out, so each has its own words. Reading and exporting while an account is read-only stays in the normal pages.
import { Link, useNavigate } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { subscriptionKey } from '../../api/queryKeys'
import { ErrorState } from '../../components/ui/ErrorState'
import { Skeleton } from '../../components/ui/Skeleton'
import { useAuthStore } from '../../store/auth.store'
import type { Subscription } from '../../types/billing.types'
import { AuthPage } from './parts'

export function AccountLockedPage() {
  const navigate = useNavigate(), logout = useAuthStore(s => s.logout)
  const subscription = useQuery<Subscription>({ queryKey: subscriptionKey, queryFn: async () => (await apiClient.get('/api/v1/billing/subscription')).data })
  const unpaid = subscription.data?.status === 'PAST_DUE' || subscription.data?.status === 'SUSPENDED'
  return (
    <AuthPage>
      <div className="hf-form">
        {subscription.isPending ? <Skeleton shape="form" count={2} label="Looking up your account" />
          : subscription.isError ? <ErrorState title="Your account could not be looked up" error={subscription.error} retrying={subscription.isFetching} onRetry={() => void subscription.refetch()} />
          : unpaid ? <>
            <h1>Your account is on hold</h1>
            <p>We have not received your last payment. Your records are kept. Pay the outstanding invoice by EFT and email us the proof of payment to open your account again.</p>
            <a className="hf-btn primary full" href={`mailto:accounts@handyflow.co.za?subject=${encodeURIComponent('Proof of payment')}`}>Email proof of payment</a>
            <Link to="/billing/invoices" className="hf-btn secondary full">See what is outstanding</Link>
          </> : <>
            <h1>Your trial has ended</h1>
            <p>You do not have a subscription yet. Your records are kept. Choose a plan to go on where you stopped.</p>
            <Link to="/billing/plan" className="hf-btn primary full">Choose a plan</Link>
          </>}
        <button type="button" className="hf-btn secondary full" onClick={() => { logout(); navigate('/login') }}>Sign out</button>
        <p className="hint">Need help? Email <a href="mailto:support@handyflow.co.za">support@handyflow.co.za</a>.</p>
      </div>
    </AuthPage>
  )
}
