import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Item { id: string; fileName: string; fileSize: number }
interface Pkg {
  id: string; title: string; state: 'ACTIVE' | 'EXPIRED' | 'REVOKED'; expiresAt: string; sentAt: string | null
  recipientName: string | null; recipientEmail: string | null; downloadCount: number; lastDownloadedAt: string | null; link: string; items: Item[]
}
interface Deliverable { id: string; fileName: string; fileSize: number | null }
interface AssetLite { id: string; name: string; currentVersion: number; fileName: string | null }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { ...btn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', fontWeight: 500 }
const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 12px', background: 'var(--hf-surface)' }
const fmtDate = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })
const STATE_LABEL = { ACTIVE: 'Active', EXPIRED: 'Expired', REVOKED: 'Withdrawn' } as const

/** Shares final files with a client through a link that expires and can be withdrawn. */
export function CreativeDeliveryPanel({ jobId }: { jobId: string }) {
  const qc = useQueryClient()
  const [error, setError] = useState('')
  const [copied, setCopied] = useState<string | null>(null)
  const [f, setF] = useState({ title: '', message: '', days: '14', name: '', email: '', send: false })
  const [pickedDeliverables, setPickedDeliverables] = useState<string[]>([])
  const [pickedAssets, setPickedAssets] = useState<string[]>([])
  const base = `/api/v1/creative/jobs/${jobId}/delivery-packages`
  const key = ['creative-delivery', jobId]

  const { data: packages = [] } = useQuery<Pkg[]>({ queryKey: key, queryFn: async () => (await apiClient.get(base)).data?.data ?? [] })
  const { data: deliverables = [] } = useQuery<Deliverable[]>({ queryKey: ['creative-deliverables', jobId], queryFn: async () => (await apiClient.get(`/api/v1/creative/jobs/${jobId}/deliverables`)).data?.data ?? [] })
  const { data: assets = [] } = useQuery<AssetLite[]>({ queryKey: ['creative-assets', '', '', ''], queryFn: async () => (await apiClient.get('/api/v1/creative/assets')).data?.data ?? [] })

  const fail = (e: ApiError) => setError(e.response?.data?.message || 'That did not work')
  const refresh = () => { setError(''); qc.invalidateQueries({ queryKey: key }) }
  const toggle = (list: string[], set: (v: string[]) => void, id: string) => set(list.includes(id) ? list.filter(x => x !== id) : [...list, id])

  const create = useMutation({
    mutationFn: () => apiClient.post(base, {
      title: f.title, message: f.message || null, expiresInDays: Number(f.days) || null,
      deliverableIds: pickedDeliverables,
      assets: pickedAssets.map(id => ({ assetId: id, versionNumber: assets.find(a => a.id === id)!.currentVersion })),
      recipientName: f.name || null, recipientEmail: f.email || null, sendEmail: f.send,
    }),
    onSuccess: () => { refresh(); setF({ title: '', message: '', days: '14', name: '', email: '', send: false }); setPickedDeliverables([]); setPickedAssets([]) }, onError: fail,
  })
  const revoke = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/revoke`), onSuccess: refresh, onError: fail })
  const extend = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/extend`, { expiresInDays: 14 }), onSuccess: refresh, onError: fail })

  const copy = async (p: Pkg) => {
    try { await navigator.clipboard.writeText(p.link); setCopied(p.id); setTimeout(() => setCopied(null), 2000) } catch { setError('Copy the link by hand: ' + p.link) }
  }
  const nothingPicked = pickedDeliverables.length + pickedAssets.length === 0
  const needsEmail = f.send && !f.email.trim()

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      {error && <div role="alert" style={{ color: 'var(--hf-danger, #b42318)', fontSize: 13 }}>{error}</div>}

      <section style={card}>
        <h4 style={{ margin: '0 0 8px', fontSize: 13 }}>Share files with the client</h4>
        <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 6 }}>Pick files. A library asset is shared at its current version, which can never change.</div>
        {deliverables.length === 0 && assets.length === 0 && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>This job has no deliverables yet and the library is empty.</div>}
        {deliverables.map(d => (
          <label key={d.id} style={{ display: 'flex', gap: 8, fontSize: 13, padding: '2px 0' }}>
            <input type="checkbox" checked={pickedDeliverables.includes(d.id)} onChange={() => toggle(pickedDeliverables, setPickedDeliverables, d.id)} /> {d.fileName} <span style={{ color: 'var(--hf-text-muted)' }}>(deliverable)</span>
          </label>
        ))}
        {assets.map(a => (
          <label key={a.id} style={{ display: 'flex', gap: 8, fontSize: 13, padding: '2px 0' }}>
            <input type="checkbox" checked={pickedAssets.includes(a.id)} onChange={() => toggle(pickedAssets, setPickedAssets, a.id)} /> {a.name} <span style={{ color: 'var(--hf-text-muted)' }}>(library, version {a.currentVersion})</span>
          </label>
        ))}
        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginTop: 8 }}>
          <input aria-label="Package title" placeholder="Title, for example Final logo files" value={f.title} onChange={e => setF({ ...f, title: e.target.value })} style={{ ...inp, flex: 1, minWidth: 200 }} />
          <input aria-label="Days the link works" type="number" min="1" max="90" value={f.days} onChange={e => setF({ ...f, days: e.target.value })} style={{ ...inp, width: 80 }} title="Days the link works (1 to 90)" />
          <input aria-label="Message" placeholder="Message to the client" value={f.message} onChange={e => setF({ ...f, message: e.target.value })} style={{ ...inp, flex: 1, minWidth: 200 }} />
        </div>
        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginTop: 6, alignItems: 'center' }}>
          <input aria-label="Client name" placeholder="Client name" value={f.name} onChange={e => setF({ ...f, name: e.target.value })} style={{ ...inp, width: 160 }} />
          <input aria-label="Client email" type="email" placeholder="Client email" value={f.email} onChange={e => setF({ ...f, email: e.target.value })} style={{ ...inp, width: 220 }} />
          <label style={{ display: 'flex', gap: 6, fontSize: 13 }}><input type="checkbox" checked={f.send} onChange={e => setF({ ...f, send: e.target.checked })} /> Email the link now</label>
          <button disabled={!f.title.trim() || nothingPicked || needsEmail || create.isPending} onClick={() => create.mutate()} style={btn}>Create link</button>
        </div>
      </section>

      <section>
        <h4 style={{ margin: '0 0 6px', fontSize: 13 }}>Links</h4>
        {packages.length === 0 ? <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>No links yet.</div> : packages.map(p => (
          <div key={p.id} style={{ ...card, marginBottom: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, flexWrap: 'wrap' }}>
              <div style={{ flex: 1, minWidth: 180 }}>
                <div style={{ fontSize: 14, fontWeight: 600 }}>{p.title}</div>
                <div style={{ fontSize: 11, color: p.state === 'ACTIVE' ? 'var(--hf-text-muted)' : 'var(--hf-danger, #b42318)' }}>
                  {STATE_LABEL[p.state]} · {p.state === 'REVOKED' ? 'link stopped' : `${p.state === 'EXPIRED' ? 'expired' : 'works until'} ${fmtDate(p.expiresAt)}`} · {p.items.length} file{p.items.length === 1 ? '' : 's'}
                  {p.recipientEmail ? ` · ${p.recipientName ? p.recipientName + ' ' : ''}${p.recipientEmail}${p.sentAt ? ' (emailed)' : ''}` : ''}
                  {' · '}{p.downloadCount} download{p.downloadCount === 1 ? '' : 's'}{p.lastDownloadedAt ? `, last ${fmtDate(p.lastDownloadedAt)}` : ''}
                </div>
              </div>
              {p.state !== 'REVOKED' && <button onClick={() => copy(p)} style={btn2}>{copied === p.id ? 'Copied' : 'Copy link'}</button>}
              {p.state !== 'REVOKED' && <button disabled={extend.isPending} onClick={() => extend.mutate(p.id)} style={btn2}>{p.state === 'EXPIRED' ? 'Reopen for 14 days' : 'Extend 14 days'}</button>}
              {p.state !== 'REVOKED' && <button disabled={revoke.isPending} onClick={() => { if (window.confirm(`Stop the link "${p.title}"? The client will no longer be able to download.`)) revoke.mutate(p.id) }} style={btn2}>Withdraw</button>}
            </div>
            <div style={{ fontSize: 12, color: 'var(--hf-text-secondary)', marginTop: 4 }}>{p.items.map(i => i.fileName).join(', ')}</div>
          </div>
        ))}
      </section>
    </div>
  )
}
