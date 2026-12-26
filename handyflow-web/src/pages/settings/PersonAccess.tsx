// src/pages/settings/PersonAccess.tsx — one person's roles: who gave each, why and until when; and what they can do because of them.
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { CheckCircle2, CircleHelp, Plus, XCircle } from 'lucide-react'
import Chip, { type ChipTone } from '../../components/ui/Chip'
import { Dialog } from '../../components/ui/Dialog'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { SelectField, TextField } from '../../components/ui/fields'
import { Fields, Form, FormActions } from '../../components/ui/Form'
import { Skeleton } from '../../components/ui/Skeleton'
import { useForm } from '../../components/ui/useForm'
import { usePermission } from '../../hooks/usePermission'
import { useAuthStore } from '../../store/auth.store'
import { toast } from '../../store/toast.store'
import { accessApi, amountOf, endOf, lastDay, startOf, type Assignment, type AssignmentState, type Check } from './access.api'
import { packPlaces, placesWrong, unpackPlaces } from './orgUnits.api'
import { PlacesField } from './TeamPlaces'
import { dateText, fullName, useRefreshTeam, useRoles, type TeamUser } from './team.shared'

const STATE: Record<AssignmentState, [string, ChipTone]> = { LIVE: ['Now', 'ok'], PLANNED: ['Planned', 'info'], ENDED: ['Ran out', 'neutral'], TAKEN: ['Taken away', 'neutral'] }
const QUESTION: Record<Check['question'], string> = { ACCOUNT: 'Can they sign in?', MEMBERSHIP: 'Do they work here?', APPLICATION: 'Is it on the plan?', ASSIGNMENT: 'Does a role give it?', SCOPE: 'For which records?', MODULE_RULE: 'Any other rule?' }
const rand = (n: number) => `R ${n.toLocaleString('en-ZA')}`
/** What comes after the names of the roles: where, who, why, until when, up to how much. */
const terms = (a: Pick<Assignment, 'givenByName' | 'reason' | 'until' | 'approvalLimit' | 'units'>) =>
  [a.units && (a.units.length ? `only in ${a.units.map(u => u.name).join(', ')}` : 'nowhere: no place is left'), a.givenByName && `Given by ${a.givenByName}`, a.reason, a.until && `until ${dateText(new Date(new Date(a.until).getTime() - 1).toISOString())}`, a.approvalLimit != null && `approves up to ${rand(a.approvalLimit)}`].filter(Boolean).join(' · ')

type Doing = { what: 'give' } | { what: 'change' | 'take'; a: Assignment } | null
const listKey = (person: string) => ['person-access', person] as const

export function PersonAccess({ user, onClose }: { user: TeamUser; onClose: () => void }) {
  const [view, setView] = useState<'roles' | 'rights'>('roles')
  return (
    <Dialog wide title={`Access of ${fullName(user)}`} onClose={onClose} actions={<button type="button" className="hf-btn primary" onClick={onClose}>Close</button>}>
      <nav className="hf-tabs" aria-label="Access">
        <button type="button" aria-pressed={view === 'roles'} onClick={() => setView('roles')}>Roles</button>
        <button type="button" aria-pressed={view === 'rights'} onClick={() => setView('rights')}>What can they do?</button>
      </nav>
      {view === 'roles' ? <Roles user={user} /> : <Rights user={user} />}
    </Dialog>
  )
}

