import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { Inbox } from 'lucide-react'
import Chip from '../../components/ui/Chip'
import { EmptyState } from '../../components/ui/EmptyState'
import CustomerPicker from '../debtcollection/CustomerPicker'
import type { Customer } from '../debtcollection/collections.logic'

interface Enquiry {
  id: string; customerId: string | null; contactName: string; contactEmail: string | null; contactPhone: string | null
  subject: string; jobType: string; message: string | null; source: string | null; status: 'NEW' | 'CONVERTED' | 'LOST'
  lostReason: string | null; jobId: string | null; createdAt: string
}
const JOB_TYPES = ['LOGO', 'SOCIAL_MEDIA', 'VIDEO', 'PHOTOGRAPHY', 'PRINT', 'WEB_DESIGN', 'ANIMATION', 'COPYWRITING', 'BRANDING', 'ILLUSTRATION', 'PACKAGING', 'PRESENTATION', 'OTHER']
const STATUS_LABEL = { NEW: 'New', CONVERTED: 'Became a job', LOST: 'Lost' } as const

const inp: React.CSSProperties = { width: '100%', padding: '9px 12px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 14, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 6 }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '8px 14px', fontSize: 13, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { ...btn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', fontWeight: 500 }

type ApiError = { response?: { data?: { message?: string } } }

