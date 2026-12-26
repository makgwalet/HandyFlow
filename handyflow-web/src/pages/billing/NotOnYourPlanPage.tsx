// src/pages/billing/NotOnYourPlanPage.tsx — the upgrade page: shown in place of a module's page when the company does not have it, or when the subscription has ended.
import { Lock } from 'lucide-react'
import { EmptyState } from '../../components/ui/EmptyState'
import { usePermission } from '../../hooks/usePermission'
import { readable, useModuleCatalogue } from '../../navigation/moduleCatalogue'
import { useCatalogue } from './billing.api'
import { ButtonLink, ModuleIcon, Price } from './parts'
import './billing.css'

export function NotOnYourPlanPage({ moduleKey, subscriptionEnded = false }: { moduleKey: string; subscriptionEnded?: boolean }) {
  const mayLook = usePermission('BILLING_READ'), canChange = usePermission('BILLING_MANAGE')
  const { data: names } = useModuleCatalogue(), { data: prices } = useCatalogue()
  const m = prices?.modules.find(x => x.key === moduleKey), label = m?.shortName ?? names?.find(x => x.key === moduleKey)?.shortName ?? readable(moduleKey)

  if (subscriptionEnded) return (
    <div className="hf-bill" style={{ maxWidth: 560, margin: '48px auto' }}>
      <EmptyState icon={<Lock size={18} />} title="Your subscription has ended" text={`${label} is closed until your subscription is paid. Your records are kept.`}
        action={<div className="hf-bill-actions" style={{ justifyContent: 'center' }}>{mayLook && <ButtonLink to="/billing" kind="primary">Go to Billing</ButtonLink>}<ButtonLink to="/dashboard">Back to dashboard</ButtonLink></div>} />
    </div>
  )
  const plan = m?.needsTier ? prices?.plans.find(p => p.code === m.needsTier)?.name : null
  return (
    <div className="hf-bill" style={{ maxWidth: 720, margin: '32px auto' }}>
      <section className="hf-bill-panel">
        <div className="hf-bill-name" style={{ marginBottom: 12 }}><ModuleIcon module={m} /><div><h1 style={{ margin: 0, fontSize: 20, fontWeight: 700 }}>{label}</h1><p className="hf-bill-muted">Not on your plan</p></div></div>
        {m?.description && <p style={{ lineHeight: 1.6, marginBottom: 12 }}>{m.description}</p>}
        {m && <div style={{ marginBottom: 12 }}><Price money={m.price} from={m.priceFrom} /></div>}
        {plan && <p style={{ marginBottom: 12 }}>It needs the {plan} plan or a higher one.</p>}
        <p className="hf-bill-muted">{canChange ? 'See what it costs you before anything changes. If you had it before, your records are kept.' : 'Ask the person who manages billing to add it. If your company had it before, the records are kept.'}</p>
        <div className="hf-bill-actions" style={{ marginTop: 16 }}>
          {mayLook && <ButtonLink to={`/billing/marketplace/${moduleKey}`} kind="primary">Look at {label}</ButtonLink>}
          <ButtonLink to="/dashboard">Back to dashboard</ButtonLink>
        </div>
      </section>
    </div>
  )
}
