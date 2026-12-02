import { useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { FolderOpen } from 'lucide-react'
import Chip from '../../components/ui/Chip'
import { EmptyState } from '../../components/ui/EmptyState'
import { useUsers } from '../contracting/useContractUsers'

interface Version { versionNumber: number; fileName: string; contentType: string; fileSize: number; checksum: string; note: string | null; uploadedBy: string | null; createdAt: string }
interface Asset { id: string; name: string; description: string | null; kind: 'IMAGE' | 'VIDEO' | 'DOCUMENT'; tags: string[]; currentVersion: number; fileName: string | null; fileSize: number; updatedAt: string; versions: Version[] }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { ...btn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', fontWeight: 500 }
const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 12px', background: 'var(--hf-surface)' }
const fmtDate = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })
const fmtSize = (n: number) => n >= 1048576 ? `${(n / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(n / 1024))} KB`
const ACCEPT = '.png,.jpg,.jpeg,.gif,.webp,.pdf,.mp4,.m4v,.mov,.webm'

function readBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const r = new FileReader()
    r.onload = () => resolve(String(r.result).split(',')[1] ?? '')
    r.onerror = () => reject(new Error('read failed'))
    r.readAsDataURL(file)
  })
}

/** The asset library: assets with numbered versions that are never changed. */
export function CreativeAssetsPanel() {
  const qc = useQueryClient()
  const { nameOf } = useUsers()
  const [error, setError] = useState('')
  const [q, setQ] = useState('')
  const [tag, setTag] = useState('')
  const [kind, setKind] = useState('')
  const [openId, setOpenId] = useState<string | null>(null)
  const [form, setForm] = useState({ name: '', description: '', tags: '' })
  const [file, setFile] = useState<File | null>(null)
  const [note, setNote] = useState('')
  const fileRef = useRef<HTMLInputElement>(null)
  const versionRef = useRef<HTMLInputElement>(null)

  const { data: assets = [] } = useQuery<Asset[]>({
    queryKey: ['creative-assets', q, tag, kind],
    queryFn: async () => (await apiClient.get('/api/v1/creative/assets', { params: { q: q || undefined, tag: tag || undefined, kind: kind || undefined } })).data ?? [],
  })
  const { data: open } = useQuery<Asset>({
    queryKey: ['creative-asset', openId], enabled: !!openId,
    queryFn: async () => (await apiClient.get(`/api/v1/creative/assets/${openId}`)).data,
  })
  const fail = (e: ApiError) => setError(e.response?.data?.message || 'That did not work')
  const refresh = () => { setError(''); qc.invalidateQueries({ queryKey: ['creative-assets'] }); qc.invalidateQueries({ queryKey: ['creative-asset'] }) }

  const create = useMutation({
    mutationFn: async () => apiClient.post('/api/v1/creative/assets', {
      name: form.name, description: form.description || null, tags: form.tags.split(',').map(t => t.trim()).filter(Boolean),
      fileName: file!.name, fileBase64: await readBase64(file!), note: null,
    }),
    onSuccess: () => { refresh(); setForm({ name: '', description: '', tags: '' }); setFile(null); if (fileRef.current) fileRef.current.value = '' }, onError: fail,
  })
  const addVersion = useMutation({
    mutationFn: async (f: File) => apiClient.post(`/api/v1/creative/assets/${openId}/versions`, { fileName: f.name, fileBase64: await readBase64(f), note: note || null }),
    onSuccess: () => { refresh(); setNote(''); if (versionRef.current) versionRef.current.value = '' }, onError: fail,
  })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/creative/assets/${id}`), onSuccess: () => { setOpenId(null); refresh() }, onError: fail })

  const download = async (a: Asset, v: Version) => {
    try {
      const res = await apiClient.get(`/api/v1/creative/assets/${a.id}/versions/${v.versionNumber}/file`, { responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      const el = document.createElement('a')
      el.href = url; el.download = v.fileName
      document.body.appendChild(el); el.click(); el.remove()
      URL.revokeObjectURL(url)
    } catch { setError('The file could not be downloaded') }
  }

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      {error && <div role="alert" style={{ color: 'var(--hf-danger, #b42318)', fontSize: 13 }}>{error}</div>}

      <div style={{ ...card, display: 'flex', gap: 6, flexWrap: 'wrap', alignItems: 'center' }}>
        <input aria-label="Asset name" placeholder="Asset name" value={form.name} onChange={e => setForm({ ...form, name: e.target.value })} style={{ ...inp, flex: 1, minWidth: 160 }} />
        <input aria-label="Tags" placeholder="Tags, comma separated" value={form.tags} onChange={e => setForm({ ...form, tags: e.target.value })} style={{ ...inp, width: 190 }} />
        <input aria-label="Description" placeholder="Description" value={form.description} onChange={e => setForm({ ...form, description: e.target.value })} style={{ ...inp, flex: 1, minWidth: 140 }} />
        <input ref={fileRef} aria-label="File" type="file" accept={ACCEPT} onChange={e => setFile(e.target.files?.[0] ?? null)} style={{ fontSize: 12 }} />
        <button disabled={!form.name.trim() || !file || create.isPending} onClick={() => create.mutate()} style={btn}>{create.isPending ? 'Uploading…' : 'Add to library'}</button>
      </div>

      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
        <input aria-label="Search assets" placeholder="Search name, details or tags" value={q} onChange={e => setQ(e.target.value)} style={{ ...inp, flex: 1, minWidth: 180 }} />
        <input aria-label="Filter by tag" placeholder="Tag" value={tag} onChange={e => setTag(e.target.value)} style={{ ...inp, width: 120 }} />
        <select aria-label="Filter by kind" value={kind} onChange={e => setKind(e.target.value)} style={inp}>
          <option value="">All kinds</option><option value="IMAGE">Images</option><option value="VIDEO">Videos</option><option value="DOCUMENT">Documents</option>
        </select>
      </div>

      {assets.length === 0 ? <EmptyState icon={<FolderOpen size={20} />} title="No assets found" text={q || tag || kind ? 'Nothing matches that search. Clear it to see the whole library.' : 'Add final artwork, logos and brand files here so the whole studio can find them.'} /> : assets.map(a => (
        <div key={a.id} style={card}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ fontSize: 14, fontWeight: 600, display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>{a.name}<Chip tone={a.kind === 'IMAGE' ? 'info' : a.kind === 'VIDEO' ? 'accent' : 'neutral'}>{a.kind.charAt(0) + a.kind.slice(1).toLowerCase()}</Chip></div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>
                version {a.currentVersion}{a.fileName ? ` · ${a.fileName} (${fmtSize(a.fileSize)})` : ''} · updated {fmtDate(a.updatedAt)}{a.tags.length ? ` · ${a.tags.join(', ')}` : ''}
              </div>
            </div>
            <button onClick={() => setOpenId(openId === a.id ? null : a.id)} style={btn2}>{openId === a.id ? 'Close' : 'Versions'}</button>
          </div>
          {openId === a.id && open && open.id === a.id && (
            <div style={{ marginTop: 10 }}>
              {a.description && <div style={{ fontSize: 12, color: 'var(--hf-text-secondary)', marginBottom: 6 }}>{a.description}</div>}
              {open.versions.map(v => (
                <div key={v.versionNumber} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 0', borderTop: '1px solid var(--hf-border)' }}>
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontSize: 13 }}>Version {v.versionNumber}{v.versionNumber === open.currentVersion ? ' (current)' : ''} · {v.fileName} · {fmtSize(v.fileSize)}</div>
                    <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{fmtDate(v.createdAt)}{v.uploadedBy ? ` · ${nameOf(v.uploadedBy)}` : ''}{v.note ? ` · ${v.note}` : ''}</div>
                  </div>
                  <button onClick={() => download(open, v)} style={btn2}>Download</button>
                </div>
              ))}
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginTop: 8, alignItems: 'center' }}>
                <input aria-label="Version note" placeholder="What changed" value={note} onChange={e => setNote(e.target.value)} style={{ ...inp, flex: 1, minWidth: 160 }} />
                <input ref={versionRef} aria-label="New version file" type="file" accept={ACCEPT} disabled={addVersion.isPending}
                  onChange={e => { const f = e.target.files?.[0]; if (f) addVersion.mutate(f) }} style={{ fontSize: 12 }} />
                <button onClick={() => { if (window.confirm(`Remove "${a.name}" from the library? Its files are kept.`)) remove.mutate(a.id) }} style={btn2}>Remove</button>
              </div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', marginTop: 4 }}>Choosing a file adds it as a new version. Earlier versions are never changed.</div>
            </div>
          )}
        </div>
      ))}
    </div>
  )
}
