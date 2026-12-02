import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Row { key: string; label: string; jobs: number; jobsWithoutRevenue: number; revenue: number; cost: number; margin: number; marginPercent: number | null; hours: number; unratedHours: number; lossMaking: boolean; freelancerCost: number }
interface Report { from: string; to: string; groupBy: 'CLIENT' | 'TYPE' | 'JOB'; truncated: boolean; total: Row; rows: Row[] }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn2: React.CSSProperties = { display: 'inline-flex', background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 500, cursor: 'pointer' }
const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 12px', background: 'var(--hf-surface)' }
const money = (n: number) => `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const iso = (d: Date) => d.toISOString().slice(0, 10)
const GROUPS: { id: Report['groupBy']; label: string }[] = [{ id: 'CLIENT', label: 'By client' }, { id: 'TYPE', label: 'By job type' }, { id: 'JOB', label: 'By job' }]
const danger = 'var(--hf-danger, #b42318)'

/** Revenue, cost and margin of jobs created in a period. All money excludes VAT. */
export function CreativeReportsPanel() {
  const [from, setFrom] = useState(() => { const d = new Date(); d.setFullYear(d.getFullYear() - 1); return iso(d) })
  const [to, setTo] = useState(() => iso(new Date()))
  const [groupBy, setGroupBy] = useState<Report['groupBy']>('CLIENT')

  const { data, error, isLoading } = useQuery<Report>({
    queryKey: ['creative-report-profit', from, to, groupBy],
    queryFn: async () => (await apiClient.get('/api/v1/creative/reports/profitability', { params: { from, to, groupBy } })).data,
    enabled: !!from && !!to,
    retry: false,
  })
  const message = (error as ApiError | null)?.response?.data?.message

  const exportCsv = () => {
    if (!data) return
    const cell = (v: string | number | null) => `"${String(v ?? '').replace(/"/g, '""').replace(/^([=+\-@])/, "'$1")}"`
    const lines = [['Name', 'Jobs', 'Jobs without revenue', 'Revenue', 'Cost', 'Of which freelancers', 'Margin', 'Margin %', 'Hours', 'Hours without a rate'].map(cell).join(',')]
    for (const r of [...data.rows, data.total]) lines.push([r.label, r.jobs, r.jobsWithoutRevenue, r.revenue, r.cost, r.freelancerCost, r.margin, r.marginPercent, r.hours, r.unratedHours].map(cell).join(','))
    const url = URL.createObjectURL(new Blob([lines.join('\n')], { type: 'text/csv' }))
    const a = document.createElement('a')
    a.href = url; a.download = `creative-profitability-${from}-to-${to}.csv`
    document.body.appendChild(a); a.click(); a.remove()
    URL.revokeObjectURL(url)
  }

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
        <label style={{ fontSize: 12 }}>From <input aria-label="From" type="date" value={from} max={to} onChange={e => setFrom(e.target.value)} style={inp} /></label>
        <label style={{ fontSize: 12 }}>To <input aria-label="To" type="date" value={to} min={from} onChange={e => setTo(e.target.value)} style={inp} /></label>
        {GROUPS.map(g => (
          <button key={g.id} onClick={() => setGroupBy(g.id)} aria-pressed={groupBy === g.id}
            style={{ ...btn2, fontWeight: groupBy === g.id ? 700 : 500, borderColor: groupBy === g.id ? 'var(--hf-primary)' : 'var(--hf-border)' }}>{g.label}</button>
        ))}
        <button onClick={exportCsv} disabled={!data} style={{ ...btn2, marginLeft: 'auto' }}>Export CSV</button>
      </div>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
        Jobs created in the period, cancelled jobs left out. Revenue is the quote plus approved scope changes. Cost is logged time at its rate, other costs and approved freelancer cost. Excludes VAT.
      </div>

      {message && <div role="alert" style={{ color: danger, fontSize: 13 }}>{message}</div>}
      {isLoading && <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>}

      {data && (
        <>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 8 }}>
            <div style={card}><div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>Revenue</div><div style={{ fontSize: 16, fontWeight: 700 }}>{money(data.total.revenue)}</div></div>
            <div style={card}><div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>Cost</div><div style={{ fontSize: 16, fontWeight: 700 }}>{money(data.total.cost)}</div>{data.total.freelancerCost > 0 && <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>incl. {money(data.total.freelancerCost)} freelancers</div>}</div>
            <div style={card}>
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>Margin</div>
              <div style={{ fontSize: 16, fontWeight: 700, color: data.total.lossMaking ? danger : 'var(--hf-text)' }}>{money(data.total.margin)}</div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{data.total.marginPercent != null ? `${data.total.marginPercent}% of revenue` : 'No revenue'}</div>
            </div>
            <div style={card}><div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>Jobs</div><div style={{ fontSize: 16, fontWeight: 700 }}>{data.total.jobs}</div>
              {data.total.jobsWithoutRevenue > 0 && <div style={{ fontSize: 11, color: danger }}>{data.total.jobsWithoutRevenue} with no quote</div>}</div>
            <div style={card}><div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>Hours logged</div><div style={{ fontSize: 16, fontWeight: 700 }}>{data.total.hours}h</div>
              {data.total.unratedHours > 0 && <div style={{ fontSize: 11, color: danger }}>{data.total.unratedHours}h have no rate</div>}</div>
          </div>
          {data.truncated && <div role="alert" style={{ fontSize: 12, color: danger }}>Only the newest 2,000 jobs in this period were read. Shorten the period for complete figures.</div>}
          {data.total.unratedHours > 0 && <div style={{ fontSize: 12, color: danger }}>Hours without an hourly rate add no cost, so margins here may look better than they are. Set a default rate on those jobs.</div>}

          <div style={{ overflowX: 'auto' }}>
            <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 13, whiteSpace: 'nowrap' }}>
              <thead>
                <tr style={{ textAlign: 'left', color: 'var(--hf-text-muted)', fontSize: 11 }}>
                  <th style={{ padding: '6px 8px' }}>{groupBy === 'CLIENT' ? 'Client' : groupBy === 'TYPE' ? 'Job type' : 'Job'}</th>
                  <th style={{ padding: '6px 8px', textAlign: 'right' }}>Jobs</th>
                  <th style={{ padding: '6px 8px', textAlign: 'right' }}>Revenue</th>
                  <th style={{ padding: '6px 8px', textAlign: 'right' }}>Cost</th>
                  <th style={{ padding: '6px 8px', textAlign: 'right' }}>Margin</th>
                  <th style={{ padding: '6px 8px', textAlign: 'right' }}>Margin %</th>
                  <th style={{ padding: '6px 8px', textAlign: 'right' }}>Hours</th>
                </tr>
              </thead>
              <tbody>
                {data.rows.length === 0 && <tr><td colSpan={7} style={{ padding: 12, color: 'var(--hf-text-muted)' }}>No jobs in this period.</td></tr>}
                {data.rows.map(r => (
                  <tr key={r.key} style={{ borderTop: '1px solid var(--hf-border)' }}>
                    <td style={{ padding: '6px 8px' }}>{r.label}{r.jobsWithoutRevenue > 0 ? <span style={{ color: danger, fontSize: 11 }}> · {r.jobsWithoutRevenue} no quote</span> : null}</td>
                    <td style={{ padding: '6px 8px', textAlign: 'right' }}>{r.jobs}</td>
                    <td style={{ padding: '6px 8px', textAlign: 'right' }}>{money(r.revenue)}</td>
                    <td style={{ padding: '6px 8px', textAlign: 'right' }}>{money(r.cost)}</td>
                    <td style={{ padding: '6px 8px', textAlign: 'right', color: r.lossMaking ? danger : undefined, fontWeight: r.lossMaking ? 700 : 400 }}>{money(r.margin)}{r.lossMaking ? ' (loss)' : ''}</td>
                    <td style={{ padding: '6px 8px', textAlign: 'right' }}>{r.marginPercent != null ? `${r.marginPercent}%` : '—'}</td>
                    <td style={{ padding: '6px 8px', textAlign: 'right' }}>{r.hours}h</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  )
}
