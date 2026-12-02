// PUBLIC route: /support/new/:tenantSlug
// A customer describes a problem. The server fixes channel, priority and assignee; staff triage after.
import { useState } from 'react'
import { useParams, Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { CheckCircle2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DeskPortalShell, inp, lbl, card, primaryBtn } from './DeskPortalShell'
import { validateNewTicket, trackingPath, LIMITS } from './portal.logic'
import { PortalKbSuggest } from './PortalKbSuggest'

export function DeskPortalSubmitPage() {
  const { tenantSlug } = useParams<{ tenantSlug: string }>()
  const [form, setForm] = useState({ name: '', email: '', phone: '', subject: '', description: '' })
  const [error, setError] = useState('')
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm(f => ({ ...f, [k]: e.target.value }))

  const submit = useMutation({
    mutationFn: async () => {
      const r = await apiClient.post(`/api/v1/desk/portal/${encodeURIComponent(tenantSlug ?? '')}/tickets`, {
        requesterName: form.name.trim(),
        requesterEmail: form.email.trim() || null,
        requesterPhone: form.phone.trim() || null,
        subject: form.subject.trim(),
        description: form.description.trim(),
      })
      return r.data?.data ?? r.data
    },
    onError: (e: any) => {
      const status = e?.response?.status
      setError(status === 429 ? 'Too many requests from your address. Please try again later.'
        : status === 404 ? 'We could not find this company. Please check the link you were given.'
        : e?.response?.data?.message ?? 'Something went wrong. Please try again.')
    },
  })

  if (submit.data) {
    const t = submit.data as { ticketNumber: string; publicToken: string }
    return (
      <DeskPortalShell>
        <div style={{ ...card, textAlign: 'center', padding: '44px 28px' }}>
          <CheckCircle2 size={48} style={{ color: 'var(--hf-success-text-strong)' }} />
          <h2 style={{ margin: '14px 0 8px', fontSize: 22, fontWeight: 800 }}>We have your request</h2>
          <p style={{ margin: '0 0 6px', fontSize: 14, color: 'var(--hf-text-muted)' }}>Your reference is <strong>{t.ticketNumber}</strong>.</p>
          <p style={{ margin: '0 0 20px', fontSize: 14, color: 'var(--hf-text-muted)' }}>Keep the link below to follow progress and reply. Anyone with the link can see this request.</p>
          <Link to={trackingPath(t.publicToken)} style={{ ...primaryBtn, textDecoration: 'none', display: 'inline-block' }}>Track your request</Link>
        </div>
      </DeskPortalShell>
    )
  }

  const onSubmit = (e: React.FormEvent) => {
    e.preventDefault()
    const problem = validateNewTicket(form)
    if (problem) { setError(problem); return }
    setError('')
    submit.mutate()
  }

  return (
    <DeskPortalShell title="Log a support request">
      <form onSubmit={onSubmit} style={card} noValidate>
        <h2 style={{ margin: '0 0 6px', fontSize: 20, fontWeight: 800 }}>How can we help?</h2>
        <p style={{ margin: '0 0 20px', fontSize: 13, color: 'var(--hf-text-muted)' }}>Tell us what is wrong and how to reach you. Fields marked * are required.</p>
        <div style={{ marginBottom: 16 }}><label style={lbl} htmlFor="dp-name">Your name *</label>
          <input id="dp-name" style={inp} value={form.name} onChange={set('name')} maxLength={LIMITS.name} autoComplete="name" /></div>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14, marginBottom: 16 }}>
          <div><label style={lbl} htmlFor="dp-email">Email</label>
            <input id="dp-email" style={inp} type="email" value={form.email} onChange={set('email')} maxLength={LIMITS.email} autoComplete="email" /></div>
          <div><label style={lbl} htmlFor="dp-phone">Phone</label>
            <input id="dp-phone" style={inp} value={form.phone} onChange={set('phone')} maxLength={LIMITS.phone} autoComplete="tel" /></div>
        </div>
        <div style={{ marginBottom: 16 }}><label style={lbl} htmlFor="dp-subject">Subject *</label>
          <input id="dp-subject" style={inp} value={form.subject} onChange={set('subject')} maxLength={LIMITS.subject} /></div>
        <PortalKbSuggest tenantSlug={tenantSlug ?? ''} subject={form.subject} />
        <div style={{ marginBottom: 16 }}><label style={lbl} htmlFor="dp-desc">What happened? *</label>
          <textarea id="dp-desc" style={{ ...inp, minHeight: 140, resize: 'vertical' }} value={form.description} onChange={set('description')} maxLength={LIMITS.description} /></div>
        {error && <div role="alert" style={{ marginBottom: 14, padding: '10px 14px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{error}</div>}
        <button type="submit" style={{ ...primaryBtn, opacity: submit.isPending ? 0.6 : 1 }} disabled={submit.isPending}>
          {submit.isPending ? 'Sending...' : 'Send request'}
        </button>
      </form>
    </DeskPortalShell>
  )
}
