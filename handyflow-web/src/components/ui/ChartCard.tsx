// src/components/ui/ChartCard.tsx — a chart that answers one question. The title is the question; unit and period are always there, and so is the same data as a table.
//
//   <ChartCard question="Are sales growing?" unit="Rand, excl. VAT" period="Last 12 months" kind="columns" series={['Sales']} rows={rows} format={rand} />
//
// bars     which is larger: one figure per name, longest first if you order them so
// columns  one figure over time
// line     up to five figures over time
// parts    how a whole divides. Never a pie; from the sixth part on, the smallest are shown together as "Other", and the table has them all.
// The colours are slots in a fixed order (tokens --hf-chart-1 to 5, checked for colour blindness in both themes).
import { useEffect, useId, useRef, useState, type KeyboardEvent, type PointerEvent, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { Skeleton } from './Skeleton'
import './ui.css'

export interface ChartRow {
  label: string
  /** One per series. null is "not known", which is not zero. */
  values: (number | null)[]
  /** The records behind it. */
  to?: string
}
export interface ChartCardProps {
  question: string
  unit: string
  period: string
  /** Against what: "Compared with 2025". */
  comparison?: string
  kind: 'bars' | 'columns' | 'line' | 'parts'
  series: string[]
  rows: ChartRow[]
  format?: (value: number) => string
  /** The list of the records behind the chart. */
  to?: string
  loading?: boolean
  /** Why there is nothing to draw. */
  empty?: string
}

const MOST_SERIES = 5, MOST_PARTS = 5, HEIGHT = 220
const plain = (v: number) => v.toLocaleString('en-ZA', { maximumFractionDigits: 2 })
const colour = (slot: number) => `var(--hf-chart-${slot + 1})`
/** Along the side: 12 500 as "12,5K", so that it fits. */
const short = (v: number) => Math.abs(v) < 10_000 ? plain(v) : v.toLocaleString('en-ZA', { notation: 'compact', maximumFractionDigits: 1 })

export function ChartCard({ question, unit, period, comparison, kind, series, rows, format = plain, to, loading = false, empty = 'There is nothing to show for this period yet.' }: ChartCardProps) {
  const [table, setTable] = useState(false), id = useId()
  const drawn = series.slice(0, MOST_SERIES), nothing = rows.every(r => r.values.every(v => v === null))
  const say = (v: number | null | undefined) => v === null || v === undefined ? 'Not known' : format(v)
  if (import.meta.env.DEV && series.length > MOST_SERIES) console.error(`"${question}" has more than ${MOST_SERIES} series. Split it into several charts.`)
  return (
    <figure className="hf-chart" aria-labelledby={`${id}q`}>
      <figcaption>
        <div><h3 id={`${id}q`}>{to ? <Link to={to}>{question}</Link> : question}</h3><p>{[unit, period, comparison].filter(Boolean).join(' · ')}</p></div>
        {!loading && !nothing && <button type="button" className="hf-btn secondary" aria-pressed={table} onClick={() => setTable(t => !t)}>{table ? 'Show chart' : 'Show table'}</button>}
      </figcaption>
      {loading ? <Skeleton shape="chart" label={`Loading ${question}`} /> : nothing ? <div className="hf-state"><p>{empty}</p></div> : <>
        {!table && <>
          {drawn.length > 1 && kind !== 'parts' && <Legend names={drawn} />}
          {kind === 'bars' ? <Bars rows={rows} say={say} /> : kind === 'parts' ? <Parts rows={rows} say={say} /> : <Plot {...{ question, rows, series: drawn, say, columns: kind === 'columns' }} />}
        </>}
        {/* Always there for a screen reader; the button shows it to everybody. */}
        <div className={table ? 'scroll' : 'hf-sr-only'}>
          <table>
            <caption className="hf-sr-only">{question}, {unit}, {period}</caption>
            <thead><tr><th scope="col"><span className="hf-sr-only">Name</span></th>{series.map(s => <th key={s} scope="col" className="num">{s}</th>)}</tr></thead>
            <tbody>{rows.map((r, i) => <tr key={i}><th scope="row">{r.to && table ? <Link to={r.to}>{r.label}</Link> : r.label}</th>{series.map((s, j) => <td key={s} className="num">{say(r.values[j])}</td>)}</tr>)}</tbody>
          </table>
        </div>
      </>}
    </figure>
  )
}

const Legend = ({ names }: { names: string[] }) => <ul className="legend" aria-hidden="true">{names.map((n, i) => <li key={n}><span style={{ background: colour(i) }} />{n}</li>)}</ul>

type Say = (v: number | null | undefined) => string

/** Name, bar and figure on one line. What cannot be opened is read in the table, so it is hidden here. */
function Bars({ rows, say }: { rows: ChartRow[]; say: Say }) {
  const most = Math.max(0, ...rows.map(r => r.values[0] ?? 0))
  const line = (r: ChartRow) => <>
    <span className="name">{r.label}</span>
    <span className="track"><span className="bar" style={{ width: `calc((100% - 7.5em) * ${most > 0 ? Math.max(0, r.values[0] ?? 0) / most : 0})` }} /><span className="figure">{say(r.values[0])}</span></span>
  </>
  return <ul className="bars">{rows.map((r, i) => <li key={i} aria-hidden={r.to ? undefined : true}>{r.to ? <Link to={r.to}>{line(r)}</Link> : <div>{line(r)}</div>}</li>)}</ul>
}

function Parts({ rows, say }: { rows: ChartRow[]; say: Say }) {
  const [at, setAt] = useState<number | null>(null)
  const known = rows.map(r => ({ label: r.label, value: Math.max(0, r.values[0] ?? 0) })).filter(r => r.value > 0)
  const large = [...known].sort((a, b) => b.value - a.value).slice(0, MOST_PARTS - 1).map(r => r.label)
  const shown = known.length <= MOST_PARTS ? known : [...known.filter(r => large.includes(r.label)), { label: 'Other', value: known.filter(r => !large.includes(r.label)).reduce((s, r) => s + r.value, 0) }]
  const whole = shown.reduce((s, r) => s + r.value, 0), share = (v: number) => `${Math.round(v / whole * 100)}%`
  return (
    <div aria-hidden="true">
      <div className="parts" onPointerLeave={() => setAt(null)}>{shown.map((r, i) => <span key={r.label} className={at !== null && at !== i ? 'dim' : undefined} style={{ flexGrow: r.value, background: colour(i) }} onPointerEnter={() => setAt(i)} />)}</div>
      <ul className="legend list">{shown.map((r, i) => <li key={r.label} className={at === i ? 'at' : undefined}><span style={{ background: colour(i) }} />{r.label}<strong>{say(r.value)}</strong> {share(r.value)}</li>)}</ul>
    </div>
  )
}

/** Clean steps for the side: 0, 20, 40 … */
export function steps(low: number, high: number): number[] {
  const from = Math.min(0, low), to = Math.max(0, high), span = to - from || 1
  const raw = span / 4, ten = 10 ** Math.floor(Math.log10(raw)), step = [1, 2, 5, 10].map(m => m * ten).find(s => s >= raw)!
  const out: number[] = []
  for (let v = Math.floor(from / step) * step; v < to + step; v += step) out.push(Number(v.toPrecision(12)))
  return out
}

function Plot({ question, rows, series, say, columns }: { question: string; rows: ChartRow[]; series: string[]; say: Say; columns: boolean }) {
  const box = useRef<HTMLDivElement>(null), [width, setWidth] = useState(600), [at, setAt] = useState<number | null>(null)
  useEffect(() => {
    if (typeof ResizeObserver === 'undefined' || !box.current) return
    const o = new ResizeObserver(([e]) => setWidth(Math.max(240, Math.round(e.contentRect.width))))
    o.observe(box.current)
    return () => o.disconnect()
  }, [])
  const all = rows.flatMap(r => r.values.slice(0, series.length)).filter((v): v is number => v !== null)
  const marks = steps(Math.min(...all), Math.max(...all)), low = marks[0], high = marks[marks.length - 1]
  const left = 14 + Math.max(...marks.map(m => short(m).length)) * 7, right = 14, topY = 10, bottomY = HEIGHT - 26
  const band = (width - left - right) / rows.length
  const x = (i: number) => left + band * (i + 0.5), y = (v: number) => bottomY - (v - low) / (high - low || 1) * (bottomY - topY)
  const every = Math.ceil(rows.length / Math.max(1, Math.floor((width - left) / 70)))   // so that the names below do not touch

  const near = (e: PointerEvent) => { const r = box.current!.getBoundingClientRect(); setAt(Math.min(rows.length - 1, Math.max(0, Math.floor((e.clientX - r.left - left) / band)))) }
  const onKey = (e: KeyboardEvent) => {
    const next = e.key === 'ArrowRight' ? (at ?? -1) + 1 : e.key === 'ArrowLeft' ? (at ?? rows.length) - 1 : e.key === 'Home' ? 0 : e.key === 'End' ? rows.length - 1 : null
    if (e.key === 'Escape' && at !== null) { e.preventDefault(); setAt(null) }
    if (next === null) return
    e.preventDefault()
    setAt(Math.min(rows.length - 1, Math.max(0, next)))
  }
  const path = (s: number) => rows.reduce((d, r, i) => { const v = r.values[s]; return v === null || v === undefined ? d : `${d}${d && rows[i - 1]?.values[s] !== null ? 'L' : 'M'}${x(i)} ${y(v)}` }, '')
  const wide = Math.min(24, band * 0.7), said: ReactNode = at !== null && <><span>{rows[at].label}</span>{series.map((s, i) => <span key={s} className="line"><i style={{ background: colour(i) }} /><strong>{say(rows[at].values[i])}</strong>{series.length > 1 && ` ${s}`}</span>)}</>

  return (
    <div ref={box} className="plot" role="group" aria-label={`Chart: ${question}. Use the left and right arrows to read each point.`} tabIndex={0} onKeyDown={onKey} onPointerMove={near} onPointerDown={near} onPointerLeave={() => setAt(null)} onBlur={() => setAt(null)}>
      <svg width={width} height={HEIGHT} aria-hidden="true">
        {marks.map(m => <g key={m}><line x1={left} x2={width - right} y1={y(m)} y2={y(m)} className={m === 0 ? 'base' : 'grid'} /><text x={left - 8} y={y(m) + 4} textAnchor="end">{short(m)}</text></g>)}
        {rows.map((r, i) => i % every === 0 && <text key={i} x={x(i)} y={HEIGHT - 6} textAnchor="middle">{r.label}</text>)}
        {at !== null && !columns && <line x1={x(at)} x2={x(at)} y1={topY} y2={bottomY} className="cross" />}
        {columns ? rows.map((r, i) => {
          const v = r.values[0]
          if (v === null || v === undefined) return null
          const h = Math.abs(y(v) - y(0)), c = Math.min(4, h, wide / 2), up = v >= 0 ? -1 : 1, l = x(i) - wide / 2
          return <path key={i} opacity={at !== null && at !== i ? 0.45 : 1} fill={colour(0)} d={`M${l} ${y(0)}v${up * (h - c)}q0 ${up * c} ${c} ${up * c}h${wide - 2 * c}q${c} 0 ${c} ${-up * c}v${-up * (h - c)}z`} />
        }) : series.map((s, i) => <path key={s} d={path(i)} fill="none" stroke={colour(i)} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />)}
        {!columns && series.map((s, i) => rows.map((r, j) => {
          const v = r.values[i]
          // The last point, the one that is pointed at, and a point with nothing on either side, which has no line.
          const alone = (rows[j - 1]?.values[i] ?? null) === null && (rows[j + 1]?.values[i] ?? null) === null
          return v !== null && v !== undefined && (j === at || j === rows.length - 1 || alone) && <circle key={`${s}${j}`} cx={x(j)} cy={y(v)} r={4} fill={colour(i)} className="dot" />
        }))}
      </svg>
      {at !== null && <div className="tip" aria-hidden="true" style={x(at) > width / 2 ? { right: width - x(at) + 12 } : { left: x(at) + 12 }}>{said}</div>}
      <span role="status" className="hf-sr-only">{at === null ? '' : `${rows[at].label}: ${series.map((s, i) => `${series.length > 1 ? `${s} ` : ''}${say(rows[at].values[i])}`).join(', ')}`}</span>
    </div>
  )
}
