// src/pages/tasks/TaskEmployeeLink.tsx
//
// Optional link from a task to an employee record (people with Tasks manage rights only). Only names and job titles are shown;
// nothing else about the employee is read here. Leaving it empty is normal.
import { useState } from 'react'
import { Briefcase } from 'lucide-react'
import { useTaskEmployee, useEmployeeOptions, useSetTaskEmployee } from './tasks.api'
import { inp } from './tasks.styles'

export function TaskEmployeeLink({ taskId, canEdit }: { taskId: string; canEdit: boolean }) {
  const link = useTaskEmployee(taskId)
  const options = useEmployeeOptions(canEdit)
  const set = useSetTaskEmployee(taskId)
  const [open, setOpen] = useState(false)
  if (link.isLoading || link.isError || !link.data) return null
  const current = link.data
  if (!canEdit && !current.employeeId) return null
  return (
    <div style={{ display: 'flex', alignItems: 'flex-start', gap: 10 }}>
      <div style={{ color: 'var(--hf-text-faint)', marginTop: 4, flexShrink: 0 }}><Briefcase size={13} /></div>
      <div style={{ flex: 1 }}>
        <div style={{ fontSize: 10, color: 'var(--hf-text-faint)', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 3 }}>Employee (optional)</div>
        {!canEdit || !open ? (
          <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--hf-text-secondary)' }}>
            {current.employeeName ?? 'Not linked'}
            {canEdit && <button type="button" onClick={() => setOpen(true)} style={{ marginLeft: 8, fontSize: 12, background: 'none', border: 'none', color: 'var(--hf-accent)', cursor: 'pointer' }}>
              {current.employeeId ? 'Change' : 'Link'}</button>}
          </div>
        ) : (
          <select aria-label="Employee" disabled={set.isPending} value={current.employeeId ?? ''} autoFocus
            onChange={e => set.mutate(e.target.value || null, { onSuccess: () => setOpen(false) })}
            onBlur={() => setOpen(false)}
            style={{ ...inp, fontSize: 13, fontWeight: 600, padding: '5px 6px', background: 'var(--hf-surface)', border: '1.5px solid var(--hf-border)' }}>
            <option value="">Not linked</option>
            {(options.data ?? []).map(o => <option key={o.id} value={o.id}>{o.name}{o.jobTitle ? ` \u00b7 ${o.jobTitle}` : ''}</option>)}
          </select>
        )}
      </div>
    </div>
  )
}
