import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { useUsers } from '../contracting/useContractUsers'

interface Round { id: string; roundNumber: number; reason: string | null; requestedBy: string | null; createdAt: string; overAllowance: boolean }
interface Revisions { included: number | null; used: number; remaining: number | null; overAllowance: boolean; rounds: Round[] }
interface Change { id: string; title: string; description: string | null; extraAmount: number; extraHours: number | null; status: 'PROPOSED' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN'; decisionNote: string | null; decidedBy: string | null; decidedAt: string | null }
interface Changes { open: boolean; approvedAmount: number; proposedAmount: number; items: Change[] }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { ...btn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', fontWeight: 500 }
const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 12px', background: 'var(--hf-surface)' }
const money = (n: number) => `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const fmtDate = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' })

/** Revision rounds against the quoted allowance, and requests to change the agreed scope. Money excludes VAT. */
export function CreativeScopePanel({ jobId }: { jobId: string }) {
  const qc = useQueryClient()
  const { nameOf } = useUsers()
  const [error, setError] = useState('')
  const [f, setF] = useState({ title: '', description: '', amount: '', hours: '' })
  const base = `/api/v1/creative/jobs/${jobId}`
  const key = ['creative-scope', jobId]

  const { data: rev } = useQuery<Revisions>({ queryKey: ['creative-revisions', jobId], queryFn: async () => (await apiClient.get(`${base}/revisions`)).data?.data })
  const { data } = useQuery<Changes>({ queryKey: key, queryFn: async () => (await apiClient.get(`${base}/scope-changes`)).data?.data })

  const done = (res: { data?: { data?: Changes } }) => {
    setError(''); qc.setQueryData(key, res.data?.data)
    qc.invalidateQueries({ queryKey: ['creative-costing', jobId] })
  }
  const fail = (e: ApiError) => setError(e.response?.data?.message || 'That did not work')

  const add = useMutation({
    mutationFn: () => apiClient.post(`${base}/scope-changes`, { title: f.title, description: f.description || null, extraAmount: Number(f.amount), extraHours: f.hours ? Number(f.hours) : null }),
    onSuccess: r => { done(r); setF({ title: '', description: '', amount: '', hours: '' }) }, onError: fail,
  })
  const decide = useMutation({ mutationFn: ({ id, action }: { id: string; action: 'approve' | 'reject' | 'withdraw' }) => apiClient.post(`${base}/scope-changes/${id}/${action}`, {}), onSuccess: done, onError: fail })

  if (!data || !rev) return <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>
  const amountOk = f.amount !== '' && Number(f.amount) >= 0

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      {error && <div role="alert" style={{ color: 'var(--hf-danger, #b42318)', fontSize: 13 }}>{error}</div>}

      <section>
        <h4 style={{ margin: '0 0 6px', fontSize: 13 }}>Revision rounds</h4>
        <div style={{ ...card, marginBottom: 6 }}>
          <div style={{ fontSize: 16, fontWeight: 700, color: rev.overAllowance ? 'var(--hf-danger, #b42318)' : 'var(--hf-text)' }}>
            {rev.used}{rev.included != null ? ` of ${rev.included}` : ''} used
          </div>
          <div style={{ fontSize: 11, color: rev.overAllowance ? 'var(--hf-danger, #b42318)' : 'var(--hf-text-muted)' }}>
            {rev.included == null ? 'No allowance was set on the quote.' : rev.overAllowance ? 'Over the allowance: further rounds are extra work. Raise a scope change below.' : `${rev.remaining} left in the allowance`}
          </div>
        </div>
        {rev.rounds.map(r => (
          <div key={r.id} style={{ display: 'flex', gap: 10, padding: '6px 0', borderTop: '1px solid var(--hf-border)', fontSize: 13 }}>
            <div style={{ flex: 1 }}>
              Round {r.roundNumber}{r.reason ? ` · ${r.reason}` : ''}
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{fmtDate(r.createdAt)}{r.requestedBy ? ` · ${nameOf(r.requestedBy)}` : ''}</div>
            </div>
            {r.overAllowance && <span style={{ fontSize: 11, color: 'var(--hf-danger, #b42318)' }}>Over allowance</span>}
          </div>
        ))}
      </section>

      <section>
        <h4 style={{ margin: '0 0 6px', fontSize: 13 }}>Scope changes</h4>
        <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 8 }}>
          Approved: {money(data.approvedAmount)} · Waiting for a decision: {money(data.proposedAmount)}. Approved changes count as revenue in Costing. The quote itself is not changed.
        </div>
        {data.open ? (
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginBottom: 8 }}>
            <input aria-label="Scope change title" placeholder="Extra work" value={f.title} onChange={e => setF({ ...f, title: e.target.value })} style={{ ...inp, flex: 1, minWidth: 160 }} />
            <input aria-label="Extra amount" type="number" min="0" step="0.01" placeholder="Amount excl. VAT" value={f.amount} onChange={e => setF({ ...f, amount: e.target.value })} style={{ ...inp, width: 140 }} />
            <input aria-label="Extra hours" type="number" min="0" step="0.5" placeholder="Hours" value={f.hours} onChange={e => setF({ ...f, hours: e.target.value })} style={{ ...inp, width: 80 }} />
            <input aria-label="Details" placeholder="Details" value={f.description} onChange={e => setF({ ...f, description: e.target.value })} style={{ ...inp, flex: 1, minWidth: 140 }} />
            <button disabled={!f.title.trim() || !amountOk || add.isPending} onClick={() => add.mutate()} style={btn}>Propose</button>
          </div>
        ) : <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 8 }}>This job is closed, so scope changes are read-only.</div>}
        {data.items.length === 0 ? <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>No scope changes yet.</div> : data.items.map(c => (
          <div key={c.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 0', borderTop: '1px solid var(--hf-border)' }}>
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ fontSize: 13 }}>{c.title} · {money(c.extraAmount)}{c.extraHours != null ? ` · ${c.extraHours}h` : ''}</div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>
                {c.status.toLowerCase()}{c.decidedBy ? ` by ${nameOf(c.decidedBy)}` : ''}{c.decisionNote ? ` · ${c.decisionNote}` : ''}{c.description ? ` · ${c.description}` : ''}
              </div>
            </div>
            {data.open && c.status === 'PROPOSED' && (
              <>
                <button disabled={decide.isPending} onClick={() => decide.mutate({ id: c.id, action: 'approve' })} style={btn}>Client agreed</button>
                <button disabled={decide.isPending} onClick={() => decide.mutate({ id: c.id, action: 'reject' })} style={btn2}>Declined</button>
                <button disabled={decide.isPending} onClick={() => decide.mutate({ id: c.id, action: 'withdraw' })} style={btn2}>Withdraw</button>
              </>
            )}
          </div>
        ))}
      </section>
    </div>
  )
}
