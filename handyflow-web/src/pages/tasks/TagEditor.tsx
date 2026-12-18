// src/pages/tasks/TagEditor.tsx
//
// Tags on a task: short labels the company makes up. Type one and press Enter or comma; click the cross to remove it. Tags already
// used elsewhere in the company are offered as suggestions.
import { useState } from 'react'
import { X } from 'lucide-react'
import { addTag, MAX_TAGS, MAX_TAG_LENGTH } from './tasks.logic'

export function TagEditor({ value, onChange, suggestions = [], disabled = false }: {
  value: string[]; onChange: (tags: string[]) => void; suggestions?: string[]; disabled?: boolean
}) {
  const [typed, setTyped] = useState('')
  const commit = () => { if (typed.trim()) onChange(addTag(value, typed)); setTyped('') }
  const full = value.length >= MAX_TAGS
  return (
    <div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginBottom: value.length ? 6 : 0 }}>
        {value.map(t => (
          <span key={t} style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12, fontWeight: 600, padding: '3px 8px', borderRadius: 99,
            background: 'var(--hf-surface-muted)', border: '1px solid var(--hf-border)', color: 'var(--hf-text-secondary)' }}>
            {t}
            {!disabled && (
              <button type="button" aria-label={`Remove tag ${t}`} onClick={() => onChange(value.filter(x => x !== t))}
                style={{ display: 'inline-flex', background: 'none', border: 'none', padding: 0, cursor: 'pointer', color: 'inherit' }}><X size={12} /></button>
            )}
          </span>
        ))}
      </div>
      {!disabled && (
        <>
          <input value={typed} maxLength={MAX_TAG_LENGTH} list="task-tag-suggestions" aria-label="Add a tag" disabled={full}
            placeholder={full ? `At most ${MAX_TAGS} tags` : 'Add a tag, then press Enter'}
            onChange={e => { if (e.target.value.endsWith(',')) { onChange(addTag(value, e.target.value.slice(0, -1))); setTyped('') } else setTyped(e.target.value) }}
            onKeyDown={e => { if (e.key === 'Enter') { e.preventDefault(); commit() } }}
            onBlur={commit}
            style={{ width: '100%', padding: '7px 10px', fontSize: 13, borderRadius: 8, border: '1px solid var(--hf-border)', background: 'var(--hf-surface)', color: 'var(--hf-text)' }} />
          <datalist id="task-tag-suggestions">
            {suggestions.filter(s => !value.some(v => v.toLowerCase() === s.toLowerCase())).map(s => <option key={s} value={s} />)}
          </datalist>
        </>
      )}
    </div>
  )
}
