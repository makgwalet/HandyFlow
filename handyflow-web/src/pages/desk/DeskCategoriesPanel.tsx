// Desk > Categories (DESK_ADMIN): the list tickets are filed under. Categories can be renamed, recoloured, reordered or switched off.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { validateCategory, categoryUsage } from './desk.logic'

interface Cat { id: string; name: string; description: string | null; color: string | null; sortOrder: number; active: boolean; ticketCount: number }
interface Draft { id: string | null; name: string; description: string; color: string; sortOrder: string; active: boolean }

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '14px 18px', marginBottom: 10 }
const inp: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)' }
const btn: React.CSSProperties = { padding: '8px 14px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }

const blank: Draft = { id: null, name: '', description: '', color: '', sortOrder: '0', active: true }

export function DeskCategoriesPanel() {
  const qc = useQueryClient()
  const [draft, setDraft] = useState<Draft | null>(null)
  const [err, setErr] = useState('')
  const { data: cats = [] } = useQuery<Cat[]>({
    queryKey: ['desk-categories-all'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/categories/all'); return r.data?.data ?? r.data },
  })
  const save = useMutation({
    mutationFn: () => {
      const body = { name: draft!.name.trim(), description: draft!.description.trim() || null, color: draft!.color.trim() || null,
        sortOrder: Number(draft!.sortOrder), active: draft!.active }
      return draft!.id ? apiClient.put(`/api/v1/desk/categories/${draft!.id}`, body) : apiClient.post('/api/v1/desk/categories', body)
    },
    onSuccess: () => {
      setDraft(null); setErr('')
      qc.invalidateQueries({ queryKey: ['desk-categories-all'] }); qc.invalidateQueries({ queryKey: ['desk-categories'] })
    },
    onError: (e: any) => setErr(e?.response?.data?.message ?? 'Could not save the category.'),
  })
  const trySave = () => {
    if (!draft) return
    const problem = validateCategory(draft.name, draft.color, Number(draft.sortOrder))
    if (problem) { setErr(problem); return }
    setErr(''); save.mutate()
  }

  return (
    <div style={{ maxWidth: 760 }}>
      <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 0 }}>
        Categories help sort tickets and reports. Switching a category off stops it being offered on new tickets; tickets already filed under it keep it.
      </p>
      {cats.map(c => (
        <div key={c.id} style={{ ...box, opacity: c.active ? 1 : 0.65 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
            <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
              <span aria-hidden style={{ width: 14, height: 14, borderRadius: '50%', background: c.color ?? 'var(--hf-border)', display: 'inline-block' }} />
              <div>
                <strong>{c.name}</strong>{!c.active && <span style={{ marginLeft: 8, fontSize: 11, color: 'var(--hf-text-faint)' }}>switched off</span>}
                <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 2 }}>{c.description ? `${c.description} · ` : ''}{categoryUsage(c.ticketCount)}</div>
              </div>
            </div>
            <button style={{ ...inp, cursor: 'pointer' }}
              onClick={() => { setErr(''); setDraft({ id: c.id, name: c.name, description: c.description ?? '', color: c.color ?? '', sortOrder: String(c.sortOrder), active: c.active }) }}>Edit</button>
          </div>
        </div>
      ))}
      {cats.length === 0 && !draft && <div style={{ ...box, fontSize: 13, color: 'var(--hf-text-muted)' }}>No categories yet.</div>}
      {draft ? (
        <div style={box}>
          {err && <div role="alert" style={{ marginBottom: 10, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <input aria-label="Category name" style={inp} value={draft.name} maxLength={100} placeholder="Name" onChange={e => setDraft({ ...draft, name: e.target.value })} />
            <input aria-label="Colour" style={inp} value={draft.color} maxLength={7} placeholder="Colour, e.g. #1A2B3C (optional)" onChange={e => setDraft({ ...draft, color: e.target.value })} />
            <input aria-label="Description" style={{ ...inp, gridColumn: '1/-1' }} value={draft.description} maxLength={500} placeholder="Description (optional)" onChange={e => setDraft({ ...draft, description: e.target.value })} />
            <input aria-label="Order" style={inp} inputMode="numeric" value={draft.sortOrder} placeholder="Order (0 first)" onChange={e => setDraft({ ...draft, sortOrder: e.target.value })} />
            <label style={{ fontSize: 13, display: 'flex', gap: 6, alignItems: 'center' }}>
              <input type="checkbox" checked={draft.active} onChange={e => setDraft({ ...draft, active: e.target.checked })} /> Offered on new tickets
            </label>
          </div>
          <div style={{ display: 'flex', gap: 8, marginTop: 12 }}>
            <button style={btn} disabled={save.isPending} onClick={trySave}>{save.isPending ? 'Saving...' : 'Save'}</button>
            <button style={{ ...inp, cursor: 'pointer' }} onClick={() => { setDraft(null); setErr('') }}>Cancel</button>
          </div>
        </div>
      ) : (
        <button style={btn} onClick={() => { setErr(''); setDraft(blank) }}>Add a category</button>
      )}
    </div>
  )
}
