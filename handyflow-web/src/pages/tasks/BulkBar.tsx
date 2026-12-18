// src/pages/tasks/BulkBar.tsx
//
// Appears while tasks are being selected on the board: pick one change, fill in its value, Apply. Each task is changed the same way as when
// done one at a time, and any that cannot be changed are reported.
import { useState } from 'react'
import type { Column, UserOption } from './tasks.types'
import { bulkBody, bulkProblem, type BulkAction } from './tasks.logic'
import { btnPrimary, btnSecondary, inp } from './tasks.styles'

const CHANGES: { id: BulkAction; label: string }[] = [
  { id: 'ASSIGN', label: 'Assign to' }, { id: 'PRIORITY', label: 'Set priority' }, { id: 'DUE_DATE', label: 'Set due date' },
  { id: 'MOVE', label: 'Move to list' }, { id: 'ADD_TAG', label: 'Add tag' },
]
const field: React.CSSProperties = { ...inp, width: 'auto', padding: '7px 10px', fontSize: 13 }

export function BulkBar({ ids, columns, users, busy, onApply, onClear }: {
  ids: string[]; columns: Column[]; users: UserOption[]; busy: boolean
  onApply: (body: ReturnType<typeof bulkBody>) => void; onClear: () => void
}) {
  const [action, setAction] = useState<BulkAction | ''>('')
  const [value, setValue] = useState('')
  const problem = bulkProblem(action, value, ids.length)
  const pick = (a: BulkAction | '') => { setAction(a); setValue('') }
  return (
    <div role="region" aria-label="Change selected tasks"
      style={{ position: 'sticky', bottom: 12, zIndex: 20, display: 'flex', flexWrap: 'wrap', gap: 8, alignItems: 'center', padding: '10px 14px',
        background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, boxShadow: 'var(--hf-shadow-md)', marginTop: 12 }}>
      <strong style={{ fontSize: 13 }}>{ids.length} selected</strong>
      <select value={action} onChange={e => pick(e.target.value as BulkAction | '')} aria-label="What to change" style={field}>
        <option value="">Change…</option>
        {CHANGES.map(c => <option key={c.id} value={c.id}>{c.label}</option>)}
      </select>
      {action === 'ASSIGN' && (
        <select value={value} onChange={e => setValue(e.target.value)} aria-label="Assign to" style={field}>
          <option value="">Nobody (unassign)</option>
          {users.map(u => <option key={u.id} value={u.id}>{u.name}</option>)}
        </select>
      )}
      {action === 'PRIORITY' && (
        <select value={value} onChange={e => setValue(e.target.value)} aria-label="Priority" style={field}>
          <option value="">Choose…</option>
          {['URGENT', 'HIGH', 'NORMAL', 'LOW'].map(x => <option key={x} value={x}>{x.charAt(0) + x.slice(1).toLowerCase()}</option>)}
        </select>
      )}
      {action === 'DUE_DATE' && <input type="date" value={value} onChange={e => setValue(e.target.value)} aria-label="Due date (empty removes it)" style={field} />}
      {action === 'MOVE' && (
        <select value={value} onChange={e => setValue(e.target.value)} aria-label="List" style={field}>
          <option value="">Choose…</option>
          {columns.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
        </select>
      )}
      {action === 'ADD_TAG' && <input value={value} maxLength={30} onChange={e => setValue(e.target.value)} placeholder="Tag" aria-label="Tag" style={field} />}
      <button type="button" disabled={!!problem || busy} title={problem ?? undefined} onClick={() => action && onApply(bulkBody(ids, action, value))}
        style={{ ...btnPrimary, opacity: problem || busy ? 0.5 : 1 }}>Apply</button>
      <button type="button" onClick={onClear} style={btnSecondary}>Done</button>
    </div>
  )
}