function Roles({ user }: { user: TeamUser }) {
  const q = useQuery({ queryKey: listKey(user.id), queryFn: () => accessApi.assignments(user.id) })
  const may = usePermission('USER_UPDATE'), me = useAuthStore(s => s.user?.userId), change = may && me !== user.id
  const [doing, setDoing] = useState<Doing>(null), [history, setHistory] = useState(false), close = () => setDoing(null)
  if (q.isLoading) return <Skeleton shape="rows" count={3} label="Loading roles" />
  if (q.isError) return <ErrorState title="The roles could not be loaded" error={q.error} onRetry={() => void q.refetch()} />
  const all = Array.isArray(q.data) ? q.data : [], open = all.filter(a => a.state === 'LIVE' || a.state === 'PLANNED'), past = all.filter(a => !open.includes(a))
  const lines = (rows: Assignment[]) => (
    <ul className="hf-lines">{rows.map(a => (
      <li key={a.id}>
        <span><strong>{a.role}</strong> <Chip tone={STATE[a.state][1]}>{a.state === 'PLANNED' ? `From ${dateText(a.from)}` : STATE[a.state][0]}</Chip>
          <span className="sub">{terms(a)}</span>
          {a.takenAt && <span className="sub">Ended {dateText(a.takenAt)}{a.takenByName && ` by ${a.takenByName}`}{a.takenReason && `: ${a.takenReason}`}</span>}</span>
        {change && open.includes(a) && <>
          <button type="button" className="hf-btn secondary" aria-label={`Change the end date, limit or places of ${a.role}`} onClick={() => setDoing({ what: 'change', a })}>Change</button>
          <button type="button" className="hf-btn secondary" aria-label={`Take away ${a.role}`} onClick={() => setDoing({ what: 'take', a })}>Take away</button>
        </>}
      </li>
    ))}</ul>
  )
  return (
    <>
      {me === user.id && <p className="hint">Nobody changes their own roles. Ask another administrator.</p>}
      {open.length ? lines(open) : <EmptyState title="No role now" text="They can sign in, but there is nothing they can open." />}
      <div className="hf-line-actions">
        {change && <button type="button" className="hf-btn primary" onClick={() => setDoing({ what: 'give' })}><Plus size={15} aria-hidden="true" />Give a role</button>}
        {past.length > 0 && <button type="button" className="hf-btn secondary" aria-expanded={history} onClick={() => setHistory(h => !h)}>{history ? 'Hide' : 'Show'} what was before ({past.length})</button>}
      </div>
      {history && lines(past)}
      {doing?.what === 'give' && <Give user={user} held={open} onClose={close} />}
      {doing?.what === 'change' && <Change user={user} a={doing.a} onClose={close} />}
      {doing?.what === 'take' && <Take user={user} a={doing.a} onClose={close} />}
    </>
  )
}

function useDone(user: TeamUser, onClose: () => void) {
  const qc = useQueryClient(), refresh = useRefreshTeam()
  return (said: string) => { void qc.invalidateQueries({ queryKey: ['person-access', user.id] }); refresh(); onClose(); toast.success(said) }
}
const why = (v: { reason: string }) => !v.reason.trim() && 'Say why, in a few words.'
const limitWrong = (typed: string) => { const n = amountOf(typed); return n !== null && !(n >= 0) && 'Enter an amount in rand, for example 5000.' }

