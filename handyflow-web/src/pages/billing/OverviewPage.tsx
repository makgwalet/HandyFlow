// src/pages/billing/OverviewPage.tsx
import Chip from '../../components/ui/Chip'
import { usePermission } from '../../hooks/usePermission'
import { useCatalogue, useMarketplace, useOverview, useUndo, useUsage, type ScheduledChange } from './billing.api'
import { accountStatus, dateText, dayBefore, discountText, isHeld, rand, tierText } from './billing.format'
import { ButtonLink, Failure, Loaded, ModuleIcon, Notice, StateChip } from './parts'

export function OverviewPage() {
  const overview = useOverview(), catalogue = useCatalogue(), marketplace = useMarketplace(), usage = useUsage(null)
  const undo = useUndo(), canManage = usePermission('BILLING_MANAGE')
  const module = (key: string) => catalogue.data?.modules.find(m => m.key === key)
  const named = (c: ScheduledChange) => c.moduleKey === 'platform' ? 'Your plan' : module(c.moduleKey)?.shortName ?? c.moduleKey

  return (
    <Loaded query={overview} what="your billing overview">{o => {
      const [status, tone] = accountStatus(o.status)
      const plan = catalogue.data?.plans.find(p => p.code === o.tier)?.name ?? (o.tier ? tierText(o.tier) : null)
      const owing = Number(o.balance) > 0
      return (
        <>
          {o.overdue && (
            <Notice tone="warn" role="alert">
              <span>An invoice has been overdue since {dateText(o.overdue.since)}. {o.overdue.access === 'FULL' ? `Pay ${rand(o.balance)} before ${dateText(o.overdue.readOnlyFrom)} to keep full use of your applications.` : `Pay ${rand(o.balance)} to get full use of your applications back.`}</span>
              <ButtonLink to="/billing/payment-method">Pay</ButtonLink>
            </Notice>
          )}

          <section className="hf-bill-panel" aria-label="Your plan">
            <div className="hf-bill-row" style={{ marginBottom: 14 }}>
              <h2 style={{ margin: 0 }}>{plan ? `${plan} plan` : 'No plan chosen yet'}{o.annual ? ', yearly' : ''}</h2>
              <Chip tone={tone}>{status}</Chip>
            </div>
            <div className="hf-bill-two">
              <div>
                {o.next ? (
                  <>
                    <p className="hf-bill-muted">{o.next.afterTrial ? 'Each month after the trial, if you keep everything' : `Next charge, ${dateText(o.next.from)}`}</p>
                    <p className="hf-bill-big">{rand(o.next.total.incVat)} <span style={{ fontSize: 14, fontWeight: 500 }}>incl. VAT</span></p>
                    <p className="hf-bill-muted">{rand(o.next.total.exVat)} excl. VAT, plus {rand(o.next.total.vat)} VAT</p>
                  </>
                ) : <p>Nothing will be charged while the account is {status.toLowerCase()}.</p>}
              </div>
              <div>
                <p className="hf-bill-muted">To pay now</p>
                <p className="hf-bill-big">{rand(o.balance)}{owing && <span style={{ fontSize: 14, fontWeight: 500 }}> incl. VAT</span>}</p>
                {o.trialEndsAt && o.status === 'PILOT' && <p className="hf-bill-muted">Your trial ends on {dateText(o.trialEndsAt)}. Nothing is charged before then.</p>}
              </div>
            </div>
            <div className="hf-bill-actions" style={{ marginTop: 16 }}>
              <ButtonLink to="/billing/plan">Change plan</ButtonLink>
              <ButtonLink to="/billing/payment-method">Payment method</ButtonLink>
              <ButtonLink to="/billing/invoices">Invoices</ButtonLink>
            </div>
          </section>

          <Failure error={undo.error} />
          {undo.isSuccess && <Notice tone="ok" role="status"><span>The change was taken back. Nothing about it will be charged.</span></Notice>}
          {o.changes.map(c => (
            <Notice key={c.id} tone="info">
              <span>{named(c)} {c.kind === 'REMOVE_MODULE' ? `ends on ${dateText(dayBefore(c.effectiveOn))}` : `changes${c.tier ? ` to ${tierText(c.tier)}` : ''} on ${dateText(c.effectiveOn)}`}</span>
              {canManage && <button type="button" className="hf-btn secondary" disabled={undo.isPending} onClick={() => undo.mutate(c.id)} aria-label={`Undo the change to ${named(c)}`}>Undo</button>}
            </Notice>
          ))}

          <div className="hf-bill-two">
            <section className="hf-bill-panel" aria-labelledby="ov-apps">
              <Loaded query={marketplace} what="your applications">{m => {
                const held = m.modules.filter(isHeld)
                return (
                  <>
                    <h2 id="ov-apps">Applications ({held.length})</h2>
                    {held.length === 0 && <p className="hf-bill-muted">You have no paid applications yet. Customers, invoices and the catalogue are included.</p>}
                    <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
                      {held.map(s => (
                        <li key={s.key} className="hf-bill-row" style={{ padding: '8px 0', flexWrap: 'nowrap' }}>
                          <span className="hf-bill-name"><ModuleIcon module={module(s.key)} /><span>{module(s.key)?.shortName ?? s.key}{s.tierName && <span className="hf-bill-muted" style={{ display: 'block' }}>{s.tierName}</span>}</span></span>
                          <StateChip state={s.state} />
                        </li>
                      ))}
                    </ul>
                    <div className="hf-bill-actions" style={{ marginTop: 12 }}>
                      <ButtonLink to="/billing/marketplace">Add application</ButtonLink>
                      {held.length > 0 && <ButtonLink to="/billing/applications">Change or remove</ButtonLink>}
                    </div>
                  </>
                )
              }}</Loaded>
            </section>

            <section className="hf-bill-panel" aria-labelledby="ov-usage">
              <h2 id="ov-usage">Usage</h2>
              <Loaded query={usage} what="your usage">{u => (
                <>
                  <dl style={{ margin: 0 }}>
                    {u.lines.filter(l => l.used !== null).map(l => (
                      <div key={l.key} className="hf-bill-row" style={{ padding: '8px 0' }}><dt>{l.label}</dt><dd style={{ margin: 0, fontWeight: 600 }}>{l.used!.toLocaleString('en-ZA')}{l.limit !== null ? ` of ${l.limit.toLocaleString('en-ZA')}` : ''}</dd></div>
                    ))}
                  </dl>
                  <div className="hf-bill-actions" style={{ marginTop: 12 }}><ButtonLink to="/billing/usage">See all usage</ButtonLink></div>
                </>
              )}</Loaded>
            </section>
          </div>

          {o.next && o.next.lines.length > 0 && (
            <section className="hf-bill-panel">
              <table className="hf-bill-table">
                <caption>{o.next.afterTrial ? 'What that is made up of' : `What is on the invoice of ${dateText(o.next.from)}`}</caption>
                <thead><tr><th scope="col">Description</th><th scope="col" className="num">Excl. VAT</th></tr></thead>
                <tbody>
                  {o.next.lines.map((l, i) => (
                    <tr key={i}><th scope="row">{l.description}{l.discountSource && <span className="hf-bill-muted" style={{ display: 'block' }}>{discountText(l.discountSource)}: {rand(-Number(l.discount))}</span>}</th><td className="num">{rand(l.net)}</td></tr>
                  ))}
                  <tr><th scope="row">VAT</th><td className="num">{rand(o.next.total.vat)}</td></tr>
                  <tr className="strong"><th scope="row">Total incl. VAT</th><td className="num">{rand(o.next.total.incVat)}</td></tr>
                </tbody>
              </table>
            </section>
          )}
        </>
      )
    }}</Loaded>
  )
}
