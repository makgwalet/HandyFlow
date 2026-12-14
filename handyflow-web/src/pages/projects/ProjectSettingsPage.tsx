// src/pages/projects/ProjectSettingsPage.tsx
// Projects > Settings: who can see which projects, and the company's plan and what it has used. Anyone with Projects access can
// look; only a Projects administrator can change the visibility choice.
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { toast } from '../../store/toast.store'
import { Btn, Empty, ErrorLine, Pill, SectionTitle, card, fail, muted, one } from './tabs/pmKit'
import { useConfirm } from './useConfirm'
import { STATUS_WORDS, WEEK, limitText, percentUsed, restrictionConsequence, toggleDay, type PlanLimit } from './planUsage'

interface Restriction { restrictToMembers: boolean }
interface Catalogue { templates: { key: string; name: string; description: string; permissions: string[] }[]; conflicts: { a: string; b: string; why: string }[] }
interface Rules { requireApprovalGate: boolean; allowSelfApprovalProjects: boolean; allowSelfApprovalChanges: boolean; allowSelfApprovalDocuments: boolean; workingDays: string; defaultMarkupPct: number | null }
interface Plan { tier: string | null; tierName: string | null; enforcement: string; limits: PlanLimit[]; warning: boolean; note: string }

export function ProjectSettingsPage() {
  const qc = useQueryClient()
  const isAdmin = usePermission('PM_ADMIN')
  const { ask, dialog } = useConfirm()
  const [choice, setChoice] = useState<boolean | null>(null)
  const [busy, setBusy] = useState(false)

  const restriction = useQuery<Restriction>({
    queryKey: ['pm-restriction'],
    queryFn: async () => one<Restriction>(await apiClient.get('/api/v1/pm/settings/restriction')),
  })
  const plan = useQuery<Plan>({
    queryKey: ['pm-plan'],
    queryFn: async () => one<Plan>(await apiClient.get('/api/v1/projects/entitlements')),
  })

  const templates = useQuery<Catalogue>({
    queryKey: ['pm-role-templates'], enabled: isAdmin,
    queryFn: async () => one<Catalogue>(await apiClient.get('/api/v1/projects/role-templates')),
  })
  const rules = useQuery<Rules>({
    queryKey: ['pm-rules'],
    queryFn: async () => one<Rules>(await apiClient.get('/api/v1/pm/settings/rules')),
  })
  const [draft, setDraft] = useState<Rules | null>(null)
  const shown = draft ?? rules.data
  const saveRules = async () => {
    if (!draft) return
    setBusy(true)
    try {
      await apiClient.put('/api/v1/pm/settings/rules', draft)
      setDraft(null); toast.success('Saved'); qc.invalidateQueries({ queryKey: ['pm-rules'] })
    } catch (e) { await fail(e, 'Could not save') } finally { setBusy(false) }
  }
  const saved = restriction.data?.restrictToMembers
  const current = choice ?? saved
  const save = async () => {
    if (choice == null || saved == null || choice === saved) return
    const yes = await ask({
      title: choice ? 'Limit projects to their members?' : 'Let everyone see every project?',
      message: restrictionConsequence(choice), confirmLabel: 'Save', danger: choice,
    })
    if (!yes) return
    setBusy(true)
    try {
      await apiClient.put('/api/v1/pm/settings/restriction', { restrictToMembers: choice })
      setChoice(null); toast.success('Saved'); qc.invalidateQueries({ queryKey: ['pm-restriction'] }); qc.invalidateQueries({ queryKey: ['pm-project'] })
    } catch (e) { await fail(e, 'Could not save') } finally { setBusy(false) }
  }

  if (restriction.isLoading) return <Empty>Loading…</Empty>
  if (restriction.isError || !restriction.data) return <ErrorLine text="Could not load the settings. Try again in a moment." />
  const changed = choice != null && choice !== saved

  return (
    <div style={{ display: 'grid', gap: 16, maxWidth: 760 }}>
      {dialog}
      <div style={card}>
        <SectionTitle>Who can see projects</SectionTitle>
        {([[false, 'Everyone with Projects access sees every project'], [true, 'Only the people on a project (and administrators) see it']] as const).map(([val, text]) => (
          <label key={String(val)} style={{ display: 'flex', gap: 10, alignItems: 'flex-start', padding: '8px 0', cursor: isAdmin ? 'pointer' : 'default' }}>
            <input type="radio" name="restriction" disabled={!isAdmin} checked={current === val} onChange={() => setChoice(val)} style={{ marginTop: 3 }} />
            <span style={{ fontSize: 13 }}>{text}</span>
          </label>
        ))}
        <div style={{ ...muted, margin: '6px 0 12px' }}>
          {isAdmin ? 'Add people to a project under its Members. Seeing money is a separate permission (PM_COST_READ).' : 'Only a Projects administrator can change this.'}
        </div>
        {isAdmin && <Btn kind="primary" disabled={!changed || busy} onClick={save}>{busy ? 'Saving…' : 'Save'}</Btn>}
      </div>

      {shown && (
        <div style={card}>
          <SectionTitle>Approvals and working days</SectionTitle>
          {([
            ['requireApprovalGate', 'A project must be proposed and approved before it can start', false],
            ['allowSelfApprovalProjects', 'People may approve a project they created', true],
            ['allowSelfApprovalChanges', 'People may approve a change order they raised', true],
            ['allowSelfApprovalDocuments', 'People may approve a document they uploaded', true],
          ] as const).map(([key, text]) => (
            <label key={key} style={{ display: 'flex', gap: 10, alignItems: 'center', padding: '6px 0', fontSize: 13 }}>
              <input type="checkbox" disabled={!isAdmin} checked={shown[key]} onChange={e => setDraft({ ...shown, [key]: e.target.checked })} />
              {text}
            </label>
          ))}
          <div style={{ fontSize: 13, fontWeight: 600, margin: '10px 0 4px' }}>Usual markup on change orders (%)</div>
          <input type="number" min={0} max={500} step="0.5" disabled={!isAdmin} value={shown.defaultMarkupPct ?? ''}
            onChange={e => setDraft({ ...shown, defaultMarkupPct: e.target.value === '' ? null : Number(e.target.value) })}
            style={{ width: 120, padding: '8px 11px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)', color: 'var(--hf-text)' }} />
          <div style={{ ...muted, margin: '4px 0 0' }}>Suggested price = cost plus this markup. Savings are passed on without markup. 0 means price equals cost.</div>
          <div style={{ fontSize: 13, fontWeight: 600, margin: '10px 0 4px' }}>Working days</div>
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
            {WEEK.map(([k, label]) => {
              const on = shown.workingDays.split(',').includes(k)
              return (
                <button key={k} type="button" disabled={!isAdmin} onClick={() => setDraft({ ...shown, workingDays: toggleDay(shown.workingDays, k) })}
                  style={{ padding: '6px 12px', borderRadius: 8, fontSize: 13, cursor: isAdmin ? 'pointer' : 'default',
                    border: '1.5px solid var(--hf-border)', background: on ? 'var(--hf-primary)' : 'var(--hf-surface)', color: on ? '#fff' : 'var(--hf-text)' }}>{label}</button>
              )
            })}
          </div>
          <div style={{ ...muted, margin: '8px 0 12px' }}>
            Working days are used when schedules and change-order delays are worked out. Public holidays are always left out.
            Existing schedules change the next time they are recalculated.
          </div>
          {isAdmin && <Btn kind="primary" disabled={!draft || busy || !shown.workingDays} onClick={saveRules}>{busy ? 'Saving…' : 'Save'}</Btn>}
        </div>
      )}

      <div style={card}>
        <SectionTitle right={plan.data?.tierName ? <Pill tone={plan.data.warning ? 'warning' : 'info'}>{plan.data.tierName}</Pill> : undefined}>Plan and usage</SectionTitle>
        {plan.isLoading && <Empty>Loading…</Empty>}
        {plan.isError && <ErrorLine text="Could not load your plan." />}
        {plan.data && (
          <>
            {plan.data.limits.map(l => (
              <div key={l.key} style={{ padding: '8px 0', borderTop: '1px solid var(--hf-border)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13, fontWeight: 600 }}>
                  <span>{limitText(l)}</span>
                  {STATUS_WORDS[l.status] && <span style={{ color: l.status === 'NEAR' ? 'var(--hf-warning-text)' : 'var(--hf-danger-text)' }}>{STATUS_WORDS[l.status]}</span>}
                </div>
                {l.limit != null && (
                  <div style={{ height: 6, background: 'var(--hf-surface-sunken)', borderRadius: 4, marginTop: 6 }}>
                    <div style={{ width: `${percentUsed(l.used, l.limit)}%`, height: 6, borderRadius: 4, background: l.status === 'OK' ? 'var(--hf-primary)' : l.status === 'NEAR' ? 'var(--hf-warning)' : 'var(--hf-danger)' }} />
                  </div>
                )}
              </div>
            ))}
            <div style={{ ...muted, marginTop: 8 }}>{plan.data.note}</div>
          </>
        )}
      </div>

      {isAdmin && templates.data && (
        <div style={card}>
          <SectionTitle>Role starting points</SectionTitle>
          <div style={{ ...muted, marginBottom: 8 }}>
            When you create a role on the Roles screen, give it these permissions as a first set and adjust. Money needs PM_COST_READ.
          </div>
          {templates.data.templates.map(t => (
            <div key={t.key} style={{ padding: '8px 0', borderTop: '1px solid var(--hf-border)' }}>
              <div style={{ fontSize: 13, fontWeight: 600 }}>{t.name}</div>
              <div style={muted}>{t.description}</div>
              <div style={{ ...muted, fontFamily: 'monospace', marginTop: 2 }}>{t.permissions.join(', ')}</div>
            </div>
          ))}
          {templates.data.conflicts.map(c => (
            <div key={c.a + c.b} style={{ ...muted, marginTop: 8 }}>Keep {c.a} and {c.b} apart: {c.why}.</div>
          ))}
        </div>
      )}
    </div>
  )
}
