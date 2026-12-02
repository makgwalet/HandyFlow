// Desk > Service catalogue: what can be requested, the form for each item, and who approves it.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, Plus, Trash2, X } from 'lucide-react'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { CatalogueRequestForm, type RequestBody } from './CatalogueRequestForm'
import {
  LEVELS, FIELD_TYPE_LABELS, TYPE_LABELS, levelLabel, typeLabel, keyFromLabel, validateItemDraft, portalCatalogueUrl,
  type CatalogueItem, type CatalogueField,
} from './desk.logic'

interface Staff { id: string; firstName?: string; lastName?: string; email?: string }
interface Draft {
  id: string | null; name: string; description: string; ticketType: string; impact: string; urgency: string
  requiresApproval: boolean; approverId: string; portalVisible: boolean; active: boolean; sortOrder: number
  form: CatalogueField[]; optionText: Record<string, string>
}

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '16px 20px', marginBottom: 14 }
const inp: React.CSSProperties = { width: '100%', padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', fontFamily: 'inherit' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 11, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 5 }
const btnP: React.CSSProperties = { padding: '9px 16px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }
const btnS: React.CSSProperties = { padding: '8px 12px', borderRadius: 8, border: '1.5px solid var(--hf-border)', background: 'var(--hf-surface)', fontSize: 13, cursor: 'pointer', color: 'var(--hf-text-secondary)' }
const chip: React.CSSProperties = { fontSize: 11, fontWeight: 600, padding: '2px 8px', borderRadius: 10, background: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)' }

const blank = (): Draft => ({ id: null, name: '', description: '', ticketType: 'SERVICE_REQUEST', impact: 'MEDIUM', urgency: 'MEDIUM',
  requiresApproval: false, approverId: '', portalVisible: false, active: true, sortOrder: 0, form: [], optionText: {} })

const fromItem = (i: CatalogueItem): Draft => ({
  id: i.id, name: i.name, description: i.description ?? '', ticketType: i.ticketType, impact: i.impact, urgency: i.urgency,
  requiresApproval: i.requiresApproval, approverId: i.approverId ?? '', portalVisible: i.portalVisible, active: i.active,
  sortOrder: i.sortOrder, form: i.form, optionText: Object.fromEntries(i.form.map(f => [f.key, (f.options ?? []).join('\n')])),
})

const msgOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

export function DeskCataloguePanel() {
  const qc = useQueryClient()
  const mayAdmin = usePermission('DESK_ADMIN')
  const mayManage = usePermission('DESK_MANAGE')
  const [draft, setDraft] = useState<Draft | null>(null)
  const [requesting, setRequesting] = useState<CatalogueItem | null>(null)
  const [done, setDone] = useState('')
  const [err, setErr] = useState('')

  const { data: items = [] } = useQuery<CatalogueItem[]>({
    queryKey: ['desk-catalogue'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/catalogue', { params: { includeInactive: mayAdmin } }); return r.data?.data ?? r.data },
  })
  const { data: settings } = useQuery<{ ticketTypes: string[]; portalSlug: string | null }>({
    queryKey: ['desk-settings'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/settings'); return r.data?.data ?? r.data },
    enabled: mayAdmin,
  })
  const { data: staff = [] } = useQuery<Staff[]>({
    queryKey: ['desk-catalogue-staff'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/identity/users', { params: { size: 200 } }); const d = r.data?.data ?? r.data; return (Array.isArray(d) ? d : d?.content ?? []) as Staff[] },
    enabled: mayAdmin,
  })

  const save = useMutation({
    mutationFn: async (d: Draft) => {
      const body = {
        name: d.name.trim(), description: d.description.trim() || null, ticketType: d.ticketType, impact: d.impact, urgency: d.urgency,
        form: d.form.map(f => ({ ...f, label: f.label.trim(), options: f.type === 'SELECT' ? (d.optionText[f.key] ?? '').split('\n').map(s => s.trim()).filter(Boolean) : null })),
        requiresApproval: d.requiresApproval, approverId: d.requiresApproval ? d.approverId : null,
        portalVisible: d.portalVisible, active: d.active, sortOrder: d.sortOrder,
      }
      return d.id ? apiClient.put(`/api/v1/desk/catalogue/${d.id}`, body) : apiClient.post('/api/v1/desk/catalogue', body)
    },
    onSuccess: () => { setDraft(null); setErr(''); qc.invalidateQueries({ queryKey: ['desk-catalogue'] }) },
    onError: (e: any) => setErr(msgOf(e, 'Could not save the item.')),
  })

  const raise = useMutation({
    mutationFn: async (v: { item: CatalogueItem; body: RequestBody }) => {
      const r = await apiClient.post(`/api/v1/desk/catalogue/${v.item.id}/request`, v.body)
      return r.data?.data ?? r.data
    },
    onSuccess: (t: any) => {
      setRequesting(null); setErr('')
      setDone(`Request ${t.ticketNumber} raised${t.approvalStatus === 'PENDING' ? ' and sent for approval' : ''}.`)
      qc.invalidateQueries({ queryKey: ['desk-tickets'] }); qc.invalidateQueries({ queryKey: ['desk-approvals'] })
    },
    onError: (e: any) => setErr(msgOf(e, 'Could not raise the request.')),
  })

  const trySave = () => {
    if (!draft) return
    const form = draft.form.map(f => ({ ...f, options: f.type === 'SELECT' ? (draft.optionText[f.key] ?? '').split('\n').map(s => s.trim()).filter(Boolean) : null }))
    const problem = validateItemDraft({ name: draft.name, requiresApproval: draft.requiresApproval, approverId: draft.approverId || null, form })
    if (problem) { setErr(problem); return }
    setErr(''); save.mutate(draft)
  }

  const setField = (i: number, p: Partial<CatalogueField>) => setDraft(d => d && ({ ...d, form: d.form.map((f, j) => (j === i ? { ...f, ...p } : f)) }))
  const addField = () => setDraft(d => d && ({ ...d, form: [...d.form, { key: keyFromLabel('Question', d.form.map(f => f.key)), label: '', type: 'TEXT', required: false }] }))
  const moveField = (i: number, by: number) => setDraft(d => {
    if (!d) return d
    const j = i + by
    if (j < 0 || j >= d.form.length) return d
    const form = [...d.form]; [form[i], form[j]] = [form[j], form[i]]
    return { ...d, form }
  })
  const dropField = (i: number) => setDraft(d => d && ({ ...d, form: d.form.filter((_, j) => j !== i) }))
  // A new question's key is made from its label the first time the label is typed.
  const labelField = (i: number, label: string) => setDraft(d => {
    if (!d) return d
    const f = d.form[i]
    const others = d.form.filter((_, j) => j !== i).map(x => x.key)
    const key = /^question(_\d+)?$/.test(f.key) && label.trim() ? keyFromLabel(label, others) : f.key
    const optionText = key !== f.key ? { ...d.optionText, [key]: d.optionText[f.key] ?? '' } : d.optionText
    return { ...d, optionText, form: d.form.map((x, j) => (j === i ? { ...x, label, key } : x)) }
  })

  const portalUrl = portalCatalogueUrl(window.location.origin, settings?.portalSlug)

  return (
    <div style={{ maxWidth: 820 }}>
      {done && <div role="status" style={{ ...box, background: 'var(--hf-success-soft)', color: 'var(--hf-success-text-strong)', padding: '10px 16px' }}>{done}</div>}
      {err && !draft && !requesting && <div role="alert" style={{ ...box, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', padding: '10px 16px' }}>{err}</div>}

      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14, gap: 12 }}>
        <p style={{ margin: 0, fontSize: 13, color: 'var(--hf-text-muted)' }}>
          Standard things people can ask for. Each request becomes a ticket with the form answers in it, and can need an approver's yes first.
          {portalUrl && <> Customer page: <code style={{ fontSize: 12 }}>{portalUrl}</code></>}
        </p>
        {mayAdmin && <button style={btnP} onClick={() => { setDraft(blank()); setErr(''); setDone('') }}><Plus size={13} style={{ verticalAlign: -2 }} /> New item</button>}
      </div>

      {items.length === 0 && <div style={{ ...box, textAlign: 'center', color: 'var(--hf-text-muted)', fontSize: 14 }}>No catalogue items yet.</div>}
      {items.map(i => (
        <div key={i.id} style={{ ...box, opacity: i.active ? 1 : 0.6 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12 }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: 15 }}>{i.name}</div>
              {i.description && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 3 }}>{i.description}</div>}
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginTop: 8 }}>
                <span style={chip}>{typeLabel(i.ticketType)}</span>
                <span style={chip}>{i.form.length} question{i.form.length === 1 ? '' : 's'}</span>
                {i.requiresApproval && <span style={chip}>Approval: {i.approverName ?? 'set'}</span>}
                {i.portalVisible && <span style={chip}>On customer page</span>}
                {!i.active && <span style={chip}>Retired</span>}
              </div>
            </div>
            <div style={{ display: 'flex', gap: 8, alignItems: 'flex-start' }}>
              {mayManage && i.active && <button style={btnS} onClick={() => { setRequesting(i); setErr(''); setDone('') }}>Raise request</button>}
              {mayAdmin && <button style={btnS} onClick={() => { setDraft(fromItem(i)); setErr(''); setDone('') }}>Edit</button>}
            </div>
          </div>
        </div>
      ))}

      {requesting && (
        <div role="dialog" aria-label="Raise request" style={{ position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.4)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 50 }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 14, padding: 24, width: 560, maxHeight: '88vh', overflow: 'auto' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 14 }}>
              <h3 style={{ margin: 0, fontSize: 17 }}>{requesting.name}</h3>
              <button aria-label="Close" style={{ ...btnS, padding: 6 }} onClick={() => setRequesting(null)}><X size={14} /></button>
            </div>
            {requesting.requiresApproval && <p style={{ margin: '0 0 14px', fontSize: 13, color: 'var(--hf-text-muted)' }}>This request needs approval from {requesting.approverName ?? 'the approver'} before work starts.</p>}
            <CatalogueRequestForm form={requesting.form} pending={raise.isPending} serverError={err} nameLabel="Requested for"
              onSubmit={body => raise.mutate({ item: requesting, body })} />
          </div>
        </div>
      )}

      {draft && (
        <div role="dialog" aria-label="Catalogue item" style={{ position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.4)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 50 }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 14, padding: 24, width: 680, maxHeight: '90vh', overflow: 'auto' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 14 }}>
              <h3 style={{ margin: 0, fontSize: 17 }}>{draft.id ? 'Edit item' : 'New item'}</h3>
              <button aria-label="Close" style={{ ...btnS, padding: 6 }} onClick={() => setDraft(null)}><X size={14} /></button>
            </div>
            <div style={{ marginBottom: 12 }}><label style={lbl} htmlFor="ci-name">Name *</label>
              <input id="ci-name" style={inp} value={draft.name} maxLength={150} onChange={e => setDraft({ ...draft, name: e.target.value })} /></div>
            <div style={{ marginBottom: 12 }}><label style={lbl} htmlFor="ci-desc">Description</label>
              <textarea id="ci-desc" style={{ ...inp, minHeight: 56 }} value={draft.description} maxLength={1000} onChange={e => setDraft({ ...draft, description: e.target.value })} /></div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 12, marginBottom: 12 }}>
              <div><label style={lbl} htmlFor="ci-type">Ticket type</label>
                <select id="ci-type" style={inp} value={draft.ticketType} onChange={e => setDraft({ ...draft, ticketType: e.target.value })}>
                  {(settings?.ticketTypes ?? Object.keys(TYPE_LABELS)).map(t => <option key={t} value={t}>{typeLabel(t)}</option>)}
                </select></div>
              <div><label style={lbl} htmlFor="ci-impact">Impact</label>
                <select id="ci-impact" style={inp} value={draft.impact} onChange={e => setDraft({ ...draft, impact: e.target.value })}>
                  {LEVELS.map(l => <option key={l} value={l}>{levelLabel(l)}</option>)}</select></div>
              <div><label style={lbl} htmlFor="ci-urg">Urgency</label>
                <select id="ci-urg" style={inp} value={draft.urgency} onChange={e => setDraft({ ...draft, urgency: e.target.value })}>
                  {LEVELS.map(l => <option key={l} value={l}>{levelLabel(l)}</option>)}</select></div>
            </div>
            <div style={{ display: 'flex', gap: 18, flexWrap: 'wrap', marginBottom: 12, fontSize: 13 }}>
              <label><input type="checkbox" checked={draft.requiresApproval} onChange={e => setDraft({ ...draft, requiresApproval: e.target.checked })} /> Needs approval</label>
              <label><input type="checkbox" checked={draft.portalVisible} onChange={e => setDraft({ ...draft, portalVisible: e.target.checked })} /> Show on the customer page</label>
              <label><input type="checkbox" checked={draft.active} onChange={e => setDraft({ ...draft, active: e.target.checked })} /> Available</label>
            </div>
            {draft.requiresApproval && (
              <div style={{ marginBottom: 12 }}><label style={lbl} htmlFor="ci-approver">Approver *</label>
                <select id="ci-approver" style={inp} value={draft.approverId} onChange={e => setDraft({ ...draft, approverId: e.target.value })}>
                  <option value="">Choose a person...</option>
                  {staff.map(s => <option key={s.id} value={s.id}>{`${s.firstName ?? ''} ${s.lastName ?? ''}`.trim() || s.email || s.id}</option>)}
                </select></div>
            )}
            <div style={{ marginBottom: 12, width: 120 }}><label style={lbl} htmlFor="ci-sort">Order</label>
              <input id="ci-sort" type="number" style={inp} value={draft.sortOrder} onChange={e => setDraft({ ...draft, sortOrder: Number(e.target.value) || 0 })} /></div>

            <div style={{ fontWeight: 700, fontSize: 13, margin: '16px 0 8px' }}>Form questions</div>
            {draft.form.map((f, i) => (
              <div key={i} style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: 12, marginBottom: 10 }}>
                <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr auto', gap: 10, alignItems: 'end' }}>
                  <div><label style={lbl}>Question</label>
                    <input aria-label={`Question ${i + 1}`} style={inp} value={f.label} maxLength={100} onChange={e => labelField(i, e.target.value)} /></div>
                  <div><label style={lbl}>Answer type</label>
                    <select aria-label={`Type of question ${i + 1}`} style={inp} value={f.type} onChange={e => setField(i, { type: e.target.value })}>
                      {Object.entries(FIELD_TYPE_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
                  <div style={{ display: 'flex', gap: 4 }}>
                    <button aria-label="Move up" style={{ ...btnS, padding: 6 }} onClick={() => moveField(i, -1)}><ArrowUp size={13} /></button>
                    <button aria-label="Move down" style={{ ...btnS, padding: 6 }} onClick={() => moveField(i, 1)}><ArrowDown size={13} /></button>
                    <button aria-label="Remove question" style={{ ...btnS, padding: 6 }} onClick={() => dropField(i)}><Trash2 size={13} /></button>
                  </div>
                </div>
                <label style={{ display: 'block', marginTop: 8, fontSize: 13 }}><input type="checkbox" checked={f.required} onChange={e => setField(i, { required: e.target.checked })} /> Required</label>
                {f.type === 'SELECT' && (
                  <div style={{ marginTop: 8 }}><label style={lbl}>Choices (one per line)</label>
                    <textarea aria-label={`Choices for question ${i + 1}`} style={{ ...inp, minHeight: 70 }} value={draft.optionText[f.key] ?? ''}
                      onChange={e => setDraft({ ...draft, optionText: { ...draft.optionText, [f.key]: e.target.value } })} /></div>
                )}
              </div>
            ))}
            <button style={btnS} onClick={addField} disabled={draft.form.length >= 20}><Plus size={12} style={{ verticalAlign: -2 }} /> Add question</button>

            {err && <div role="alert" style={{ marginTop: 14, padding: '10px 14px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
            <div style={{ display: 'flex', gap: 10, marginTop: 18 }}>
              <button style={{ ...btnP, opacity: save.isPending ? 0.6 : 1 }} disabled={save.isPending} onClick={trySave}>Save item</button>
              <button style={btnS} onClick={() => setDraft(null)}>Cancel</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