function Give({ user, held, onClose }: { user: TeamUser; held: Assignment[]; onClose: () => void }) {
  const roles = useRoles(), done = useDone(user, onClose)
  const free = (roles.data ?? []).filter(r => !held.some(a => a.roleId === r.id))
  const form = useForm({
    initial: { roleId: '', reason: '', from: '', until: '', limit: '', limited: false as boolean, places: '' },
    check: v => ({ roleId: !v.roleId && 'Choose a role.', reason: why(v), until: !!v.until && v.until < (v.from || lastDay(new Date().toISOString())) && 'The last day cannot be before the first.', limit: limitWrong(v.limit), limited: placesWrong(v) }),
    save: async v => {
      await accessApi.give(user.id, { roleId: v.roleId, reason: v.reason.trim(), from: startOf(v.from), until: endOf(v.until), approvalLimit: amountOf(v.limit), unitIds: v.limited ? unpackPlaces(v.places) : [] })
      done(`${user.firstName} has the role ${free.find(r => r.id === v.roleId)?.name}.`)
    },
  })
  return (
    <Dialog wide title={`Give ${user.firstName} a role`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint="Rights of several roles add up. An end date is useful for somebody who only covers for a while.">
          <SelectField label="Role" full required none="Choose a role" options={free.map(r => ({ value: r.id, label: r.description ? `${r.name}: ${r.description}` : r.name }))} {...form.field('roleId')} />
          <TextField label="Why" full required hint="Kept in the history, for example: covers for Anele" {...form.field('reason')} />
          <TextField label="First day (empty: now)" type="date" {...form.field('from')} />
          <TextField label="Last day (empty: no end)" type="date" {...form.field('until')} />
          <TextField label="May approve up to, in rand (empty: no limit)" full inputMode="decimal" {...form.field('limit')} />
        </Fields>
        {free.find(r => r.id === form.values.roleId)?.systemKey !== 'OWNER' && <PlacesField limit={form.tick('limited')} places={form.values.places} onPlaces={p => { form.set('places', p); form.set('limited', true) }} />}
        <FormActions form={form} always save="Give the role" saving="Saving…" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function Change({ user, a, onClose }: { user: TeamUser; a: Assignment; onClose: () => void }) {
  const done = useDone(user, onClose)
  const form = useForm({
    initial: { reason: '', until: lastDay(a.until), limit: a.approvalLimit == null ? '' : String(a.approvalLimit), limited: !!a.units, places: packPlaces((a.units ?? []).map(u => u.id)) }, check: v => ({ reason: why(v), limit: limitWrong(v.limit), limited: placesWrong(v) }),
    save: async v => { await accessApi.change(user.id, a.id, { reason: v.reason.trim(), until: endOf(v.until), approvalLimit: amountOf(v.limit), unitIds: v.limited ? unpackPlaces(v.places) : [] }); done('Saved.') },
  })
  return (
    <Dialog title={`${a.role} of ${fullName(user)}`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields>
          {a.systemKey !== 'OWNER' && <TextField label="Last day (empty: no end)" type="date" full {...form.field('until')} />}
          <TextField label="May approve up to, in rand (empty: no limit)" full inputMode="decimal" {...form.field('limit')} />
          <TextField label="Why" full required {...form.field('reason')} />
        </Fields>
        {a.systemKey !== 'OWNER' && <PlacesField limit={form.tick('limited')} places={form.values.places} onPlaces={p => { form.set('places', p); form.set('limited', true) }} />}
        <FormActions form={form} save="Save changes" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function Take({ user, a, onClose }: { user: TeamUser; a: Assignment; onClose: () => void }) {
  const done = useDone(user, onClose)
  const form = useForm({ initial: { reason: '' }, check: v => ({ reason: why(v) }), save: async v => { await accessApi.take(user.id, a.id, v.reason.trim()); done(`${user.firstName} does not have the role ${a.role} any more.`) } })
  return (
    <Dialog title={`Take ${a.role} away from ${fullName(user)}?`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint="It works within 15 seconds, also while they are signed in. What they did stays as it is."><TextField label="Why" full required {...form.field('reason')} /></Fields>
        <FormActions form={form} always save="Take it away" saving="One moment…" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function Rights({ user }: { user: TeamUser }) {
  const q = useQuery({ queryKey: ['person-access', user.id, 'explain'], queryFn: () => accessApi.explain(user.id) })
  const [asked, setAsked] = useState(''), form = useForm({ initial: { permission: '' }, check: v => ({ permission: !v.permission.trim() && 'Enter a permission, for example FUEL_READ.' }), save: async v => setAsked(v.permission.trim().toUpperCase()) })
  const one = useQuery({ queryKey: ['person-access', user.id, 'explain', asked], queryFn: () => accessApi.explain(user.id, asked), enabled: !!asked, retry: false })
  return (
    <>
      <Form form={form}>
        <Fields hint="Ask about one permission to see why they can or cannot do it."><TextField label="Permission" full {...form.field('permission')} /></Fields>
        <FormActions form={form} always save="Explain" />
      </Form>
      {one.isError && <ErrorState title="No answer" error={one.error} />}
      {one.data && (
        <section aria-label={`Why ${asked}`} className="hf-why">
          <p><strong>{one.data.allowed ? `Yes, ${user.firstName} can.` : `No, ${user.firstName} cannot.`}</strong> <code>{one.data.permission}</code></p>
          <ul className="hf-lines">{one.data.checks.map(c => (
            <li key={c.question}>
              {c.ok === null ? <CircleHelp size={17} className="ask" aria-label="It depends" /> : c.ok ? <CheckCircle2 size={17} className="yes" aria-label="Yes" /> : <XCircle size={17} className="no" aria-label="No" />}
              <span><strong>{QUESTION[c.question]}</strong><span className="sub">{c.detail}</span></span>
            </li>
          ))}</ul>
        </section>
      )}
      {q.isLoading ? <Skeleton shape="rows" count={3} label="Loading what they can do" /> : q.isError ? <ErrorState title="This could not be loaded" error={q.error} onRetry={() => void q.refetch()} />
        : !q.data?.applications?.length ? <EmptyState title="Nothing" text="No role of theirs counts at the moment." />
        : q.data.applications.map(a => (
          <details key={a.key} className="hf-app-rights">
            <summary>{a.name} ({a.rights.length}){!a.onPlan && <> <Chip tone="neutral">Not on the plan</Chip></>}</summary>
            <ul className="hf-lines">{a.rights.map(r => <li key={r.permission}><span>{r.description || r.permission} {r.sensitive && <Chip tone="warn">Sensitive</Chip>}<span className="sub"><code>{r.permission}</code> from {r.because.map(b => b.units ? `${b.role} (only in ${b.units.map(u => u.name).join(', ') || 'no place'})` : b.role).join(', ')}</span></span></li>)}</ul>
          </details>
        ))}
    </>
  )
}
