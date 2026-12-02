// PUBLIC route, no sign-in. Opened from the link a studio shares: /creative/portal/:token
import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Proof { id: string; version: number; title: string | null; fileName: string | null; contentType: string | null; status: string; uploadedAt: string; canDecide: boolean }
interface View {
  company: string; reference: string; title: string; clientName: string | null; status: string; dueDate: string | null; progressPercent: number
  milestones: { title: string; dueDate: string | null; status: string }[]
  revisions: { included: number | null; used: number; remaining: number | null }
  proofs: Proof[]
  deliveries: { title: string; expiresAt: string; url: string; files: { name: string; size: number | null }[] }[]
  quote: { number: string; status: string; total: number; url: string | null } | null
  invoice: { number: string; status: string; total: number } | null
  actionsEnabled: boolean
  comments: { proofVersion: number; author: string; fromStudio: boolean; text: string; at: string }[]
  linkExpiresAt: string
}
type ApiError = { response?: { data?: { message?: string } } }

const card: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: 20, marginBottom: 14 }
const inp: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 14, boxSizing: 'border-box', width: '100%', background: 'var(--hf-surface)' }
const btn: React.CSSProperties = { background: 'var(--hf-primary)', color: '#fff', border: 'none', borderRadius: 8, padding: '8px 14px', fontSize: 13, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', borderRadius: 8, padding: '8px 12px', fontSize: 13, cursor: 'pointer' }
const h2: React.CSSProperties = { fontSize: 15, margin: '0 0 10px' }
const money = (n: number) => `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const date = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric' })
const words = (s: string) => s.replace(/_/g, ' ').toLowerCase().replace(/^./, c => c.toUpperCase())

export function CreativePortalPage() {
  const { token } = useParams<{ token: string }>()
  const qc = useQueryClient()
  const base = `/api/v1/creative/approve/portal/${token}`
  const [open, setOpen] = useState<{ proofId: string; mode: 'approve' | 'changes' } | null>(null)
  const [name, setName] = useState('')
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [note, setNote] = useState('')

  const { data, isLoading, error: loadError } = useQuery<View>({
    queryKey: ['public-portal', token], enabled: !!token, retry: false,
    queryFn: async () => (await apiClient.get(base)).data?.data,
  })
  const loadMessage = (loadError as ApiError | null)?.response?.data?.message

  const send = useMutation({
    mutationFn: () => open!.mode === 'approve'
      ? apiClient.post(`${base}/proofs/${open!.proofId}/approve`, { clientName: name })
      : apiClient.post(`${base}/proofs/${open!.proofId}/request-changes`, { reason }),
    onSuccess: r => { setNote(r.data?.message ?? 'Thank you.'); setError(''); setOpen(null); setName(''); setReason(''); qc.invalidateQueries({ queryKey: ['public-portal', token] }) },
    onError: e => setError((e as ApiError).response?.data?.message || 'That did not work. Please try again.'),
  })

  const view = async (p: Proof) => {
    setError('')
    try {
      const res = await apiClient.get(`${base}/proofs/${p.id}/file`, { responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      window.open(url, '_blank', 'noopener')
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch { setError('That file could not be opened. The link may have expired.') }
  }

  const canSend = open && ((open.mode === 'approve' && name.trim() !== '') || (open.mode === 'changes' && reason.trim() !== ''))

  return (
    <div style={{ minHeight: '100vh', background: 'var(--hf-bg, #f6f7f9)', display: 'flex', justifyContent: 'center', padding: '32px 16px' }}>
      <div style={{ width: '100%', maxWidth: 680 }}>
        {isLoading && <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>}
        {loadError && (
          <div role="alert" style={card}>
            <h1 style={{ fontSize: 18, margin: '0 0 8px' }}>This link cannot be used</h1>
            <div style={{ fontSize: 14, color: 'var(--hf-text-secondary)' }}>{loadMessage || 'The link was not found. Please check it, or ask for a new one.'}</div>
          </div>
        )}
        {data && (
          <>
            <div style={card}>
              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{data.company} · {data.reference}</div>
              <h1 style={{ fontSize: 22, margin: '4px 0 6px' }}>{data.title}</h1>
              <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)' }}>
                {words(data.status)}{data.dueDate ? ` · due ${date(data.dueDate)}` : ''}
              </div>
              <div style={{ height: 8, background: 'var(--hf-surface-muted)', borderRadius: 4, overflow: 'hidden', margin: '12px 0 4px' }} aria-hidden>
                <div style={{ width: `${data.progressPercent}%`, height: '100%', background: 'var(--hf-accent)' }} />
              </div>
              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{data.progressPercent}% of the work is done</div>
              {data.milestones.length > 0 && (
                <ul style={{ margin: '12px 0 0', paddingLeft: 18, fontSize: 13 }}>
                  {data.milestones.map((m, i) => <li key={i}>{m.title}{m.dueDate ? ` · ${date(m.dueDate)}` : ''} · {words(m.status)}</li>)}
                </ul>
              )}
            </div>

            {(error || note) && <div role={error ? 'alert' : 'status'} style={{ ...card, color: error ? 'var(--hf-danger, #b42318)' : undefined, fontSize: 14 }}>{error || note}</div>}

            <div style={card}>
              <h2 style={h2}>Revisions</h2>
              <div style={{ fontSize: 13 }}>
                {data.revisions.included == null
                  ? `${data.revisions.used} used`
                  : `${data.revisions.included} included · ${data.revisions.used} used · ${data.revisions.remaining ?? 0} left`}
              </div>
            </div>

            <div style={card}>
              <h2 style={h2}>Proofs</h2>
              {data.proofs.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Nothing to review yet.</div>}
              {data.proofs.map(p => (
                <div key={p.id} style={{ borderTop: '1px solid var(--hf-border)', padding: '10px 0' }}>
                  <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
                    <div style={{ flex: 1, minWidth: 160 }}>
                      <div style={{ fontSize: 14 }}>Version {p.version}{p.title ? ` · ${p.title}` : ''}</div>
                      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{words(p.status)} · {date(p.uploadedAt)}</div>
                    </div>
                    {p.fileName && <button style={btn2} onClick={() => view(p)}>View</button>}
                    {data.actionsEnabled && p.canDecide && <button style={btn} onClick={() => { setOpen({ proofId: p.id, mode: 'approve' }); setError(''); setNote('') }}>Approve</button>}
                    {data.actionsEnabled && p.canDecide && <button style={btn2} onClick={() => { setOpen({ proofId: p.id, mode: 'changes' }); setError(''); setNote('') }}>Ask for changes</button>}
                  </div>
                  {open?.proofId === p.id && (
                    <div style={{ display: 'grid', gap: 8, marginTop: 10 }}>
                      {open.mode === 'approve'
                        ? <input aria-label="Your name" placeholder="Type your full name to approve" value={name} onChange={e => setName(e.target.value)} style={inp} />
                        : <textarea aria-label="What should change" placeholder="What would you like changed?" rows={3} value={reason} onChange={e => setReason(e.target.value)} style={inp} />}
                      <div style={{ display: 'flex', gap: 8 }}>
                        <button style={btn} disabled={!canSend || send.isPending} onClick={() => send.mutate()}>{open.mode === 'approve' ? 'Confirm approval' : 'Send'}</button>
                        <button style={btn2} onClick={() => setOpen(null)}>Cancel</button>
                      </div>
                    </div>
                  )}
                </div>
              ))}
            </div>

            {data.comments.length > 0 && (
              <div style={card}>
                <h2 style={h2}>Comments</h2>
                {data.comments.map((c, i) => (
                  <div key={i} style={{ borderTop: i ? '1px solid var(--hf-border)' : 'none', padding: '8px 0', fontSize: 13 }}>
                    <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{c.author} · version {c.proofVersion} · {date(c.at)}</div>
                    <div style={{ whiteSpace: 'pre-wrap' }}>{c.text}</div>
                  </div>
                ))}
              </div>
            )}

            {data.deliveries.length > 0 && (
              <div style={card}>
                <h2 style={h2}>Your files</h2>
                {data.deliveries.map((d, i) => (
                  <div key={i} style={{ borderTop: i ? '1px solid var(--hf-border)' : 'none', padding: '8px 0' }}>
                    <div style={{ fontSize: 14 }}>{d.title} <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>· {d.files.length} {d.files.length === 1 ? 'file' : 'files'} · available until {date(d.expiresAt)}</span></div>
                    <a href={d.url} style={{ fontSize: 13 }}>Open downloads</a>
                  </div>
                ))}
              </div>
            )}

            {(data.quote || data.invoice) && (
              <div style={card}>
                <h2 style={h2}>Quote and invoice</h2>
                {data.quote && (
                  <div style={{ fontSize: 13, marginBottom: 6 }}>
                    Quote {data.quote.number} · {words(data.quote.status)} · {money(data.quote.total)} incl. VAT
                    {data.quote.url && <> · <a href={data.quote.url}>Open quote</a></>}
                  </div>
                )}
                {data.invoice && <div style={{ fontSize: 13 }}>Invoice {data.invoice.number} · {words(data.invoice.status)} · {money(data.invoice.total)}</div>}
              </div>
            )}

            <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', textAlign: 'center' }}>This page works until {date(data.linkExpiresAt)}. Please keep the link private.</div>
          </>
        )}
      </div>
    </div>
  )
}
