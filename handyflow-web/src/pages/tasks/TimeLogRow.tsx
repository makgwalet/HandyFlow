// src/pages/tasks/TimeLogRow.tsx
//
// One line in a task's time log. Shows edit and delete when the caller may change it (their own entry, or any for a manager).
import { useState } from 'react'
import { Edit3, Trash2 } from 'lucide-react'
import type { TimeLog } from './tasks.types'
import { fmtDate } from './tasks.constants'
import { Avatar, ConfirmModal } from './tasks.ui'
import { inp, btnPrimary, btnSecondary } from './tasks.styles'

export interface TimeLogEdit { hours: number; description: string | null; loggedDate: string }

export function TimeLogRow({ log, canChange, busy, onSave, onDelete }: {
  log: TimeLog; canChange: boolean; busy: boolean
  onSave: (edit: TimeLogEdit) => void
  onDelete: () => void
}) {
  const [editing, setEditing] = useState(false)
  const [hours, setHours] = useState(String(log.hours))
  const [date, setDate] = useState(log.loggedDate)
  const [desc, setDesc] = useState(log.description ?? '')
  const [confirm, setConfirm] = useState(false)

  const valid = Number(hours) >= 0.1 && Number(hours) <= 9999.99
  const save = () => {
    if (!valid) return
    onSave({ hours: Number(hours), description: desc.trim() || null, loggedDate: date })
    setEditing(false)
  }
  const cancel = () => { setHours(String(log.hours)); setDate(log.loggedDate); setDesc(log.description ?? ''); setEditing(false) }

  if (editing) {
    return (
      <div style={{ padding: '10px 12px', borderBottom: '1px solid var(--hf-border-subtle)' }}>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 2fr', gap: 8, marginBottom: 8 }}>
          <input aria-label="Hours" type="number" min="0.1" step="0.25" value={hours} onChange={e => setHours(e.target.value)} style={inp} />
          <input aria-label="Date" type="date" value={date} onChange={e => setDate(e.target.value)} style={inp} />
          <input aria-label="Description" value={desc} onChange={e => setDesc(e.target.value)} placeholder="What you worked on" style={inp} />
        </div>
        <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
          <button type="button" onClick={cancel} style={{ ...btnSecondary, padding: '6px 12px', fontSize: 12 }}>Cancel</button>
          <button type="button" onClick={save} disabled={!valid || busy} style={{ ...btnPrimary, padding: '6px 12px', fontSize: 12, opacity: valid ? 1 : 0.5 }}>Save</button>
        </div>
      </div>
    )
  }

  return (
    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '9px 12px', borderBottom: '1px solid var(--hf-border-subtle)', fontSize: 13 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
        <Avatar name={log.userName} size={24} />
        <div>
          <div style={{ fontWeight: 600, color: 'var(--hf-text)' }}>{log.userName}</div>
          {log.description && <div style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>{log.description}</div>}
        </div>
      </div>
      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
        <div style={{ textAlign: 'right' as const }}>
          <div style={{ fontWeight: 700, color: 'var(--hf-primary-text)' }}>{Number(log.hours).toFixed(1)}h</div>
          <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{fmtDate(log.loggedDate)}</div>
        </div>
        {canChange && (
          <div style={{ display: 'flex', gap: 4 }}>
            <button type="button" aria-label="Edit time entry" onClick={() => setEditing(true)}
              style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-muted)', padding: 4 }}><Edit3 size={14} /></button>
            <button type="button" aria-label="Delete time entry" onClick={() => setConfirm(true)}
              style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-muted)', padding: 4 }}><Trash2 size={14} /></button>
          </div>
        )}
      </div>
      {confirm && (
        <ConfirmModal title="Delete this time entry?" danger confirmLabel="Delete"
          message={`${Number(log.hours).toFixed(1)}h by ${log.userName} on ${fmtDate(log.loggedDate)} will be removed. The task history keeps a record.`}
          onConfirm={() => { setConfirm(false); onDelete() }} onCancel={() => setConfirm(false)} />
      )}
    </div>
  )
}
