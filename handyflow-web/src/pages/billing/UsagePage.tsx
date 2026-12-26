// src/pages/billing/UsagePage.tsx
import { useState } from 'react'
import { useUsage } from './billing.api'
import { lastMonths, meterNote } from './billing.format'
import { ButtonLink, Loaded } from './parts'

const monthText = (p: string) => new Date(`${p}-15T12:00:00Z`).toLocaleDateString('en-ZA', { month: 'long', year: 'numeric', timeZone: 'UTC' })
const n = (v: number) => v.toLocaleString('en-ZA')

export function UsagePage() {
  const months = lastMonths(new Date())
  const [period, setPeriod] = useState(months[0])
  const usage = useUsage(period)
  return (
    <>
      <div className="hf-bill-row" style={{ marginBottom: 14 }}>
        <label className="hf-bill-field"><span>Month</span>
          <select value={period} onChange={e => setPeriod(e.target.value)}>{months.map(m => <option key={m} value={m}>{monthText(m)}</option>)}</select>
        </label>
        <ButtonLink to="/billing/plan">Compare plans</ButtonLink>
      </div>
      <Loaded query={usage} what="your usage">{u => (
        <ul className="hf-bill-cards">
          {u.lines.map(m => {
            const tone = m.level === 'AT_LIMIT' ? 'bad' : m.level === 'CLOSE_TO_LIMIT' || m.level === 'NEAR_LIMIT' ? 'warn' : ''
            return (
              <li key={m.key} className="hf-bill-card">
                <h2 style={{ margin: 0 }}>{m.label}</h2>
                <p>{m.used === null ? <span className="hf-bill-big" style={{ fontSize: 18 }}>Not known</span> : <><span className="hf-bill-big">{n(m.used)}</span>{m.limit !== null && <span> of {n(m.limit)}</span>}{m.unit === 'MB' && ' MB'}</>}</p>
                {m.used !== null && m.limit !== null && (
                  <div className={`hf-bill-bar ${tone}`} role="meter" aria-label={m.label} aria-valuemin={0} aria-valuemax={m.limit} aria-valuenow={Math.min(m.used, m.limit)} aria-valuetext={`${n(m.used)} of ${n(m.limit)}`}>
                    <span style={{ width: `${Math.min(100, m.percent ?? 0)}%` }} />
                  </div>
                )}
                <p className="hf-bill-muted">{meterNote(m, u.current)}</p>
              </li>
            )
          })}
        </ul>
      )}</Loaded>
    </>
  )
}
