// Desk > Reports (DESK_MANAGE): volume, SLA, backlog ageing and, on the Enterprise plan, response times, categories and workload.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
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

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '14px 18px', marginBottom: 12 }
const inp: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)' }
const ghost: React.CSSProperties = { ...inp, cursor: 'pointer' }
const h: React.CSSProperties = { fontSize: 12, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em', margin: '0 0 8px' }
const unwrap = (r: any) => r.data?.data ?? r.data

function Tile({ label, value }: { label: string; value: string | number }) {
  return (
    <div style={{ ...box, marginBottom: 0, flex: '1 1 150px' }}>
      <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', fontWeight: 600 }}>{label}</div>
      <div style={{ fontSize: 24, fontWeight: 700 }}>{value}</div>
    </div>
  )
}

function Bars({ title, rows, label }: { title: string; rows: Count[]; label?: (s: string) => string }) {
  const max = Math.max(0, ...rows.map(r => r.count))
  return (
    <div style={{ ...box, flex: '1 1 260px' }}>
      <h3 style={h}>{title}</h3>
      {rows.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Nothing in this period.</div>}
      {rows.map(r => (
        <div key={r.label} style={{ display: 'grid', gridTemplateColumns: '110px 1fr 40px', gap: 8, alignItems: 'center', fontSize: 12, padding: '3px 0' }}>
          <span>{label ? label(r.label) : r.label}</span>
          <span aria-hidden style={{ background: 'var(--hf-surface-muted)', borderRadius: 4, height: 8 }}>
            <span style={{ display: 'block', width: `${barPercent(r.count, max)}%`, height: 8, borderRadius: 4, background: 'var(--hf-primary)' }} />
          </span>
          <span style={{ textAlign: 'right' }}>{r.count}</span>
        </div>
      ))}
    </div>
  )
}

export function DeskReportsPanel() {
  const [range, setRange] = useState(presetRange(30))
  const [applied, setApplied] = useState(range)
  const [err, setErr] = useState('')
  const [csvErr, setCsvErr] = useState('')
  const { data: r, isLoading, error } = useQuery<Report>({
    queryKey: ['desk-report', applied.from, applied.to],
    queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/reports', { params: applied })),
  })
  const apply = (next: { from: string; to: string }) => {
    const p = reportPeriodProblem(next.from, next.to)
    if (p) { setErr(p); return }
    setErr(''); setRange(next); setApplied(next)
  }
  const download = async () => {
    setCsvErr('')
    try {
      const res = await apiClient.get('/api/v1/desk/reports/tickets.csv', { params: applied, responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      const a = document.createElement('a'); a.href = url; a.download = `desk-tickets-${applied.from}-to-${applied.to}.csv`; a.click()
      URL.revokeObjectURL(url)
    } catch (e: any) {
      setCsvErr(e?.response?.status === 403 ? 'Downloading tickets needs the Enterprise plan.' : e?.response?.status === 409 ? 'That period has too many tickets. Choose a shorter one.' : 'Could not download.')
    }
  }
  const maxDay = r ? Math.max(1, ...r.createdPerDay, ...r.resolvedPerDay) : 1
  const W = 640, H = 120

  return (
    <div style={{ maxWidth: 980 }}>
      <div style={{ ...box, display: 'flex', gap: 10, alignItems: 'end', flexWrap: 'wrap' }}>
        <label style={{ fontSize: 12 }}>From<br /><input type="date" style={inp} value={range.from} onChange={e => setRange({ ...range, from: e.target.value })} /></label>
        <label style={{ fontSize: 12 }}>To<br /><input type="date" style={inp} value={range.to} onChange={e => setRange({ ...range, to: e.target.value })} /></label>
        <button style={ghost} onClick={() => apply(range)}>Show</button>
        {[7, 30, 90].map(d => <button key={d} style={ghost} onClick={() => apply(presetRange(d))}>Last {d} days</button>)}
        <button style={{ ...ghost, marginLeft: 'auto' }} onClick={download}>Download tickets (CSV)</button>
      </div>
      {(err || csvErr) && <div role="alert" style={{ color: 'var(--hf-danger-text)', fontSize: 13, marginBottom: 10 }}>{err || csvErr}</div>}
      <p style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 0 }}>These figures only count tickets you are allowed to see. Days are South African days.</p>
      {isLoading && <div style={{ fontSize: 13 }}>Loading...</div>}
      {error && <div role="alert" style={{ fontSize: 13, color: 'var(--hf-danger-text)' }}>Could not load the report.</div>}
      {r && (<>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', marginBottom: 12 }}>
          <Tile label="Tickets created" value={r.created} />
          <Tile label="Tickets resolved" value={r.resolved} />
          <Tile label="Open now" value={r.openNow} />
          <Tile label="Resolved within SLA" value={percentLabel(r.slaMetPercent)} />
          <Tile label="First responses late" value={r.firstResponseBreaches} />
        </div>
        <div style={box}>
          <h3 style={h}>Tickets per day</h3>
          <svg role="img" aria-label={`Tickets created and resolved per day, ${r.from} to ${r.to}`} viewBox={`0 0 ${W} ${H + 16}`} style={{ width: '100%', height: 'auto' }}>
            {r.createdPerDay.map((n, i) => {
              const bw = W / r.createdPerDay.length
              const bh = (n / maxDay) * H
              return <rect key={i} x={i * bw + 1} y={H - bh} width={Math.max(1, bw - 2)} height={bh} rx={2} fill="var(--hf-primary)"><title>{`${r.days[i]}: ${n} created, ${r.resolvedPerDay[i]} resolved`}</title></rect>
            })}
            <polyline fill="none" stroke="var(--hf-success-text-strong)" strokeWidth={2}
              points={r.resolvedPerDay.map((n, i) => `${(i + 0.5) * (W / r.resolvedPerDay.length)},${H - (n / maxDay) * H}`).join(' ')} />
          </svg>
          <div style={{ fontSize: 12, display: 'flex', gap: 16 }}>
            <span><span aria-hidden style={{ display: 'inline-block', width: 10, height: 10, background: 'var(--hf-primary)', borderRadius: 2, marginRight: 6 }} />Created</span>
            <span><span aria-hidden style={{ display: 'inline-block', width: 14, height: 2, background: 'var(--hf-success-text-strong)', marginRight: 6, verticalAlign: 'middle' }} />Resolved</span>
          </div>
          <details style={{ marginTop: 8, fontSize: 12 }}>
            <summary>Show as a table</summary>
            <table style={{ width: '100%', marginTop: 6 }}>
              <thead><tr><th align="left">Day</th><th align="right">Created</th><th align="right">Resolved</th></tr></thead>
              <tbody>{r.days.map((d, i) => <tr key={d}><td>{d}</td><td align="right">{r.createdPerDay[i]}</td><td align="right">{r.resolvedPerDay[i]}</td></tr>)}</tbody>
            </table>
          </details>
        </div>
        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap' }}>
          <Bars title="By priority" rows={r.byPriority} label={recordStatusLabel} />
          <Bars title="By type" rows={r.byType} label={recordStatusLabel} />
          <Bars title="By status" rows={r.byStatus} label={recordStatusLabel} />
          <Bars title="Open tickets by age" rows={r.ageing.map(a => ({ label: a.bucket, count: a.count }))} />
        </div>
        {!r.advancedAvailable && (
          <div style={{ ...box, fontSize: 13, color: 'var(--hf-text-muted)' }}>Response times, customer ratings, categories and agent workload are part of the Enterprise plan.</div>
        )}
        {r.advanced && (<>
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', marginBottom: 12 }}>
            <Tile label="Average first response" value={hoursLabel(r.advanced.avgFirstResponseHours)} />
            <Tile label="Average time to resolve" value={hoursLabel(r.advanced.avgResolutionHours)} />
            <Tile label="Typical (median) time to resolve" value={hoursLabel(r.advanced.medianResolutionHours)} />
            <Tile label="Customer rating" value={r.advanced.csatAverage === null ? '—' : `${r.advanced.csatAverage} (${r.advanced.csatResponses})`} />
          </div>
          <div style={box}>
            <h3 style={h}>Categories</h3>
            <table style={{ width: '100%', fontSize: 13 }}>
              <thead><tr><th align="left">Category</th><th align="right">Tickets</th><th align="right">Avg time to resolve</th></tr></thead>
              <tbody>{r.advanced.categories.map(c => <tr key={c.category}><td>{c.category}</td><td align="right">{c.tickets}</td><td align="right">{hoursLabel(c.avgResolutionHours)}</td></tr>)}</tbody>
            </table>
          </div>
          <div style={box}>
            <h3 style={h}>Agent workload</h3>
            <table style={{ width: '100%', fontSize: 13 }}>
              <thead><tr><th align="left">Agent</th><th align="right">Open now</th><th align="right">Resolved in period</th><th align="right">Avg time to resolve</th></tr></thead>
              <tbody>{r.advanced.agents.map(a => <tr key={a.agent}><td>{a.agent}</td><td align="right">{a.openNow}</td><td align="right">{a.resolved}</td><td align="right">{hoursLabel(a.avgResolutionHours)}</td></tr>)}</tbody>
            </table>
          </div>
        </>)}
      </>)}
    </div>
  )
}
