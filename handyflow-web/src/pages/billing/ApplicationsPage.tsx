// src/pages/billing/ApplicationsPage.tsx — every application the company has: tier, price, state, renewal, and changing or removing it.
import { usePermission } from '../../hooks/usePermission'
import { useCatalogue, useMarketplace, useUndo, type Standing } from './billing.api'
import { dateText, discountText, isHeld, rand, stateNote } from './billing.format'
import { ButtonLink, Failure, Loaded, ModuleIcon, NoRight, Notice, StateChip } from './parts'

export function ApplicationsPage() {
  const catalogue = useCatalogue(), marketplace = useMarketplace(), undo = useUndo(), canManage = usePermission('BILLING_MANAGE')
  const module = (key: string) => catalogue.data?.modules.find(m => m.key === key)
  const name = (key: string) => module(key)?.shortName ?? key

  return (
    <Loaded query={marketplace} what="your applications">{m => {
      const held = m.modules.filter(isHeld), ending = m.modules.filter(s => s.state === 'CANCELLED' && s.open), free = m.modules.filter(s => s.state === 'INCLUDED')
      const row = (s: Standing) => (
        <tr key={s.key}>
          <th scope="row"><span className="hf-bill-name"><ModuleIcon module={module(s.key)} /><span>{name(s.key)}<span className="hf-bill-muted" style={{ display: 'block' }}>{module(s.key)?.summary}</span></span></span></th>
          <td data-label="Tier">{s.tierName ?? 'Standard'}</td>
          <td data-label="Price" className="num">{s.price && s.charged ? <span>{rand(s.price.incVat)} incl. VAT<span className="hf-bill-muted" style={{ display: 'block' }}>{rand(s.price.exVat)} excl. VAT, a {s.yearly ? 'year' : 'month'}{s.trialEndsAt ? ' after the trial' : ''}</span>{s.discount && <span className="hf-bill-muted" style={{ display: 'block' }}>{discountText(s.discount)}</span>}</span> : 'Not charged'}</td>
          <td data-label="Status"><span><StateChip state={s.state} />{stateNote(s) && <span className="hf-bill-muted" style={{ display: 'block', marginTop: 4 }}>{stateNote(s)}</span>}</span></td>
          <td data-label="Renews">{s.renewsOn ? dateText(s.renewsOn) : <span className="hf-bill-muted">{s.trialEndsAt ? 'Stops then, unless you add it again' : 'Not renewed'}</span>}</td>
          {canManage && (
            <td><span className="hf-bill-actions">
              <ButtonLink to={`/billing/marketplace/${s.key}`} label={`Change ${name(s.key)}`}>Change</ButtonLink>
              <ButtonLink to={`/billing/applications/${s.key}/remove`} label={`Remove ${name(s.key)}`}>Remove</ButtonLink>
            </span></td>
          )}
        </tr>
      )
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
            {held.length === 0 ? <p>You have no paid applications yet.</p> : (
              <table className="hf-bill-table stack">
                <caption>Your applications ({held.length})</caption>
                <thead><tr><th scope="col">Application</th><th scope="col">Tier</th><th scope="col" className="num">Price</th><th scope="col">Status</th><th scope="col">Renews</th>{canManage && <th scope="col"><span className="hf-sr-only">Change or remove</span></th>}</tr></thead>
                <tbody>{held.map(row)}</tbody>
              </table>
            )}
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
