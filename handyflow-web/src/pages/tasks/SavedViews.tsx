// src/pages/tasks/SavedViews.tsx
//
// Your own saved sets of board filters. Pick one to apply it; with filters set you can save them under a name. Only you see your views.
import { useState } from 'react'
import { Bookmark, Trash2 } from 'lucide-react'
import { useDeleteSavedFilter, useSaveFilter, useSavedFilters } from './tasks.api'
import { NO_FILTERS, countActiveFilters, parseFilters, sameFilters, serialiseFilters, type TaskFilters } from './tasks.logic'
import { btnSecondary, inp } from './tasks.styles'

const field: React.CSSProperties = { ...inp, width: 'auto', padding: '7px 10px', fontSize: 13 }

export function SavedViews({ boardId, filters, onFilters }: { boardId: string; filters: TaskFilters; onFilters: (f: TaskFilters) => void }) {
  const q = useSavedFilters(boardId)
  const save = useSaveFilter(boardId)
  const del = useDeleteSavedFilter(boardId)
  const [naming, setNaming] = useState(false)
  const [name, setName] = useState('')
  const views = q.data ?? []
  const current = views.find(v => sameFilters(parseFilters(v.filters), filters))
  const canSave = countActiveFilters(filters) > 0

  if (views.length === 0 && !canSave) return null
  const commit = () => {
    if (!name.trim()) return
    save.mutate({ name: name.trim(), filters: serialiseFilters(filters) }, { onSuccess: () => { setNaming(false); setName('') } })
  }
  return (
    <>
      {views.length > 0 && (
        <select value={current?.id ?? ''} aria-label="Saved views" style={field}
          onChange={e => { const v = views.find(x => x.id === e.target.value); onFilters(v ? parseFilters(v.filters) : NO_FILTERS) }}>
          <option value="">Saved views</option>
          {views.map(v => <option key={v.id} value={v.id}>{v.name}</option>)}
        </select>
      )}
      {current && (
        <button type="button" aria-label={`Delete saved view ${current.name}`} disabled={del.isPending} onClick={() => del.mutate(current.id)}
          style={{ ...btnSecondary, padding: '7px 9px', display: 'inline-flex' }}><Trash2 size={13} /></button>
      )}
      {canSave && !current && !naming && (
        <button type="button" onClick={() => setNaming(true)} style={{ ...btnSecondary, display: 'inline-flex', alignItems: 'center', gap: 6, padding: '7px 12px' }}>
          <Bookmark size={13} />Save view
        </button>
      )}
      {naming && (
        <span style={{ display: 'inline-flex', gap: 6 }}>
          <input value={name} maxLength={60} autoFocus placeholder="Name this view" aria-label="Name this view" style={field}
            onChange={e => setName(e.target.value)} onKeyDown={e => { if (e.key === 'Enter') commit(); if (e.key === 'Escape') setNaming(false) }} />
          <button type="button" disabled={!name.trim() || save.isPending} onClick={commit} style={{ ...btnSecondary, padding: '7px 12px' }}>Save</button>
          <button type="button" onClick={() => { setNaming(false); setName('') }} style={{ ...btnSecondary, padding: '7px 12px' }}>Cancel</button>
        </span>
      )}
    </>
  )
}
