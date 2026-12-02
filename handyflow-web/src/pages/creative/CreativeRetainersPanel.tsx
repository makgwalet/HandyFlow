import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { Repeat } from 'lucide-react'
import Chip from '../../components/ui/Chip'
import { EmptyState } from '../../components/ui/EmptyState'
import CustomerPicker from '../debtcollection/CustomerPicker'
import type { Customer } from '../debtcollection/collections.logic'

interface Month {
  period: string; label: string; fee: number; includedHours: number | null; hoursUsed: number; overageHours: number; overageAmount: number
  overageUnpriced: boolean; closed: boolean; billed: boolean; invoiceId: string | null; invoiceNumber: string | null; canBill: boolean
}
interface LinkedJob { id: string; title: string; status: string }
interface Retainer {
  id: string; customerId: string; clientName: string; title: string; monthlyFee: number; includedHours: number | null; overageRate: number | null
  startDate: string; endDate: string | null; state: 'ACTIVE' | 'ENDED'; notes: string | null; thisMonth: Month; months: Month[]; jobs: LinkedJob[]
}
interface JobRow { id: string; customerId: string | null; title: string; clientName: string }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none', width: '100%' }
const btn: React.CSSProperties = { display: 'inline-flex', background: 'var(--hf-primary)', color: '#fff', border: 'none', borderRadius: 8, padding: '7px 14px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { display: 'inline-flex', background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 500, cursor: 'pointer' }
const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 12px', background: 'var(--hf-surface)' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 12, fontWeight: 600, marginBottom: 4 }
const danger = 'var(--hf-danger, #b42318)'
const money = (n: number) => `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const hrs = (n: number) => `${n.toLocaleString('en-ZA', { maximumFractionDigits: 2 })} h`

const empty = { title: '', monthlyFee: '', includedHours: '', overageRate: '', startDate: '', endDate: '', notes: '' }

/** Retainers: a monthly fee with included hours. Hours come from time logged on the jobs linked here. Invoices are drafts in Invoicing. Excludes VAT. */
export function CreativeRetainersPanel() {
  const qc = useQueryClient()
  const [openId, setOpenId] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)
  const [customer, setCustomer] = useState<Customer | null>(null)
  const [f, setF] = useState(empty)
  const [error, setError] = useState('')
  const [linkId, setLinkId] = useState('')

  const list = useQuery<Retainer[]>({
    queryKey: ['creative-retainers'],
    queryFn: async () => (await apiClient.get('/api/v1/creative/retainers')).data ?? [],
    retry: false,
  })
  const detail = useQuery<Retainer>({
    queryKey: ['creative-retainer', openId],
    queryFn: async () => (await apiClient.get(`/api/v1/creative/retainers/${openId}`)).data,
    enabled: !!openId,
    retry: false,
  })
  const jobs = useQuery<JobRow[]>({
    queryKey: ['creative-retainer-jobs'],
    queryFn: async () => (await apiClient.get('/api/v1/creative/jobs', { params: { size: 100 } })).data?.content ?? [],
    enabled: !!openId,
    retry: false,
  })

  const refresh = () => { qc.invalidateQueries({ queryKey: ['creative-retainers'] }); qc.invalidateQueries({ queryKey: ['creative-retainer'] }) }
  const fail = (e: unknown) => setError((e as ApiError).response?.data?.message || 'That did not work. Try again.')
  const num = (s: string) => (s.trim() === '' ? null : Number(s))

  const create = useMutation({
    mutationFn: () => apiClient.post('/api/v1/creative/retainers', {
      customerId: customer?.id, title: f.title, monthlyFee: num(f.monthlyFee), includedHours: num(f.includedHours), overageRate: num(f.overageRate),
      startDate: f.startDate || null, endDate: f.endDate || null, notes: f.notes || null,
    }),
    onSuccess: r => { setCreating(false); setF(empty); setCustomer(null); setError(''); refresh(); setOpenId(r.data?.id ?? null) },
    onError: fail,
  })
  const bill = useMutation({
    mutationFn: (period: string) => apiClient.post(`/api/v1/creative/retainers/${openId}/bill`, { period }),
    onSuccess: () => { setError(''); refresh() },
    onError: fail,
  })
  const link = useMutation({
    mutationFn: (jobId: string) => apiClient.post(`/api/v1/creative/retainers/${openId}/jobs/${jobId}`),
    onSuccess: () => { setLinkId(''); setError(''); refresh() },
    onError: fail,
  })
  const unlink = useMutation({
    mutationFn: (jobId: string) => apiClient.delete(`/api/v1/creative/retainers/${openId}/jobs/${jobId}`),
    onSuccess: () => { setError(''); refresh() },
    onError: fail,
  })

  const canCreate = !!customer && f.title.trim() !== '' && f.monthlyFee.trim() !== '' && Number(f.monthlyFee) >= 0
  const set = (k: keyof typeof empty, v: string) => setF(p => ({ ...p, [k]: v }))
  const r = detail.data
  const linkable = (jobs.data ?? []).filter(j => r && j.customerId === r.customerId && !r.jobs.some(l => l.id === j.id))

  const usage = (m: Month) => (
    <span>{hrs(m.hoursUsed)}{m.includedHours != null ? ` of ${hrs(m.includedHours)}` : ''}
      {m.overageHours > 0 && <span style={{ color: danger }}> · {hrs(m.overageHours)} over{m.overageUnpriced ? ' (no overage rate set)' : ` · ${money(m.overageAmount)}`}</span>}</span>
  )

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
        <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
          Monthly agreements. Hours are the time logged on the jobs linked to a retainer. A finished month becomes a draft invoice in Invoicing, once. Excludes VAT.
        </div>
        <button style={{ ...btn, marginLeft: 'auto' }} onClick={() => { setCreating(true); setError('') }}>New retainer</button>
      </div>

      {error && <div role="alert" style={{ color: danger, fontSize: 13 }}>{error}</div>}

      {creating && (
        <div style={{ ...card, display: 'grid', gap: 10 }}>
          <CustomerPicker value={customer} onChange={setCustomer} label="Customer" />
          <div><label style={lbl} htmlFor="ret-title">Name *</label><input id="ret-title" style={inp} value={f.title} onChange={e => set('title', e.target.value)} /></div>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10 }}>
            <div><label style={lbl} htmlFor="ret-fee">Monthly fee (R) *</label><input id="ret-fee" type="number" min="0" style={inp} value={f.monthlyFee} onChange={e => set('monthlyFee', e.target.value)} /></div>
            <div><label style={lbl} htmlFor="ret-hours">Included hours</label><input id="ret-hours" type="number" min="0" style={inp} value={f.includedHours} onChange={e => set('includedHours', e.target.value)} /></div>
            <div><label style={lbl} htmlFor="ret-rate">Rate per extra hour (R)</label><input id="ret-rate" type="number" min="0" style={inp} value={f.overageRate} onChange={e => set('overageRate', e.target.value)} /></div>
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <div><label style={lbl} htmlFor="ret-start">Starts</label><input id="ret-start" type="date" style={inp} value={f.startDate} onChange={e => set('startDate', e.target.value)} /></div>
            <div><label style={lbl} htmlFor="ret-end">Ends (leave empty for no end)</label><input id="ret-end" type="date" style={inp} value={f.endDate} onChange={e => set('endDate', e.target.value)} /></div>
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            <button style={btn} disabled={!canCreate || create.isPending} onClick={() => create.mutate()}>Create retainer</button>
            <button style={btn2} onClick={() => setCreating(false)}>Cancel</button>
          </div>
        </div>
      )}

      {list.isLoading && <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>}
      {list.error && <div role="alert" style={{ color: danger, fontSize: 13 }}>{(list.error as ApiError).response?.data?.message || 'Retainers could not be loaded.'}</div>}
      {list.data && list.data.length === 0 && !creating && <EmptyState icon={<Repeat size={20} />} title="No retainers yet" text="A retainer is a monthly agreement with a client. Add one to track its hours and invoice each month once." />}

      <div style={{ display: 'grid', gap: 8 }}>
        {(list.data ?? []).map(x => (
          <button key={x.id} onClick={() => { setOpenId(openId === x.id ? null : x.id); setError('') }} aria-expanded={openId === x.id}
            style={{ ...card, textAlign: 'left', cursor: 'pointer', borderColor: openId === x.id ? 'var(--hf-primary)' : 'var(--hf-border)' }}>
            <div style={{ display: 'flex', gap: '2px 8px', alignItems: 'baseline', flexWrap: 'wrap' }}>
              <strong style={{ fontSize: 14 }}>{x.title}</strong>
              <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{x.clientName}</span>
              <span style={{ marginLeft: 'auto', fontSize: 12 }}>{money(x.monthlyFee)} / month{x.state === 'ENDED' && <> <Chip tone="neutral">Ended</Chip></>}</span>
            </div>
            <div style={{ fontSize: 12, marginTop: 4 }}>{x.thisMonth.label}: {usage(x.thisMonth)}</div>
            {x.thisMonth.includedHours ? (
              <div aria-hidden style={{ height: 6, borderRadius: 3, background: 'var(--hf-surface-sunken)', marginTop: 6, overflow: 'hidden' }}>
                <div style={{ width: `${Math.min(100, (x.thisMonth.hoursUsed / x.thisMonth.includedHours) * 100)}%`, height: 6, borderRadius: 3, background: x.thisMonth.overageHours > 0 ? 'var(--hf-danger)' : 'var(--hf-primary)' }} />
              </div>
            ) : null}
          </button>
        ))}
      </div>

      {openId && detail.isLoading && <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>}
      {openId && r && (
        <div style={{ ...card, display: 'grid', gap: 12 }}>
          <div style={{ fontSize: 13 }}>
            <strong>{r.title}</strong> · {r.clientName} · {money(r.monthlyFee)} a month
            {r.includedHours != null && ` · ${hrs(r.includedHours)} included`}
            {r.overageRate != null && ` · ${money(r.overageRate)} per extra hour`}
          </div>

          <div>
            <div style={{ ...lbl, marginBottom: 6 }}>Months</div>
            <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 12 }}>
              <thead><tr style={{ textAlign: 'left', color: 'var(--hf-text-muted)' }}><th>Month</th><th>Hours</th><th style={{ textAlign: 'right' }}>To invoice</th><th /></tr></thead>
              <tbody>
                {[...r.months].reverse().map(m => (
                  <tr key={m.period} style={{ borderTop: '1px solid var(--hf-border)' }}>
                    <td style={{ padding: '6px 0' }}>{m.label}{!m.closed && ' (this month)'}</td>
                    <td>{usage(m)}</td>
                    <td style={{ textAlign: 'right' }}>{money(m.fee + m.overageAmount)}</td>
                    <td style={{ textAlign: 'right' }}>
                      {m.billed ? <span>Invoiced{m.invoiceNumber ? ` · ${m.invoiceNumber}` : ''}</span>
                        : m.canBill ? <button style={btn} disabled={bill.isPending} onClick={() => bill.mutate(m.period)}>Create draft invoice</button>
                        : <span style={{ color: 'var(--hf-text-faint)' }}>{m.closed ? '' : 'Open'}</span>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div>
            <div style={{ ...lbl, marginBottom: 6 }}>Jobs on this retainer</div>
            {r.jobs.length === 0 && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>None yet. Time logged on linked jobs counts against the included hours.</div>}
            {r.jobs.map(j => (
              <div key={j.id} style={{ display: 'flex', gap: 8, fontSize: 12, padding: '4px 0' }}>
                <span>{j.title}</span><span style={{ color: 'var(--hf-text-muted)' }}>{j.status}</span>
                <button style={{ ...btn2, marginLeft: 'auto', padding: '3px 8px' }} onClick={() => unlink.mutate(j.id)}>Remove</button>
              </div>
            ))}
            <div style={{ display: 'flex', gap: 8, marginTop: 6 }}>
              <select aria-label="Job to add" value={linkId} onChange={e => setLinkId(e.target.value)} style={inp}>
                <option value="">Add a job for {r.clientName}…</option>
                {linkable.map(j => <option key={j.id} value={j.id}>{j.title}</option>)}
              </select>
              <button style={btn} disabled={!linkId || link.isPending} onClick={() => link.mutate(linkId)}>Add</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