/** Enquiries: prospective work before it is a job. New ones can be turned into a job or marked lost. */
export function CreativeEnquiriesPanel({ onJobCreated }: { onJobCreated: () => void }) {
  const qc = useQueryClient()
  const [filter, setFilter] = useState<'' | 'NEW' | 'CONVERTED' | 'LOST'>('NEW')
  const [adding, setAdding] = useState(false)
  const [error, setError] = useState('')
  const [lostFor, setLostFor] = useState<string | null>(null)
  const [reason, setReason] = useState('')

  const { data: rows = [], isLoading } = useQuery<Enquiry[]>({
    queryKey: ['creative-enquiries', filter],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/creative/enquiries?size=100${filter ? `&status=${filter}` : ''}`)
      return r.data?.content ?? []
    },
  })
  const refresh = () => qc.invalidateQueries({ queryKey: ['creative-enquiries'] })
  const act = useMutation({
    mutationFn: ({ id, action, body }: { id: string; action: string; body?: Record<string, unknown> }) => apiClient.post(`/api/v1/creative/enquiries/${id}/${action}`, body ?? {}),
    onSuccess: (_r, v) => { setError(''); setLostFor(null); setReason(''); refresh(); if (v.action === 'convert') onJobCreated() },
    onError: (e: ApiError) => setError(e.response?.data?.message || 'That did not work'),
  })

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14, flexWrap: 'wrap', gap: 8 }}>
        <div style={{ display: 'flex', gap: 6 }}>
          {(['NEW', 'CONVERTED', 'LOST', ''] as const).map(s => (
            <button key={s || 'ALL'} onClick={() => setFilter(s)} style={{ ...btn2, padding: '6px 12px', background: filter === s ? 'var(--hf-primary)' : 'var(--hf-surface)', color: filter === s ? 'var(--hf-text-on-solid)' : 'var(--hf-text-secondary)' }}>
              {s ? STATUS_LABEL[s] : 'All'}
            </button>
          ))}
        </div>
        <button onClick={() => setAdding(true)} style={btn}>New enquiry</button>
      </div>
      {error && <div role="alert" style={{ marginBottom: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}
      {isLoading ? <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div> : rows.length === 0 ? (
        <EmptyState icon={<Inbox size={20} />} title="No enquiries here" text={filter ? 'Try another filter to see the others.' : 'Requests from clients and your website will appear here until they become jobs.'} />
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {rows.map(e => (
            <div key={e.id} style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: '12px 16px', background: 'var(--hf-surface)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
                <div>
                  <div style={{ fontWeight: 700, color: 'var(--hf-text)' }}>{e.subject}</div>
                  <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
                    {e.contactName}{e.contactEmail ? ` · ${e.contactEmail}` : ''}{e.contactPhone ? ` · ${e.contactPhone}` : ''} · {e.jobType.replace('_', ' ')}{e.source ? ` · ${e.source}` : ''}
                  </div>
                </div>
                <div style={{ alignSelf: 'flex-start' }}><Chip tone={e.status === 'NEW' ? 'info' : e.status === 'CONVERTED' ? 'ok' : 'neutral'}>{STATUS_LABEL[e.status]}</Chip></div>
              </div>
              {e.message && <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', marginTop: 8, whiteSpace: 'pre-wrap' }}>{e.message}</div>}
              {e.lostReason && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 6 }}>Lost: {e.lostReason}</div>}
              <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
                {e.status === 'NEW' && <button disabled={act.isPending} onClick={() => act.mutate({ id: e.id, action: 'convert' })} style={btn}>Create job</button>}
                {e.status === 'NEW' && <button onClick={() => { setLostFor(e.id); setReason('') }} style={btn2}>Mark lost</button>}
                {e.status === 'LOST' && <button disabled={act.isPending} onClick={() => act.mutate({ id: e.id, action: 'reopen' })} style={btn2}>Reopen</button>}
              </div>
              {lostFor === e.id && (
                <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
                  <input aria-label="Why was it lost" value={reason} onChange={ev => setReason(ev.target.value)} placeholder="Why was it lost?" style={inp} />
                  <button disabled={!reason.trim() || act.isPending} onClick={() => act.mutate({ id: e.id, action: 'lost', body: { reason } })} style={btn}>Save</button>
                  <button onClick={() => setLostFor(null)} style={btn2}>Cancel</button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
      {adding && <NewEnquiry onClose={() => setAdding(false)} onSaved={() => { setAdding(false); refresh() }} />}
    </div>
  )
}

function NewEnquiry({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [customer, setCustomer] = useState<Customer | null>(null)
  const [f, setF] = useState({ contactName: '', contactEmail: '', contactPhone: '', subject: '', jobType: 'OTHER', message: '', source: '' })
  const [error, setError] = useState('')
  const set = (k: keyof typeof f, v: string) => setF(p => ({ ...p, [k]: v }))
  const pick = (c: Customer | null) => {
    setCustomer(c)
    if (c) setF(p => ({ ...p, contactName: c.name ?? p.contactName, contactEmail: c.email ?? p.contactEmail, contactPhone: c.phone ?? p.contactPhone }))
  }
  const save = useMutation({
    mutationFn: () => apiClient.post('/api/v1/creative/enquiries', {
      customerId: customer?.id ?? null, contactName: f.contactName, contactEmail: f.contactEmail || null, contactPhone: f.contactPhone || null,
      subject: f.subject, jobType: f.jobType, message: f.message || null, source: f.source || null,
    }),
    onSuccess: onSaved,
    onError: (e: ApiError) => setError(e.response?.data?.message || 'The enquiry could not be saved'),
  })
  return (
    <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1100 }}>
      <div role="dialog" aria-label="New enquiry" style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 520, maxHeight: '90vh', overflowY: 'auto' }}>
        <h3 style={{ margin: '0 0 16px', fontSize: 16, fontWeight: 800 }}>New enquiry</h3>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          <CustomerPicker value={customer} onChange={pick} label="Existing customer" optional />
          <div><label style={lbl} htmlFor="enq-subject">What do they want? *</label><input id="enq-subject" value={f.subject} onChange={e => set('subject', e.target.value)} style={inp} /></div>
          <div><label style={lbl} htmlFor="enq-name">Contact name *</label><input id="enq-name" value={f.contactName} onChange={e => set('contactName', e.target.value)} style={inp} /></div>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            <div><label style={lbl} htmlFor="enq-email">Email</label><input id="enq-email" type="email" value={f.contactEmail} onChange={e => set('contactEmail', e.target.value)} style={inp} /></div>
            <div><label style={lbl} htmlFor="enq-phone">Phone</label><input id="enq-phone" value={f.contactPhone} onChange={e => set('contactPhone', e.target.value)} style={inp} /></div>
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            <div><label style={lbl} htmlFor="enq-type">Type of work</label>
              <select id="enq-type" value={f.jobType} onChange={e => set('jobType', e.target.value)} style={inp}>{JOB_TYPES.map(t => <option key={t} value={t}>{t.replace('_', ' ')}</option>)}</select></div>
            <div><label style={lbl} htmlFor="enq-source">Where from</label><input id="enq-source" value={f.source} onChange={e => set('source', e.target.value)} placeholder="Website, referral…" style={inp} /></div>
          </div>
          <div><label style={lbl} htmlFor="enq-msg">Message</label><textarea id="enq-msg" rows={4} value={f.message} onChange={e => set('message', e.target.value)} style={{ ...inp, resize: 'vertical' }} /></div>
        </div>
        {error && <div role="alert" style={{ marginTop: 10, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}
        <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end', marginTop: 18 }}>
          <button onClick={onClose} style={btn2}>Cancel</button>
          <button disabled={!f.subject.trim() || !f.contactName.trim() || save.isPending} onClick={() => save.mutate()} style={{ ...btn, opacity: f.subject.trim() && f.contactName.trim() ? 1 : 0.5 }}>{save.isPending ? 'Saving…' : 'Save enquiry'}</button>
        </div>
      </div>
    </div>
  )
}
