import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Template { id: string; name: string; jobType: string | null; taskCount: number }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn2: React.CSSProperties = { display: 'inline-flex', background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 500, cursor: 'pointer' }

/** Apply a saved plan to this job, or save this job's plan for next time. */
export function CreativeTemplateBar({ jobId, editable, hasTasks, onChanged }: { jobId: string; editable: boolean; hasTasks: boolean; onChanged: () => void }) {
  const qc = useQueryClient()
  const [pick, setPick] = useState('')
  const [start, setStart] = useState('')
  const [name, setName] = useState('')
  const [saving, setSaving] = useState(false)
  const [note, setNote] = useState('')
  const [error, setError] = useState('')

  const { data } = useQuery<Template[]>({
    queryKey: ['creative-templates'],
    queryFn: async () => (await apiClient.get('/api/v1/creative/templates')).data?.data ?? [],
    retry: false,
  })
  const fail = (e: unknown) => { setNote(''); setError((e as ApiError).response?.data?.message || 'That did not work') }

  const apply = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/creative/templates/${pick}/apply`, { jobId, startDate: start || null }),
    onSuccess: r => { setError(''); setNote(`${r.data?.data?.tasksAdded ?? 0} tasks added.`); onChanged() },
    onError: fail,
  })
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/creative/templates/from-job/${jobId}`, { name }),
    onSuccess: () => { setError(''); setNote('Template saved.'); setSaving(false); setName(''); qc.invalidateQueries({ queryKey: ['creative-templates'] }) },
    onError: fail,
  })
  const remove = useMutation({
    mutationFn: () => apiClient.delete(`/api/v1/creative/templates/${pick}`),
    onSuccess: () => { setError(''); setNote('Template deleted.'); setPick(''); qc.invalidateQueries({ queryKey: ['creative-templates'] }) },
    onError: fail,
  })

  const list = data ?? []
  return (
    <div style={{ display: 'grid', gap: 6, marginBottom: 12 }}>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
        {editable && list.length > 0 && (
          <>
            <select aria-label="Template" value={pick} onChange={e => { setPick(e.target.value); setNote('') }} style={inp}>
              <option value="">Use a template…</option>
              {list.map(t => <option key={t.id} value={t.id}>{t.name} ({t.taskCount} tasks)</option>)}
            </select>
            <label style={{ fontSize: 12 }}>Starts <input aria-label="Start date" type="date" value={start} onChange={e => setStart(e.target.value)} style={inp} /></label>
            <button style={btn2} disabled={!pick || apply.isPending} onClick={() => apply.mutate()}>Add its tasks</button>
            <button style={btn2} disabled={!pick || remove.isPending} onClick={() => { if (window.confirm('Delete this template? Jobs already using it are not changed.')) remove.mutate() }}>Delete template</button>
          </>
        )}
        {hasTasks && !saving && <button style={{ ...btn2, marginLeft: 'auto' }} onClick={() => { setSaving(true); setNote('') }}>Save plan as template</button>}
        {saving && (
          <>
            <input aria-label="Template name" placeholder="Template name" value={name} onChange={e => setName(e.target.value)} style={inp} />
            <button style={btn2} disabled={!name.trim() || save.isPending} onClick={() => save.mutate()}>Save</button>
            <button style={btn2} onClick={() => setSaving(false)}>Cancel</button>
          </>
        )}
      </div>
      {editable && <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>Due dates are the start date plus each task's days. With no start date, today is used. Tasks are added after the ones already here.</div>}
      {note && <div role="status" style={{ fontSize: 12 }}>{note}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: 'var(--hf-danger, #b42318)' }}>{error}</div>}
    </div>
  )
}
