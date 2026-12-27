// src/pages/measures/ReportsPage.tsx — my reports and the ones that come by themselves.
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Chip from '../../components/ui/Chip'
import { ConfirmDialog } from '../../components/ui/ConfirmDialog'
import { EmptyState } from '../../components/ui/EmptyState'
import { PageHeader } from '../../components/ui/PageHeader'
import { usePermission } from '../../hooks/usePermission'
import { Failure, Loaded } from '../billing/parts'
import { ScheduleDialog } from './ScheduleDialog'
import { MEASURES, measuresApi, REPORTS, SCHEDULES, type Definition, type Report, type Schedule } from './measures.api'
import { busy, day, KINDS, MODULES, often, result, size, STATES, when } from './measures.logic'
import { PERIODS } from './periods'
import { useDownload } from './useDownload'
import './measures.css'

export function ReportsPage() {
  const all = useQuery({ queryKey: [MEASURES, 'all'], queryFn: measuresApi.all })
  return (
    <div className="hf-measure">
      <PageHeader title="Reports" subtitle="The lists behind your figures, as files. Each one holds only what you may see." />
      <Mine />
      <Regular all={all.data} />
      <section aria-label="All figures"><h2>All figures</h2>
        <Loaded query={all} what="the figures">{list => list.length === 0 ? <p className="help">Your roles give you no figures yet. Ask an administrator.</p> : (
          <ul className="questions">{list.map(m => <li key={m.key}><Link to={`/measures/${m.key}`}>{m.question}</Link><span className="sub">{MODULES[m.module] ?? m.module}, {KINDS[m.kind].toLowerCase()}: {m.name}</span></li>)}</ul>)}</Loaded>
      </section>
    </div>
  )
}

function Mine() {
  const [address] = useSearchParams(), opened = address.get('report')
  const q = useQuery({ queryKey: [REPORTS], queryFn: measuresApi.reports, refetchInterval: q => busy(q.state.data) ? 5_000 : false })
  const load = useDownload(), qc = useQueryClient()
  const remove = useMutation({ mutationFn: measuresApi.removeReport, onSuccess: () => qc.invalidateQueries({ queryKey: [REPORTS] }) })
  const about = (r: Report) => [r.from === r.to ? day(r.to) : `${day(r.from)} to ${day(r.to)}`, r.unit, r.scheduled && 'came by itself', r.rows !== null && `${r.rows.toLocaleString('en-ZA')} ${r.rows === 1 ? 'record' : 'records'}`, r.size !== null && size(r.size), r.state === 'READY' && r.expiresAt && `until ${day(r.expiresAt)}`, r.problem].filter(Boolean).join(' · ')
  return (
    <section aria-label="My reports"><h2>My reports</h2>
      <Failure error={load.error ?? remove.error} />
      <Loaded query={q} what="your reports">{list => list.length === 0 ? <EmptyState title="No reports yet" text="Open a figure and choose Download as CSV. A long report is made in the background, and you get a notice when it is ready." /> : (
        <ul className="rows">{list.map(r => (
          <li key={r.id} className={r.id === opened ? 'opened' : undefined}>
            <div><strong>{r.title}</strong> <Chip tone={STATES[r.state][0]}>{STATES[r.state][1]}</Chip><span className="sub">{when(r.askedAt)} · {about(r)}</span></div>
            {r.state === 'READY' && <button type="button" className="hf-btn primary" disabled={load.isPending} aria-label={`Download ${r.title}`} onClick={() => load.mutate(r.id)}>Download</button>}
            {r.state !== 'RUNNING' && <button type="button" className="hf-btn secondary" disabled={remove.isPending} aria-label={`Remove ${r.title}`} onClick={() => remove.mutate(r.id)}>Remove</button>}
          </li>))}</ul>)}</Loaded>
    </section>
  )
}

function Regular({ all }: { all: Definition[] | undefined }) {
  const manages = usePermission('SETTINGS_MANAGE'), qc = useQueryClient()
  const q = useQuery({ queryKey: [SCHEDULES], queryFn: measuresApi.schedules })
  const [open, setOpen] = useState<Schedule | 'new' | null>(null), [ending, setEnding] = useState<Schedule | null>(null)
  const done = () => { setEnding(null); void qc.invalidateQueries({ queryKey: [SCHEDULES] }) }
  const end = useMutation({ mutationFn: (s: Schedule) => mayChange(s) ? measuresApi.removeSchedule(s.id) : measuresApi.leaveSchedule(s.id), onSuccess: done })
  const mayChange = (s: Schedule) => s.mine || manages
  const name = (k: string) => all?.find(m => m.key === k)?.name ?? k
  const words = (s: Schedule) => [name(s.measure), all?.find(m => m.key === s.measure)?.period !== 'NOW' && PERIODS.find(p => p.key === s.period)?.label.toLowerCase(), s.unit, often(s.frequency, s.day), s.active ? `next on ${day(s.nextRun)}` : 'not sent now', !s.mine && s.madeBy && `made by ${s.madeBy}`].filter(Boolean).join(' · ')
  return (
    <section aria-label="Reports that come by themselves">
      <div className="head"><h2>Reports that come by themselves</h2><button type="button" className="hf-btn secondary" onClick={() => setOpen('new')}>Add one</button></div>
      <Loaded query={q} what="the schedules">{list => list.length === 0 ? <p className="help">None yet. For example: the overdue invoices, every Monday.</p> : (
        <ul className="rows">{list.map(s => (
          <li key={s.id}>
            <div><strong>{s.name}</strong> {!s.active && <Chip>Off</Chip>}<span className="sub">{words(s)}</span>
              {mayChange(s) && <ul className="people">{s.people.map(p => <li key={p.id}>{p.name}{p.lastResult && <span className={p.lastResult === 'SENT' ? 'sub' : 'sub warn'}> {result(p)}{p.lastAt && `, ${day(p.lastAt)}`}</span>}</li>)}</ul>}</div>
            {mayChange(s) && <button type="button" className="hf-btn secondary" aria-label={`Change ${s.name}`} onClick={() => setOpen(s)}>Change</button>}
            <button type="button" className="hf-btn secondary" aria-label={mayChange(s) ? `Remove ${s.name}` : `Stop getting ${s.name}`} onClick={() => setEnding(s)}>{mayChange(s) ? 'Remove' : 'Stop getting it'}</button>
          </li>))}</ul>)}</Loaded>
      {open && <ScheduleDialog old={open === 'new' ? undefined : open} onClose={() => setOpen(null)} />}
      {ending && <ConfirmDialog title={mayChange(ending) ? `Remove ${ending.name}?` : `Stop getting ${ending.name}?`} yes={mayChange(ending) ? 'Remove' : 'Stop getting it'} busy={end.isPending} error={end.error} onYes={() => end.mutate(ending)} onNo={() => setEnding(null)}><p>{mayChange(ending) ? 'Nobody gets this report any more. Reports that were made stay for their seven days.' : 'The others on the list still get it.'}</p></ConfirmDialog>}
    </section>
  )
}
