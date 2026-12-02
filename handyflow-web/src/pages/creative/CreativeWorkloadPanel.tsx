import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { useUsers } from '../contracting/useContractUsers'

interface Row {
  person: string | null; weeks: number[]; overdue: number; later: number; noDate: number
  openTasks: number; tasksWithoutEstimate: number; overloaded: boolean; loggedThisWeek: number | null
}
interface Capacity { weekStarts: string[]; hoursPerWeek: number; truncated: boolean; rows: Row[] }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none', width: 90 }
const danger = 'var(--hf-danger, #b42318)'
const h = (n: number) => (n === 0 ? '–' : `${n.toLocaleString('en-ZA', { maximumFractionDigits: 1 })} h`)
const day = (iso: string) => new Date(iso + 'T00:00:00').toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' })

/** Estimated hours of open tasks per person by the week they are due. Planned hours only; it does not know leave or public holidays. */
export function CreativeWorkloadPanel() {
  const [weeks, setWeeks] = useState('4')
  const [perWeek, setPerWeek] = useState('40')
  const { nameOf } = useUsers()

  const w = Math.min(8, Math.max(1, Math.floor(Number(weeks)) || 4))
  const p = Number(perWeek) > 0 && Number(perWeek) <= 168 ? Number(perWeek) : 40
  const { data, error, isLoading } = useQuery<Capacity>({
    queryKey: ['creative-capacity', w, p],
    queryFn: async () => (await apiClient.get('/api/v1/creative/capacity', { params: { weeks: w, hoursPerWeek: p } })).data,
    retry: false,
  })
  const message = (error as ApiError | null)?.response?.data?.message

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap', fontSize: 12 }}>
        <label>Weeks <input aria-label="Weeks" type="number" min="1" max="8" value={weeks} onChange={e => setWeeks(e.target.value)} style={inp} /></label>
        <label>Hours per person per week <input aria-label="Hours per week" type="number" min="1" max="168" value={perWeek} onChange={e => setPerWeek(e.target.value)} style={inp} /></label>
      </div>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
        Estimated hours of tasks that are not done, by the week they are due. Tasks with no estimate add no hours. Leave and public holidays are not taken off.
      </div>
      {message && <div role="alert" style={{ color: danger, fontSize: 13 }}>{message}</div>}
      {isLoading && <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>}
      {data && data.rows.length === 0 && <div style={{ color: 'var(--hf-text-muted)', fontSize: 13 }}>No open tasks.</div>}
      {data && data.truncated && <div style={{ fontSize: 12, color: danger }}>Only the first 5,000 open tasks were read.</div>}
      {data && data.rows.length > 0 && (
        <div style={{ overflowX: 'auto' }}>
          <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 12, whiteSpace: 'nowrap' }}>
            <thead>
              <tr style={{ textAlign: 'left', color: 'var(--hf-text-muted)' }}>
                <th style={{ padding: '6px 8px' }}>Person</th>
                <th style={{ padding: '6px 8px' }}>Late</th>
                {data.weekStarts.map(s => <th key={s} style={{ padding: '6px 8px' }}>Week of {day(s)}</th>)}
                <th style={{ padding: '6px 8px' }}>Later</th>
                <th style={{ padding: '6px 8px' }}>No date</th>
                <th style={{ padding: '6px 8px' }}>Open tasks</th>
                <th style={{ padding: '6px 8px' }}>Logged this week</th>
              </tr>
            </thead>
            <tbody>
              {data.rows.map(r => (
                <tr key={r.person ?? 'none'} style={{ borderTop: '1px solid var(--hf-border)' }}>
                  <td style={{ padding: '6px 8px', fontWeight: 600 }}>{r.person ? nameOf(r.person) : 'Not assigned'}{r.overloaded && <span style={{ color: danger }}> · over capacity</span>}</td>
                  <td style={{ padding: '6px 8px', color: r.overdue > 0 ? danger : undefined }}>{h(r.overdue)}</td>
                  {r.weeks.map((x, i) => (
                    <td key={i} style={{ padding: '6px 8px', color: r.person && x > data.hoursPerWeek ? danger : undefined, fontWeight: r.person && x > data.hoursPerWeek ? 700 : 400 }}>
                      {h(x)}{r.person && x > 0 ? <span style={{ color: 'var(--hf-text-muted)', fontWeight: 400 }}> ({Math.round((x / data.hoursPerWeek) * 100)}%)</span> : null}
                    </td>
                  ))}
                  <td style={{ padding: '6px 8px' }}>{h(r.later)}</td>
                  <td style={{ padding: '6px 8px' }}>{h(r.noDate)}</td>
                  <td style={{ padding: '6px 8px' }}>{r.openTasks}{r.tasksWithoutEstimate > 0 ? ` (${r.tasksWithoutEstimate} without an estimate)` : ''}</td>
                  <td style={{ padding: '6px 8px' }}>{r.loggedThisWeek == null ? '–' : h(r.loggedThisWeek)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
