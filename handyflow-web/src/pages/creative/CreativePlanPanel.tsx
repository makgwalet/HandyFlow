import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { useUsers } from '../contracting/useContractUsers'
import { CreativeTemplateBar } from './CreativeTemplateBar'

interface TaskView { id: string; milestoneId: string | null; title: string; description: string | null; status: 'TODO' | 'IN_PROGRESS' | 'DONE'; assignedTo: string | null; dueDate: string | null; estimatedHours: number | null }
interface MilestoneView { id: string; title: string; dueDate: string | null; status: 'OPEN' | 'DONE'; tasks: TaskView[] }
interface Plan { totalTasks: number; doneTasks: number; progressPercent: number; editable: boolean; milestones: MilestoneView[]; looseTasks: TaskView[] }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { ...btn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', fontWeight: 500 }
const NEXT: Record<TaskView['status'], TaskView['status']> = { TODO: 'IN_PROGRESS', IN_PROGRESS: 'DONE', DONE: 'TODO' }
const NEXT_LABEL: Record<TaskView['status'], string> = { TODO: 'Start', IN_PROGRESS: 'Mark done', DONE: 'Reopen' }
const fmtDate = (d: string | null) => d ? new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' }) : ''

/** A job's work plan: milestones and the tasks under them. */
export function CreativePlanPanel({ jobId }: { jobId: string }) {
  const qc = useQueryClient()
  const { users, nameOf } = useUsers()
  const [error, setError] = useState('')
  const [msTitle, setMsTitle] = useState('')
  const [draft, setDraft] = useState<{ milestoneId: string | null; title: string; assignedTo: string; dueDate: string; hours: string } | null>(null)

  const { data: plan } = useQuery<Plan>({
    queryKey: ['creative-plan', jobId],
    queryFn: async () => (await apiClient.get(`/api/v1/creative/jobs/${jobId}/plan`)).data?.data,
  })
  const base = `/api/v1/creative/jobs/${jobId}`
  const done = (res: { data?: { data?: Plan } }) => { setError(''); qc.setQueryData(['creative-plan', jobId], res.data?.data) }
  const fail = (e: ApiError) => setError(e.response?.data?.message || 'That did not work')

  const addMilestone = useMutation({ mutationFn: () => apiClient.post(`${base}/milestones`, { title: msTitle, dueDate: null }), onSuccess: r => { done(r); setMsTitle('') }, onError: fail })
  const milestoneAction = useMutation({ mutationFn: ({ id, action }: { id: string; action: 'complete' | 'reopen' | 'delete' }) => action === 'delete' ? apiClient.delete(`${base}/milestones/${id}`) : apiClient.post(`${base}/milestones/${id}/${action}`), onSuccess: done, onError: fail })
  const addTask = useMutation({
    mutationFn: () => apiClient.post(`${base}/tasks`, { milestoneId: draft!.milestoneId, title: draft!.title, assignedTo: draft!.assignedTo || null, dueDate: draft!.dueDate || null, estimatedHours: draft!.hours ? Number(draft!.hours) : null }),
    onSuccess: r => { done(r); setDraft(null) }, onError: fail,
  })
  const setStatus = useMutation({ mutationFn: ({ id, status }: { id: string; status: string }) => apiClient.post(`${base}/tasks/${id}/status`, { status }), onSuccess: done, onError: fail })
  const deleteTask = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/tasks/${id}`), onSuccess: done, onError: fail })

  if (!plan) return <div style={{ color: 'var(--hf-text-faint)' }}>Loading plan…</div>
  const editable = plan.editable

  const taskRow = (t: TaskView) => (
    <div key={t.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 0', borderTop: '1px solid var(--hf-border)' }}>
      <div style={{ flex: 1, minWidth: 0 }}>
        <div style={{ fontSize: 13, color: 'var(--hf-text)', textDecoration: t.status === 'DONE' ? 'line-through' : 'none' }}>{t.title}</div>
        <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>
          {t.status.replace('_', ' ').toLowerCase()}{t.assignedTo ? ` · ${nameOf(t.assignedTo)}` : ''}{t.dueDate ? ` · due ${fmtDate(t.dueDate)}` : ''}{t.estimatedHours != null ? ` · ${t.estimatedHours}h` : ''}
        </div>
      </div>
      {editable && <button disabled={setStatus.isPending} onClick={() => setStatus.mutate({ id: t.id, status: NEXT[t.status] })} style={btn2}>{NEXT_LABEL[t.status]}</button>}
      {editable && <button aria-label={`Delete task ${t.title}`} onClick={() => deleteTask.mutate(t.id)} style={{ ...btn2, padding: '7px 9px' }}>✕</button>}
    </div>
  )

  const addTaskForm = (milestoneId: string | null) => draft && draft.milestoneId === milestoneId ? (
    <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', padding: '8px 0' }}>
      <input aria-label="Task title" autoFocus placeholder="Task" value={draft.title} onChange={e => setDraft({ ...draft, title: e.target.value })} style={{ ...inp, flex: 1, minWidth: 160 }} />
      <select aria-label="Assign to" value={draft.assignedTo} onChange={e => setDraft({ ...draft, assignedTo: e.target.value })} style={inp}>
        <option value="">Unassigned</option>
        {users.map(u => <option key={u.id} value={u.id}>{nameOf(u.id)}</option>)}
      </select>
      <input aria-label="Due date" type="date" value={draft.dueDate} onChange={e => setDraft({ ...draft, dueDate: e.target.value })} style={inp} />
      <input aria-label="Estimated hours" type="number" min="0" step="0.5" placeholder="Hours" value={draft.hours} onChange={e => setDraft({ ...draft, hours: e.target.value })} style={{ ...inp, width: 80 }} />
      <button disabled={!draft.title.trim() || addTask.isPending} onClick={() => addTask.mutate()} style={btn}>Add</button>
      <button onClick={() => setDraft(null)} style={btn2}>Cancel</button>
    </div>
  ) : editable ? (
    <button onClick={() => setDraft({ milestoneId, title: '', assignedTo: '', dueDate: '', hours: '' })} style={{ ...btn2, marginTop: 6 }}>Add task</button>
  ) : null

  return (
    <div>
      <CreativeTemplateBar jobId={jobId} editable={editable} hasTasks={plan.totalTasks > 0} onChanged={() => qc.invalidateQueries({ queryKey: ['creative-plan', jobId] })} />
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 14 }}>
        <div style={{ flex: 1, height: 8, background: 'var(--hf-surface-muted)', borderRadius: 4, overflow: 'hidden' }} aria-hidden>
          <div style={{ width: `${plan.progressPercent}%`, height: '100%', background: 'var(--hf-accent)' }} />
        </div>
        <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-secondary)' }}>{plan.doneTasks} of {plan.totalTasks} tasks done · {plan.progressPercent}%</div>
      </div>
      {!editable && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 10 }}>This job is closed, so its plan is read-only.</div>}
      {error && <div role="alert" style={{ marginBottom: 10, padding: '8px 12px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 8, fontSize: 13, color: 'var(--hf-danger-text)' }}>{error}</div>}

      {plan.milestones.map(m => (
        <div key={m.id} style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 14px', marginBottom: 12, background: 'var(--hf-surface)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <div style={{ flex: 1, fontWeight: 700, color: 'var(--hf-text)' }}>{m.title}{m.dueDate ? <span style={{ fontWeight: 400, color: 'var(--hf-text-muted)', fontSize: 12 }}> · due {fmtDate(m.dueDate)}</span> : null}</div>
            <div style={{ fontSize: 11, fontWeight: 700, color: m.status === 'DONE' ? 'var(--hf-success-text-strong)' : 'var(--hf-text-muted)' }}>{m.status === 'DONE' ? 'Done' : 'Open'}</div>
            {editable && m.status === 'OPEN' && <button onClick={() => milestoneAction.mutate({ id: m.id, action: 'complete' })} style={btn2}>Complete</button>}
            {editable && m.status === 'DONE' && <button onClick={() => milestoneAction.mutate({ id: m.id, action: 'reopen' })} style={btn2}>Reopen</button>}
            {editable && m.tasks.length === 0 && <button aria-label={`Delete milestone ${m.title}`} onClick={() => milestoneAction.mutate({ id: m.id, action: 'delete' })} style={{ ...btn2, padding: '7px 9px' }}>✕</button>}
          </div>
          {m.tasks.map(taskRow)}
          {m.status === 'OPEN' && addTaskForm(m.id)}
        </div>
      ))}

      {(plan.looseTasks.length > 0 || editable) && (
        <div style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 14px', marginBottom: 12, background: 'var(--hf-surface)' }}>
          <div style={{ fontWeight: 700, color: 'var(--hf-text)', marginBottom: 4 }}>Other tasks</div>
          {plan.looseTasks.map(taskRow)}
          {addTaskForm(null)}
        </div>
      )}

      {editable && (
        <div style={{ display: 'flex', gap: 8 }}>
          <input aria-label="New milestone" placeholder="New milestone, e.g. Concepts, Final artwork" value={msTitle} onChange={e => setMsTitle(e.target.value)} style={{ ...inp, flex: 1 }} />
          <button disabled={!msTitle.trim() || addMilestone.isPending} onClick={() => addMilestone.mutate()} style={btn}>Add milestone</button>
        </div>
      )}
    </div>
  )
}
