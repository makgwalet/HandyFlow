// src/components/ui/DataGrid.tsx — every list: paging, order, search and filters by the server, a choice of columns, saved views, export, and cards on a phone.
//
//   const grid = useGrid({ sort: 'name', filters: ['status'] })
//   const list = useQuery({ queryKey: ['people', grid.page, …], queryFn: …, placeholderData: keepPreviousData })
//   <DataGrid id="people" caption="People" grid={grid} query={list} columns={COLUMNS} rowKey={p => p.id} empty={<EmptyState …/>} />
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { ArrowDown, ArrowUp, ChevronLeft, ChevronRight, Columns3, Download, Star, X } from 'lucide-react'
import { useAuthStore } from '../../store/auth.store'
import { errorMessage } from '../../store/toast.store'
import { Drop } from './Drop'
import { ErrorState } from './ErrorState'
import { Skeleton } from './Skeleton'
import { download, SIZES, toCsv, type Cell, type Grid } from './grid'
import './ui.css'

export interface Column<T> {
  key: string
  title: string
  cell: (row: T) => ReactNode
  /** Can be ordered by. The server gets the key. */
  sort?: boolean
  /** Numbers and money: right-aligned, in figures of one width. */
  number?: boolean
  /** The value for the export. A column without it is not exported. */
  text?: (row: T) => Cell
  /** Hidden until the person asks for it. The first column always shows. */
  extra?: boolean
  /** The heading is only read out: for a column of buttons. */
  quiet?: boolean
}

export interface DataGridProps<T> {
  /** Names the saved views and the choice of columns on this device. Without it, neither is offered. */
  id?: string
  /** What the list is. It is read out before the table. */
  caption: string
  showCaption?: boolean
  grid: Grid
  query: { data: { rows: T[]; total: number } | undefined; isError?: boolean; error?: unknown; isFetching?: boolean; refetch?: () => unknown }
  columns: Column<T>[]
  rowKey: (row: T) => string
  /** For a list with nothing in it, not for a search that found nothing. */
  empty: ReactNode
  /** The words in the search box; without them there is no search. */
  search?: string
  /** Fields for the filters, as SelectField. They call grid.setFilter. */
  filters?: ReactNode
  /** Buttons that go with the list. */
  actions?: ReactNode
  exports?: {
    fileName: string
    /** Every row that matches, not only this page. */
    all: () => Promise<T[]> | T[]
    /** Above EXPORT_HERE rows: asks the server to make the file and to tell the person when it is ready. */
    inBackground?: () => Promise<unknown>
  }
  /** Short lists: no line with the number of rows and pages while everything fits on one page. */
  compact?: boolean
}

/** More than this is made on the server, in the background. */
export const EXPORT_HERE = 5000

interface View { name: string; sort: string; search: string; filters: Record<string, string>; size: number }
interface Kept { hidden: string[]; shown: string[]; views: View[] }
const NOTHING: Kept = { hidden: [], shown: [], views: [] }

/** On this device, per person and company. */
function useKept(id: string | undefined): [Kept, (k: Kept) => void] {
  const who = useAuthStore(s => s.user ? `${s.user.tenantId}:${s.user.userId}` : '-'), key = `hf-grid:${id}:${who}`
  const [kept, setKept] = useState<Kept>(() => { try { return { ...NOTHING, ...JSON.parse((id && localStorage.getItem(key)) || '{}') } } catch { return NOTHING } })
  return [kept, k => { setKept(k); try { if (id) localStorage.setItem(key, JSON.stringify(k)) } catch { /* it then lasts as long as the page */ } }]
}

