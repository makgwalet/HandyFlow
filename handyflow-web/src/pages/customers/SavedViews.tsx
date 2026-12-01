import { useState } from 'react'
import { nameProblem, removeView, saveView, type SavedView, type ViewState } from './views.logic'

/** Pick a saved view, save the current search, filters and sort under a name, or delete a view. */
export function SavedViews({ views, current, onChange, onApply }: {
  views: SavedView[]; current: ViewState; onChange: (next: SavedView[]) => void; onApply: (state: ViewState) => void
}) {
  const [naming, setNaming] = useState(false)
  const [name, setName] = useState('')
  const [picked, setPicked] = useState('')
  const problem = nameProblem(name)

  return (
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
      <select aria-label="Saved views" value={picked}
        onChange={e => { const v = views.find(x => x.name === e.target.value); setPicked(e.target.value); if (v) onApply(v.state) }}>
        <option value="">{views.length ? 'Saved views' : 'No saved views'}</option>
        {views.map(v => <option key={v.name} value={v.name}>{v.name}</option>)}
      </select>
      {picked && <button type="button" aria-label={`Delete view ${picked}`} onClick={() => { onChange(removeView(views, picked)); setPicked('') }}>Delete view</button>}
      {!naming ? (
        <button type="button" onClick={() => { setNaming(true); setName('') }}>Save this view</button>
      ) : (
        <form aria-label="Save view" style={{ display: 'inline-flex', gap: 6 }} onSubmit={e => { e.preventDefault(); if (problem) return; onChange(saveView(views, name, current)); setPicked(name.trim()); setNaming(false) }}>
          <input aria-label="View name" autoFocus value={name} maxLength={60} placeholder="Name this view" onChange={e => setName(e.target.value)} />
          <button type="submit" disabled={!!problem} title={problem ?? undefined}>Save</button>
          <button type="button" onClick={() => setNaming(false)}>Cancel</button>
        </form>
      )}
    </span>
  )
}
