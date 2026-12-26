// src/pages/billing/PlanPage.tsx — the HandyFlow plans side by side, with what the company uses now next to each limit.
import { useState } from 'react'
import { Link } from 'react-router-dom'
import Chip from '../../components/ui/Chip'
import { usePermission } from '../../hooks/usePermission'
import { useCatalogue, useOverview, useUsage, type Plan } from './billing.api'
import { plural, rand } from './billing.format'
import { ButtonLink, Loaded, NoRight, Price } from './parts'

const LIMITS: [string, string][] = [['SEATS', 'people'], ['INVOICES_ISSUED', 'invoices a month'], ['QUOTES_ISSUED', 'quotes a month']]

export function PlanPage() {
  const catalogue = useCatalogue(), overview = useOverview(), usage = useUsage(null), canManage = usePermission('BILLING_MANAGE')
  const [chosen, setChosen] = useState<'MONTHLY' | 'ANNUAL' | null>(null)
  const period = chosen ?? (overview.data?.annual ? 'ANNUAL' : 'MONTHLY')
  const used = (metric: string) => usage.data?.lines.find(l => l.key === metric)?.used ?? null

  const action = (p: Plan) => {
    const current = overview.data?.tier === p.code, samePeriod = (period === 'ANNUAL') === !!overview.data?.annual
    if (current && samePeriod) return <span className="hf-bill-muted">This is your plan</span>
    if (!(period === 'ANNUAL' ? p.annual : p.monthly)) return <a className="hf-btn secondary" href={`mailto:billing@handyflow.co.za?subject=${encodeURIComponent(`${p.name} plan`)}`}>Ask for a price</a>
    if (!canManage) return null
    const q = new URLSearchParams(current ? { kind: 'CHANGE_PERIOD', period } : { kind: 'CHANGE_PLAN', plan: p.code, period })
    return <ButtonLink to={`/billing/change?${q}`} kind="primary">{current ? `Pay ${period === 'ANNUAL' ? 'yearly' : 'monthly'}` : `Look at ${p.name}`}</ButtonLink>
  }

  return (
    <Loaded query={catalogue} what="the plans">{c => (
      <>
        <div className="hf-bill-row" style={{ marginBottom: 14 }}>
          <p className="hf-bill-muted">A higher plan starts at once. A lower plan starts when the period you paid for ends; there is no refund for the rest of it.</p>
          <div className="hf-segmented" role="group" aria-label="Show prices" style={{ minWidth: 220 }}>
            {(['MONTHLY', 'ANNUAL'] as const).map(p => <button key={p} type="button" className="hf-segment" aria-pressed={period === p} style={period === p ? { borderColor: 'var(--hf-primary-text)', color: 'var(--hf-primary-text)', fontWeight: 700 } : undefined} onClick={() => setChosen(p)}>{p === 'MONTHLY' ? 'Monthly' : 'Yearly'}</button>)}
          </div>
        </div>
        {!canManage && <NoRight what="change the plan" />}
        <ul className="hf-bill-cards">
          {c.plans.map(p => {
            const current = overview.data?.tier === p.code, money = period === 'ANNUAL' ? p.annual : p.monthly
            return (
              <li key={p.code} className={`hf-bill-card${current ? ' is-current' : ''}`}>
                <div className="hf-bill-row"><h2 style={{ margin: 0 }}>{p.name}</h2>{current && <Chip tone="info">Your plan</Chip>}</div>
                <div>{money ? <Price money={money} per={period === 'ANNUAL' ? 'year' : 'month'} /> : <span>{period === 'ANNUAL' && p.monthly ? 'Monthly only' : 'Price arranged with HandyFlow'}</span>}</div>
                <ul className="hf-bill-list">
                  {LIMITS.map(([metric, unit]) => {
                    const limit = p.limits[metric], mine = used(metric)
                    return (
                      <li key={metric}>{limit === undefined ? `No limit on ${unit}` : `${limit.toLocaleString('en-ZA')} ${unit}`}
                        {mine !== null && <span className="hf-bill-muted" style={{ display: 'block', ...(limit !== undefined && mine > limit ? { color: 'var(--hf-danger-text-strong)', fontWeight: 600 } : {}) }}>You use {mine.toLocaleString('en-ZA')}{limit !== undefined && mine > limit ? ', more than this plan includes' : ''}</span>}
                      </li>
                    )
                  })}
                  {p.seat && <li>One more person: {rand(p.seat.incVat)} a month incl. VAT <span className="hf-bill-muted">({rand(p.seat.exVat)} excl.)</span></li>}
                  {p.worker && <li>An active field worker: {rand(p.worker.incVat)} a month incl. VAT <span className="hf-bill-muted">({rand(p.worker.exVat)} excl.)</span></li>}
                </ul>
                <div className="hf-bill-card-foot">{action(p)}</div>
              </li>
            )
          })}
        </ul>
        <p className="hf-bill-muted" style={{ marginTop: 14 }}>Applications are priced on their own. See the <Link to="/billing/marketplace">marketplace</Link>. Trials last {plural(c.trialDays, 'day')}.</p>
      </>
    )}</Loaded>
  )
}

