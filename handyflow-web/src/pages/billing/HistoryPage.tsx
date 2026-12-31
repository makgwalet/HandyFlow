// src/pages/billing/HistoryPage.tsx — every change to the subscription: who, when, before, after and what it did to the price.
import { DataGrid, type Column } from '../../components/ui/DataGrid'
import { EmptyState } from '../../components/ui/EmptyState'
import { useGrid } from '../../components/ui/grid'
import { useCatalogue, useHistory, useMarketplace, withOwn, type HistoryEvent } from './billing.api'
import { dateText, eventText, rand } from './billing.format'
import { ButtonLink } from './parts'

const time = (at: string) => new Date(at).toLocaleTimeString('en-ZA', { hour: '2-digit', minute: '2-digit', timeZone: 'Africa/Johannesburg' })

function Effect({ e }: { e: HistoryEvent }) {
  const before = e.before?.nextMonthExVat, after = e.after?.nextMonthExVat
  if (!before || !after) return <span className="hf-bill-muted">No change</span>
  return <span>{e.monthlyChange ? `${Number(e.monthlyChange) > 0 ? '+' : ''}${rand(e.monthlyChange)}` : 'No change'}<span className="sub">{rand(before)} to {rand(after)} excl. VAT</span></span>
}

export function HistoryPage() {
  const grid = useGrid(), history = useHistory(grid.page, grid.size), catalogue = useCatalogue(), marketplace = useMarketplace()
  const name = (key: string) => withOwn(catalogue.data?.modules, marketplace.data).find(m => m.key === key)?.shortName ?? key
  const columns: Column<HistoryEvent>[] = [
    { key: 'what', title: 'What', cell: e => <>{eventText(e, name)}{e.after?.effectiveOn && e.kind !== 'CHANGE_UNDONE' && <span className="sub">From {dateText(e.after.effectiveOn)}</span>}{e.reason && e.actor === 'CUSTOMER' && <span className="sub">“{e.reason}”</span>}</> },
    { key: 'when', title: 'When', cell: e => `${dateText(e.at)}, ${time(e.at)}` },
    { key: 'who', title: 'Who', cell: e => e.who },
    { key: 'effect', title: 'Next month’s invoice', number: true, cell: e => <Effect e={e} /> },
  ]
  return (
    <section className="hf-bill-panel">
      <DataGrid caption="Changes to your subscription" showCaption grid={grid} columns={columns} rowKey={e => e.id}
        query={{ ...history, data: history.data && { rows: history.data.items, total: history.data.total } }}
        empty={<EmptyState title="Nothing has changed yet" text="Every change to your plan and applications is kept here, with who made it." action={<ButtonLink to="/billing/marketplace">See the marketplace</ButtonLink>} />} />
    </section>
  )
}
