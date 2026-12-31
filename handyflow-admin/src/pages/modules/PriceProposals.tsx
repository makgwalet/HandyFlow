// src/pages/modules/PriceProposals.tsx — new prices that wait for a second person.
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { Btn, Row, Wrong } from '../../components/kit'
import { card, muted, unwrap, useDo, when } from '../../components/kit.shared'
import { authStore } from '../../store/auth'

interface Proposal { id: string; module_key: string; old_price: number | null; new_price: number; note: string | null; proposed_by: string; proposed_email: string; proposed_at: string; state: string }
const rand = (n: number | null) => n == null ? 'no price' : `R${Number(n).toFixed(2)}`

export function PriceProposals() {
  const reads = authStore.can('ADMIN_BILLING_READ'), me = authStore.get()?.adminId
  const q = useQuery({ queryKey: ['price-proposals'], enabled: reads, queryFn: async () => unwrap<Proposal[]>(await adminApi.get('/billing/modules/pricing/proposals')) })
  const act = useDo('price-proposals', (v: { id: string; what: 'approve' | 'refuse' }) => adminApi.post(`/billing/modules/pricing/proposals/${v.id}/${v.what}`))
  const again = useDo('admin-module-catalogue', async () => null), held = useDo('price-holds', async () => null)
  const waiting = q.data?.filter(p => p.state === 'WAITING') ?? []
  if (waiting.length === 0) return <Wrong error={act.error} />
  return (
    <section aria-label="Prices that wait for approval" style={{ ...card, borderColor: '#F6AD55' }}>
      <strong>Prices that wait for a second person</strong>
      {waiting.map(p => (
        <div key={p.id} style={{ marginTop: 10 }}>
          <strong>{p.module_key}</strong>: {rand(p.old_price)} → {rand(p.new_price)} a month{p.note && `. ${p.note}`}<div style={muted}>{p.proposed_email}, {when(p.proposed_at)}</div>
          <Row>
            {authStore.can('ADMIN_PRICING_APPROVE') && p.proposed_by !== me && <Btn disabled={act.isPending} onClick={() => act.mutate({ id: p.id, what: 'approve' }, { onSuccess: () => { again.mutate(); held.mutate() } })}>Approve</Btn>}
            {(p.proposed_by === me || authStore.can('ADMIN_PRICING_APPROVE')) && <Btn tone="quiet" disabled={act.isPending} onClick={() => act.mutate({ id: p.id, what: 'refuse' })}>{p.proposed_by === me ? 'Withdraw' : 'Refuse'}</Btn>}
            {p.proposed_by === me && <span style={{ ...muted, alignSelf: 'center' }}>Someone else must approve it.</span>}
          </Row>
        </div>))}
      <Wrong error={act.error} />
    </section>
  )
}
