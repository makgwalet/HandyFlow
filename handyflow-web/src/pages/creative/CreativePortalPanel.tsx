import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Portal { id: string; state: 'ACTIVE' | 'EXPIRED' | 'REVOKED'; url: string; expiresAt: string; allowActions: boolean; showComments: boolean; viewCount: number; lastViewedAt: string | null }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none', width: 90 }
const btn: React.CSSProperties = { display: 'inline-flex', background: 'var(--hf-primary)', color: '#fff', border: 'none', borderRadius: 8, padding: '7px 14px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { display: 'inline-flex', background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 500, cursor: 'pointer' }
const fmt = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })

/** The client's page for this job: one link, no login. Read-only unless approving from the page is switched on. */
export function CreativePortalPanel({ jobId }: { jobId: string }) {
  const qc = useQueryClient()
  const [days, setDays] = useState('30')
  const [actions, setActions] = useState(false)
  const [comments, setComments] = useState(false)
  const [error, setError] = useState('')
  const [copied, setCopied] = useState(false)
  const base = `/api/v1/creative/jobs/${jobId}/portal`

  const { data: portal, isLoading } = useQuery<Portal | null>({
    queryKey: ['creative-portal', jobId],
    queryFn: async () => (await apiClient.get(base)).data?.data ?? null,
    retry: false,
  })
  const done = (r: { data?: { data?: Portal } }) => { setError(''); qc.setQueryData(['creative-portal', jobId], r.data?.data ?? null) }
  const fail = (e: unknown) => setError((e as ApiError).response?.data?.message || 'That did not work. Try again.')
  const d = Number(days)
  const daysOk = Number.isInteger(d) && d >= 1 && d <= 365

  const create = useMutation({ mutationFn: () => apiClient.post(base, { days: d, allowActions: actions, showComments: comments }), onSuccess: done, onError: fail })
  const update = useMutation({ mutationFn: (body: object) => apiClient.put(base, body), onSuccess: done, onError: fail })
  const revoke = useMutation({ mutationFn: () => apiClient.delete(base), onSuccess: () => { setError(''); qc.setQueryData(['creative-portal', jobId], null) }, onError: fail })

  const copy = async () => {
    if (!portal) return
    try { await navigator.clipboard.writeText(portal.url); setCopied(true); setTimeout(() => setCopied(false), 2000) } catch { setError('Copy the link by hand: it could not be copied.') }
  }

  if (isLoading) return <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>
  const live = portal && portal.state === 'ACTIVE'

  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
        One link for your client to follow this job: progress, proofs, files and the quote total. No sign-in. Anyone with the link can open it, so send it only to the client.
        Internal notes, costs, margins, time and staff names are never shown.
      </div>
      {error && <div role="alert" style={{ color: 'var(--hf-danger, #b42318)', fontSize: 13 }}>{error}</div>}

      {portal && (
        <div style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: 12, display: 'grid', gap: 8 }}>
          <div style={{ fontSize: 12 }}>
            {live ? `Works until ${fmt(portal.expiresAt)}` : `Expired on ${fmt(portal.expiresAt)}`} · opened {portal.viewCount} {portal.viewCount === 1 ? 'time' : 'times'}
            {portal.lastViewedAt ? `, last on ${fmt(portal.lastViewedAt)}` : ''}
          </div>
          <input aria-label="Client link" readOnly value={portal.url} onFocus={e => e.currentTarget.select()} style={{ ...inp, width: '100%' }} />
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
            <button style={btn} onClick={copy}>{copied ? 'Copied' : 'Copy link'}</button>
            <label style={{ fontSize: 12 }}><input type="checkbox" checked={portal.allowActions} onChange={e => update.mutate({ allowActions: e.target.checked })} /> Client can approve or ask for changes on the page</label>
            <label style={{ fontSize: 12 }}><input type="checkbox" checked={portal.showComments} onChange={e => update.mutate({ showComments: e.target.checked })} /> Show comment history</label>
          </div>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
            <label style={{ fontSize: 12 }}>Make it last <input aria-label="Days" type="number" min="1" max="365" value={days} onChange={e => setDays(e.target.value)} style={inp} /> days from today</label>
            <button style={btn2} disabled={!daysOk || update.isPending} onClick={() => update.mutate({ days: d })}>Change expiry</button>
            <button style={btn2} disabled={!daysOk || create.isPending} onClick={() => { if (window.confirm('Make a new link? The current link stops working at once.')) create.mutate() }}>New link</button>
            <button style={btn2} disabled={revoke.isPending} onClick={() => { if (window.confirm('Withdraw this link? The client will no longer be able to open it.')) revoke.mutate() }}>Withdraw link</button>
          </div>
        </div>
      )}

      {!portal && (
        <div style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: 12, display: 'grid', gap: 8 }}>
          <label style={{ fontSize: 12 }}>Link lasts <input aria-label="Days" type="number" min="1" max="365" value={days} onChange={e => setDays(e.target.value)} style={inp} /> days</label>
          <label style={{ fontSize: 12 }}><input type="checkbox" checked={actions} onChange={e => setActions(e.target.checked)} /> Client can approve or ask for changes on the page</label>
          <label style={{ fontSize: 12 }}><input type="checkbox" checked={comments} onChange={e => setComments(e.target.checked)} /> Show comment history</label>
          <div><button style={btn} disabled={!daysOk || create.isPending} onClick={() => create.mutate()}>Create client link</button></div>
        </div>
      )}
      <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>
        Approving from the page works for a proof waiting on one person. A proof that needs several people to approve is still approved from the links we email each of them.
      </div>
    </div>
  )
}
