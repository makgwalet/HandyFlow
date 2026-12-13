// src/pages/projects/CapacityPage.tsx
// Who is booked how much, week by week, across the projects you can see. Red means more than 100% of a person's time is booked.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { Empty, ErrorLine, Stat, card, muted, one } from './tabs/pmKit'
import { LEVEL_STYLE, cellTitle, weekLabel, type CapLevel } from './capacity'

interface Share { projectId: string; projectLabel: string; pct: number }
interface Week { start: string; pct: number; level: CapLevel; shares: Share[] }
interface Person { key: string; name: string; role: string | null; peak: number; overWeeks: number; weeks: Week[] }
interface Capacity { from: string; weeks: number; people: Person[]; limitedToYourProjects: boolean }

export function CapacityPage() {
  const [weeks, setWeeks] = useState(12)
  const q = useQuery<Capacity>({
    queryKey: ['pm-capacity', weeks], staleTime: 60_000,
    queryFn: async () => one<Capacity>(await apiClient.get('/api/v1/projects/capacity', { params: { weeks } })),
  })
  if (q.isLoading) return <Empty>Loading…</Empty>
  if (q.isError || !q.data) return <ErrorLine text="Could not load capacity. Try again in a moment." />
  const c = q.data
  const over = c.people.filter(p => p.overWeeks > 0)

  return (
    <div style={{ display: 'grid', gap: 16 }}>
      <div style={{ ...card, display: 'flex', gap: 28, flexWrap: 'wrap', alignItems: 'center' }}>
        <Stat label="People booked" value={c.people.length} />
        <Stat label="Over-booked" value={over.length} tone={over.length > 0 ? 'bad' : 'good'} sub={over.length > 0 ? 'more than 100% in some week' : undefined} />
        <label style={{ marginLeft: 'auto', ...muted }}>Weeks shown{' '}
          <select aria-label="Weeks shown" value={weeks} onChange={e => setWeeks(Number(e.target.value))}>
            {[8, 12, 16, 26].map(n => <option key={n} value={n}>{n}</option>)}
          </select>
        </label>
      </div>
      {c.limitedToYourProjects && <div style={muted}>Showing bookings on the projects you are a member of only, so a person's work elsewhere is not counted.</div>}
      {c.people.length === 0 ? (
        <Empty>Nobody is booked in this period. Add people to a project's Resources with a start date and an allocation percentage.</Empty>
      ) : (
        <div style={{ ...card, overflowX: 'auto' }}>
          <table style={{ borderCollapse: 'separate', borderSpacing: 3, width: '100%' }}>
            <thead>
              <tr>
                <th style={{ textAlign: 'left', fontSize: 12, ...muted }}>Person</th>
                {c.people[0].weeks.map(w => <th key={w.start} style={{ fontSize: 11, fontWeight: 600, ...muted, minWidth: 44 }}>{weekLabel(w.start)}</th>)}
              </tr>
            </thead>
            <tbody>
              {c.people.map(p => (
                <tr key={p.key}>
                  <td style={{ whiteSpace: 'nowrap', paddingRight: 12 }}>
                    <div style={{ fontWeight: 600 }}>{p.name}</div>
                    {p.role && <div style={{ fontSize: 11, ...muted }}>{p.role}</div>}
                  </td>
                  {p.weeks.map(w => {
                    const st = LEVEL_STYLE[w.level]
                    return (
                      <td key={w.start} title={cellTitle(w.pct, w.shares)} aria-label={`${p.name} ${weekLabel(w.start)} ${w.pct}%`}
                        style={{ background: st.bg, color: st.color, textAlign: 'center', fontSize: 12, fontWeight: 700, borderRadius: 4, padding: '6px 2px' }}>
                        {w.pct > 0 ? `${w.pct}%` : ''}
                      </td>
                    )
                  })}
                </tr>
              ))}
            </tbody>
          </table>
          <div style={{ display: 'flex', gap: 14, flexWrap: 'wrap', marginTop: 12, fontSize: 12 }}>
            {(Object.keys(LEVEL_STYLE) as CapLevel[]).map(l => (
              <span key={l} style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                <span style={{ width: 12, height: 12, borderRadius: 3, background: LEVEL_STYLE[l].bg, display: 'inline-block' }} />{LEVEL_STYLE[l].label}
              </span>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}
