// src/pages/privacy/AdminRetentionPage.tsx — how long records are kept, dry runs, and removals with a certificate.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { Btn, Facts, Head, Row, Tag, Text, Wrong } from '../../components/kit'
import { card, muted, unwrap, useDo, when } from '../../components/kit.shared'
import { authStore } from '../../store/auth'

interface Rule { key: string; scope: 'PLATFORM' | 'CLOSED'; title: string; months: number; basis: string; confirmedBy: string | null; mode: 'DRY_RUN' | 'ON'; updatedBy: string | null; updatedAt: string }
interface Item { rule: string; title: string; mode: string; company: string | null; companyName: string | null; what: string; rows: number; kept: string | null }
interface Run { id: string; state: 'DRY_RUN' | 'ASKED' | 'REFUSED' | 'RUNNING' | 'DONE' | 'FAILED'; askedBy: string; askedAt: string; decidedBy: string | null; decidedAt: string | null; finishedAt: string | null; items: Item[]; problem: string | null }
const KEY = 'retention', P = '/privacy/retention'
const STATE: Record<Run['state'], string> = { DRY_RUN: 'Dry run, nothing removed', ASKED: 'Waits for a second person', REFUSED: 'Refused', RUNNING: 'Being done', DONE: 'Done: certificate', FAILED: 'Stopped' }

export function AdminRetentionPage() {
  const manages = authStore.can('ADMIN_RETENTION_MANAGE'), me = authStore.get()?.email
  const rules = useQuery({ queryKey: [KEY, 'rules'], queryFn: async () => unwrap<Rule[]>(await adminApi.get(`${P}/rules`)) })
  const runs = useQuery({ queryKey: [KEY, 'runs'], refetchInterval: 30_000, queryFn: async () => unwrap<Run[]>(await adminApi.get(`${P}/runs`)) })
  const act = useDo(KEY, (v: { path: string; body?: object }) => adminApi.post(`${P}/${v.path}`, v.body ?? {}))
  return (
    <div>
      <Head title="Retention">These periods are proposals. A rule removes nothing until an adviser has confirmed its period, it is switched on, one person asks for a run and another person agrees. A dry run only counts. The records of a company that is open are never touched here.</Head>
      {rules.isError && <div style={card}><Wrong error={rules.error} /></div>}
      {rules.data?.map(r => <RuleCard key={r.key + r.updatedAt} r={r} manages={manages} />)}
      <h3 style={{ color: '#F7FAFC' }}>Runs</h3>
      {manages && <Row><Btn disabled={act.isPending} onClick={() => act.mutate({ path: 'dry-runs' })}>Dry run now</Btn><Btn tone="danger" disabled={act.isPending || !rules.data?.some(r => r.mode === 'ON')} onClick={() => act.mutate({ path: 'runs' })}>Ask for a removal</Btn></Row>}
      <Wrong error={act.error} />
      <div style={{ marginTop: 14 }}>{runs.data?.map(r => (
        <div key={r.id} style={card}>
          <strong>{when(r.askedAt)}</strong><Tag color={r.state === 'ASKED' || r.state === 'FAILED' ? '#FC8181' : r.state === 'DONE' ? '#68D391' : undefined}>{STATE[r.state]}</Tag>
          <div style={muted}>{r.askedBy}{r.decidedBy && ` · decided by ${r.decidedBy}, ${when(r.decidedAt)}`}{r.finishedAt && r.state === 'DONE' && ` · finished ${when(r.finishedAt)}`}</div>
          {r.problem && <div role="alert" style={{ color: '#FC8181' }}>{r.problem}</div>}
          <details style={{ marginTop: 6 }}><summary>{r.items.reduce((n, i) => n + i.rows, 0).toLocaleString('en-ZA')} records in {r.items.length} lists</summary>
            <Facts head={['Rule', 'Company', 'Records', 'Number', 'Kept, and why']} rows={r.items.map(i => [i.title, i.companyName ?? 'All', i.what, i.rows.toLocaleString('en-ZA'), i.kept ?? ''])} /></details>
          {r.state === 'ASKED' && manages && <Row>{r.askedBy === me ? <span style={muted}>Someone else must agree to what you asked for.</span> : <Btn tone="danger" disabled={act.isPending} onClick={() => { if (confirm('Remove these records? This cannot be undone.')) act.mutate({ path: `runs/${r.id}/decision`, body: { yes: true } }) }}>Agree and remove</Btn>}<Btn tone="quiet" disabled={act.isPending} onClick={() => act.mutate({ path: `runs/${r.id}/decision`, body: { yes: false } })}>Refuse</Btn></Row>}
        </div>))}</div>
    </div>
  )
}

function RuleCard({ r, manages }: { r: Rule; manages: boolean }) {
  const [edit, setEdit] = useState(false), [months, setMonths] = useState(String(r.months)), [by, setBy] = useState(r.confirmedBy ?? ''), [on, setOn] = useState(r.mode === 'ON')
  const save = useDo(KEY, () => adminApi.put(`${P}/rules/${r.key}`, { months: Number(months), confirmedBy: by, on }), () => setEdit(false))
  return (
    <div style={card}>
      <strong>{r.title}</strong><Tag color={r.mode === 'ON' ? '#FC8181' : undefined}>{r.mode === 'ON' ? 'On' : 'Dry run only'}</Tag>
      <div style={muted}>{r.months} months {r.scope === 'CLOSED' ? 'after a company has closed' : 'for everybody'} · {r.confirmedBy ? `confirmed by ${r.confirmedBy}` : 'not confirmed by an adviser'}</div>
      <div>{r.basis}</div>
      {manages && !edit && <Row><Btn tone="quiet" onClick={() => setEdit(true)}>Change</Btn></Row>}
      {edit && <form style={{ marginTop: 12 }} onSubmit={e => { e.preventDefault(); save.mutate() }}>
        <Text label="Months" type="number" min={1} max={600} value={months} onChange={setMonths} required />
        <Text label="Confirmed by (name, profession, date)" value={by} onChange={setBy} maxLength={200} />
        <label style={{ display: 'flex', gap: 6, marginBottom: 12 }}><input type="checkbox" checked={on} onChange={e => setOn(e.target.checked)} /> Switched on: a run may remove records under this rule</label>
        <Row><Btn type="submit" disabled={save.isPending}>Save</Btn><Btn tone="quiet" onClick={() => setEdit(false)}>Cancel</Btn></Row><Wrong error={save.error} />
      </form>}
    </div>
  )
}
