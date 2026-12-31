// src/pages/billing/UsagePage.tsx
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useModuleUsage, useUsage, type ModuleUsage } from './billing.api'
import { lastMonths, meterNote, moduleUsageNotes, rand } from './billing.format'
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
      {period === months[0] && <Modules />}
    </>
  )
}

/** Only for now: a past month is on its invoice. */
function Modules() {
  const usage = useModuleUsage()
  return (
    <Loaded query={usage} what="what your applications use">{list => list.length === 0 ? null : (
      <section aria-labelledby="use-apps" style={{ marginTop: 22 }}>
        <h2 id="use-apps">Applications priced by what you use</h2>
        <p className="hf-bill-muted" style={{ marginBottom: 12 }}>Counted at the end of each month and charged on the next invoice. Nothing closes when you reach a number, and your tier never changes by itself.</p>
        <ul className="hf-bill-cards">{list.map(u => <ModuleCard key={u.moduleKey} u={u} />)}</ul>
      </section>
    )}</Loaded>
  )
}

function ModuleCard({ u }: { u: ModuleUsage }) {
  const p = u.percent ?? 0, bar = u.used !== null && u.included !== null
  return (
    <li className="hf-bill-card">
      <h3 style={{ margin: 0 }}>{u.name}</h3>
      <p>{u.used === null ? <span className="hf-bill-big" style={{ fontSize: 18 }}>Not known</span> : <><span className="hf-bill-big">{n(u.used)}</span><span> {u.used === 1 ? u.unit : u.units}</span></>}</p>
      {bar && (
        <div className={`hf-bill-bar ${p >= 100 ? 'bad' : p >= 80 ? 'warn' : ''}`} role="meter" aria-label={`${u.name}, ${u.units}`} aria-valuemin={0} aria-valuemax={u.included!} aria-valuenow={Math.min(u.used!, u.included!)} aria-valuetext={`${n(u.used!)} of ${n(u.included!)}`}>
          <span style={{ width: `${Math.min(100, p)}%` }} />
        </div>
      )}
      {moduleUsageNotes(u).map(t => <p key={t} className="hf-bill-muted">{t}</p>)}
      {u.cheaper && <p>{u.cheaper.tierName} would cost {rand(u.cheaper.saves.incVat)} less a month incl. VAT. <Link to={`/billing/change?${new URLSearchParams({ kind: 'CHANGE_TIER', module: u.moduleKey, tier: u.cheaper.tierCode })}`}>See what it costs</Link></p>}
    </li>
  )
}
