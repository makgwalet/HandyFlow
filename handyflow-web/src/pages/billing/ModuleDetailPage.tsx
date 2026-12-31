// src/pages/billing/ModuleDetailPage.tsx — one module: what it does, tiers, what it needs and works with, who would get it, and adding, changing or removing it.
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { EmptyState } from '../../components/ui/EmptyState'
import { usePermission } from '../../hooks/usePermission'
import { categoryLabel } from '../../navigation/moduleCatalogue'
import { MODULE_ROUTES } from '../../navigation/modules'
import { useCatalogue, useMarketplace, useTrialEnd, useUndo, withOwn, type ModuleLink, type SoldModule, type Standing } from './billing.api'
import { dateText, isHeld, plural, priceNote, rand, stateNote } from './billing.format'
import { ButtonLink, Failure, Loaded, ModuleIcon, NoRight, Notice, Price, StateChip } from './parts'

export function ModuleDetailPage() {
  const { moduleKey = '' } = useParams()
  const catalogue = useCatalogue(), marketplace = useMarketplace()
  return (
    <Loaded query={catalogue} what="this module">{c => (
      <Loaded query={marketplace} what="your applications">{mine => {
        const m = withOwn(c.modules, mine).find(x => x.key === moduleKey), s = mine.modules.find(x => x.key === moduleKey)
        if (!m || !s) return <EmptyState title="We do not have this module" text="It may have been renamed or is no longer sold. If you used it, your records are kept." action={<ButtonLink to="/billing/marketplace">Back to the marketplace</ButtonLink>} />
        return <Detail key={m.key} m={m} s={s} trialDays={c.trialDays} mine={mine.modules} />
      }}</Loaded>
    )}</Loaded>
  )
}

function Links({ title, links, mine }: { title: string; links: ModuleLink[]; mine: Standing[] }) {
  if (links.length === 0) return null
  return (
    <section className="hf-bill-panel" aria-label={title}>
      <h2>{title}</h2>
      <ul className="hf-bill-list">
        {links.map(l => {
          const s = mine.find(x => x.key === l.key)
          return <li key={l.key}><Link to={`/billing/marketplace/${l.key}`}>{l.name}</Link>{s && (s.state === 'INCLUDED' ? ', included' : isHeld(s) ? ', you have it' : '')}</li>
        })}
      </ul>
    </section>
  )
}

