// src/pages/tasks/ChecklistItemRow.tsx
//
// One checklist item: tick box, text, optional owner and due date, delete. People who may manage the task can change the owner and date;
// the owner of the item can tick it even when the task is not theirs.
import { X, Calendar } from 'lucide-react'
import type { ChecklistItem, UserOption } from './tasks.types'
import { itemOwnerPatch } from './tasks.logic'

const small: React.CSSProperties = { fontSize: 12, padding: '3px 6px', borderRadius: 6, border: '1px solid var(--hf-border)', background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)' }

export function ChecklistItemRow({ item, users, canEdit, canTick, onToggle, onDelete, onChange }: {
  item: ChecklistItem; users: UserOption[]; canEdit: boolean; canTick: boolean
  onToggle: (completed: boolean) => void; onDelete: () => void; onChange: (patch: Record<string, unknown>) => void
}) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '5px 6px', borderRadius: 7, flexWrap: 'wrap' }}>
      <input type="checkbox" checked={item.completed} disabled={!canTick} aria-label={`Done: ${item.text}`}
        onChange={e => onToggle(e.target.checked)}
        style={{ width: 15, height: 15, cursor: canTick ? 'pointer' : 'not-allowed', accentColor: 'var(--hf-primary)', flexShrink: 0 }} />
      <span style={{ flex: 1, minWidth: 120, fontSize: 13, color: item.completed ? 'var(--hf-text-faint)' : 'var(--hf-text-secondary)', textDecoration: item.completed ? 'line-through' : 'none' }}>
        {item.text}
      </span>
      {canEdit ? (
        <>
          <select value={item.assigneeId ?? ''} aria-label={`Owner of ${item.text}`} style={small}
            onChange={e => onChange(itemOwnerPatch('owner', e.target.value))}>
            <option value="">No owner</option>
            {users.map(u => <option key={u.id} value={u.id}>{u.name}</option>)}
          </select>
          <input type="date" value={item.dueDate ?? ''} aria-label={`Due date of ${item.text}`} style={{ ...small, color: item.overdue ? 'var(--hf-danger-text)' : undefined }}
            onChange={e => onChange(itemOwnerPatch('due', e.target.value))} />
        </>
      ) : (
        <>
          {item.assigneeName && <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{item.assigneeName}</span>}
          {item.dueDate && <span style={{ fontSize: 12, color: item.overdue ? 'var(--hf-danger-text)' : 'var(--hf-text-muted)', display: 'inline-flex', alignItems: 'center', gap: 3 }}><Calendar size={11} />{item.dueDate}</span>}
        </>
      )}
      {canEdit && (
        <button onClick={onDelete} aria-label={`Delete ${item.text}`}
          style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-disabled)', padding: 2, display: 'flex', flexShrink: 0 }}>
          <X size={13} />
        </button>
      )}
    </div>
  )
}
