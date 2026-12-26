import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi } from '../../api/client'

const list = (path: string) => async () => { const r = await adminApi.get(path); return r.data?.data ?? [] }
const money = (n: any) => `R ${Number(n ?? 0).toLocaleString('en-ZA', { minimumFractionDigits: 2 })}`
const box: React.CSSProperties = { background: '#13161E', border: '1px solid #2D3748', borderRadius: 12, padding: '14px 18px', marginBottom: 16, fontSize: 13 }
const row: React.CSSProperties = { display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12, padding: '8px 0', borderTop: '1px solid #1E2532' }
const small: React.CSSProperties = { padding: '5px 10px', background: '#1A202C', border: '1px solid #2D3748', borderRadius: 6, cursor: 'pointer', color: '#A0AEC0', fontSize: 11, fontWeight: 700, whiteSpace: 'nowrap' }

/** Card payments that need a person: refunds waiting for a second one, money or notifications that do not fit, and the latest payments to refund from. */
export function PaymentsToHandle({ notify }: { notify: (msg: string, ok?: boolean) => void }) {
  const qc = useQueryClient()
  const { data: refunds = [] } = useQuery<any[]>({ queryKey: ['admin-refunds'], queryFn: list('/refunds/waiting') })
  const { data: reviews = [] } = useQuery<any[]>({ queryKey: ['admin-payment-reviews'], queryFn: list('/payment-reviews') })
  const { data: payments = [] } = useQuery<any[]>({ queryKey: ['admin-card-payments'], queryFn: list('/payments?size=20') })

  const act = useMutation({
    mutationFn: ({ path, body }: { path: string; body?: unknown; done: string }) => adminApi.post(path, body),
    onSuccess: (_, v) => { ['admin-refunds', 'admin-payment-reviews', 'admin-card-payments', 'admin-invoices'].forEach(k => qc.invalidateQueries({ queryKey: [k] })); notify(v.done) },
    onError: (e: any) => notify(e.response?.data?.message || 'Action failed', false),
  })
  const ask = (question: string, then: (text: string) => void) => { const t = window.prompt(question); if (t?.trim()) then(t.trim()) }

  if (!refunds.length && !reviews.length && !payments.length) return null
  return (
    <>
      {refunds.length > 0 && (
        <div style={box}>
          <strong>Refunds waiting for a second person ({refunds.length})</strong>
          {refunds.map(r => (
            <div key={r.id} style={row}>
              <span>{r.tenant_name}: {money(r.amount)}. {r.reason} <span style={{ color: '#718096' }}>Asked by {r.requested_by_name}</span></span>
              <span style={{ display: 'flex', gap: 6 }}>
                <button style={small} disabled={act.isPending} onClick={() => { if (confirm(`Send ${money(r.amount)} back to ${r.tenant_name}? This cannot be undone.`)) act.mutate({ path: `/refunds/${r.id}/approve`, done: 'Refund sent' }) }}>Approve</button>
                <button style={small} disabled={act.isPending} onClick={() => act.mutate({ path: `/refunds/${r.id}/reject`, done: 'Refund rejected' })}>Reject</button>
              </span>
            </div>
          ))}
        </div>
      )}
      {reviews.length > 0 && (
        <div style={{ ...box, borderColor: '#D69E2E60' }}>
          <strong style={{ color: '#F6E05E' }}>Payments to look at ({reviews.length})</strong>
          {reviews.map(v => (
            <div key={v.id} style={row}>
              <span>{v.tenant_name ? `${v.tenant_name}: ` : ''}{v.detail}</span>
              <button style={small} disabled={act.isPending} onClick={() => ask('What was done about it? (at least 10 characters, no card or account numbers)', note => act.mutate({ path: `/payment-reviews/${v.id}/close`, body: { note }, done: 'Closed' }))}>Close</button>
            </div>
          ))}
        </div>
      )}
      {payments.length > 0 && (
        <details style={box}>
          <summary style={{ cursor: 'pointer', fontWeight: 700 }}>Latest card payments</summary>
          {payments.map(p => (
            <div key={p.id} style={row}>
              <span>{p.tenant_name}: {money(p.received_amount ?? p.amount)}, {String(p.status).toLowerCase()}{p.failure ? ` (${p.failure})` : ''}{Number(p.refunded_amount) > 0 ? `, ${money(p.refunded_amount)} refunded` : ''}{p.live ? '' : ' [test]'}</span>
              {Number(p.received_amount ?? 0) > Number(p.refunded_amount) && (
                <button style={small} disabled={act.isPending} onClick={() => ask(`Refund everything that is left on this payment of ${p.tenant_name}? Give the reason (at least 10 characters).`, reason => act.mutate({ path: `/payments/${p.id}/refunds`, body: { reason }, done: 'Refund requested. Someone else approves it' }))}>Refund</button>
              )}
            </div>
          ))}
        </details>
      )}
    </>
  )
}
