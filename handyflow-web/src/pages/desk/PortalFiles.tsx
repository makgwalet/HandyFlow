// Files card on the customer's tracking page: what staff shared, and what the customer attached.
import { useRef, useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { card, primaryBtn } from './DeskPortalShell'
import { downloadFile } from './downloadFile'
import { ATTACH_ACCEPT, MAX_CUSTOMER_MB, formatSize, validateFile, type PortalFile } from './desk.logic'

export function PortalFiles({ token, canAdd }: { token: string; canAdd: boolean }) {
  const qc = useQueryClient()
  const pick = useRef<HTMLInputElement>(null)
  const [error, setError] = useState('')
  const base = `/api/v1/desk/portal/tickets/${encodeURIComponent(token)}/attachments`
  const key = ['desk-portal-files', token]

  const { data: files = [] } = useQuery<PortalFile[]>({
    queryKey: key, retry: false,
    queryFn: async () => { const r = await apiClient.get(base); return r.data?.data ?? r.data },
  })
  const upload = useMutation({
    mutationFn: async (file: File) => { const fd = new FormData(); fd.append('file', file); return apiClient.post(base, fd) },
    onSuccess: () => { setError(''); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ['desk-portal-ticket', token] }) },
    onError: (e: any) => setError(e?.response?.status === 429 ? 'Too many uploads from your address. Please try again later.'
      : e?.response?.data?.message ?? 'The file could not be attached. Please try again.'),
  })
  const onPick = (e: React.ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0]
    e.target.value = ''
    if (!f) return
    const problem = validateFile(f, true)
    if (problem) { setError(problem); return }
    setError('')
    upload.mutate(f)
  }

  if (files.length === 0 && !canAdd) return null
  return (
    <div style={card}>
      <h3 style={{ margin: '0 0 14px', fontSize: 15, fontWeight: 800 }}>Files</h3>
      {files.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginBottom: 12 }}>No files yet.</div>}
      {files.map(f => (
        <div key={f.id} style={{ display: 'flex', justifyContent: 'space-between', gap: 10, padding: '8px 0', borderTop: '1px solid var(--hf-border)', fontSize: 14 }}>
          <span style={{ wordBreak: 'break-word' }}>{f.fileName} <span style={{ color: 'var(--hf-text-muted)', fontSize: 12 }}>({formatSize(f.size)}{f.mine ? ', yours' : ', from support'})</span></span>
          <button onClick={() => downloadFile(`${base}/${f.id}`, f.fileName).catch(() => setError('The file could not be downloaded.'))}
            style={{ background: 'none', border: 'none', color: 'var(--hf-accent-text)', cursor: 'pointer', fontSize: 13 }}>Download</button>
        </div>
      ))}
      {canAdd && (
        <div style={{ marginTop: 14 }}>
          <input ref={pick} type="file" accept={ATTACH_ACCEPT} onChange={onPick} style={{ display: 'none' }} aria-label="Choose a file" />
          <button type="button" style={{ ...primaryBtn, opacity: upload.isPending ? 0.6 : 1 }} disabled={upload.isPending} onClick={() => pick.current?.click()}>
            {upload.isPending ? 'Uploading...' : 'Attach a file'}
          </button>
          <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 8 }}>PDF, image, Word or Excel, up to {MAX_CUSTOMER_MB} MB. Files are checked for viruses.</div>
        </div>
      )}
      {error && <div role="alert" style={{ marginTop: 12, padding: '10px 14px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{error}</div>}
    </div>
  )
}
