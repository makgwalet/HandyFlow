// src/pages/settings/PeopleImportPage.tsx — inviting many people from a CSV file: choose the file, look at what is wrong, then invite the rest in the background.
import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, Upload } from 'lucide-react'
import { CHECKLIST_KEY, peopleApi, type ImportJob } from '../../api/account.api'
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
            <table className="hf-bill-table">
              <caption>Earlier imports</caption>
              <thead><tr><th scope="col">File</th><th scope="col">State</th><th scope="col" className="num">Invited</th><th scope="col"><span className="hf-sr-only">Open</span></th></tr></thead>
              <tbody>{overview.data.imports.map(j => <tr key={j.id}><th scope="row" style={{ overflowWrap: 'anywhere' }}>{j.fileName}</th><td>{STATUS[j.status]}</td><td className="num">{j.invited} of {j.rows}</td>
                <td><button type="button" className="hf-btn secondary" onClick={() => setId(j.id)}>Open<span className="hf-sr-only"> {j.fileName}</span></button></td></tr>)}</tbody>
            </table>
          </section>
        )}
      </> : <Loaded query={job} what="this import">{j => <Job job={j} start={() => start.mutate(j.id)} starting={start.isPending} error={start.error} problems={() => download.mutate([`${j.id}/problems`, 'people-problems.csv'])} again={again} />}</Loaded>}
    </div>
  )
}

function Job({ job: j, start, starting, error, problems, again }: { job: ImportJob; start: () => void; starting: boolean; error: unknown; problems: () => void; again: () => void }) {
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
        <div style={{ overflowX: 'auto' }} tabIndex={0} role="region" aria-label="Lines with a problem">
          <table className="hf-bill-table">
            <caption>Lines with a problem</caption>
            <thead><tr><th scope="col" className="num">Line</th><th scope="col">Email</th><th scope="col">Problem</th></tr></thead>
            <tbody>{j.problems.map(p => <tr key={p.line}><th scope="row" className="num">{p.line}</th><td style={{ overflowWrap: 'anywhere' }}>{p.email || '—'}</td><td>{p.problem}</td></tr>)}</tbody>
          </table>
        </div>
        {wrong > j.problems.length && <p className="hint">The first {j.problems.length} of {wrong}. The file has all of them.</p>}
        <div><button type="button" className="hf-btn secondary" onClick={problems}><Download size={15} aria-hidden="true" />Download these lines to correct them</button></div>
      </>}
    </section>
  )
}
