// Desk > Categories (DESK_ADMIN): the list tickets are filed under. Categories can be renamed, recoloured, reordered or switched off.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus, Tags } from 'lucide-react'
import { apiClient } from '../../api/client'
import { toast, errorMessage } from '../../store/toast.store'
import Chip from '../../components/ui/Chip'
import { DButton, Field, Card, EmptyState, SkeletonRows, Intro } from './deskUi'
import { validateCategory, categoryUsage } from './desk.logic'

interface Cat { id: string; name: string; description: string | null; color: string | null; sortOrder: number; active: boolean; ticketCount: number }
interface Draft { id: string | null; name: string; description: string; color: string; sortOrder: string; active: boolean }

const blank: Draft = { id: null, name: '', description: '', color: '', sortOrder: '0', active: true }
const COLOUR_OK = /^#[0-9a-fA-F]{6}$/

export function DeskCategoriesPanel() {
  const qc = useQueryClient()
  const [draft, setDraft] = useState<Draft | null>(null)
  const [err, setErr] = useState('')
  const { data: cats = [], isLoading } = useQuery<Cat[]>({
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
      toast.success(draft?.id ? 'Category saved' : 'Category added')
      setDraft(null); setErr('')
      qc.invalidateQueries({ queryKey: ['desk-categories-all'] }); qc.invalidateQueries({ queryKey: ['desk-categories'] })
    },
    onError: (e) => setErr(errorMessage(e, 'Could not save the category.')),
  })
  const trySave = () => {
    if (!draft) return
    const problem = validateCategory(draft.name, draft.color, Number(draft.sortOrder))
    if (problem) { setErr(problem); return }
    setErr(''); save.mutate()
  }
  const set = (p: Partial<Draft>) => setDraft(d => (d ? { ...d, ...p } : d))
  const start = (d: Draft) => { setErr(''); setDraft(d) }

  return (
    <div style={{ maxWidth: 780 }} className="hf-dk-stack">
      <Intro>Categories help sort tickets and reports. Switching a category off stops it being offered on new tickets; tickets already filed under it keep it.</Intro>
      {isLoading && <SkeletonRows />}
      {cats.map(c => (
        <div key={c.id} className="hf-dk-card" style={{ opacity: c.active ? 1 : 0.7, display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12 }}>
          <div style={{ display: 'flex', gap: 12, alignItems: 'center', minWidth: 0 }}>
            <span aria-hidden style={{ width: 14, height: 14, borderRadius: '50%', flexShrink: 0, background: c.color ?? 'var(--hf-border-strong)' }} />
            <div style={{ minWidth: 0 }}>
              <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}><strong style={{ fontSize: 14 }}>{c.name}</strong>{!c.active && <Chip>Off</Chip>}</div>
              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 2 }}>{c.description ? `${c.description} · ` : ''}{categoryUsage(c.ticketCount)}</div>
            </div>
          </div>
          <DButton size="sm" aria-label={`Edit ${c.name}`}
            onClick={() => start({ id: c.id, name: c.name, description: c.description ?? '', color: c.color ?? '', sortOrder: String(c.sortOrder), active: c.active })}><Pencil size={13} />Edit</DButton>
        </div>
      ))}
      {!isLoading && cats.length === 0 && !draft && (
        <EmptyState icon={<Tags size={20} />} title="No categories yet" text="Add the groups your tickets usually fall into, such as Hardware, Access or Billing."
          action={<DButton variant="primary" onClick={() => start(blank)}><Plus size={14} />Add a category</DButton>} />
      )}
      {draft ? (
        <Card title={draft.id ? 'Edit category' : 'New category'}>
          {err && <div role="alert" style={{ marginBottom: 12, padding: '8px 12px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
          <div className="hf-dk-grid2">
            <Field label="Name" htmlFor="cat-name"><input id="cat-name" className="hf-dk-field" value={draft.name} maxLength={100} onChange={e => set({ name: e.target.value })} autoFocus /></Field>
            <Field label="Colour" htmlFor="cat-colour" hint="Optional. For example #1A2B3C.">
              <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                <input id="cat-colour" className="hf-dk-field" value={draft.color} maxLength={7} placeholder="#1A2B3C" onChange={e => set({ color: e.target.value })} />
                <span aria-hidden style={{ width: 28, height: 28, borderRadius: 8, flexShrink: 0, border: '1px solid var(--hf-border)', background: COLOUR_OK.test(draft.color.trim()) ? draft.color.trim() : 'var(--hf-surface-sunken)' }} />
              </div>
            </Field>
            <Field label="Description" htmlFor="cat-desc" wide><input id="cat-desc" className="hf-dk-field" value={draft.description} maxLength={500} onChange={e => set({ description: e.target.value })} /></Field>
            <Field label="Order" htmlFor="cat-order" hint="0 is shown first."><input id="cat-order" className="hf-dk-field" inputMode="numeric" value={draft.sortOrder} onChange={e => set({ sortOrder: e.target.value })} /></Field>
            <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 13, alignSelf: 'center', cursor: 'pointer' }}>
              <input type="checkbox" checked={draft.active} onChange={e => set({ active: e.target.checked })} /> Offered on new tickets
            </label>
          </div>
          <div className="hf-dk-actions" style={{ marginTop: 16 }}>
            <DButton variant="primary" loading={save.isPending} onClick={trySave}>Save</DButton>
            <DButton variant="ghost" onClick={() => { setDraft(null); setErr('') }}>Cancel</DButton>
          </div>
        </Card>
      ) : cats.length > 0 && <div><DButton variant="primary" onClick={() => start(blank)}><Plus size={14} />Add a category</DButton></div>}
    </div>
  )
}
