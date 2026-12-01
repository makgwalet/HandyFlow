import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Brief {
  jobId: string; objectives: string | null; targetAudience: string | null; keyMessage: string | null; tone: string | null
  deliverables: string | null; referenceNotes: string | null; constraints: string | null
  approverName: string | null; approverEmail: string | null; complete: boolean; missing: string[]
}
type Fields = {
  objectives: string; targetAudience: string; keyMessage: string; tone: string; deliverables: string
  referenceNotes: string; constraints: string; approverName: string; approverEmail: string
}
const EMPTY: Fields = { objectives: '', targetAudience: '', keyMessage: '', tone: '', deliverables: '', referenceNotes: '', constraints: '', approverName: '', approverEmail: '' }
const LABELS: Record<string, string> = { objectives: 'Objectives', targetAudience: 'Target audience', deliverables: 'Deliverables' }

const inp: React.CSSProperties = { width: '100%', padding: '9px 12px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 14, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 6 }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '9px 16px', fontSize: 13, fontWeight: 600, cursor: 'pointer' }

/** The structured brief of a job: what it is for, who it is for, what is to be delivered. Edited as a whole. */
export function CreativeBriefForm({ jobId, readOnly }: { jobId: string; readOnly: boolean }) {
  const qc = useQueryClient()
  const [form, setForm] = useState<Fields>(EMPTY)
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)

  const { data: brief } = useQuery<Brief>({
    queryKey: ['creative-brief', jobId],
    queryFn: async () => (await apiClient.get(`/api/v1/creative/jobs/${jobId}/brief`)).data?.data,
  })
  useEffect(() => {
    if (!brief) return
    setForm({
      objectives: brief.objectives ?? '', targetAudience: brief.targetAudience ?? '', keyMessage: brief.keyMessage ?? '', tone: brief.tone ?? '',
      deliverables: brief.deliverables ?? '', referenceNotes: brief.referenceNotes ?? '', constraints: brief.constraints ?? '',
      approverName: brief.approverName ?? '', approverEmail: brief.approverEmail ?? '',
    })
  }, [brief])

  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/creative/jobs/${jobId}/brief`, form),
    onSuccess: () => { setError(''); setSaved(true); qc.invalidateQueries({ queryKey: ['creative-brief', jobId] }) },
    onError: (e: { response?: { data?: { message?: string } } }) => { setSaved(false); setError(e.response?.data?.message || 'The brief could not be saved') },
  })
  const set = (k: keyof Fields, v: string) => { setSaved(false); setForm(p => ({ ...p, [k]: v })) }
  const area = (k: keyof Fields, label: string, ph: string, rows = 3) => (
    <div>
      <label style={lbl} htmlFor={`brief-${k}`}>{label}</label>
      <textarea id={`brief-${k}`} value={form[k]} onChange={e => set(k, e.target.value)} rows={rows} placeholder={ph} disabled={readOnly} style={{ ...inp, resize: 'vertical' }} />
    </div>
  )

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12, marginBottom: 20 }}>
      <div style={{ fontSize: 13, color: brief?.complete ? 'var(--hf-success-text-strong)' : 'var(--hf-warning-text)', fontWeight: 600 }}>
        {brief == null ? 'Loading brief…' : brief.complete ? 'Brief is complete.' : `Still needed: ${brief.missing.map(m => LABELS[m] ?? m).join(', ')}.`}
      </div>
      {area('objectives', 'Objectives *', 'What is this work for? What should it achieve?')}
      {area('targetAudience', 'Target audience *', 'Who is it for?')}
      {area('deliverables', 'Deliverables *', 'What files or items will be handed over, in which formats and sizes?')}
      {area('keyMessage', 'Key message', 'The one thing the audience should take away', 2)}
      {area('tone', 'Tone and style', 'e.g. warm, premium, playful', 2)}
      {area('referenceNotes', 'References and inspiration', 'Links, competitors, examples the client likes or dislikes')}
      {area('constraints', 'Constraints', 'Brand rules, colours, legal wording, budget limits')}
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <div>
          <label style={lbl} htmlFor="brief-approverName">Who approves</label>
          <input id="brief-approverName" value={form.approverName} onChange={e => set('approverName', e.target.value)} disabled={readOnly} style={inp} />
        </div>
        <div>
          <label style={lbl} htmlFor="brief-approverEmail">Approver email</label>
          <input id="brief-approverEmail" type="email" value={form.approverEmail} onChange={e => set('approverEmail', e.target.value)} disabled={readOnly} style={inp} />
        </div>
      </div>
      {error && <div role="alert" style={{ padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}
      {!readOnly && (
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button onClick={() => save.mutate()} disabled={save.isPending} style={btn}>{save.isPending ? 'Saving…' : 'Save brief'}</button>
          {saved && <span style={{ fontSize: 12, color: 'var(--hf-success-text-strong)' }}>Saved</span>}
        </div>
      )}
    </div>
  )
}