export function DataGrid<T>({ id, caption, showCaption = false, grid, query, columns, rowKey, empty, search, filters, actions, exports, compact = false }: DataGridProps<T>) {
  const [kept, keep] = useKept(id)
  const shown = columns.filter((c, i) => i === 0 || c.quiet || (c.extra ? kept.shown.includes(c.key) : !kept.hidden.includes(c.key)))
  const { data } = query, pages = data ? Math.max(1, Math.ceil(data.total / grid.size)) : 1
  const top = useRef<HTMLDivElement>(null)
  const { page, setPage } = grid
  // Rows were removed, or an old link points past the end.
  useEffect(() => { if (data && !query.isFetching && page > 0 && page >= pages) setPage(pages - 1) }, [data, query.isFetching, page, pages, setPage])
  const go = (to: number) => { setPage(to); top.current?.focus() }

  if (!data) return query.isError && !query.isFetching
    ? <ErrorState title={`We could not load ${caption.charAt(0).toLowerCase()}${caption.slice(1)}`} error={query.error} onRetry={query.refetch && (() => { void query.refetch!() })} />
    : <Skeleton shape="rows" label={`Loading ${caption}`} />
  if (data.total === 0 && grid.active === 0) return <>{actions && <div className="hf-grid-bar">{actions}</div>}{empty}</>

  const by = grid.sort.replace(/^-/, ''), down = grid.sort.startsWith('-')
  const canChoose = !!id && columns.filter(c => !c.quiet).length > 2
  const hasBar = search || filters || actions || exports || canChoose
  return (
    <div className="hf-grid">
      {hasBar && (
        <div className="hf-grid-bar">
          {search && <SearchBox label={search} value={grid.search} onChange={grid.setSearch} />}
          {filters}
          {grid.active > 0 && <button type="button" className="hf-btn secondary" onClick={grid.clearAll}>Clear all ({grid.active})</button>}
          <span className="space" />
          {id && (search || filters) && <Views grid={grid} kept={kept} keep={keep} />}
          {canChoose && <Drop name="Columns" icon={<Columns3 size={15} aria-hidden="true" />}>
            {columns.slice(1).filter(c => !c.quiet).map(c => {
              const on = shown.includes(c), change = (list: string[], add: boolean) => add ? [...list, c.key] : list.filter(k => k !== c.key)
              return <label key={c.key} className="hf-tick"><input type="checkbox" checked={on} onChange={() => keep(c.extra ? { ...kept, shown: change(kept.shown, !on) } : { ...kept, hidden: change(kept.hidden, on) })} /><span>{c.title}</span></label>
            })}
          </Drop>}
          {exports && data.total > 0 && <Export {...{ exports, columns, total: data.total }} />}
          {actions}
        </div>
      )}
      {query.isError && !query.isFetching && <div role="alert" className="hf-say bad">This list may be out of date. {errorMessage(query.error)} {query.refetch && <button type="button" className="hf-btn secondary" onClick={() => { void query.refetch!() }}>Try again</button>}</div>}
      <div ref={top} tabIndex={-1} className="hf-grid-body" aria-busy={query.isFetching || undefined}>
        {data.total === 0 ? <div className="hf-state"><strong>Nothing matches</strong><p>No {caption.toLowerCase()} fit this search and these filters.</p><button type="button" className="hf-btn secondary" onClick={grid.clearAll}>Clear all</button></div> : (
          // The roles are written out because the styles turn the table into cards on a phone, and a browser then forgets that it is one.
          <table role="table">
            <caption className={showCaption ? undefined : 'hf-sr-only'}>{caption}</caption>
            <thead role="rowgroup"><tr role="row">{shown.map(c => (
              <th key={c.key} scope="col" role="columnheader" className={c.number ? 'num' : undefined} aria-sort={c.sort && by === c.key ? (down ? 'descending' : 'ascending') : undefined}>
                {c.quiet ? <span className="hf-sr-only">{c.title}</span> : c.sort
                  ? <button type="button" onClick={() => grid.setSort(by === c.key && !down ? `-${c.key}` : c.key)}>{c.title}{by === c.key && (down ? <ArrowDown size={13} aria-hidden="true" /> : <ArrowUp size={13} aria-hidden="true" />)}</button>
                  : c.title}
              </th>))}</tr></thead>
            <tbody role="rowgroup">{data.rows.map(row => (
              <tr key={rowKey(row)} role="row">{shown.map((c, i) => i === 0
                ? <th key={c.key} scope="row" role="rowheader">{c.cell(row)}</th>
                : <td key={c.key} role="cell" className={c.number ? 'num' : c.quiet ? 'do' : undefined} data-label={c.quiet ? undefined : c.title}><div>{c.cell(row)}</div></td>)}</tr>
            ))}</tbody>
          </table>
        )}
      </div>
      {data.total > 0 && !(compact && pages === 1) && (
        <div className="hf-grid-foot">
          <span role="status">{pages === 1 && data.rows.length === data.total ? `${data.total} in total` : `${page * grid.size + 1} to ${page * grid.size + data.rows.length} of ${data.total}`}</span>
          <span className="space" />
          {data.total > SIZES[0] && <label className="size">Rows <select value={grid.size} onChange={e => grid.setSize(Number(e.target.value))}>{SIZES.map(s => <option key={s}>{s}</option>)}</select></label>}
          {pages > 1 && <nav aria-label={`Pages of ${caption}`}>
            <button type="button" className="hf-btn secondary" disabled={page === 0} onClick={() => go(page - 1)}><ChevronLeft size={15} aria-hidden="true" />Previous</button>
            <span>Page {page + 1} of {pages}</span>
            <button type="button" className="hf-btn secondary" disabled={page >= pages - 1} onClick={() => go(page + 1)}>Next<ChevronRight size={15} aria-hidden="true" /></button>
          </nav>}
        </div>
      )}
    </div>
  )
}

