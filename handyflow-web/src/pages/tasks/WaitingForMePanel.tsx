// src/pages/tasks/WaitingForMePanel.tsx
//
// Open tasks waiting for the signed-in person's sign-off. Silent when there are none. Changes nothing by itself.
import { useWaitingForMe } from './tasks.api'
import { fmtDate } from './tasks.constants'

export function WaitingForMePanel({ onOpenTask }: { onOpenTask: (t: { boardId: string; id: string }) => void }) {
  const q = useWaitingForMe()
  const rows = q.data ?? []
  if (q.isLoading || q.isError || rows.length === 0) return null
  return (
    <section aria-label="Tasks waiting for your sign-off" style={{ padding: '10px 12px', marginBottom: 12, borderRadius: 10, border: '1px solid var(--hf-border)' }}>
      <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>Waiting for your sign-off ({rows.length})</div>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', margin: '2px 0 8px' }}>Open a task, check it, then mark it done to approve it.</div>
      <ul style={{ listStyle: 'none', margin: 0, padding: 0, display: 'grid', gap: 4 }}>
        {rows.map(r => (
          <li key={r.taskId} style={{ display: 'flex', gap: 8, alignItems: 'baseline', fontSize: 13 }}>
            <button type="button" onClick={() => onOpenTask({ boardId: r.boardId, id: r.taskId })}
              style={{ background: 'none', border: 'none', padding: 0, color: 'var(--hf-accent)', cursor: 'pointer', textAlign: 'left', fontSize: 13 }}>{r.title}</button>
            <span style={{ color: 'var(--hf-text-muted)' }}>asked {fmtDate(r.requestedAt)}{r.dueDate ? ` · due ${fmtDate(r.dueDate)}` : ''}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}
