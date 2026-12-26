// src/pages/billing/PaymentMethodPage.tsx — the card, and who the invoices go to.
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { useDetails, type Details } from './billing.api'
import { CardSection } from './CardSection'
import { Failure, Loaded, NoRight, Notice } from './parts'

export function PaymentMethodPage() {
  const details = useDetails(), canManage = usePermission('BILLING_MANAGE')
  return (
    <>
      <CardSection />
      <section className="hf-bill-panel" aria-labelledby="pm-details">
        <h2 id="pm-details">On your invoices</h2>
        <Loaded query={details} what="your billing details">{d => canManage ? <DetailsForm key={JSON.stringify(d)} saved={d} /> : <ReadDetails d={d} />}</Loaded>
      </section>
    </>
  )
}

const VatNumber = ({ d }: { d: Details }) => (
  <p className="hf-bill-muted" style={{ marginBottom: 14 }}>{d.companyName}, {d.vatNumber ? `VAT number ${d.vatNumber}` : 'no VAT number yet'}. These come from your company details in <Link to="/settings">Settings</Link>.</p>
)

function ReadDetails({ d }: { d: Details }) {
  return (
    <>
      <VatNumber d={d} />
      <dl style={{ margin: 0, display: 'grid', gap: 8 }}>
        {[['Billing contact', d.contactName], ['Invoices go to', d.email ?? d.companyEmail], ['Phone', d.phone], ['Your order number', d.purchaseOrderNumber]].map(([k, v]) => <div key={k}><dt className="hf-bill-muted">{k}</dt><dd style={{ margin: 0 }}>{v ?? 'Not given'}</dd></div>)}
      </dl>
      <div style={{ marginTop: 12 }}><NoRight what="change these details" /></div>
    </>
  )
}

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function DetailsForm({ saved }: { saved: Details }) {
  const qc = useQueryClient()
  const [form, setForm] = useState({ contactName: saved.contactName ?? '', email: saved.email ?? '', phone: saved.phone ?? '', purchaseOrderNumber: saved.purchaseOrderNumber ?? '' })
  const [emailError, setEmailError] = useState('')
  const [done, setDone] = useState(false)
  const save = useMutation({
    mutationFn: async () => (await apiClient.put('/api/v1/billing/details', form)).data as Details,
    onSuccess: () => { setDone(true); void qc.invalidateQueries({ queryKey: ['billing-details'] }) },
  })
  const badEmail = () => form.email.trim() !== '' && !EMAIL.test(form.email.trim()) ? 'Enter an email address like accounts@company.co.za' : ''
  const field = (key: keyof typeof form, label: string, hint?: string, type = 'text') => {
    const error = key === 'email' ? emailError : ''
    return (
      <div className="hf-bill-field">
        <label htmlFor={`pm-${key}`}>{label}</label>
        <input id={`pm-${key}`} type={type} maxLength={key === 'phone' || key === 'purchaseOrderNumber' ? 50 : 255} value={form[key]} aria-invalid={!!error || undefined} aria-describedby={hint || error ? `pm-${key}-hint` : undefined}
          onChange={e => { setForm(f => ({ ...f, [key]: e.target.value })); setDone(false); if (key === 'email') setEmailError('') }} onBlur={key === 'email' ? () => setEmailError(badEmail()) : undefined} />
        {(hint || error) && <span id={`pm-${key}-hint`} className="hf-bill-muted" style={error ? { color: 'var(--hf-danger-text-strong)' } : undefined}>{error || hint}</span>}
      </div>
    )
  }
  return (
    <form noValidate onSubmit={e => { e.preventDefault(); const bad = badEmail(); setEmailError(bad); if (bad) document.getElementById('pm-email')?.focus(); else save.mutate() }}>
      <VatNumber d={saved} />
      <div className="hf-bill-two" style={{ marginBottom: 14 }}>
        {field('contactName', 'Billing contact')}
        {field('email', 'Send invoices to', `Empty: ${saved.companyEmail}`, 'email')}
        {field('phone', 'Phone', undefined, 'tel')}
        {field('purchaseOrderNumber', 'Your order number', 'Printed on every new invoice')}
      </div>
      <Failure error={save.error} />
      {done && <Notice tone="ok" role="status"><span>Saved.</span></Notice>}
      <button type="submit" className="hf-btn primary" disabled={save.isPending}>{save.isPending ? 'Saving' : 'Save details'}</button>
    </form>
  )
}
