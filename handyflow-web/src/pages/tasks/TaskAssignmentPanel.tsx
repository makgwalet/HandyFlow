// src/pages/tasks/TaskAssignmentPanel.tsx
//
// The optional department and approver on a task. Managers set them; everyone else only sees them when set. A task with an approver can only be
// finished by that person or a Tasks administrator, and the box says so. Nothing is shown for a task that has neither.
import { useState } from 'react'
import { Building2, ShieldCheck } from 'lucide-react'
import { useAuthStore } from '../../store/auth.store'
import { useTaskAssignment, useDepartmentOptions, useSetTaskDepartment, useSetTaskApprover, useRequestApproval, useReturnApproval } from './tasks.api'
import { approvalNote, approverChoices, canAskForApproval, canSendBack, sendBackProblem, SEND_BACK_MAX } from './tasks.approval.logic'
import { inp } from './tasks.styles'

interface Props {
  taskId: string
  assigneeId: string | null | undefined
  users: { id: string; name: string }[]
  canEdit: boolean
  /** The person may work on this task, so may ask for approval. */
  mayWork: boolean
  finished: boolean
  isAdmin: boolean
}

const label = { fontSize: 10, color: 'var(--hf-text-faint)', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 3 } as const
const sel = { ...inp, fontSize: 13, fontWeight: 600, padding: '5px 6px', background: 'var(--hf-surface)', border: '1.5px solid var(--hf-border)' }

export function TaskAssignmentPanel({ taskId, assigneeId, users, canEdit, mayWork, finished, isAdmin }: Props) {
  const myId = useAuthStore(s => s.user?.userId)
  const q = useTaskAssignment(taskId)
  const departments = useDepartmentOptions(canEdit)
  const setDepartment = useSetTaskDepartment(taskId)
  const setApprover = useSetTaskApprover(taskId)
  const ask = useRequestApproval(taskId)
  const sendBack = useReturnApproval(taskId)
  const [backOpen, setBackOpen] = useState(false)
  const [backText, setBackText] = useState('')
  if (q.isLoading || q.isError || !q.data) return null
  const a = q.data
  if (!canEdit && !a.department && !a.approverId) return null
  const note = approvalNote(a, myId, isAdmin, finished)
  const backProblem = sendBackProblem(backText)
  const known = departments.data ?? []
  const deptOptions = a.department && !known.includes(a.department) ? [a.department, ...known] : known
  return (
    <>
      {(canEdit || a.department) && (
        <div style={{ display: 'flex', alignItems: 'flex-start', gap: 10 }}>
          <div style={{ color: 'var(--hf-text-faint)', marginTop: 4, flexShrink: 0 }}><Building2 size={13} /></div>
          <div style={{ flex: 1 }}>
            <div style={label}>Department (optional)</div>
            {canEdit && !finished
              ? <select aria-label="Department" disabled={setDepartment.isPending} value={a.department ?? ''} onChange={e => setDepartment.mutate(e.target.value || null)} style={sel}>
                  <option value="">Not set</option>
                  {deptOptions.map(d => <option key={d} value={d}>{d}</option>)}
                </select>
              : <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text-secondary)' }}>{a.department ?? 'Not set'}</div>}
          </div>
        </div>
      )}
      {(canEdit || a.approverId) && (
        <div style={{ display: 'flex', alignItems: 'flex-start', gap: 10 }}>
          <div style={{ color: 'var(--hf-text-faint)', marginTop: 4, flexShrink: 0 }}><ShieldCheck size={13} /></div>
          <div style={{ flex: 1 }}>
            <div style={label}>Approver (optional)</div>
            {canEdit && !finished
              ? <select aria-label="Approver" disabled={setApprover.isPending} value={a.approverId ?? ''} onChange={e => setApprover.mutate(e.target.value || null)} style={sel}>
                  <option value="">No approver</option>
                  {approverChoices(users, assigneeId).map(u => <option key={u.id} value={u.id}>{u.name}</option>)}
                </select>
              : <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text-secondary)' }}>{a.approverName ?? 'No approver'}</div>}
            {note && <div role="status" style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 4 }}>{note}</div>}
            {canAskForApproval(a, finished, mayWork) && (
              <button type="button" disabled={ask.isPending} onClick={() => ask.mutate()}
                style={{ marginTop: 6, fontSize: 12, fontWeight: 700, padding: '4px 10px', borderRadius: 6, border: '1px solid var(--hf-border)', background: 'var(--hf-surface)', color: 'var(--hf-accent)', cursor: 'pointer' }}>
                Ask {a.approverName ?? 'the approver'} to sign off
              </button>
            )}
            {canSendBack(a, myId, isAdmin, finished) && !backOpen && (
              <button type="button" onClick={() => setBackOpen(true)}
                style={{ marginTop: 6, fontSize: 12, fontWeight: 700, padding: '4px 10px', borderRadius: 6, border: '1px solid var(--hf-border)', background: 'var(--hf-surface)', color: 'var(--hf-accent)', cursor: 'pointer' }}>
                Send back with comments
              </button>
            )}
            {canSendBack(a, myId, isAdmin, finished) && backOpen && (
              <div style={{ marginTop: 6 }}>
                <textarea aria-label="What needs to change" value={backText} maxLength={SEND_BACK_MAX} onChange={e => setBackText(e.target.value)} rows={3}
                  placeholder="What needs to change before you can sign it off?" style={{ ...inp, width: '100%', fontSize: 13 }} />
                <div style={{ display: 'flex', gap: 6, marginTop: 4 }}>
                  <button type="button" disabled={backProblem != null || sendBack.isPending} title={backProblem ?? undefined}
                    onClick={() => sendBack.mutate(backText.trim(), { onSuccess: () => { setBackOpen(false); setBackText('') } })}
                    style={{ fontSize: 12, fontWeight: 700, padding: '4px 10px', borderRadius: 6, border: 'none', background: 'var(--hf-accent)', color: 'var(--hf-text-on-solid)', cursor: 'pointer', opacity: backProblem != null ? 0.5 : 1 }}>
                    {sendBack.isPending ? 'Sending…' : 'Send back'}
                  </button>
                  <button type="button" onClick={() => { setBackOpen(false); setBackText('') }}
                    style={{ fontSize: 12, fontWeight: 600, padding: '4px 10px', borderRadius: 6, border: '1px solid var(--hf-border)', background: 'none', color: 'var(--hf-text-muted)', cursor: 'pointer' }}>
                    Cancel
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </>
  )
}
