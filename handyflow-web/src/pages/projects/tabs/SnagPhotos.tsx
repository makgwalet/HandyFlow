// src/pages/projects/tabs/SnagPhotos.tsx
// Photo files on one snag: the uploaded files (download on click) and an "Add photo" button that opens the camera on a phone.
// The photo links already shown on the snag are separate; both count towards the same limit of 20.
import { useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import { usePermission } from '../../../hooks/usePermission'
import { toast } from '../../../store/toast.store'
import { downloadFile, fail, list, muted } from './pmKit'
import { photoProblem } from '../snagPhotos'

interface PhotoFile { id: string; fileName: string; fileSizeBytes: number }

export function SnagPhotos({ snagId }: { snagId: string }) {
  const qc = useQueryClient()
  const canWrite = usePermission('PM_WRITE')
  const input = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState('')
  const base = `/api/v1/projects/snags/${snagId}/photo-files`
  const files = useQuery<PhotoFile[]>({ queryKey: ['pm-snag-photos', snagId], queryFn: async () => list<PhotoFile>(await apiClient.get(base)) })

  const pick = async (file: File | undefined) => {
    if (!file) return
    const why = photoProblem(file)
    if (why) { setErr(why); return }
    setBusy(true); setErr('')
    try {
      const fd = new FormData(); fd.append('file', file)
      await apiClient.post(base, fd)
      toast.success('Photo added'); qc.invalidateQueries({ queryKey: ['pm-snag-photos', snagId] })
    } catch (e) { setErr(await fail(e, 'Could not add the photo')) } finally { setBusy(false); if (input.current) input.current.value = '' }
  }

  const rows = files.data ?? []
  if (rows.length === 0 && !canWrite) return null
  return (
    <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap', marginTop: 8 }}>
      {rows.map(f => (
        <button key={f.id} type="button" onClick={() => downloadFile(`${base}/${f.id}/download`, f.fileName)}
          style={{ fontSize: 11, padding: '3px 8px', border: '1px solid var(--hf-border)', borderRadius: 6, background: 'var(--hf-surface-muted)', cursor: 'pointer' }}>{f.fileName}</button>
      ))}
      {canWrite && (<>
        <button type="button" disabled={busy} onClick={() => input.current?.click()}
          style={{ fontSize: 11, fontWeight: 700, padding: '3px 10px', border: '1px dashed var(--hf-border)', borderRadius: 6, background: 'transparent', cursor: 'pointer' }}>{busy ? 'Adding…' : 'Add photo'}</button>
        <input ref={input} type="file" accept="image/jpeg,image/png,image/webp,image/heic,image/heif" capture="environment" aria-label="Photo file" style={{ display: 'none' }}
          onChange={e => pick(e.target.files?.[0])} />
      </>)}
      {err && <span role="alert" style={{ ...muted, color: 'var(--hf-danger-text)' }}>{err}</span>}
    </div>
  )
}
