// src/pages/invoices/UsageCounts.tsx — what was counted for each company and module in a month, and entering a number that could not be counted.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { Btn, Facts, Row, Tag, Text, Wrong } from '../../components/kit'
import { card, muted, unwrap, useDo } from '../../components/kit.shared'
import { authStore } from '../../store/auth'

interface Reading {
  tenantId: string; tenant: string; slug: string; moduleKey: string; module: string; unit: string; quantity: number | null; source: 'COUNTED' | 'ENTERED' | null
  tier: string | null; included: number | null; unitAmount: number | null; charge: boolean; invoice: string | null; stops: boolean
}

const lastMonth = () => { const d = new Date(); d.setDate(0); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}` }
const rand = (n: number) => `R${Number(n).toFixed(2)}`

function outcome(r: Reading): string {
  if (r.stops) return 'No invoice is made until there is a number'
  if (!r.charge) return 'For information, not charged'
  const extra = Math.max(0, (r.quantity ?? 0) - (r.included ?? 0))
  const cost = extra === 0 ? 'Nothing extra' : `${extra} extra at ${rand(r.unitAmount ?? 0)}`
  return r.invoice ? `${cost}, on ${r.invoice}` : cost
}

export function UsageCounts() {
  const [month, setMonth] = useState(lastMonth)
  const q = useQuery({ queryKey: ['usage-counts', month], enabled: authStore.can('ADMIN_BILLING_READ') && /^\d{4}-\d{2}$/.test(month), queryFn: async () => unwrap<Reading[]>(await adminApi.get('/billing/usage', { params: { month } })) })
  const [open, setOpen] = useState<Reading | null>(null)
  const may = authStore.can('ADMIN_INVOICE_MANAGE'), missing = q.data?.filter(r => r.stops).length ?? 0
  if (!authStore.can('ADMIN_BILLING_READ')) return null
  return (
    <details style={card} open={missing > 0 || undefined}>
      <summary style={{ cursor: 'pointer', fontWeight: 700 }}>Usage counted{missing > 0 && <Tag color="#F6AD55">{missing} missing</Tag>}</summary>
      <p style={{ ...muted, margin: '8px 0 12px' }}>Counted just after a month ends. The next invoice charges what is above the included number, without discount.</p>
      <div style={{ maxWidth: 220 }}><Text label="Month" type="month" value={month} onChange={m => { setMonth(m); setOpen(null) }} /></div>
      <Wrong error={q.error} />
      {q.data?.length === 0 && <p style={muted}>Nothing was counted in this month.</p>}
      {!!q.data?.length && (
        <Facts head={['Company', 'Module', 'Counted', 'Tier', 'On the invoice', '']} rows={q.data.map(r => [
          r.tenant, r.module, r.quantity === null ? <Tag color="#F6AD55">Missing</Tag> : <>{r.quantity} {r.unit}{r.source === 'ENTERED' && <Tag>Entered by hand</Tag>}</>,
          r.tier ? `${r.tier}${r.included === null ? '' : `, ${r.included} included`}` : 'None', outcome(r),
          may && !r.invoice && <Btn tone="quiet" aria-label={`Enter ${r.module} of ${r.tenant}`} onClick={() => setOpen(r)}>Enter a number</Btn>,
        ])} />
      )}
      {open && <Enter key={open.slug + open.moduleKey} r={open} month={month} close={() => setOpen(null)} />}
    </details>
  )
}

function Enter({ r, month, close }: { r: Reading; month: string; close: () => void }) {
  const [count, setCount] = useState(r.quantity === null ? '' : String(r.quantity))
  const save = useDo('usage-counts', (n: number) => adminApi.put(`/tenants/${encodeURIComponent(r.slug)}/usage`, { moduleKey: r.moduleKey, month, count: n }), close)
  const ok = /^\d{1,7}$/.test(count)
  return (
    <form style={{ marginTop: 12, borderTop: '1px solid #2D3748', paddingTop: 12, maxWidth: 420 }} onSubmit={e => { e.preventDefault(); if (ok) save.mutate(Number(count)) }}>
      <Text label={`${r.module} of ${r.tenant}: number of ${r.unit}`} inputMode="numeric" value={count} onChange={setCount} hint="Your name is recorded. Once it is on an invoice the number cannot change; void the invoice first." />
      <Row><Btn type="submit" disabled={!ok || save.isPending}>Save</Btn><Btn tone="quiet" onClick={close}>Cancel</Btn></Row>
      <Wrong error={save.error} />
    </form>
  )
}
