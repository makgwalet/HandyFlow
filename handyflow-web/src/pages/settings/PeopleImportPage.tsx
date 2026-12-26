// src/pages/settings/PeopleImportPage.tsx — inviting many people from a CSV file: choose the file, look at what is wrong, then invite the rest in the background.
import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, Upload } from 'lucide-react'
import { CHECKLIST_KEY, peopleApi, type ImportJob } from '../../api/account.api'
import { DataGrid, type Column } from '../../components/ui/DataGrid'
import { FactTable } from '../../components/ui/FactTable'
import { localPage, useGrid } from '../../components/ui/grid'
import { usePermission } from '../../hooks/usePermission'
import { Loaded, NoRight } from '../billing/parts'
import { StepTitle, Wrong } from '../auth/parts'

const OVERVIEW = ['people-imports'] as const
const busy = (j: ImportJob | undefined) => j?.status === 'QUEUED' || j?.status === 'RUNNING'
const people = (n: number) => n === 1 ? '1 person' : `${n.toLocaleString('en-ZA')} people`
const STATUS: Record<ImportJob['status'], string> = { CHECKED: 'Checked, not started', QUEUED: 'Waiting to start', RUNNING: 'Inviting', DONE: 'Done', STOPPED: 'Stopped' }

export function PeopleImportPage() {
  const may = usePermission('USER_INVITE')
  const qc = useQueryClient()
  const file = useRef<HTMLInputElement>(null)
  const [id, setId] = useState<string | null>(null)
  const overview = useQuery({ queryKey: OVERVIEW, queryFn: peopleApi.overview, enabled: may })
  const job = useQuery({ queryKey: ['people-import', id], queryFn: () => peopleApi.one(id!), enabled: !!id, refetchInterval: q => busy(q.state.data) ? 5000 : false })
  const keep = (j: ImportJob) => { qc.setQueryData(['people-import', j.id], j); setId(j.id); void qc.invalidateQueries({ queryKey: OVERVIEW }); void qc.invalidateQueries({ queryKey: CHECKLIST_KEY }) }
  const check = useMutation({ mutationFn: (f: File) => peopleApi.check(f), onSuccess: keep })
  const start = useMutation({ mutationFn: (i: string) => peopleApi.start(i), onSuccess: keep })
  const download = useMutation({ mutationFn: (v: [string, string]) => peopleApi.download(...v) })
  const again = () => { setId(null); check.reset(); start.reset() }

  return (
    <div className="hf-bill hf-form">
      <p><Link to="/settings?tab=team">Back to Team &amp; Roles</Link></p>
      <h1 style={{ fontSize: 22, margin: 0 }}>Import people</h1>
      {!may ? <NoRight what="invite people" /> : !id ? <>
        <section className="hf-bill-panel hf-form">
          <h2>1. Fill in the template</h2>
          <p>One person on each line. Email, first name and last name are needed; job title, department and role are not. Without a role, a person becomes an employee.</p>
          <div><button type="button" className="hf-btn secondary" disabled={download.isPending} onClick={() => download.mutate(['template', 'people-template.csv'])}><Download size={15} aria-hidden="true" />Download the template</button></div>
          <Wrong error={download.error} />
        </section>
        <section className="hf-bill-panel hf-form">
          <h2>2. Check your file</h2>
          <p>Nobody is invited yet. You first see which lines have a problem.{overview.data ? ` Your plan allows ${overview.data.mostRows.toLocaleString('en-ZA')} people in one file.` : ''}</p>
          <input ref={file} type="file" accept=".csv,text/csv" hidden aria-hidden="true" tabIndex={-1} data-testid="people-file" onChange={e => { const f = e.target.files?.[0]; e.target.value = ''; if (f) check.mutate(f) }} />
          <div><button type="button" className="hf-btn primary" disabled={check.isPending} onClick={() => file.current?.click()}><Upload size={15} aria-hidden="true" />{check.isPending ? 'Checking…' : 'Choose a CSV file'}</button></div>
          <Wrong error={check.error} />
        </section>
        {!!overview.data?.imports.length && (
          <section className="hf-bill-panel">
            <FactTable caption="Earlier imports" columns={[{ title: 'File' }, { title: 'State' }, { title: 'Invited', number: true }, { title: 'Open', quiet: true }]}
              rows={overview.data.imports.map(j => ({ key: j.id, cells: [<span style={{ overflowWrap: 'anywhere' }}>{j.fileName}</span>, STATUS[j.status], `${j.invited} of ${j.rows}`,
                <button type="button" className="hf-btn secondary" onClick={() => setId(j.id)}>Open<span className="hf-sr-only"> {j.fileName}</span></button>] }))} />
          </section>
        )}
      </> : <Loaded query={job} what="this import">{j => <Job job={j} start={() => start.mutate(j.id)} starting={start.isPending} error={start.error} problems={() => download.mutate([`${j.id}/problems`, 'people-problems.csv'])} again={again} />}</Loaded>}
    </div>
  )
}

