// src/pages/tasks/LeaverTasksPanel.tsx
//
// Managers only. Open tasks linked to someone who is no longer employed, so they can be handed over. This list changes nothing by itself.
import { useLeaverTasks } from './tasks.api'
import { employeeStatusLabel } from './tasks.employee.logic'
import { fmtDate } from './tasks.constants'

export function LeaverTasksPanel({ onOpenTask }: { onOpenTask: (t: { boardId: string; id: string }) => void }) {
  const q = useLeaverTasks(true)
  const rows = q.data ?? []
  if (q.isLoading || q.isError || rows.length === 0) return null
  return (
    <section aria-label="Tasks linked to people who have left" style={{ padding: '10px 12px', marginBottom: 12, borderRadius: 10, border: '1px solid var(--hf-border)' }}>
      <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>Open tasks linked to people who have left ({rows.length})</div>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', margin: '2px 0 8px' }}>Open each one to give it to someone else, remove the link or close it.</div>
      <ul style={{ listStyle: 'none', margin: 0, padding: 0, display: 'grid', gap: 4 }}>
        {rows.map(r => (
          <li key={r.taskId} style={{ display: 'flex', gap: 8, alignItems: 'baseline', fontSize: 13 }}>
            {r.boardId
              ? <button type="button" onClick={() => onOpenTask({ boardId: r.boardId as string, id: r.taskId })}
                  style={{ background: 'none', border: 'none', padding: 0, color: 'var(--hf-accent)', cursor: 'pointer', textAlign: 'left', fontSize: 13 }}>{r.title}</button>
              : <span>{r.title}</span>}
            <span style={{ color: 'var(--hf-text-muted)' }}>{r.employeeName} · {employeeStatusLabel(r.employeeStatus)}{r.dueDate ? ` · due ${fmtDate(r.dueDate)}` : ''}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}
