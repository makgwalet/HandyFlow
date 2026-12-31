// src/pages/billing/ApplicationsPage.tsx — every application the company has: tier, price, state, renewal, and changing or removing it.
import { usePermission } from '../../hooks/usePermission'
import { DataGrid, type Column } from '../../components/ui/DataGrid'
import { EmptyState } from '../../components/ui/EmptyState'
import { localPage, useGrid } from '../../components/ui/grid'
import { useCatalogue, useMarketplace, useUndo, withOwn, type Standing } from './billing.api'
import { dateText, discountText, isHeld, priceNote, rand, stateNote } from './billing.format'
import { ButtonLink, Failure, Loaded, ModuleIcon, NoRight, Notice, StateChip } from './parts'

const BY = (name: (key: string) => string) => ({ name: (s: Standing) => name(s.key), price: (s: Standing) => s.price && s.charged ? Number(s.price.incVat) : null, renews: (s: Standing) => s.renewsOn })

export function ApplicationsPage() {
  const catalogue = useCatalogue(), marketplace = useMarketplace(), undo = useUndo(), grid = useGrid(), canManage = usePermission('BILLING_MANAGE')
  const module = (key: string) => withOwn(catalogue.data?.modules, marketplace.data).find(m => m.key === key)
  const name = (key: string) => module(key)?.shortName ?? key

  const columns: Column<Standing>[] = [
    { key: 'name', title: 'Application', sort: true, cell: s => <span className="hf-bill-name"><ModuleIcon module={module(s.key)} /><span>{name(s.key)}<span className="sub">{module(s.key)?.summary}</span></span></span> },
    { key: 'tier', title: 'Tier', cell: s => s.tierName ?? 'Standard' },
    { key: 'price', title: 'Price', number: true, sort: true, cell: s => s.price && s.charged ? <>{rand(s.price.incVat)} incl. VAT<span className="sub">{rand(s.price.exVat)} excl. VAT, a {s.yearly ? 'year' : 'month'}{s.trialEndsAt ? ' after the trial' : ''}</span>{s.discount && <span className="sub">{discountText(s.discount)}</span>}{priceNote(s) && <span className="sub">{priceNote(s)}</span>}</> : 'Not charged' },
    { key: 'status', title: 'Status', cell: s => <><StateChip state={s.state} />{stateNote(s) && <span className="sub">{stateNote(s)}</span>}</> },
    { key: 'renews', title: 'Renews', sort: true, cell: s => s.renewsOn ? dateText(s.renewsOn) : <span className="hf-bill-muted">{s.trialEndsAt ? s.offered === false ? 'Stops then' : 'Stops then, unless you add it again' : 'Not renewed'}</span> },
    ...(canManage ? [{ key: 'do', title: 'Change or remove', quiet: true, cell: (s: Standing) => <>
      <ButtonLink to={`/billing/marketplace/${s.key}`} label={`Change ${name(s.key)}`}>Change</ButtonLink>
      <ButtonLink to={`/billing/applications/${s.key}/remove`} label={`Remove ${name(s.key)}`}>Remove</ButtonLink>
    </> }] : []),
  ]
  return (
    <Loaded query={marketplace} what="your applications">{m => {
      const held = m.modules.filter(isHeld), ending = m.modules.filter(s => s.state === 'CANCELLED' && s.open), free = m.modules.filter(s => s.state === 'INCLUDED')
      return (
        <>
          <div className="hf-bill-row" style={{ marginBottom: 14 }}>
            <p className="hf-bill-muted">Adding starts at once. Removing takes effect when the period you paid for ends, and your records are kept.</p>
            <ButtonLink to="/billing/marketplace">Add application</ButtonLink>
          </div>
          {!canManage && <NoRight what="add, change or remove an application" />}
          <Failure error={undo.error} />
          {undo.isSuccess && <Notice tone="ok" role="status"><span>The application stays. Nothing changes.</span></Notice>}
          {ending.map(s => (
            <Notice key={s.key} tone="info">
              <span>{name(s.key)} {stateNote(s)?.replace(/^E/, 'e')}</span>
              {canManage && s.changeId && <button type="button" className="hf-btn secondary" disabled={undo.isPending} onClick={() => undo.mutate(s.changeId!)}>Keep {name(s.key)}</button>}
            </Notice>
          ))}
          <section className="hf-bill-panel">
            <DataGrid caption={`Your applications (${held.length})`} showCaption compact grid={grid} columns={columns} rowKey={s => s.key} query={{ data: localPage(held, grid, { text: s => name(s.key), by: BY(name) }) }}
              empty={<EmptyState title="You have no paid applications yet" text="Customers, invoices and the catalogue are included." action={<ButtonLink to="/billing/marketplace">See the marketplace</ButtonLink>} />} />
          </section>
          <section className="hf-bill-panel" aria-labelledby="app-free">
            <h2 id="app-free">Included</h2>
            <ul className="hf-bill-cards">
              {free.map(s => <li key={s.key} className="hf-bill-name"><ModuleIcon module={module(s.key)} /><span>{name(s.key)}<span className="hf-bill-muted" style={{ display: 'block' }}>{module(s.key)?.summary}</span></span></li>)}
            </ul>
          </section>
        </>
      )
    }}</Loaded>
  )
}
