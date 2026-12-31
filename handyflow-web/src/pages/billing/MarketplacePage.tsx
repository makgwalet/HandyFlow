// src/pages/billing/MarketplacePage.tsx — every module and how the company stands with it. The filters are in the address, so a view can be shared.
import { Link, useSearchParams } from 'react-router-dom'
import { EmptyState } from '../../components/ui/EmptyState'
import { categoryLabel } from '../../navigation/moduleCatalogue'
import { useCatalogue, useMarketplace, withOwn, type ModuleState, type SoldModule, type Standing } from './billing.api'
import { STATES, isHeld, matches, plural, stateNote, type Filters } from './billing.format'
import { ButtonLink, Loaded, ModuleIcon, Price, StateChip } from './parts'

/** The one thing to do next, by state. */
function Action({ m, s }: { m: SoldModule; s: Standing }) {
  const to = `/billing/marketplace/${m.key}`
  switch (s.state) {
    case 'AVAILABLE': return <ButtonLink to={to} label={`Look and add: ${m.shortName}`}>Look and add</ButtonLink>
    case 'HIGHER_TIER': return <ButtonLink to="/billing/plan" label={`See plans: ${m.shortName}`}>See plans</ButtonLink>
    case 'CANCELLED': return s.offered === false ? <ButtonLink to={to} label={`Look at ${m.shortName}`}>Look</ButtonLink> : <ButtonLink to={to} label={`Take back: ${m.shortName}`}>Take back</ButtonLink>
    case 'INCLUDED': return <ButtonLink to={to} label={`About ${m.shortName}`}>About</ButtonLink>
    default: return <ButtonLink to={to} label={`Change or remove: ${m.shortName}`}>Change or remove</ButtonLink>
  }
}

export function MarketplacePage() {
  const catalogue = useCatalogue(), marketplace = useMarketplace()
  const [params, setParams] = useSearchParams()
  const f: Filters = { q: params.get('q') ?? '', category: params.get('category') ?? '', audience: params.get('for') ?? '', state: params.get('state') ?? '' }
  const set = (key: string, value: string) => setParams(p => { const n = new URLSearchParams(p); if (value) n.set(key, value); else n.delete(key); return n }, { replace: true })
  const filtered = Object.values(f).filter(Boolean).length

  return (
    <Loaded query={catalogue} what="the marketplace">{c => (
      <Loaded query={marketplace} what="your applications">{mine => {
        const standing = (key: string) => mine.modules.find(s => s.key === key)
        // One that is not offered any more is listed for as long as the company can use it.
        const modules = withOwn(c.modules, mine).filter(m => { const s = standing(m.key); return !!s && (s.offered !== false || isHeld(s) || s.open) }).sort((a, b) => a.sortOrder - b.sortOrder)
        const module = (key: string) => modules.find(m => m.key === key)
        const shown = modules.filter(m => matches(m, standing(m.key), f))
        const categories = [...new Set(modules.map(m => m.category).filter((x): x is string => !!x))].sort((a, b) => categoryLabel(a).localeCompare(categoryLabel(b)))
        const suggested = filtered ? [] : mine.suggestions.filter(s => module(s.key))
        return (
          <>
            <search>
              <div className="hf-bill-filters">
                <label className="hf-bill-field"><span>Search</span><input type="search" value={f.q} onChange={e => set('q', e.target.value)} placeholder="For example vehicles or payroll" /></label>
                <label className="hf-bill-field"><span>Kind of work</span><select value={f.category} onChange={e => set('category', e.target.value)}><option value="">All</option>{categories.map(x => <option key={x} value={x}>{categoryLabel(x)}</option>)}</select></label>
                <label className="hf-bill-field"><span>Who it is for</span><select value={f.audience} onChange={e => set('for', e.target.value)}><option value="">All</option><option value="BUSINESS">For my business</option><option value="CLIENTS">For my clients</option></select></label>
                <label className="hf-bill-field"><span>Status</span><select value={f.state} onChange={e => set('state', e.target.value)}><option value="">All</option>{(Object.keys(STATES) as ModuleState[]).map(s => <option key={s} value={s}>{STATES[s][0]}</option>)}</select></label>
              </div>
            </search>
            <div className="hf-bill-row" style={{ marginBottom: 14, minHeight: 40 }}>
              <p role="status" className="hf-bill-muted">{plural(shown.length, 'module')}</p>
              {filtered > 0 && <button type="button" className="hf-btn secondary" onClick={() => setParams({}, { replace: true })}>Clear all ({filtered})</button>}
            </div>

            {suggested.length > 0 && (
              <section className="hf-bill-panel" aria-labelledby="mp-suggested">
                <h2 id="mp-suggested">Suggested</h2>
                <ul style={{ listStyle: 'none', margin: 0, padding: 0, display: 'grid', gap: 12 }}>
                  {suggested.map(s => (
                    <li key={s.key} className="hf-bill-row">
                      <span className="hf-bill-name"><ModuleIcon module={module(s.key)} /><span><strong>{module(s.key)!.shortName}</strong><span className="hf-bill-muted" style={{ display: 'block' }}>You use {module(s.because)?.shortName ?? s.because}. {s.reason}</span></span></span>
                      <ButtonLink to={`/billing/marketplace/${s.key}`} label={`Look at ${module(s.key)!.shortName}`}>Look</ButtonLink>
                    </li>
                  ))}
                </ul>
              </section>
            )}

            {shown.length === 0 ? <EmptyState title="Nothing matches" text="No module fits all of these filters." action={<button type="button" className="hf-btn secondary" onClick={() => setParams({}, { replace: true })}>Clear all filters</button>} /> : (
              <ul className="hf-bill-cards" aria-label="Modules">
                {shown.map(m => {
                  const s = standing(m.key)!, note = stateNote(s)
                  return (
                    <li key={m.key} className="hf-bill-card">
                      <div className="hf-bill-name"><ModuleIcon module={m} /><h2 style={{ margin: 0 }}><Link to={`/billing/marketplace/${m.key}`}>{m.shortName}</Link></h2></div>
                      <p>{m.summary}</p>
                      <div>{m.kind === 'SOLD' ? s.offered === false && !m.price ? <span className="hf-bill-muted">Not charged</span> : <Price money={m.price} from={m.priceFrom} free={m.free} /> : <span className="hf-bill-price">Free</span>}</div>
                      {note && <p className="hf-bill-muted">{note}</p>}
                      <div className="hf-bill-card-foot"><StateChip state={s.state} /><Action m={m} s={s} /></div>
                    </li>
                  )
                })}
              </ul>
            )}
          </>
        )
      }}</Loaded>
    )}</Loaded>
  )
}