const PROBLEMS: Column<ImportJob['problems'][number]>[] = [
  { key: 'line', title: 'Line', sort: true, cell: p => `Line ${p.line}` },
  { key: 'email', title: 'Email', sort: true, cell: p => p.email || '—' },
  { key: 'problem', title: 'Problem', sort: true, cell: p => p.problem },
]

function Job({ job: j, start, starting, error, problems, again }: { job: ImportJob; start: () => void; starting: boolean; error: unknown; problems: () => void; again: () => void }) {
  const grid = useGrid()
  const wrong = j.errors + j.failed, toDo = j.invited + j.ready
  const noRoom = j.seatsLeft !== null && j.seatsLeft < j.ready
  return (
    <section className="hf-bill-panel hf-form">
      <StepTitle key={j.status === 'CHECKED' ? 'checked' : 'started'} level={2}>{j.status === 'CHECKED' ? `${j.fileName} is checked` : j.status === 'DONE' ? 'Everyone was invited' : j.status === 'STOPPED' ? 'The import stopped' : 'Inviting people'}</StepTitle>
      {j.status === 'CHECKED' && <p>{j.ready > 0 ? `${people(j.ready)} can be invited.` : 'Nobody in this file can be invited.'}{j.errors > 0 && ` ${j.errors === 1 ? '1 line has' : `${j.errors} lines have`} a problem and will be left out.`}</p>}
      {busy(j) && <><progress className="hf-progress" max={toDo} value={j.invited + j.failed} aria-label="People invited" /><p role="status">{j.invited} of {toDo} invited. This goes on when you leave the page.</p></>}
      {j.status === 'DONE' && <p role="status">{people(j.invited)} got an email with a link. It works for 72 hours.{j.failed > 0 && ` ${people(j.failed)} could not be invited.`}</p>}
      {j.status === 'STOPPED' && <div role="alert" className="hf-say warn">{j.note} {j.invited} invited, {j.ready} left.</div>}
      {(j.status === 'CHECKED' || j.status === 'STOPPED') && noRoom && <div className="hf-say warn">Your plan has room for {j.seatsLeft} more people and this file has {j.ready}. <Link to="/billing/plan">See the plans</Link></div>}
      <Wrong error={error} />
      <div className="hf-form-actions">
        <button type="button" className="hf-btn secondary" onClick={again}>{j.status === 'CHECKED' ? 'Choose another file' : 'Back'}</button>
        {(j.status === 'CHECKED' || j.status === 'STOPPED') && j.ready > 0 && <button type="button" className="hf-btn primary" disabled={starting || noRoom} onClick={start}>{starting ? 'Starting…' : `Invite ${people(j.ready)}`}</button>}
      </div>
      {wrong > 0 && <>
        <DataGrid caption="Lines with a problem" showCaption compact grid={grid} columns={PROBLEMS} rowKey={p => String(p.line)} empty={null}
          query={{ data: localPage(j.problems, grid, { text: p => `${p.email ?? ''} ${p.problem}`, by: { line: p => p.line, email: p => p.email, problem: p => p.problem } }) }} />
        {wrong > j.problems.length && <p className="hint">The first {j.problems.length} of {wrong}. The file has all of them.</p>}
        <div><button type="button" className="hf-btn secondary" onClick={problems}><Download size={15} aria-hidden="true" />Download these lines to correct them</button></div>
      </>}
    </section>
  )
}
