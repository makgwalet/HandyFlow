// src/pages/billing/ChangePage.tsx — the price of a change before it is made, and the server's answer after it. Removing has its own three screens.
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { usePermission } from '../../hooks/usePermission'
import { useCatalogue, useConfirm, usePreview, useTrialEnd, type ChangeResult } from './billing.api'
import { changeFrom, dateText, plural, rand, tierText } from './billing.format'
import { ButtonLink, Failure, Loaded, MoneyTable, NoRight, Notice, StepHeading } from './parts'

const code = (e: unknown) => (e as { response?: { data?: { errorCode?: string } } })?.response?.data?.errorCode
const LOOK_AGAIN = ['QUOTE_EXPIRED', 'QUOTE_CHANGED']

export function ChangePage() {
  const [params, setParams] = useSearchParams()
  const change = changeFrom(params), canManage = usePermission('BILLING_MANAGE')
  const catalogue = useCatalogue(), confirm = useConfirm()
  const preview = usePreview(change ?? { kind: 'ADD_MODULE' }, !!change && !confirm.isSuccess)
  const adding = change?.kind === 'ADD_MODULE', trial = useTrialEnd(change?.moduleKey, adding)
  const [discount, setDiscount] = useState(params.get('code') ?? '')

  if (!change) return <Notice tone="bad" role="alert"><span>This link does not say what to change.</span><ButtonLink to="/billing">Back to the overview</ButtonLink></Notice>

  const module = catalogue.data?.modules.find(m => m.key === change.moduleKey), name = module?.shortName ?? change.moduleKey ?? 'your plan'
  const tierName = (t: string) => module?.tiers.find(x => x.code === t)?.name ?? catalogue.data?.plans.find(x => x.code === t)?.name ?? tierText(t)
  const period = change.period === 'ANNUAL' ? 'yearly' : 'monthly'
  const title = adding ? `Add ${name}${change.tier ? `, ${tierName(change.tier)}` : ''}` : change.kind === 'CHANGE_PLAN' ? `Change to the ${tierName(change.plan!)} plan` : change.kind === 'CHANGE_TIER' ? `Change ${name} to ${tierName(change.tier!)}` : `Pay ${change.moduleKey ? name : 'your plan'} ${period}`
  const back = change.moduleKey ? `/billing/marketplace/${change.moduleKey}` : '/billing/plan'

  if (confirm.data) return <Done r={confirm.data} title={title} trialEndsAt={adding ? trial.data?.trialEndsAt ?? null : null} name={name} />

  const free = adding && !!trial.data?.trialEndsAt
  return (
    <section className="hf-bill-panel">
      <StepHeading>{title}</StepHeading>
      <Loaded query={preview} what="the price">{r => {
        const later = r.changes.find(c => c.status === 'SCHEDULED'), seats = r.impact.find(i => i.kind === 'SEATS'), units = r.impact.find(i => i.kind === 'UNITS')
        return (
          <>
            <p style={{ marginBottom: 14 }}>
              {free ? `Starts today and is free until ${dateText(trial.data!.trialEndsAt!)}. It then stops by itself and you pay nothing. To keep it, add it again after that day.${module?.price && !change.tier ? ` It then costs ${rand(module.price.incVat)} a month incl. VAT (${rand(module.price.exVat)} excl. VAT).` : ''}`
                : later ? `Starts on ${dateText(later.effectiveOn)}, when the period you paid for ends. Until then nothing changes. There is no refund for the rest of the period.`
                : 'Starts as soon as you confirm.'}
            </p>
            {seats && <Notice tone={seats.limit !== null && seats.used > seats.limit ? 'warn' : 'info'}><span>{seats.limit === null ? `You have ${plural(seats.used, 'person', 'people')}. This plan has no limit.` : seats.used > seats.limit ? `You have ${plural(seats.used, 'person', 'people')} and this plan includes ${seats.limit}. The others are charged as extra people; nobody loses access.` : `You have ${plural(seats.used, 'person', 'people')}. This plan includes ${seats.limit}.`}</span></Notice>}
            {units && units.limit !== null && <Notice tone={units.used > units.limit ? 'warn' : 'info'}><span>You have {units.used.toLocaleString('en-ZA')} {units.unit}. This tier includes {units.limit.toLocaleString('en-ZA')}.{units.extra ? ` The others cost ${rand(units.extra.incVat)} a month incl. VAT, counted at the end of each month and added to the next invoice. That is not in the price below.` : ''}{units.used > units.limit && !units.extra ? ' You can go on working with the ones above it.' : ''}</span></Notice>}
            <MoneyTable result={r} vatPercent={catalogue.data?.vatPercent} />

            {adding && canManage && (
              <form className="hf-bill-actions" style={{ alignItems: 'flex-end', margin: '14px 0' }} onSubmit={e => { e.preventDefault(); confirm.reset(); setParams(p => { const n = new URLSearchParams(p); if (discount.trim()) n.set('code', discount.trim()); else n.delete('code'); return n }, { replace: true }) }}>
                <label className="hf-bill-field"><span>Discount code, if you have one</span><input value={discount} onChange={e => setDiscount(e.target.value)} maxLength={50} autoComplete="off" /></label>
                <button type="submit" className="hf-btn secondary">Apply</button>
              </form>
            )}

            {confirm.isError && LOOK_AGAIN.includes(code(confirm.error) ?? '') ? (
              <Notice tone="warn" role="alert"><span>The price may have changed since you looked. Nothing was changed.</span><button type="button" className="hf-btn secondary" onClick={() => { confirm.reset(); void preview.refetch() }}>Look again</button></Notice>
            ) : <Failure error={confirm.error} />}

            <div className="hf-bill-actions" style={{ marginTop: 16, justifyContent: 'flex-end' }}>
              <ButtonLink to={back}>Cancel</ButtonLink>
              {canManage && <button type="button" className="hf-btn primary" disabled={confirm.isPending || preview.isFetching} onClick={() => confirm.mutate(r.quoteId)}>{confirm.isPending ? 'Working' : title}</button>}
            </div>
            {!canManage && <NoRight what="make this change" />}
          </>
        )
      }}</Loaded>
      {preview.isError && <p style={{ marginTop: 10 }}><Link to={back}>Go back</Link></p>}
    </section>
  )
}

