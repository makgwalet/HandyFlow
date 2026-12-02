// Desk > Reports (DESK_MANAGE): volume, SLA, backlog ageing and, on the Enterprise plan, response times, categories and workload.
import { useMemo, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { BarChart2, CheckCircle2, Clock, Download, Inbox, Lock, Timer, TriangleAlert } from 'lucide-react'
import { apiClient } from '../../api/client'
import { toast, errorMessage } from '../../store/toast.store'
import StatTile from '../../components/ui/StatTile'
import { DButton, Field, Card, EmptyState, SkeletonRows } from './deskUi'
import { presetRange, reportPeriodProblem, hoursLabel, percentLabel, barPercent, recordStatusLabel } from './desk.logic'

interface Count { label: string; count: number }
interface Report {
  from: string; to: string; created: number; resolved: number; openNow: number; slaMetPercent: number | null; firstResponseBreaches: number
  days: string[]; createdPerDay: number[]; resolvedPerDay: number[]
  byPriority: Count[]; byType: Count[]; byStatus: Count[]; ageing: { bucket: string; count: number }[]
  advancedAvailable: boolean
  advanced: null | {
    avgFirstResponseHours: number | null; avgResolutionHours: number | null; medianResolutionHours: number | null
    csatAverage: number | null; csatResponses: number
    categories: { category: string; tickets: number; avgResolutionHours: number | null }[]
    agents: { agent: string; openNow: number; resolved: number; avgResolutionHours: number | null }[]
  }
}

const unwrap = (r: any) => r.data?.data ?? r.data
const PRESETS = [7, 30, 90]
/** A round gap between axis lines: 1, 2, 5 or 10 times a power of ten, at least 1. */
function niceStep(v: number): number {
  if (v <= 1) return 1
  const p = Math.pow(10, Math.floor(Math.log10(v)))
  const f = v / p
  return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p
}
const dayLabel = (iso: string) => new Date(iso + 'T00:00:00').toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' })

function Bars({ title, rows, label }: { title: string; rows: Count[]; label?: (s: string) => string }) {
  const max = Math.max(0, ...rows.map(r => r.count))
  return (
    <Card title={title}>
      {rows.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Nothing in this period.</div>}
      {rows.map(r => (
        <div key={r.label} style={{ display: 'grid', gridTemplateColumns: 'minmax(70px, 120px) 1fr 36px', gap: 10, alignItems: 'center', fontSize: 12, padding: '4px 0' }}>
          <span style={{ color: 'var(--hf-text-secondary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{label ? label(r.label) : r.label}</span>
          <span aria-hidden style={{ background: 'var(--hf-surface-sunken)', borderRadius: 4, height: 8, overflow: 'hidden' }}>
            <span style={{ display: 'block', width: `${barPercent(r.count, max)}%`, height: 8, borderRadius: 4, background: 'var(--hf-primary)' }} />
          </span>
          <span style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums', fontWeight: 600 }}>{r.count}</span>
        </div>
      ))}
    </Card>
  )
}

/** Created per day as bars, resolved as a line. A crosshair and tooltip follow the pointer and the arrow keys. */
function VolumeChart({ r }: { r: Report }) {
  const [hover, setHover] = useState<number | null>(null)
  const n = r.days.length
  const W = 720, H = 150, padL = 30, padB = 20, padT = 8
  const rawMax = Math.max(1, ...r.createdPerDay, ...r.resolvedPerDay)
  const step = niceStep(rawMax / 4)
  const max = Math.ceil(rawMax / step) * step
  const ticks = useMemo(() => { const t: number[] = []; for (let v = 0; v <= max; v += step) t.push(v); return t }, [max, step])
  const plotW = W - padL
  const bw = plotW / n
  const y = (v: number) => padT + H - (v / max) * H
  const x = (i: number) => padL + i * bw
  const pick = (clientX: number, el: SVGSVGElement) => {
    const box = el.getBoundingClientRect()
    const px = ((clientX - box.left) / box.width) * W
    return Math.max(0, Math.min(n - 1, Math.floor((px - padL) / bw)))
  }
  const labelEvery = Math.max(1, Math.ceil(n / 8))
  return (
    <div style={{ position: 'relative' }}>
      <svg role="img" tabIndex={0} aria-label={`Tickets created and resolved per day, ${r.from} to ${r.to}. Use the left and right arrow keys to read each day.`}
        viewBox={`0 0 ${W} ${H + padB + padT}`} style={{ width: '100%', height: 'auto', display: 'block', outline: 'none' }}
        onMouseMove={e => setHover(pick(e.clientX, e.currentTarget))} onMouseLeave={() => setHover(null)}
        onKeyDown={e => { if (e.key === 'ArrowRight') setHover(h => Math.min(n - 1, (h ?? -1) + 1)); else if (e.key === 'ArrowLeft') setHover(h => Math.max(0, (h ?? n) - 1)); else if (e.key === 'Escape') setHover(null) }}
        onBlur={() => setHover(null)}>
        {ticks.map(t => (
          <g key={t}>
            <line x1={padL} x2={W} y1={y(t)} y2={y(t)} stroke="var(--hf-border-subtle)" strokeWidth={1} />
            <text x={padL - 6} y={y(t) + 3} textAnchor="end" fontSize={10} fill="var(--hf-text-faint)">{t}</text>
          </g>
        ))}
        {r.createdPerDay.map((v, i) => (
          <rect key={i} x={x(i) + 1.5} y={y(v)} width={Math.max(1, bw - 3)} height={padT + H - y(v)} rx={2} fill="var(--hf-primary)" opacity={hover === null || hover === i ? 1 : 0.55} />
        ))}
        <polyline fill="none" stroke="var(--hf-success)" strokeWidth={2} strokeLinejoin="round" strokeLinecap="round"
          points={r.resolvedPerDay.map((v, i) => `${x(i) + bw / 2},${y(v)}`).join(' ')} />
        {r.resolvedPerDay.map((v, i) => (hover === i || n <= 14) && <circle key={i} cx={x(i) + bw / 2} cy={y(v)} r={3} fill="var(--hf-surface)" stroke="var(--hf-success)" strokeWidth={2} />)}
        {r.days.map((d, i) => i % labelEvery === 0 && <text key={d} x={x(i) + bw / 2} y={padT + H + 14} textAnchor="middle" fontSize={10} fill="var(--hf-text-faint)">{dayLabel(d)}</text>)}
        {hover !== null && <line x1={x(hover) + bw / 2} x2={x(hover) + bw / 2} y1={padT} y2={padT + H} stroke="var(--hf-border-strong)" strokeDasharray="3 3" />}
      </svg>
      {hover !== null && (
        <div role="status" style={{ position: 'absolute', top: 0, left: `${Math.min(78, Math.max(0, ((x(hover) + bw / 2) / W) * 100 - 10))}%`, pointerEvents: 'none',
          background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 8, boxShadow: 'var(--hf-shadow-md)', padding: '6px 10px', fontSize: 12 }}>
          <div style={{ fontWeight: 700, marginBottom: 2 }}>{dayLabel(r.days[hover])}</div>
          <div><span aria-hidden style={{ display: 'inline-block', width: 8, height: 8, borderRadius: 2, background: 'var(--hf-primary)', marginRight: 6 }} />{r.createdPerDay[hover]} created</div>
          <div><span aria-hidden style={{ display: 'inline-block', width: 8, height: 2, background: 'var(--hf-success)', marginRight: 6, verticalAlign: 'middle' }} />{r.resolvedPerDay[hover]} resolved</div>
        </div>
      )}
      <div style={{ display: 'flex', gap: 16, fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 6 }}>
        <span><span aria-hidden style={{ display: 'inline-block', width: 10, height: 10, borderRadius: 2, background: 'var(--hf-primary)', marginRight: 6 }} />Created</span>
        <span><span aria-hidden style={{ display: 'inline-block', width: 14, height: 2, background: 'var(--hf-success)', marginRight: 6, verticalAlign: 'middle' }} />Resolved</span>
      </div>
      <details style={{ marginTop: 10, fontSize: 12 }}>
        <summary style={{ cursor: 'pointer', color: 'var(--hf-text-muted)' }}>Show as a table</summary>
        <div className="hf-dk-tablewrap" style={{ maxHeight: 240, overflowY: 'auto', marginTop: 6 }}>
          <table className="hf-dk-table">
            <thead><tr><th>Day</th><th className="num">Created</th><th className="num">Resolved</th></tr></thead>
            <tbody>{r.days.map((d, i) => <tr key={d}><td>{dayLabel(d)}</td><td className="num">{r.createdPerDay[i]}</td><td className="num">{r.resolvedPerDay[i]}</td></tr>)}</tbody>
          </table>
        </div>
      </details>
    </div>
  )
}

export function DeskReportsPanel() {
  const [range, setRange] = useState(presetRange(30))
  const [applied, setApplied] = useState(range)
  const [err, setErr] = useState('')
  const [downloading, setDownloading] = useState(false)
  const { data: r, isLoading, error, isFetching } = useQuery<Report>({
    queryKey: ['desk-report', applied.from, applied.to],
    queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/reports', { params: applied })),
  })
  const apply = (next: { from: string; to: string }) => {
    const p = reportPeriodProblem(next.from, next.to)
    if (p) { setErr(p); return }
    setErr(''); setRange(next); setApplied(next)
  }
  const download = async () => {
    setDownloading(true)
    try {
      const res = await apiClient.get('/api/v1/desk/reports/tickets.csv', { params: applied, responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      const a = document.createElement('a'); a.href = url; a.download = `desk-tickets-${applied.from}-to-${applied.to}.csv`; a.click()
      URL.revokeObjectURL(url)
      toast.success('Download started')
    } catch (e: any) {
      toast.error(e?.response?.status === 403 ? 'Downloading tickets is part of the Enterprise plan.' : e?.response?.status === 409 ? 'That period has too many tickets. Choose a shorter one.' : errorMessage(e, 'Could not download.'))
    } finally { setDownloading(false) }
  }
  const active = (d: number) => { const p = presetRange(d); return p.from === applied.from && p.to === applied.to }

  return (
    <div style={{ maxWidth: 980 }} className="hf-dk-stack">
      <Card>
        <form className="hf-dk-actions" style={{ alignItems: 'flex-end' }} onSubmit={e => { e.preventDefault(); apply(range) }}>
          <Field label="From" htmlFor="rep-from"><input id="rep-from" type="date" className="hf-dk-field" style={{ width: 160 }} value={range.from} onChange={e => setRange({ ...range, from: e.target.value })} /></Field>
          <Field label="To" htmlFor="rep-to"><input id="rep-to" type="date" className="hf-dk-field" style={{ width: 160 }} value={range.to} onChange={e => setRange({ ...range, to: e.target.value })} /></Field>
          <DButton type="submit" variant="primary" loading={isFetching && !isLoading}>Show</DButton>
          <div className="hf-dk-tabs" style={{ margin: 0 }} role="group" aria-label="Quick periods">
            {PRESETS.map(d => <button type="button" key={d} className="hf-dk-tab" aria-selected={active(d)} onClick={() => apply(presetRange(d))}>Last {d} days</button>)}
          </div>
          <DButton type="button" style={{ marginLeft: 'auto' }} loading={downloading} onClick={download}><Download size={14} />Download tickets (CSV)</DButton>
        </form>
        {err && <div role="alert" style={{ marginTop: 10, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
        <div className="hf-dk-hint" style={{ marginTop: 10 }}>These figures only count tickets you are allowed to see. Days are South African days.</div>
      </Card>

      {isLoading && <SkeletonRows rows={3} height={90} />}
      {error && <EmptyState icon={<TriangleAlert size={20} />} title="Could not load the report" text={errorMessage(error)} />}
      {r && r.created === 0 && r.resolved === 0 && r.openNow === 0 && (
        <EmptyState icon={<Inbox size={20} />} title="No tickets in this period" text="Try a longer period, or check back once tickets have been logged." />
      )}
      {r && (r.created > 0 || r.resolved > 0 || r.openNow > 0) && (<>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
          <StatTile label="Tickets created" value={r.created} icon={<Inbox size={18} />} />
          <StatTile label="Tickets resolved" value={r.resolved} icon={<CheckCircle2 size={18} />} tone="ok" />
          <StatTile label="Open now" value={r.openNow} icon={<Clock size={18} />} />
          <StatTile label="Resolved within SLA" value={percentLabel(r.slaMetPercent)} icon={<Timer size={18} />} tone={r.slaMetPercent !== null && r.slaMetPercent < 80 ? 'bad' : 'ok'} />
          <StatTile label="First responses late" value={r.firstResponseBreaches} icon={<TriangleAlert size={18} />} tone={r.firstResponseBreaches > 0 ? 'warn' : 'neutral'} />
        </div>
        <Card title="Tickets per day"><VolumeChart r={r} /></Card>
        <div className="hf-dk-grid2">
          <Bars title="By priority" rows={r.byPriority} label={recordStatusLabel} />
          <Bars title="By type" rows={r.byType} label={recordStatusLabel} />
          <Bars title="By status" rows={r.byStatus} label={recordStatusLabel} />
          <Bars title="Open tickets by age" rows={r.ageing.map(a => ({ label: a.bucket, count: a.count }))} />
        </div>
        {!r.advancedAvailable && (
          <EmptyState icon={<Lock size={20} />} title="More on the Enterprise plan"
            text="Response times, customer ratings, categories, agent workload and the ticket download are part of the Enterprise plan." />
        )}
        {r.advanced && (<>
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
            <StatTile label="Average first response" value={hoursLabel(r.advanced.avgFirstResponseHours)} icon={<Timer size={18} />} />
            <StatTile label="Average time to resolve" value={hoursLabel(r.advanced.avgResolutionHours)} icon={<Clock size={18} />} />
            <StatTile label="Typical (median) time to resolve" value={hoursLabel(r.advanced.medianResolutionHours)} icon={<Clock size={18} />} />
            <StatTile label="Customer rating" value={r.advanced.csatAverage === null ? '—' : `${r.advanced.csatAverage} / 5`} hint={`${r.advanced.csatResponses} rating${r.advanced.csatResponses === 1 ? '' : 's'}`} icon={<BarChart2 size={18} />} />
          </div>
          <div className="hf-dk-grid2">
            <Card title="Categories">
              <div className="hf-dk-tablewrap"><table className="hf-dk-table">
                <thead><tr><th>Category</th><th className="num">Tickets</th><th className="num">Avg to resolve</th></tr></thead>
                <tbody>{r.advanced.categories.map(c => <tr key={c.category}><td>{c.category}</td><td className="num">{c.tickets}</td><td className="num">{hoursLabel(c.avgResolutionHours)}</td></tr>)}</tbody>
              </table></div>
            </Card>
            <Card title="Agent workload">
              <div className="hf-dk-tablewrap"><table className="hf-dk-table">
                <thead><tr><th>Agent</th><th className="num">Open</th><th className="num">Resolved</th><th className="num">Avg to resolve</th></tr></thead>
                <tbody>{r.advanced.agents.map(a => <tr key={a.agent}><td>{a.agent}</td><td className="num">{a.openNow}</td><td className="num">{a.resolved}</td><td className="num">{hoursLabel(a.avgResolutionHours)}</td></tr>)}</tbody>
              </table></div>
            </Card>
          </div>
        </>)}
      </>)}
    </div>
  )
}
