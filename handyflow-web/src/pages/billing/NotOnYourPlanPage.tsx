// src/pages/billing/NotOnYourPlanPage.tsx
import { useNavigate } from 'react-router-dom'
import { Lock } from 'lucide-react'
import { Button } from '../../components/ui/Button'
import { EmptyState } from '../../components/ui/EmptyState'
import { usePermission } from '../../hooks/usePermission'

/** Shown in place of a module's page when the company does not have it, or when the subscription has ended. */
export function NotOnYourPlanPage({ moduleLabel, subscriptionEnded = false }: { moduleLabel: string; subscriptionEnded?: boolean }) {
  const navigate = useNavigate()
  const canChange = usePermission('BILLING_MANAGE')
  const title = subscriptionEnded ? 'Your subscription has ended' : 'Not on your plan'
  const text = subscriptionEnded
    ? `${moduleLabel} is closed until your subscription is paid. Your records are kept.`
    : canChange
      ? `Your company does not have ${moduleLabel}. You can add it under Billing. If you had it before, your records are kept.`
      : `Your company does not have ${moduleLabel}. Ask the person who manages billing to add it.`
  return (
    <div style={{ maxWidth: 560, margin: '48px auto' }}>
      <EmptyState icon={<Lock size={18} />} title={title} text={text}
        action={
          <div style={{ display: 'flex', gap: 8, justifyContent: 'center' }}>
            {canChange && <Button onClick={() => navigate('/billing')}>Go to Billing</Button>}
            <Button variant="secondary" onClick={() => navigate('/dashboard')}>Back to dashboard</Button>
          </div>
        } />
    </div>
  )
}
