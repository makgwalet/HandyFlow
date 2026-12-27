// src/pages/measures/MeasurePage.tsx — one measure: the question, the figure, its groups, and the records behind it. The period and the branch are in the address, so a link shows the same.
import { useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { keepPreviousData, useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ChartCard } from '../../components/ui/ChartCard'
import { FactTable } from '../../components/ui/FactTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { TextField } from '../../components/ui/fields'
import { Failure, Loaded, Notice } from '../billing/parts'
import { FigureTile } from './FigureTile'
import { Pickers } from './Pickers'
import { ScheduleDialog } from './ScheduleDialog'
import { MEASURES, measuresApi, REPORTS, type Definition, type Figure, type Pick } from './measures.api'
import { cell, day, isNumber, MODULES, say, UNITS } from './measures.logic'
import { PERIODS } from './periods'
import { useDownload } from './useDownload'
import './measures.css'

const CHOSEN = 'CHOSEN'

export function MeasurePage() {
  const { key = '' } = useParams(), [address, setAddress] = useSearchParams()
  const from = address.get('from') ?? '', to = address.get('to') ?? '', chosen = !!from || !!to || address.get('period') === CHOSEN, unit = address.get('unit') ?? ''
  const pick: Pick = chosen ? { from: from || undefined, to: to || undefined, unit: unit || undefined } : { period: address.get('period') ?? undefined, unit: unit || undefined }
  const ready = !chosen || (!!from && !!to), part = address.get('part') ?? undefined
  const put = (change: Record<string, string>) => setAddress(old => { const next = new URLSearchParams(old); for (const [k, v] of Object.entries(change)) if (v) next.set(k, v); else next.delete(k); return next }, { replace: true })
  const q = useQuery({ queryKey: [MEASURES, 'one', key, pick], queryFn: () => measuresApi.one(key, pick), enabled: ready, placeholderData: keepPreviousData })
  const units = useQuery({ queryKey: [MEASURES, 'units'], queryFn: measuresApi.units })
  const about = q.data?.definition
  return (
    <div className="hf-measure">
      <PageHeader title={about?.question ?? 'Figure'} subtitle={about && `${MODULES[about.module] ?? about.module}: ${about.name}`} breadcrumbs={[{ label: 'Home', to: '/dashboard' }, { label: about?.name ?? 'Figure' }]} action={about && <Link className="hf-btn secondary" to={about.screen}>Open in {MODULES[about.module] ?? 'the application'}</Link>} />
      <div className="top">
        <Pickers showPeriod={about?.period !== 'NOW'} periods={[...PERIODS, { key: CHOSEN, label: 'Other days' }]} period={chosen ? CHOSEN : address.get('period') ?? 'THIS_MONTH'}
          onPeriod={p => put(p === CHOSEN ? { period: CHOSEN, part: '' } : { period: p, from: '', to: '', part: '' })} units={units.data ?? []} unit={unit} onUnit={u => put({ unit: u, part: '' })} />
        {chosen && about?.period !== 'NOW' && <div className="hf-pickers"><TextField type="date" label="First day" value={from} max={to || undefined} onChange={v => put({ from: v })} /><TextField type="date" label="Last day" value={to} min={from || undefined} onChange={v => put({ to: v })} /></div>}
      </div>
      {!ready ? <p>Choose the first and the last day.</p> : (
        <Loaded query={q} what="this figure">{({ definition, figure }) => <>
          <div className="figure"><FigureTile about={definition} figure={figure} pick={pick} />
            {definition.partName && figure.state === 'VALUE' && figure.parts.length > 1 && <ChartCard question={`${definition.name} by ${definition.partName.toLowerCase()}`} unit={UNITS[definition.unit]} period={figure.period} kind="bars" series={[definition.name]}
              rows={figure.parts.map(p => ({ label: p.name, values: [p.value === null ? null : Number(p.value)], to: `?${withPart(address, p.name)}` }))} format={v => definition.unit === 'PERCENT' ? String(v) : say(definition.unit, String(v))} />}
          </div>
          <Behind key={JSON.stringify([key, pick, part])} about={definition} figure={figure} pick={pick} part={part} onAll={() => put({ part: '' })} />
          <section aria-label="About this figure" className="about"><h2>About this figure</h2><dl><dt>Comes from</dt><dd>{definition.source}</dd><dt>How it is counted</dt><dd>{definition.counted}</dd><dt>Whom it covers</dt><dd>{COVERS[definition.scope]}</dd></dl></section>
        </>}</Loaded>
      )}
    </div>
  )
}

const withPart = (a: URLSearchParams, part: string) => { const n = new URLSearchParams(a); n.set('part', part); return n.toString() }
const COVERS: Record<Definition['scope'], string> = { DEPOT: 'The depots that you may see', BRANCH: 'The branches that you may see', WHOLE_COMPANY: 'The whole company. These records are not kept by branch, so people who work for some branches do not see it' }

/** The records that were counted. What the figure says is what is listed here. */
function Behind({ about, figure, pick, part, onAll }: { about: Definition; figure: Figure; pick: Pick; part?: string; onAll: () => void }) {
  const qc = useQueryClient(), [planning, setPlanning] = useState(false)
  const list = useInfiniteQuery({ queryKey: [MEASURES, 'records', about.key, pick, part], initialPageParam: undefined as string | undefined, queryFn: ({ pageParam }) => measuresApi.records(about.key, pick, part, pageParam), getNextPageParam: p => p.nextCursor ?? undefined, enabled: figure.state === 'VALUE' || figure.state === 'TOO_SLOW' })
  const rows = list.data?.pages.flatMap(p => p.items), total = part ? figure.parts.find(p => p.name === part)?.records : figure.records
  const load = useDownload()
  const ask = useMutation({ mutationFn: () => measuresApi.ask(about.key, pick, part), onSuccess: r => { void qc.invalidateQueries({ queryKey: [REPORTS] }); if (r.state === 'READY') load.mutate(r.id) } })
  if (figure.state === 'NO_DATA' || figure.state === 'NOT_FOR_BRANCH') return null
  return (
    <section aria-label="The records behind it">
      <div className="head">
        <h2>{part ? `${about.partName}: ${part}` : 'The records behind it'}</h2>
        <div className="buttons">
          {part && <button type="button" className="hf-btn secondary" onClick={onAll}>Show all</button>}
          <button type="button" className="hf-btn secondary" onClick={() => setPlanning(true)}>Send me this regularly</button>
          <button type="button" className="hf-btn primary" disabled={ask.isPending || figure.records === 0} onClick={() => ask.mutate()}>{ask.isPending ? 'One moment…' : 'Download as CSV'}</button>
        </div>
      </div>
      {ask.data && ask.data.state !== 'READY' && <Notice tone="info" role="status"><span>This is a long report, so we make it in the background. You get a notice when it is ready. <Link to="/reports">See my reports</Link></span></Notice>}
      <Failure error={ask.error ?? load.error} />
      {figure.state === 'VALUE' && figure.records === 0 ? <p className="help">There are none now.</p>
        : <Loaded query={{ data: rows, isError: list.isError, error: list.error, isFetching: list.isFetching, refetch: list.refetch } as never} what="the records">{() => <>
          <FactTable showCaption={false} caption={`${about.name}, ${figure.period}`} columns={about.columns.map(c => ({ title: c.label, number: isNumber(c.shown) }))}
            rows={(rows ?? []).map(l => ({ key: l.id, cells: about.columns.map((c, i) => { const words = cell(c.shown, l.values[c.name]); return i === about.columns.findIndex(x => x.shown === 'TEXT') && l.link ? <Link to={l.link}>{words === '–' ? 'Open' : words}</Link> : words }) }))} />
          <p className="help" role="status">{total === undefined || figure.state === 'TOO_SLOW' ? `${rows!.length.toLocaleString('en-ZA')} shown` : `${rows!.length.toLocaleString('en-ZA')} of ${total.toLocaleString('en-ZA')}`}{about.oldestFirst ? ', the oldest first' : ', the newest first'}{figure.from ? `, from ${day(figure.from)} to ${day(figure.to)}` : ''}</p>
          {list.hasNextPage && <button type="button" className="hf-btn secondary" disabled={list.isFetchingNextPage} onClick={() => void list.fetchNextPage()}>{list.isFetchingNextPage ? 'One moment…' : 'Show more'}</button>}
        </>}</Loaded>}
      {planning && <ScheduleDialog start={{ measure: about.key, name: about.name, period: pick.period, unit: pick.unit }} onClose={() => setPlanning(false)} />}
    </section>
  )
}
