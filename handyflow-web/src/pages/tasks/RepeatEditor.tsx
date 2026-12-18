// src/pages/tasks/RepeatEditor.tsx
//
// "Repeats": the task makes its next copy when it is finished. Needs a due date; the copy is due on the next date in the series.
import { REPEAT_UNITS, repeatProblem } from './tasks.logic'
import { inp } from './tasks.styles'

const small: React.CSSProperties = { ...inp, width: 'auto', padding: '7px 10px', fontSize: 13, background: 'var(--hf-surface)' }

export function RepeatEditor({ unit, every, dueDate, disabled = false, onChange }: {
  unit: string; every: string; dueDate: string | null | undefined; disabled?: boolean
  onChange: (unit: string, every: string) => void
}) {
  const problem = repeatProblem(unit, every, dueDate)
  return (
    <div>
      <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
        <select value={unit ? 'ON' : ''} disabled={disabled} aria-label="Repeats" style={small}
          onChange={e => (e.target.value ? onChange(unit || 'WEEK', every || '1') : onChange('', every))}>
          <option value="">Does not repeat</option>
          <option value="ON">Repeats every…</option>
        </select>
        {unit && (
          <>
            <input type="number" min={1} max={99} value={every} disabled={disabled} aria-label="Repeat every" style={{ ...small, width: 64 }}
              onChange={e => onChange(unit, e.target.value)} />
            <select value={unit} disabled={disabled} aria-label="Repeat unit" style={small} onChange={e => onChange(e.target.value, every)}>
              {REPEAT_UNITS.map(u => <option key={u.id} value={u.id}>{u.label}</option>)}
            </select>
          </>
        )}
      </div>
      {unit && !problem && <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginTop: 4 }}>The next copy is made when this one is finished.</div>}
      {problem && <div role="alert" style={{ fontSize: 12, color: 'var(--hf-danger-text)', marginTop: 4 }}>{problem}</div>}
    </div>
  )
}
