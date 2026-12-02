// Desk > Automation (DESK_ADMIN): rules that act on tickets when something happens, and a log of what they did.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus, Trash2, Workflow, X } from 'lucide-react'
import { apiClient } from '../../api/client'
import { toast, errorMessage } from '../../store/toast.store'
import Chip from '../../components/ui/Chip'
import { useCompanyUsers } from './UserPicker'
import { DButton, Field, Card, EmptyState, SkeletonRows, Intro, ConfirmDialog, statusTone } from './deskUi'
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

const unwrap = (r: any) => r.data?.data ?? r.data
const blank: AutomationDraft = { name: '', trigger: 'TICKET_CREATED', channel: '', ticketType: '', priority: '', categoryId: '', textContains: '', newStatus: '', actions: [{ type: 'ASSIGN_USER' }] }
const STATUSES = ['OPEN', 'IN_PROGRESS', 'WAITING_ON_CUSTOMER', 'WAITING_ON_THIRD_PARTY', 'RESOLVED', 'CLOSED']
const PRIORITIES = ['LOW', 'NORMAL', 'HIGH', 'URGENT']

export function DeskAutomationPanel() {
  const qc = useQueryClient()
  const users = useCompanyUsers()
  const [editing, setEditing] = useState<{ id: string | null; draft: AutomationDraft; active: boolean } | null>(null)
  const [err, setErr] = useState('')
  const [deleting, setDeleting] = useState<Rule | null>(null)
  const { data: rules = [], isLoading, error: rulesError } = useQuery<Rule[]>({ queryKey: ['desk-automation-rules'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/automation/rules')) ?? [] })
  const { data: runs = [], isLoading: runsLoading } = useQuery<Run[]>({ queryKey: ['desk-automation-runs'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/automation/runs')) ?? [] })
  const { data: teams = [] } = useQuery<Named[]>({ queryKey: ['desk-teams-simple'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/teams')) ?? [] })
  const { data: cats = [] } = useQuery<Named[]>({ queryKey: ['desk-categories'], queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/categories')) ?? [] })

  const save = useMutation({
    mutationFn: () => {
      const e = editing!, d = e.draft
      const body = { name: d.name.trim(), active: e.active, trigger: d.trigger, channel: d.channel || null, ticketType: d.ticketType || null, priority: d.priority || null,
        categoryId: d.categoryId || null, textContains: d.textContains.trim() || null, newStatus: d.newStatus || null, actions: d.actions }
      return e.id ? apiClient.put(`/api/v1/desk/automation/rules/${e.id}`, body) : apiClient.post('/api/v1/desk/automation/rules', body)
    },
    onSuccess: () => { toast.success(editing?.id ? 'Rule saved' : 'Rule added'); setEditing(null); setErr(''); qc.invalidateQueries({ queryKey: ['desk-automation-rules'] }) },
    onError: (e) => setErr(errorMessage(e, 'Could not save the rule.')),
  })
  const toggle = useMutation({
    mutationFn: (r: Rule) => apiClient.put(`/api/v1/desk/automation/rules/${r.id}`, { ...r, active: !r.active }),
    onSuccess: (_d, r) => { toast.success(r.active ? 'Rule switched off' : 'Rule switched on'); qc.invalidateQueries({ queryKey: ['desk-automation-rules'] }) },
    onError: (e) => toast.error(errorMessage(e, 'Could not change the rule.')),
  })
  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/desk/automation/rules/${id}`),
    onSuccess: () => { toast.success('Rule deleted'); setDeleting(null); qc.invalidateQueries({ queryKey: ['desk-automation-rules'] }) },
    onError: (e) => { toast.error(errorMessage(e, 'Could not delete the rule.')); setDeleting(null) },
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
  const patch = (p: Partial<AutomationDraft>) => setEditing(e => (e ? { ...e, draft: { ...e.draft, ...p } } : e))
  const setAction = (i: number, a: AutomationAction) => editing && patch({ actions: editing.draft.actions.map((x, j) => (j === i ? a : x)) })
  const forbidden = (rulesError as any)?.response?.status === 403

  return (
    <div style={{ maxWidth: 940 }} className="hf-dk-stack">
      <Intro>
        A rule runs when something happens to a ticket, if every condition you set matches, and then does its actions in order.
        Rules never touch confidential or closed tickets, and what a rule does never starts another rule.
      </Intro>

      {forbidden && <EmptyState title="Administrators only" text={errorMessage(rulesError)} />}
      {isLoading && <SkeletonRows />}
      {!isLoading && !forbidden && (<>
        {rules.map(r => (
          <div key={r.id} className="hf-dk-card" style={{ opacity: r.active ? 1 : 0.7 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, alignItems: 'flex-start', flexWrap: 'wrap' }}>
              <div style={{ minWidth: 0, flex: '1 1 320px' }}>
                <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                  <strong style={{ fontSize: 14 }}>{r.name}</strong>
                  <Chip tone={r.active ? 'ok' : 'neutral'}>{r.active ? 'On' : 'Off'}</Chip>
                </div>
                <div style={{ fontSize: 13, color: 'var(--hf-text-secondary)', marginTop: 6, lineHeight: 1.5 }}>
                  <strong>{triggerLabel(r.trigger)}</strong>, {conditionSummary({ ...r, hasCategory: !!r.categoryId })}
                </div>
                <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 2 }}>Then: {r.actions.map(actionText).join(', then ')}</div>
              </div>
              <div className="hf-dk-actions">
                <DButton size="sm" loading={toggle.isPending && toggle.variables?.id === r.id} onClick={() => toggle.mutate(r)}>{r.active ? 'Switch off' : 'Switch on'}</DButton>
                <DButton size="sm" aria-label={`Edit ${r.name}`} onClick={() => { setErr(''); setEditing({ id: r.id, active: r.active, draft: {
                  name: r.name, trigger: r.trigger, channel: r.channel ?? '', ticketType: r.ticketType ?? '', priority: r.priority ?? '', categoryId: r.categoryId ?? '',
                  textContains: r.textContains ?? '', newStatus: r.newStatus ?? '', actions: r.actions } }) }}><Pencil size={13} />Edit</DButton>
                <DButton size="sm" variant="ghost" aria-label={`Delete ${r.name}`} onClick={() => setDeleting(r)}><Trash2 size={13} /></DButton>
              </div>
            </div>
          </div>
        ))}
        {rules.length === 0 && !editing && (
          <EmptyState icon={<Workflow size={20} />} title="No rules yet" text="For example: when a ticket mentioning “printer” arrives, put it in the IT team and note it for the on-call agent."
            action={<DButton variant="primary" onClick={() => { setErr(''); setEditing({ id: null, active: true, draft: blank }) }}><Plus size={14} />Add a rule</DButton>} />
        )}
        {rules.length > 0 && !editing && <div><DButton variant="primary" onClick={() => { setErr(''); setEditing({ id: null, active: true, draft: blank }) }}><Plus size={14} />Add a rule</DButton></div>}
      </>)}

      {editing && (
        <Card title={editing.id ? 'Edit rule' : 'New rule'}>
          {err && <div role="alert" style={{ marginBottom: 12, padding: '8px 12px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
          <div className="hf-dk-grid2">
            <Field label="Rule name" htmlFor="au-name" wide><input id="au-name" className="hf-dk-field" maxLength={100} value={editing.draft.name} onChange={e => patch({ name: e.target.value })} autoFocus /></Field>
            <Field label="When" htmlFor="au-when" wide>
              <select id="au-when" className="hf-dk-field" value={editing.draft.trigger} onChange={e => patch({ trigger: e.target.value, newStatus: e.target.value === 'STATUS_CHANGED' ? editing.draft.newStatus : '' })}>
                {AUTOMATION_TRIGGERS.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}
              </select>
            </Field>
          </div>
          <h4 className="hf-dk-section" style={{ margin: '18px 0 8px' }}>If (leave blank to match any)</h4>
          <div className="hf-dk-grid2">
            <Field label="Channel" htmlFor="au-ch"><select id="au-ch" className="hf-dk-field" value={editing.draft.channel} onChange={e => patch({ channel: e.target.value })}>
              <option value="">Any channel</option><option value="HELPDESK">Helpdesk (customers)</option><option value="INTERNAL">Internal</option></select></Field>
            <Field label="Priority" htmlFor="au-pr"><select id="au-pr" className="hf-dk-field" value={editing.draft.priority} onChange={e => patch({ priority: e.target.value })}>
              <option value="">Any priority</option>{PRIORITIES.map(p => <option key={p} value={p}>{p.toLowerCase()}</option>)}</select></Field>
            <Field label="Category" htmlFor="au-cat"><select id="au-cat" className="hf-dk-field" value={editing.draft.categoryId} onChange={e => patch({ categoryId: e.target.value })}>
              <option value="">Any category</option>{cats.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select></Field>
            <Field label="Subject or description contains" htmlFor="au-txt"><input id="au-txt" className="hf-dk-field" maxLength={100} value={editing.draft.textContains} onChange={e => patch({ textContains: e.target.value })} /></Field>
            {editing.draft.trigger === 'STATUS_CHANGED' && (
              <Field label="New status" htmlFor="au-st"><select id="au-st" className="hf-dk-field" value={editing.draft.newStatus} onChange={e => patch({ newStatus: e.target.value })}>
                <option value="">Any new status</option>{STATUSES.map(s => <option key={s} value={s}>{s.toLowerCase().replace(/_/g, ' ')}</option>)}</select></Field>
            )}
          </div>
          <h4 className="hf-dk-section" style={{ margin: '18px 0 8px' }}>Then do</h4>
          <div className="hf-dk-stack">
            {editing.draft.actions.map((a, i) => (
              <div key={i} style={{ display: 'grid', gridTemplateColumns: 'minmax(160px, 220px) minmax(0, 1fr) auto', gap: 8, alignItems: 'center' }}>
                <select aria-label={`Action ${i + 1}`} className="hf-dk-field" value={a.type} onChange={e => setAction(i, { type: e.target.value })}>
                  {AUTOMATION_ACTIONS.map(x => <option key={x.value} value={x.value}>{x.label}</option>)}
                </select>
                {a.type === 'ASSIGN_USER' && <select aria-label="Person" className="hf-dk-field" value={a.userId ?? ''} onChange={e => setAction(i, { ...a, userId: e.target.value })}><option value="">Choose a person...</option>{users.map(u => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}</select>}
                {a.type === 'ASSIGN_TEAM' && <select aria-label="Team" className="hf-dk-field" value={a.teamId ?? ''} onChange={e => setAction(i, { ...a, teamId: e.target.value })}><option value="">Choose a team...</option>{teams.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}</select>}
                {a.type === 'SET_CATEGORY' && <select aria-label="New category" className="hf-dk-field" value={a.categoryId ?? ''} onChange={e => setAction(i, { ...a, categoryId: e.target.value })}><option value="">Choose a category...</option>{cats.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select>}
                {a.type === 'SET_PRIORITY' && <select aria-label="New priority" className="hf-dk-field" value={a.priority ?? ''} onChange={e => setAction(i, { ...a, priority: e.target.value })}><option value="">Choose a priority...</option>{PRIORITIES.map(p => <option key={p} value={p}>{p.toLowerCase()}</option>)}</select>}
                {a.type === 'ADD_NOTE' && <input aria-label="Note" className="hf-dk-field" maxLength={2000} placeholder="Internal note" value={a.text ?? ''} onChange={e => setAction(i, { ...a, text: e.target.value })} />}
                <DButton variant="ghost" size="sm" aria-label={`Remove action ${i + 1}`} onClick={() => patch({ actions: editing.draft.actions.filter((_, j) => j !== i) })}><X size={14} /></DButton>
              </div>
            ))}
            {editing.draft.actions.length < 5 && <div><DButton size="sm" onClick={() => patch({ actions: [...editing.draft.actions, { type: 'ADD_NOTE' }] })}><Plus size={13} />Add another action</DButton></div>}
          </div>
          <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 13, marginTop: 18, cursor: 'pointer' }}>
            <input type="checkbox" checked={editing.active} onChange={e => setEditing({ ...editing, active: e.target.checked })} /> Switched on
          </label>
          <div className="hf-dk-actions" style={{ marginTop: 16 }}>
            <DButton variant="primary" loading={save.isPending} onClick={trySave}>Save rule</DButton>
            <DButton variant="ghost" onClick={() => { setEditing(null); setErr('') }}>Cancel</DButton>
          </div>
        </Card>
      )}

      {!forbidden && (
        <Card title="What ran recently">
          {runsLoading && <SkeletonRows rows={2} height={32} />}
          {!runsLoading && runs.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Nothing has run yet.</div>}
          {runs.length > 0 && (
            <div className="hf-dk-tablewrap"><table className="hf-dk-table stack">
              <thead><tr><th>When</th><th>Rule</th><th>Ticket</th><th>Result</th></tr></thead>
              <tbody>{runs.map(r => (
                <tr key={r.id}>
                  <td style={{ whiteSpace: 'nowrap', color: 'var(--hf-text-muted)' }}>{new Date(r.createdAt).toLocaleString('en-ZA', { dateStyle: 'short', timeStyle: 'short' })}</td>
                  <td><strong>{r.ruleName}</strong>{r.detail && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{r.detail}</div>}</td>
                  <td><a href={`/desk/tickets/${r.ticketId}`} style={{ color: 'var(--hf-accent-text)', fontWeight: 600 }}>{r.ticketNumber ?? 'a ticket'}</a></td>
                  <td><Chip tone={statusTone(r.outcome)}>{outcomeLabel(r.outcome)}</Chip></td>
                </tr>))}
              </tbody>
            </table></div>
          )}
        </Card>
      )}

      {deleting && (
        <ConfirmDialog title={`Delete "${deleting.name}"?`} message="The rule stops running straight away. Its past runs stay in the log." confirmLabel="Delete rule"
          danger busy={remove.isPending} onConfirm={() => remove.mutate(deleting.id)} onCancel={() => setDeleting(null)} />
      )}
    </div>
  )
}