function Detail({ m, s, trialDays, mine }: { m: SoldModule; s: Standing; trialDays: number; mine: Standing[] }) {
  const canManage = usePermission('BILLING_MANAGE'), held = isHeld(s), undo = useUndo()
  const canAdd = canManage && s.offered !== false && (s.state === 'AVAILABLE' || (s.state === 'CANCELLED' && !s.changeId))
  const trial = useTrialEnd(m.key, canAdd)
  const priced = m.tiers.filter(t => t.monthly)
  const [tier, setTier] = useState('')   // nothing is chosen beforehand
  const change = (kind: string) => `/billing/change?${new URLSearchParams({ kind, module: m.key, ...(tier ? { tier } : {}) })}`
  const note = stateNote(s), route = MODULE_ROUTES[m.key]?.route

  return (
    <>
      <p style={{ marginBottom: 14 }}><Link to="/billing/marketplace">Back to the marketplace</Link></p>
      <section className="hf-bill-panel" aria-labelledby="md-name">
        <div className="hf-bill-row" style={{ marginBottom: 12 }}>
          <div className="hf-bill-name"><ModuleIcon module={m} /><div><h2 id="md-name" style={{ margin: 0, fontSize: 20 }}>{m.name}</h2><p className="hf-bill-muted">{categoryLabel(m.category)}, {m.audience === 'CLIENTS' ? 'for work you do for clients' : 'for your own business'}</p></div></div>
          <StateChip state={s.state} />
        </div>
        <p style={{ marginBottom: 14, maxWidth: 720, lineHeight: 1.6 }}>{m.description ?? m.summary}</p>
        <div className="hf-bill-row" style={{ alignItems: 'flex-end' }}>
          <div>
            {m.kind === 'SOLD' && s.offered === false && !s.price && !m.price ? <span className="hf-bill-muted">Not charged</span> : m.kind === 'SOLD' ? <Price money={held && s.price ? s.price : m.price} from={!held && m.priceFrom} per={held && s.yearly ? 'year' : 'month'} free={m.free} /> : <span className="hf-bill-price">{m.kind === 'CORE' ? 'Free with any paid module' : 'Included for every company'}</span>}
            {canAdd && trial.data && <p className="hf-bill-muted">{trial.data.trialEndsAt ? `Free until ${dateText(trial.data.trialEndsAt)}. One trial for each module.` : 'You have used the free trial, so it is charged from the day you add it.'}</p>}
            {s.state === 'AVAILABLE' && !canAdd && <p className="hf-bill-muted">The first {plural(trialDays, 'day')} are free.</p>}
            {note && <p className="hf-bill-muted">{note}</p>}
            {priceNote(s) && <p>{priceNote(s)}</p>}
            {s.offered === false && <p className="hf-bill-muted">{!held ? 'It cannot be added at the moment.' : s.trialEndsAt ? 'It cannot be added again at the moment. To keep using it after the trial, write to support@handyflow.co.za.' : 'It is not offered to new customers. You keep it. If you remove it, you cannot add it again at the moment.'}</p>}
          </div>
          <div className="hf-bill-actions">
            {canAdd && <ButtonLink to={change('ADD_MODULE')} kind="primary">Add {m.shortName}</ButtonLink>}
            {canManage && s.state === 'CANCELLED' && s.changeId && <button type="button" className="hf-btn primary" disabled={undo.isPending} onClick={() => undo.mutate(s.changeId!)}>Keep {m.shortName}</button>}
            {s.state === 'HIGHER_TIER' && <ButtonLink to="/billing/plan" kind="primary">See plans</ButtonLink>}
            {canManage && held && <ButtonLink to={`/billing/applications/${m.key}/remove`} kind="primary">Remove {m.shortName}</ButtonLink>}
            {(held || s.state === 'INCLUDED') && route && <ButtonLink to={route}>{s.state === 'SETUP' ? `Set up ${m.shortName}` : `Open ${m.shortName}`}</ButtonLink>}
          </div>
        </div>
      </section>
      <Failure error={undo.error} />
      {undo.isSuccess && <Notice tone="ok" role="status"><span>{m.shortName} stays. Nothing changes.</span></Notice>}
      {!canManage && m.kind === 'SOLD' && <div style={{ marginBottom: 16 }}><NoRight what="add or remove it" /></div>}

      {m.tiers.length > 0 && (
        <section className="hf-bill-panel" aria-labelledby="md-tiers">
          <h2 id="md-tiers">Tiers</h2>
          <ul className="hf-bill-cards">
            {m.tiers.map(t => (
              <li key={t.code} className={`hf-bill-card${s.tier === t.code && held ? ' is-current' : ''}`}>
                <h3>{t.name}{s.tier === t.code && held ? ' (yours)' : ''}</h3>
                {t.monthly ? <Price money={t.monthly} /> : <span className="hf-bill-muted">Price arranged with HandyFlow</span>}
                {t.annual && <span className="hf-bill-muted">or {rand(t.annual.incVat)} a year incl. VAT</span>}
                {t.included != null && t.unitName && <span className="hf-bill-muted">{t.included.toLocaleString('en-ZA')} included ({t.unitName})</span>}
                {t.unit && t.unitName && <span className="hf-bill-muted">One more {t.unitName}: {rand(t.unit.incVat)} incl. VAT</span>}
              </li>
            ))}
          </ul>
          {canManage && priced.length > 0 && (held || canAdd) && (
            <div className="hf-bill-actions" style={{ marginTop: 14, alignItems: 'flex-end' }}>
              <label className="hf-bill-field"><span>{held ? 'Change to' : 'Tier'}</span><select value={tier} onChange={e => setTier(e.target.value)}><option value="">{held ? 'Choose a tier' : 'Standard price'}</option>{priced.filter(t => !held || t.code !== s.tier).map(t => <option key={t.code} value={t.code}>{t.name}</option>)}</select></label>
              {held && tier && <ButtonLink to={change('CHANGE_TIER')}>See what it costs</ButtonLink>}
            </div>
          )}
        </section>
      )}

      <div className="hf-bill-two">
        <Links title="Needs" links={m.needs} mine={mine} />
        <Links title="Works with" links={m.worksWith} mine={mine} />
      </div>
      {m.kind === 'SOLD' && (
        <section className="hf-bill-panel" aria-labelledby="md-people">
          <h2 id="md-people">{held ? 'People who can use it' : 'People it will add'}</h2>
          <p>{s.people === 0 ? 'Nobody has a role with rights in it yet. You choose who under Settings, Team.' : `${plural(s.people, 'person has', 'people have')} a role with rights in it${held ? '.' : ', and will see it as soon as you add it.'}`}</p>
        </section>
      )}
    </>
  )
}
