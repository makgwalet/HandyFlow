// PUBLIC route: /support/catalogue/:tenantSlug
// A customer picks a service, fills its form and gets a reference. The server applies the item's type, priority and approval.
import { useState } from 'react'
import { useParams, Link } from 'react-router-dom'
import { useQuery, useMutation } from '@tanstack/react-query'
import { CheckCircle2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DeskPortalShell, card, primaryBtn } from './DeskPortalShell'
import { CatalogueRequestForm, type RequestBody } from './CatalogueRequestForm'
import { trackingPath } from './portal.logic'
import type { PortalCatalogueItem } from './desk.logic'

export function DeskPortalCataloguePage() {
  const { tenantSlug } = useParams<{ tenantSlug: string }>()
  const slug = encodeURIComponent(tenantSlug ?? '')
  const [chosen, setChosen] = useState<PortalCatalogueItem | null>(null)
  const [error, setError] = useState('')

  const { data: items, isLoading, isError } = useQuery<PortalCatalogueItem[]>({
    queryKey: ['desk-portal-catalogue', tenantSlug],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/portal/${slug}/catalogue`); return r.data?.data ?? r.data },
    retry: false,
  })

  const send = useMutation({
    mutationFn: async (v: { item: PortalCatalogueItem; body: RequestBody }) => {
      const r = await apiClient.post(`/api/v1/desk/portal/${slug}/catalogue/${v.item.id}/request`, v.body)
      return r.data?.data ?? r.data
    },
    onError: (e: any) => {
      const status = e?.response?.status
      setError(status === 429 ? 'Too many requests from your address. Please try again later.'
        : status === 404 ? 'This service is no longer available.'
        : e?.response?.data?.message ?? 'Something went wrong. Please try again.')
    },
  })

  if (send.data) {
    const t = send.data as { ticketNumber: string; publicToken: string; awaitingApproval: boolean }
    return (
      <DeskPortalShell title="Service requests">
        <div style={{ ...card, textAlign: 'center', padding: '44px 28px' }}>
          <CheckCircle2 size={48} style={{ color: 'var(--hf-success-text-strong)' }} />
          <h2 style={{ margin: '14px 0 8px', fontSize: 22, fontWeight: 800 }}>We have your request</h2>
          <p style={{ margin: '0 0 6px', fontSize: 14, color: 'var(--hf-text-muted)' }}>Your reference is <strong>{t.ticketNumber}</strong>.</p>
          {t.awaitingApproval && <p style={{ margin: '0 0 6px', fontSize: 14, color: 'var(--hf-text-muted)' }}>It needs approval first. We will email you when it has been decided, if you gave an email address.</p>}
          <p style={{ margin: '0 0 20px', fontSize: 14, color: 'var(--hf-text-muted)' }}>Keep the link below to follow progress. Anyone with the link can see this request.</p>
          <Link to={trackingPath(t.publicToken)} style={{ ...primaryBtn, textDecoration: 'none', display: 'inline-block' }}>Track your request</Link>
        </div>
      </DeskPortalShell>
    )
  }

  if (chosen) {
    return (
      <DeskPortalShell title="Service requests">
        <div style={card}>
          <button onClick={() => { setChosen(null); setError('') }} style={{ background: 'none', border: 'none', color: 'var(--hf-accent-text)', cursor: 'pointer', padding: 0, marginBottom: 10, fontSize: 13 }}>Back to services</button>
          <h2 style={{ margin: '0 0 6px', fontSize: 20, fontWeight: 800 }}>{chosen.name}</h2>
          {chosen.description && <p style={{ margin: '0 0 8px', fontSize: 13, color: 'var(--hf-text-muted)' }}>{chosen.description}</p>}
          {chosen.needsApproval && <p style={{ margin: '0 0 14px', fontSize: 13, color: 'var(--hf-text-muted)' }}>This request needs approval before work starts.</p>}
          <CatalogueRequestForm form={chosen.form} pending={send.isPending} serverError={error}
            onSubmit={body => { setError(''); send.mutate({ item: chosen, body }) }} />
        </div>
      </DeskPortalShell>
    )
  }

  return (
    <DeskPortalShell title="Service requests">
      <h2 style={{ margin: '0 0 6px', fontSize: 22, fontWeight: 800 }}>What do you need?</h2>
      <p style={{ margin: '0 0 18px', fontSize: 13, color: 'var(--hf-text-muted)' }}>Choose a service and fill in a short form.</p>
      {isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {isError && <div style={{ ...card, color: 'var(--hf-danger-text)' }}>We could not find this company. Please check the link you were given.</div>}
      {items && items.length === 0 && <div style={card}>No services are available here yet.</div>}
      {items?.map(i => (
        <button key={i.id} onClick={() => setChosen(i)}
          style={{ ...card, display: 'block', width: '100%', textAlign: 'left', cursor: 'pointer', marginBottom: 12 }}>
          <div style={{ fontWeight: 700, fontSize: 15 }}>{i.name}</div>
          {i.description && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 4 }}>{i.description}</div>}
        </button>
      ))}
      <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 20 }}>
        Something is wrong rather than a request? <Link to={`/support/new/${slug}`}>Log a support request</Link>.
      </p>
    </DeskPortalShell>
  )
}
