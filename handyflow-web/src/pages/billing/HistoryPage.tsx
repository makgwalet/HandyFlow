// src/pages/billing/HistoryPage.tsx — every change to the subscription: who, when, before, after and what it did to the price.
import { useState } from 'react'
import { EmptyState } from '../../components/ui/EmptyState'
import { useCatalogue, useHistory, type HistoryEvent } from './billing.api'
import { dateText, eventText, rand } from './billing.format'
import { ButtonLink, Loaded } from './parts'

const time = (at: string) => new Date(at).toLocaleTimeString('en-ZA', { hour: '2-digit', minute: '2-digit', timeZone: 'Africa/Johannesburg' })

function Effect({ e }: { e: HistoryEvent }) {
  const before = e.before?.nextMonthExVat, after = e.after?.nextMonthExVat
  if (!before || !after) return <span className="hf-bill-muted">No change</span>
  return <span>{e.monthlyChange ? `${Number(e.monthlyChange) > 0 ? '+' : ''}${rand(e.monthlyChange)}` : 'No change'}<span className="hf-bill-muted" style={{ display: 'block' }}>{rand(before)} to {rand(after)} excl. VAT</span></span>
}

export function HistoryPage() {
  const [size, setSize] = useState(25)
  const history = useHistory(size), catalogue = useCatalogue()
  const name = (key: string) => catalogue.data?.modules.find(m => m.key === key)?.shortName ?? key
  return (
    <Loaded query={history} what="the history">{page => page.items.length === 0 ? (
      <EmptyState title="Nothing has changed yet" text="Every change to your plan and applications is kept here, with who made it." action={<ButtonLink to="/billing/marketplace">See the marketplace</ButtonLink>} />
    ) : (
      <section className="hf-bill-panel">
        <table className="hf-bill-table stack">
          <caption>Changes to your subscription</caption>
          <thead><tr><th scope="col">What</th><th scope="col">When</th><th scope="col">Who</th><th scope="col" className="num">Next month’s invoice</th></tr></thead>
          <tbody>
            {page.items.map(e => (
              <tr key={e.id}>
                <th scope="row">{eventText(e, name)}{e.after?.effectiveOn && e.kind !== 'CHANGE_UNDONE' && <span className="hf-bill-muted" style={{ display: 'block' }}>From {dateText(e.after.effectiveOn)}</span>}{e.reason && e.actor === 'CUSTOMER' && <span className="hf-bill-muted" style={{ display: 'block' }}>“{e.reason}”</span>}</th>
                <td data-label="When">{dateText(e.at)}, {time(e.at)}</td>
                <td data-label="Who">{e.who}</td>
                <td data-label="Next month’s invoice" className="num"><Effect e={e} /></td>
              </tr>
            ))}
          </tbody>
        </table>
        {page.total > page.items.length && size < 100 && <div className="hf-bill-actions" style={{ marginTop: 14 }}><button type="button" className="hf-btn secondary" disabled={history.isFetching} onClick={() => setSize(100)}>Show older</button></div>}
        <p className="hf-bill-muted" style={{ marginTop: 10 }}>Showing {page.items.length} of {page.total}</p>
      </section>
    )}</Loaded>
  )
}