/** Asks 250 ms after the last letter. */
function SearchBox({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  const [text, setText] = useState(value), [given, setGiven] = useState(value)
  // Changed from outside: Clear all, Back, a saved view.
  if (given !== value) { setGiven(value); setText(value) }
  const change = useRef(onChange)
  useEffect(() => { change.current = onChange })
  useEffect(() => {
    if (text === value) return
    const t = window.setTimeout(() => change.current(text), 250)
    return () => window.clearTimeout(t)
  }, [text, value])
  return <input type="search" className="search" aria-label={label} placeholder={label} value={text} onChange={e => setText(e.target.value)} />
}

function Views({ grid, kept, keep }: { grid: Grid; kept: Kept; keep: (k: Kept) => void }) {
  const [name, setName] = useState('')
  const save = () => {
    const view: View = { name: name.trim(), sort: grid.sort, search: grid.search, filters: grid.filters, size: grid.size }
    if (!view.name) return
    keep({ ...kept, views: [...kept.views.filter(v => v.name !== view.name), view] })
    setName('')
  }
  return (
    <Drop name="Views" icon={<Star size={15} aria-hidden="true" />}>
      {kept.views.length === 0 && <p>No saved views on this device.</p>}
      {kept.views.map(v => (
        <div key={v.name} className="view">
          <button type="button" className="hf-btn secondary" onClick={() => grid.apply(v)}>{v.name}</button>
          <button type="button" className="hf-icon" aria-label={`Delete view ${v.name}`} onClick={() => keep({ ...kept, views: kept.views.filter(o => o !== v) })}><X size={15} aria-hidden="true" /></button>
        </div>
      ))}
      <form onSubmit={e => { e.preventDefault(); save() }}>
        <label>Save this search, filters and order as<input value={name} maxLength={40} onChange={e => setName(e.target.value)} /></label>
        <button type="submit" className="hf-btn secondary" disabled={!name.trim()}>Save view</button>
      </form>
    </Drop>
  )
}

function Export<T>({ exports, columns, total }: { exports: NonNullable<DataGridProps<T>['exports']>; columns: Column<T>[]; total: number }) {
  const [busy, setBusy] = useState(false), [said, setSaid] = useState('')
  const run = async () => {
    setBusy(true)
    setSaid('')
    try {
      if (total > EXPORT_HERE) {
        if (exports.inBackground) { await exports.inBackground(); setSaid('We are making the file and tell you when it is ready.') }
        else setSaid(`At most ${EXPORT_HERE.toLocaleString('en-ZA')} rows in one file. Use a filter to export a part.`)
      } else {
        const out = columns.filter(c => c.text), rows = await exports.all()
        download(`${exports.fileName}.csv`, toCsv(out.map(c => c.title), rows.map(r => out.map(c => c.text!(r)))))
        setSaid('Exported.')
      }
    } catch (e) { setSaid(errorMessage(e, 'The export did not work. Please try again.')) } finally { setBusy(false) }
  }
  return <><button type="button" className="hf-btn secondary" disabled={busy} onClick={() => void run()}><Download size={15} aria-hidden="true" />{busy ? 'Exporting…' : 'Export'}</button><span role="status" className="said">{said}</span></>
}
