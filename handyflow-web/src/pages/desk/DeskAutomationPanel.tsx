// Desk > Automation (DESK_ADMIN): rules that act on tickets when something happens, and a log of what they did.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { useCompanyUsers } from './UserPicker'
import {
  AUTOMATION_TRIGGERS, AUTOMATION_ACTIONS, triggerLabel, validateAutomation, conditionSummary, outcomeLabel,
  type AutomationAction, type AutomationDraft,
} from './desk.logic'

interface Rule {
  id: string; name: string; active: boolean; sortOrder: number; trigger: string; channel: string | null; ticketType: string | null
  priority: string | null; categoryId: string | null; textContains: string | null; newStatus: string | null; actions: AutomationAction[]
}
interface Run { id: string; ruleName: string; ticketId: string; ticketNumber: string | null; trigger: string; outcome: string; detail: string | null; createdAt: string }
interface Named { id: string; name: string }

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '14px 18px', marginBottom: 10 }
const inp: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)', width: '100%', boxSizing: 'border-box' }
const btn: React.CSSProperties = { padding: '8px 14px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }
const ghost: React.CSSProperties = { padding: '8px 14px', borderRadius: 8, border: '1.5px solid var(--hf-border)', background: 'var(--hf-surface)', fontSize: 13, cursor: 'pointer' }
const unwrap = (r: any) => r.data?.data ?? r.data

const blank: AutomationDraft = { name: '', trigger: 'TICKET_CREATED', channel: '', ticketType: '', priority: '', categoryId: '', textContains: '', newStatus: '', actions: [{ type: 'ASSIGN_USER' }] }
const STATUSES = ['OPEN', 'IN_PROGRESS', 'WAITING_ON_CUSTOMER', 'WAITING_ON_THIRD_PARTY', 'RESOLVED', 'CLOSED']

export function DeskAutomationPanel() {
  const qc = useQueryClient()
  const users = useCompanyUsers()
  const [editing, setEditing] = useState<{ id: string | null; draft: AutomationDraft; active: boolean } | null>(null)
  const [err, setErr] = useState('')
  const { data: rules = [], error: rulesError } = useQuery<Rule[]>({ queryKey: ['desk-automation-rules'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/automation/rules')) ?? [] })
  const { data: runs = [] } = useQuery<Run[]>({ queryKey: ['desk-automation-runs'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/automation/runs')) ?? [] })
  const { data: teams = [] } = useQuery<Named[]>({ queryKey: ['desk-teams-simple'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/teams')) ?? [] })
  const { data: cats = [] } = useQuery<Named[]>({ queryKey: ['desk-categories'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/categories')) ?? [] })

  const save = useMutation({
    mutationFn: () => {
      const e = editing!, d = e.draft
      const body = { name: d.name.trim(), active: e.active, trigger: d.trigger, channel: d.channel || null, ticketType: d.ticketType || null, priority: d.priority || null,
        categoryId: d.categoryId || null, textContains: d.textContains.trim() || null, newStatus: d.newStatus || null, actions: d.actions }
      return e.id ? apiClient.put(`/api/v1/desk/automation/rules/${e.id}`, body) : apiClient.post('/api/v1/desk/automation/rules', body)
    },
    onSuccess: () => { setEditing(null); setErr(''); qc.invalidateQueries({ queryKey: ['desk-automation-rules'] }) },
    onError: (e: any) => setErr(e?.response?.data?.message ?? 'Could not save the rule.'),
  })
  const toggle = useMutation({
    mutationFn: (r: Rule) => apiClient.put(`/api/v1/desk/automation/rules/${r.id}`, { ...r, active: !r.active }),
    onSuccess: () => { setErr(''); qc.invalidateQueries({ queryKey: ['desk-automation-rules'] }) },
    onError: (e: any) => setErr(e?.response?.data?.message ?? 'Could not change the rule.'),
  })
  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/desk/automation/rules/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['desk-automation-rules'] }),
  })

  const nameOf = (list: Named[], id?: string | null) => list.find(x => x.id === id)?.name ?? 'unknown'
  const userName = (id?: string | null) => { const u = users.find(x => x.id === id); return u ? `${u.firstName} ${u.lastName}` : 'unknown' }
  const actionText = (a: AutomationAction) => {
    switch (a.type) {
      case 'ASSIGN_USER': return `assign to ${userName(a.userId)}`
      case 'ASSIGN_TEAM': return `put in team ${nameOf(teams, a.teamId)}`
      case 'SET_CATEGORY': return `set category ${nameOf(cats, a.categoryId)}`
      case 'SET_PRIORITY': return `set priority ${(a.priority ?? '').toLowerCase()}`
      default: return `add the note "${a.text}"`
    }
  }
  const trySave = () => {
    if (!editing) return
    const p = validateAutomation(editing.draft)
    if (p) { setErr(p); return }
    setErr(''); save.mutate()
  }
  const setAction = (i: number, a: AutomationAction) => editing && setEditing({ ...editing, draft: { ...editing.draft, actions: editing.draft.actions.map((x, j) => (j === i ? a : x)) } })

  return (
    <div style={{ maxWidth: 900 }}>
      <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 0 }}>
        A rule runs when something happens to a ticket, if every condition you set matches, and then does the actions in order.
        Rules never touch confidential or closed tickets, and what a rule does never starts another rule.
      </p>
      {err && !editing && <div role="alert" style={{ ...box, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
      {(rulesError as any)?.response?.status === 403 && <div role="alert" style={{ ...box, color: 'var(--hf-danger-text)', fontSize: 13 }}>You need to be a Desk administrator to manage rules.</div>}
      {rules.map(r => (
        <div key={r.id} style={{ ...box, opacity: r.active ? 1 : 0.65 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: 10, alignItems: 'center' }}>
            <div>
              <strong>{r.name}</strong>{!r.active && <span style={{ marginLeft: 8, fontSize: 11, color: 'var(--hf-text-faint)' }}>switched off</span>}
              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 3 }}>
                {triggerLabel(r.trigger)}, {conditionSummary({ ...r, hasCategory: !!r.categoryId })}: {r.actions.map(actionText).join(', then ')}
              </div>
            </div>
            <div style={{ display: 'flex', gap: 6 }}>
              <button style={ghost} disabled={toggle.isPending} onClick={() => toggle.mutate(r)}>{r.active ? 'Switch off' : 'Switch on'}</button>
              <button style={ghost} onClick={() => { setErr(''); setEditing({ id: r.id, active: r.active, draft: {
                name: r.name, trigger: r.trigger, channel: r.channel ?? '', ticketType: r.ticketType ?? '', priority: r.priority ?? '', categoryId: r.categoryId ?? '',
                textContains: r.textContains ?? '', newStatus: r.newStatus ?? '', actions: r.actions } }) }}>Edit</button>
              <button style={ghost} onClick={() => { if (window.confirm(`Delete the rule "${r.name}"? Its history stays in the log.`)) remove.mutate(r.id) }}>Delete</button>
            </div>
          </div>
        </div>
      ))}
      {rules.length === 0 && !editing && <div style={{ ...box, fontSize: 13, color: 'var(--hf-text-muted)' }}>No rules yet.</div>}

      {editing ? (
        <div style={box}>
          {err && <div role="alert" style={{ marginBottom: 10, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <input aria-label="Rule name" style={{ ...inp, gridColumn: '1/-1' }} maxLength={100} placeholder="Rule name" value={editing.draft.name}
              onChange={e => setEditing({ ...editing, draft: { ...editing.draft, name: e.target.value } })} />
            <select aria-label="When" style={{ ...inp, gridColumn: '1/-1' }} value={editing.draft.trigger}
              onChange={e => setEditing({ ...editing, draft: { ...editing.draft, trigger: e.target.value, newStatus: e.target.value === 'STATUS_CHANGED' ? editing.draft.newStatus : '' } })}>
              {AUTOMATION_TRIGGERS.map(t => <option key={t.value} value={t.value}>When: {t.label}</option>)}
            </select>
            <select aria-label="Channel" style={inp} value={editing.draft.channel} onChange={e => setEditing({ ...editing, draft: { ...editing.draft, channel: e.target.value } })}>
              <option value="">Any channel</option><option value="HELPDESK">Helpdesk (customers)</option><option value="INTERNAL">Internal</option>
            </select>
            <select aria-label="Priority" style={inp} value={editing.draft.priority} onChange={e => setEditing({ ...editing, draft: { ...editing.draft, priority: e.target.value } })}>
              <option value="">Any priority</option>{['LOW', 'NORMAL', 'HIGH', 'URGENT'].map(p => <option key={p} value={p}>{p.toLowerCase()}</option>)}
            </select>
            <select aria-label="Category" style={inp} value={editing.draft.categoryId} onChange={e => setEditing({ ...editing, draft: { ...editing.draft, categoryId: e.target.value } })}>
              <option value="">Any category</option>{cats.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
            <input aria-label="Text contains" style={inp} maxLength={100} placeholder="Subject or description contains (optional)" value={editing.draft.textContains}
              onChange={e => setEditing({ ...editing, draft: { ...editing.draft, textContains: e.target.value } })} />
            {editing.draft.trigger === 'STATUS_CHANGED' && (
              <select aria-label="New status" style={inp} value={editing.draft.newStatus} onChange={e => setEditing({ ...editing, draft: { ...editing.draft, newStatus: e.target.value } })}>
                <option value="">Any new status</option>{STATUSES.map(s => <option key={s} value={s}>{s.toLowerCase().replace(/_/g, ' ')}</option>)}
              </select>
            )}
          </div>
          <div style={{ marginTop: 14, fontSize: 12, fontWeight: 700, color: 'var(--hf-text-faint)' }}>THEN</div>
          {editing.draft.actions.map((a, i) => (
            <div key={i} style={{ display: 'grid', gridTemplateColumns: '200px 1fr auto', gap: 8, marginTop: 8 }}>
              <select aria-label={`Action ${i + 1}`} style={inp} value={a.type} onChange={e => setAction(i, { type: e.target.value })}>
                {AUTOMATION_ACTIONS.map(x => <option key={x.value} value={x.value}>{x.label}</option>)}
              </select>
              {a.type === 'ASSIGN_USER' && <select aria-label="Person" style={inp} value={a.userId ?? ''} onChange={e => setAction(i, { ...a, userId: e.target.value })}><option value="">Choose...</option>{users.map(u => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}</select>}
              {a.type === 'ASSIGN_TEAM' && <select aria-label="Team" style={inp} value={a.teamId ?? ''} onChange={e => setAction(i, { ...a, teamId: e.target.value })}><option value="">Choose...</option>{teams.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}</select>}
              {a.type === 'SET_CATEGORY' && <select aria-label="New category" style={inp} value={a.categoryId ?? ''} onChange={e => setAction(i, { ...a, categoryId: e.target.value })}><option value="">Choose...</option>{cats.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select>}
              {a.type === 'SET_PRIORITY' && <select aria-label="New priority" style={inp} value={a.priority ?? ''} onChange={e => setAction(i, { ...a, priority: e.target.value })}><option value="">Choose...</option>{['LOW', 'NORMAL', 'HIGH', 'URGENT'].map(p => <option key={p} value={p}>{p.toLowerCase()}</option>)}</select>}
              {a.type === 'ADD_NOTE' && <input aria-label="Note" style={inp} maxLength={2000} placeholder="Internal note" value={a.text ?? ''} onChange={e => setAction(i, { ...a, text: e.target.value })} />}
              <button style={ghost} aria-label={`Remove action ${i + 1}`} onClick={() => setEditing({ ...editing, draft: { ...editing.draft, actions: editing.draft.actions.filter((_, j) => j !== i) } })}>Remove</button>
            </div>
          ))}
          {editing.draft.actions.length < 5 && <button style={{ ...ghost, marginTop: 10 }} onClick={() => setEditing({ ...editing, draft: { ...editing.draft, actions: [...editing.draft.actions, { type: 'ADD_NOTE' }] } })}>Add another action</button>}
          <label style={{ display: 'flex', gap: 6, alignItems: 'center', fontSize: 13, marginTop: 12 }}>
            <input type="checkbox" checked={editing.active} onChange={e => setEditing({ ...editing, active: e.target.checked })} /> Switched on
          </label>
          <div style={{ display: 'flex', gap: 8, marginTop: 12 }}>
            <button style={btn} disabled={save.isPending} onClick={trySave}>{save.isPending ? 'Saving...' : 'Save rule'}</button>
            <button style={ghost} onClick={() => { setEditing(null); setErr('') }}>Cancel</button>
          </div>
        </div>
      ) : (
        <button style={btn} onClick={() => { setErr(''); setEditing({ id: null, active: true, draft: blank }) }}>Add a rule</button>
      )}

      <h3 style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em', margin: '24px 0 8px' }}>What ran recently</h3>
      <div style={box}>
        {runs.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Nothing has run yet.</div>}
        {runs.map(r => (
          <div key={r.id} style={{ display: 'grid', gridTemplateColumns: '150px 1fr 90px', gap: 8, fontSize: 12, padding: '5px 0', borderBottom: '1px solid var(--hf-border-subtle)' }}>
            <span style={{ color: 'var(--hf-text-faint)' }}>{new Date(r.createdAt).toLocaleString('en-ZA', { dateStyle: 'short', timeStyle: 'short' })}</span>
            <span><strong>{r.ruleName}</strong> on <a href={`/desk/tickets/${r.ticketId}`}>{r.ticketNumber ?? 'a ticket'}</a>{r.detail ? ` - ${r.detail}` : ''}</span>
            <span style={{ textAlign: 'right', fontWeight: 700, color: r.outcome === 'OK' ? 'var(--hf-success-text-strong)' : 'var(--hf-danger-text)' }}>{outcomeLabel(r.outcome)}</span>
          </div>
        ))}
      </div>
    </div>
  )
}