function Done({ r, title, trialEndsAt, name }: { r: ChangeResult; title: string; trialEndsAt: string | null; name: string }) {
  const later = r.changes.find(c => c.status === 'SCHEDULED'), charged = Number(r.chargeNow.incVat) > 0
  return (
    <section className="hf-bill-panel">
      <StepHeading>{later ? 'Your change is booked' : 'Done'}</StepHeading>
      <Notice tone="ok" role="status"><span>{title}: {later ? `starts on ${dateText(later.effectiveOn)}. You can take it back until then on the overview.` : trialEndsAt ? `it is on and free until ${dateText(trialEndsAt)}.` : 'it is on.'}</span></Notice>
      <p>{charged ? `${rand(r.chargeNow.incVat)} incl. VAT is on ${r.invoiceNumber ? `invoice ${r.invoiceNumber}` : 'your next invoice'}. ` : 'Nothing was charged today. '}Next month comes to {rand(r.next.incVat)} incl. VAT ({rand(r.next.exVat)} excl. VAT).</p>
      <div className="hf-bill-actions" style={{ marginTop: 16 }}><ButtonLink to="/billing" kind="primary">Back to the overview</ButtonLink>{r.changes[0]?.moduleKey && r.changes[0].moduleKey !== 'platform' && <ButtonLink to={`/billing/marketplace/${r.changes[0].moduleKey}`}>About {name}</ButtonLink>}</div>
    </section>
  )
}
