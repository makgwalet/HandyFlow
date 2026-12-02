// Files tab on a ticket (staff): list, attach, share with the customer, download, remove.
import { useRef, useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Download, Paperclip, Trash2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { downloadFile } from './downloadFile'
import { ATTACH_ACCEPT, formatSize, scanLabel, validateFile, type TicketFile } from './desk.logic'

const btn: React.CSSProperties = { padding: '6px 10px', borderRadius: 8, border: '1.5px solid var(--hf-border)', background: 'var(--hf-surface)', fontSize: 12, cursor: 'pointer', color: 'var(--hf-text-secondary)' }

export function TicketFiles({ ticketId, closed }: { ticketId: string; closed: boolean }) {
  const qc = useQueryClient()
  const mayManage = usePermission('DESK_MANAGE')
  const pick = useRef<HTMLInputElement>(null)
  const [share, setShare] = useState(false)
  const [error, setError] = useState('')
  const key = ['desk-files', ticketId]

  const { data: files = [] } = useQuery<TicketFile[]>({
    queryKey: key,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/desk/tickets/${ticketId}/attachments`); return r.data?.data ?? r.data },
  })
  const refresh = () => qc.invalidateQueries({ queryKey: key })
  const fail = (e: any) => setError(e?.response?.data?.message ?? 'That did not work. Please try again.')

  const upload = useMutation({
    mutationFn: async (file: File) => {
      const fd = new FormData()
      fd.append('file', file)
      fd.append('shared', String(share))
      return apiClient.post(`/api/v1/desk/tickets/${ticketId}/attachments`, fd)
    },
    onSuccess: () => { setError(''); refresh(); qc.invalidateQueries({ queryKey: ['desk-ticket', ticketId] }) },
    onError: fail,
  })
  const setShared = useMutation({
    mutationFn: (v: { id: string; shared: boolean }) => apiClient.post(`/api/v1/desk/attachments/${v.id}/sharing`, { shared: v.shared }),
    onSuccess: refresh, onError: fail,
  })
  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/desk/attachments/${id}`),
    onSuccess: refresh, onError: fail,
  })

  const onPick = (e: React.ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0]
    e.target.value = ''
    if (!f) return
    const problem = validateFile(f, false)
    if (problem) { setError(problem); return }
    setError('')
    upload.mutate(f)
  }

  return (
    <div>
      {mayManage && !closed && (
        <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 14, flexWrap: 'wrap' }}>
          <input ref={pick} type="file" accept={ATTACH_ACCEPT} onChange={onPick} style={{ display: 'none' }} aria-label="Choose a file" />
          <button style={{ ...btn, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', fontWeight: 600 }}
            disabled={upload.isPending} onClick={() => pick.current?.click()}>
            <Paperclip size={12} style={{ verticalAlign: -2 }} /> {upload.isPending ? 'Uploading...' : 'Attach a file'}
          </button>
          <label style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
            <input type="checkbox" checked={share} onChange={e => setShare(e.target.checked)} /> Let the customer see it
          </label>
        </div>
      )}
      {error && <div role="alert" style={{ marginBottom: 12, padding: '8px 12px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 12 }}>{error}</div>}
      {files.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>No files attached.</div>}
      {files.map(f => (
        <div key={f.id} style={{ display: 'flex', justifyContent: 'space-between', gap: 10, padding: '10px 0', borderBottom: '1px solid var(--hf-border-subtle)' }}>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontSize: 13, fontWeight: 600, wordBreak: 'break-word' }}>{f.fileName}</div>
            <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', marginTop: 2 }}>
              {formatSize(f.size)} · {f.uploadedBy ?? 'Unknown'}{f.uploadedByType === 'CUSTOMER' ? ' (customer)' : ''} · {scanLabel(f.scanStatus)} · {f.shared ? 'Customer can see it' : 'Staff only'}
            </div>
          </div>
          <div style={{ display: 'flex', gap: 6, alignItems: 'flex-start', flexShrink: 0 }}>
            <button style={btn} aria-label={`Download ${f.fileName}`} onClick={() => downloadFile(`/api/v1/desk/attachments/${f.id}/download`, f.fileName).catch(() => setError('The file could not be downloaded.'))}><Download size={12} /></button>
            {mayManage && <button style={btn} onClick={() => setShared.mutate({ id: f.id, shared: !f.shared })}>{f.shared ? 'Hide' : 'Share'}</button>}
            {mayManage && <button style={btn} aria-label={`Remove ${f.fileName}`} onClick={() => { if (window.confirm(`Remove ${f.fileName}?`)) remove.mutate(f.id) }}><Trash2 size={12} /></button>}
          </div>
        </div>
      ))}
    </div>
  )
}
