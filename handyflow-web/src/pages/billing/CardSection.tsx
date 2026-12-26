import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useSearchParams } from 'react-router-dom'
import { CreditCard } from 'lucide-react'
import { usePermission } from '../../hooks/usePermission'
import { apiClient } from '../../api/client'

interface CardView { available: boolean; method: { id: string; brand: string | null; last4: string | null } | null }
interface Invoice { id: string; invoice_number: string; due_date: string; balance: number | string; status: string }
interface PaymentView { status: string; failure: string | null }

const rand = (n: number | string) => `R ${Number(n).toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

/**
 * Paying HandyFlow by card. The card is typed on the payment provider's own page, never here. Coming back with ?payment=... only makes the server ask the
 * provider what happened. Says how to pay by EFT until HandyFlow has switched card payments on.
 */
export function CardSection() {
  const qc = useQueryClient()
  const [params, setParams] = useSearchParams()
  const [consent, setConsent] = useState(false)
  const [message, setMessage] = useState('')
  const returned = params.get('payment'), canManage = usePermission('BILLING_MANAGE')

  const { data: card } = useQuery<CardView>({
    queryKey: ['billing-card'],
    queryFn: async () => (await apiClient.get('/api/v1/billing/card')).data,
  })
  const { data: invoices = [] } = useQuery<Invoice[]>({
    queryKey: ['billing-invoices'], enabled: !!card?.available,
    queryFn: async () => (await apiClient.get('/api/v1/billing/invoices')).data,
  })

  const refresh = () => ['billing-card', 'billing-invoices', 'billing-documents', 'billing-overview'].forEach(k => qc.invalidateQueries({ queryKey: [k] }))

  const check = useMutation({
    mutationFn: async (reference: string) => (await apiClient.post(`/api/v1/billing/card/payments/${encodeURIComponent(reference)}/check`)).data as PaymentView,
    onSuccess: p => {
      setMessage(p.status === 'SUCCEEDED' ? 'Payment received. Thank you.' : p.status === 'FAILED' ? `The payment did not go through${p.failure ? `: ${p.failure}` : ''}.`
        : p.status === 'REVIEW' ? 'We received your payment and are checking it.' : 'Your bank has not confirmed the payment yet. This page will show it when it has.')
      refresh()
    },
    onError: () => setMessage('We could not check your payment just now. It is checked again by itself.'),
  })
  const { mutate: checkPayment } = check
  useEffect(() => {
    if (!returned) return
    checkPayment(returned)
    setParams(p => { const q = new URLSearchParams(p); ['payment', 'reference', 'trxref'].forEach(k => q.delete(k)); return q }, { replace: true })
  }, [returned, checkPayment, setParams])

  const start = useMutation({
    mutationFn: async (invoiceId: string | null) => (await apiClient.post('/api/v1/billing/card/session', { invoiceId, consent })).data as { url: string },
    onSuccess: s => { if (s.url.startsWith('https://')) window.location.assign(s.url) },
    onError: (e: any) => setMessage(e.response?.data?.message || 'The payment page could not be opened. Nothing was charged.'),
  })
  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/billing/card/${id}`),
    onSuccess: refresh,
    onError: (e: any) => setMessage(e.response?.data?.message || 'The card could not be removed.'),
  })

  // Nothing about cards until HandyFlow has switched them on; saying how to pay instead is better than an empty page.
  if (card && !card.available) return <section aria-label="How to pay" className="hf-bill-panel"><h2>How to pay</h2><p>Pay each invoice by EFT, with the invoice number as the reference. The bank details are on the invoice. Paying by card is not open yet.</p></section>
  if (!card) return null
  const open = invoices.filter(i => i.status === 'SENT' && Number(i.balance) > 0)
  const busy = start.isPending || check.isPending || !canManage

  return (
    <section aria-label="Pay by card" className="hf-bill-panel">
      <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 10 }}>
        <CreditCard size={16} aria-hidden="true" />
        <strong>{card.method ? `Saved card: ${card.method.brand ?? 'card'}${card.method.last4 ? ` ending ${card.method.last4}` : ''}` : 'No saved card'}</strong>
        {card.method && <button type="button" className="hf-btn secondary" disabled={remove.isPending || !canManage} onClick={() => remove.mutate(card.method!.id)}>Remove card</button>}
      </div>
      {open.map(i => (
        <div key={i.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 12, padding: '8px 0', borderTop: '1px solid var(--hf-border)' }}>
          <span>{i.invoice_number}: {rand(i.balance)} incl. VAT, due {new Date(i.due_date).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })}</span>
          <button type="button" className="hf-btn primary" disabled={busy} onClick={() => start.mutate(i.id)}>Pay by card</button>
        </div>
      ))}
      <label style={{ display: 'flex', gap: 8, alignItems: 'flex-start', marginTop: 10, color: 'var(--hf-text-muted)' }}>
        <input type="checkbox" checked={consent} onChange={e => setConsent(e.target.checked)} />
        <span>Save the card I use, and let HandyFlow charge it for later HandyFlow invoices. I can remove it here at any time.</span>
      </label>
      {open.length === 0 && consent && (
        <div style={{ marginTop: 10 }}>
          <button type="button" className="hf-btn primary" disabled={busy} onClick={() => start.mutate(null)}>{card.method ? 'Replace card' : 'Save a card'}</button>
          <span style={{ marginLeft: 10, color: 'var(--hf-text-muted)' }}>We charge R 1,00 to check the card and refund it.</span>
        </div>
      )}
      {message && <p role="status" style={{ margin: '12px 0 0', fontWeight: 600 }}>{message}</p>}
    </section>
  )
}
