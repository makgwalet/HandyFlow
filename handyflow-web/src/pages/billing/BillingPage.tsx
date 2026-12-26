import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { MY_ACCESS_QUERY_KEY } from '../../hooks/useMyAccess'
import {
  Check, Zap, Clock, AlertTriangle, X, Plus,
  Shield, Fuel, HardHat, Car, Briefcase, Calculator,
  CalendarCheck, HeartPulse, PartyPopper, FileText,
  Package, Wallet, FilePen, Users, Building2,
} from 'lucide-react'
import { CardSection } from './CardSection'

// ── Types ─────────────────────────────────────────────────────────────────────
interface Subscription {
  id: string; planName: string; planDisplayName: string
  status: 'PILOT' | 'ACTIVE' | 'PAST_DUE' | 'SUSPENDED' | 'CANCELLED'
  pilotEndsAt?: string; pilotDaysRemaining?: number
  currentPeriodEnd: string; priceInRands: number
}
interface TenantModule {
  id: string; moduleKey: string; moduleName: string; description: string
  monthlyPrice: number; status: string; trialEndsAt: string | null
  activatedAt: string; accessible: boolean
}
interface CatalogueModule {
  id: string; key: string; name: string; description: string
  monthlyPrice: number; currency: string; category: string; sortOrder: number; trialDays?: number
}
/** What adding a module means today: a trial until this date, or null when billing starts at once. */
interface ActivationPreview { moduleKey: string; trialEndsAt: string | null }
interface CancelPreview {
  moduleKey: string; moduleName: string
  affectedRecords: number; message: string; accessUntil: string
}

// ── Icon registry ─────────────────────────────────────────────────────────────
const MODULE_ICONS: Record<string, React.ElementType> = {
  crm: Users, invoicing: FileText, catalogue: Package,
  security: Shield, fuel: Fuel, earthmoving: HardHat,
  property: Building2, fleet: Car, hr: Briefcase,
  accounting: Calculator, bookings: CalendarCheck,
  clinic: HeartPulse, events: PartyPopper,
  contracting: FilePen, expenses: Wallet,
}
const MODULE_COLORS: Record<string, { bg: string; color: string }> = {
  crm:         { bg: 'var(--hf-info-soft-strong)', color: 'var(--hf-info-text)' },
  invoicing:   { bg: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)' },
  catalogue:   { bg: 'var(--hf-violet-soft-strong)', color: 'var(--hf-violet-text)' },
  security:    { bg: 'var(--hf-success-soft)', color: 'var(--hf-accent-text)' },
  fuel:        { bg: 'var(--hf-warning-soft-strong)', color: 'var(--hf-warning-text)' },
  earthmoving: { bg: 'var(--hf-warning-soft)', color: 'var(--hf-warning-text-deep)' },
  property:    { bg: 'var(--hf-violet-soft-strong)', color: 'var(--hf-violet-text)' },
  fleet:       { bg: 'var(--hf-sky-soft-strong)', color: 'var(--hf-sky-text-strong)' },
  hr:          { bg: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text-strong)' },
  accounting:  { bg: 'var(--hf-success-soft)', color: 'var(--hf-success-text)' },
  bookings:    { bg: 'var(--hf-orange-soft)', color: 'var(--hf-orange-text)' },
  clinic:      { bg: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text-strong)' },
  events:      { bg: 'var(--hf-warning-soft)', color: 'var(--hf-warning-text)' },
  contracting: { bg: 'var(--hf-sky-soft)', color: 'var(--hf-sky-text)' },
  expenses:    { bg: 'var(--hf-violet-soft)', color: 'var(--hf-violet-text)' },
}
/** GET /billing/overview. Money is text with two decimals; the server works out every figure, discounts included. */
interface BillingOverview {
  status: string; balance: string; trialEndsAt: string | null
  next: { from: string; afterTrial: boolean; total: { exVat: string; vat: string; incVat: string }; lines: { description: string; net: string; discountSource: string | null }[] } | null
  overdue: { since: string; readOnlyFrom: string; access: string } | null
  changes: { id: string; kind: string; moduleKey: string; tier: string | null; effectiveOn: string }[]
}
const rand = (amount: string) => `R ${Number(amount).toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

const CORE_KEYS = ['crm', 'invoicing', 'catalogue']

function fmtDate(d: string) {
  return new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })
}
function trialDaysLeft(endsAt: string) {
  return Math.max(0, Math.ceil((new Date(endsAt).getTime() - Date.now()) / 86400000))
}

export function BillingPage() {
  const qc = useQueryClient()
  const [tab, setTab]                   = useState<'modules' | 'subscription'>('modules')
  const [confirmCancel, setConfirmCancel] = useState<CancelPreview | null>(null)
  // NEW: was previously fired immediately on click with zero confirmation
  // — replaced with a confirm-before-add modal, matching the existing
  // confirm-before-remove (cancel-preview) flow's own pattern.
  const [confirmActivate, setConfirmActivate] = useState<CatalogueModule | null>(null)

  const { data: subscription } = useQuery<Subscription>({
    queryKey: ['subscription'],
    queryFn: async () => (await apiClient.get('/api/v1/billing/subscription')).data,
  })

  const { data: overview } = useQuery<BillingOverview>({
    queryKey: ['billing-overview'],
    queryFn: async () => (await apiClient.get('/api/v1/billing/overview')).data,
  })

  const { data: tenantModules = [], isLoading: loadingMine } = useQuery<TenantModule[]>({
    queryKey: ['tenant-modules'],
    queryFn: async () => (await apiClient.get('/api/v1/billing/modules/mine')).data,
  })

  const { data: catalogue = [] } = useQuery<CatalogueModule[]>({
    queryKey: ['module-catalogue'],
    queryFn: async () => (await apiClient.get('/api/v1/billing/modules')).data,
  })

  const { data: activation, isError: activationFailed } = useQuery<ActivationPreview>({
    queryKey: ['activation-preview', confirmActivate?.key],
    queryFn: async () => (await apiClient.get(`/api/v1/billing/modules/${confirmActivate!.key}/activation-preview`)).data,
    enabled: !!confirmActivate, staleTime: 0, gcTime: 0,
  })

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ['tenant-modules'] })
    qc.invalidateQueries({ queryKey: ['billing-overview'] })
    qc.invalidateQueries({ queryKey: ['tenant-modules-nav'] })
    qc.invalidateQueries({ queryKey: MY_ACCESS_QUERY_KEY })
    qc.invalidateQueries({ queryKey: ['tenant-modules-dashboard'] })
  }

  const activate = useMutation({
    mutationFn: (moduleKey: string) =>
      apiClient.post('/api/v1/billing/modules/activate', { moduleKey }),
    onSuccess: () => { invalidate(); setConfirmActivate(null) },
    onError: (e: any) => alert(e.response?.data?.message || 'Failed to add app'),
  })

  const fetchPreview = useMutation({
    mutationFn: (moduleKey: string) =>
      apiClient.get(`/api/v1/billing/modules/${moduleKey}/cancel-preview`),
    onSuccess: (res) => setConfirmCancel(res.data),
  })

  const cancelModule = useMutation({
    mutationFn: (moduleKey: string) =>
      apiClient.delete(`/api/v1/billing/modules/${moduleKey}`),
    onSuccess: () => { invalidate(); setConfirmCancel(null) },
    onError: (e: any) => alert(e.response?.data?.message || 'Failed to remove app'),
  })

  // Active module keys set
  const activeKeys = new Set(tenantModules.map(m => m.moduleKey))

  // Catalogue grouped by category, excluding core
  const availableToAdd = catalogue.filter(m => !activeKeys.has(m.key) && !CORE_KEYS.includes(m.key))
  const grouped = availableToAdd.reduce((acc, m) => {
    if (!acc[m.category]) acc[m.category] = []
    acc[m.category].push(m)
    return acc
  }, {} as Record<string, CatalogueModule[]>)

  const undo = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/billing/changes/${id}`),
    onSuccess: invalidate,
    onError: (e: any) => alert(e.response?.data?.message || 'Could not undo this change'),
  })

  return (
    <div style={{ fontFamily: "'Inter', system-ui, sans-serif", maxWidth: 960, margin: '0 auto' }}>

      {/* Header */}
      <div style={{ marginBottom: 28 }}>
        <h1 style={{ fontSize: 24, fontWeight: 800, color: 'var(--hf-text)', margin: '0 0 4px' }}>Billing & Apps</h1>
        <p style={{ fontSize: 13, color: 'var(--hf-text-faint)', margin: 0 }}>Manage your active apps and subscription</p>
      </div>

      {/* Subscription banner */}
      {subscription && (
        <div style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 14, padding: '20px 24px', marginBottom: 28, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div style={{ display: 'flex', gap: 24 }}>
            {[
              { label: 'Status', value: subscription.status },
              { label: 'Plan',   value: subscription.planDisplayName },
              { label: 'Active apps', value: `${tenantModules.length + CORE_KEYS.length}` },
              ...(overview?.next ? [{ label: overview.next.afterTrial ? 'After trial, per month' : `Next invoice, ${fmtDate(overview.next.from)}`, value: `${rand(overview.next.total.incVat)} incl. VAT` }] : []),
              ...(overview && Number(overview.balance) > 0 ? [{ label: 'To pay', value: rand(overview.balance) }] : []),
              ...(subscription.status === 'PILOT' && subscription.pilotDaysRemaining != null
                ? [{ label: 'Pilot ends', value: `${subscription.pilotDaysRemaining} days left` }]
                : []),
            ].map(({ label, value }) => (
              <div key={label}>
                <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase' as const, letterSpacing: '0.05em', marginBottom: 3 }}>{label}</div>
                <div style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)' }}>{value}</div>
              </div>
            ))}
          </div>
          {subscription.status === 'PILOT' && (
            <div style={{ textAlign: 'center' }}>
              <div style={{ fontSize: 38, fontWeight: 900, color: 'var(--hf-warning-text)', lineHeight: 1 }}>{subscription.pilotDaysRemaining}</div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', fontWeight: 600 }}>DAYS LEFT</div>
            </div>
          )}
        </div>
      )}

      {overview?.overdue && (
        <div role="alert" style={{ background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border-strong)', borderRadius: 12, padding: '14px 18px', marginBottom: 20, fontSize: 13, color: 'var(--hf-warning-text-deep)' }}>
          An invoice is overdue since {fmtDate(overview.overdue.since)}. {overview.overdue.access === 'FULL' ? `Please pay ${rand(overview.balance)} before ${fmtDate(overview.overdue.readOnlyFrom)} to keep full use of your apps.` : `Pay ${rand(overview.balance)} to get full use of your apps back.`}
        </div>
      )}

      <CardSection />

      {(overview?.changes ?? []).map(c => (
        <div key={c.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', background: 'var(--hf-info-soft)', borderRadius: 12, padding: '10px 18px', marginBottom: 12, fontSize: 13, color: 'var(--hf-info-text)' }}>
          <span>{c.moduleKey === 'platform' ? 'Your plan' : catalogue.find(m => m.key === c.moduleKey)?.name ?? c.moduleKey} {c.kind === 'REMOVE_MODULE' ? 'ends' : `changes${c.tier ? ` to ${c.tier.charAt(0)}${c.tier.slice(1).toLowerCase()}` : ''}`} on {fmtDate(c.effectiveOn)}</span>
          <button onClick={() => undo.mutate(c.id)} disabled={undo.isPending} style={{ background: 'none', border: 'none', color: 'inherit', fontWeight: 700, textDecoration: 'underline', cursor: 'pointer' }}>Undo</button>
        </div>
      ))}

      {/* Tabs */}
      <div style={{ display: 'flex', gap: 4, borderBottom: '1px solid var(--hf-border)', marginBottom: 24 }}>
        {[
          { id: 'modules' as const,      label: 'My Apps' },
          { id: 'subscription' as const, label: 'Add Apps' },
        ].map(t => (
          <button key={t.id} onClick={() => setTab(t.id)}
            style={{ padding: '10px 20px', background: 'none', border: 'none', borderBottom: tab === t.id ? '2px solid var(--hf-accent)' : '2px solid transparent', color: tab === t.id ? 'var(--hf-accent-text)' : 'var(--hf-text-muted)', fontWeight: tab === t.id ? 700 : 400, fontSize: 14, cursor: 'pointer', marginBottom: -1 }}>
            {t.label}
            {t.id === 'modules' && <span style={{ marginLeft: 6, background: 'var(--hf-surface-sunken)', color: 'var(--hf-text-muted)', padding: '1px 7px', borderRadius: 20, fontSize: 11, fontWeight: 600 }}>{tenantModules.length + CORE_KEYS.length}</span>}
            {t.id === 'subscription' && availableToAdd.length > 0 && <span style={{ marginLeft: 6, background: 'var(--hf-info-soft)', color: 'var(--hf-info-text)', padding: '1px 7px', borderRadius: 20, fontSize: 11, fontWeight: 600 }}>{availableToAdd.length} available</span>}
          </button>
        ))}
      </div>

      {/* ── My Modules tab ──────────────────────────────────────────── */}
      {tab === 'modules' && (
        <div>
          {/* Core modules — always free */}
          <div style={{ marginBottom: 24 }}>
            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', letterSpacing: '0.06em', marginBottom: 12 }}>CORE — ALWAYS INCLUDED FREE</div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10 }}>
              {CORE_KEYS.map(key => {
                const Icon = MODULE_ICONS[key] || Package
                const c = MODULE_COLORS[key] || { bg: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)' }
                const names: Record<string, string> = { crm: 'CRM', invoicing: 'Invoicing', catalogue: 'Catalogue' }
                const descs: Record<string, string> = { crm: 'Customers & contacts', invoicing: 'Quotes & invoices', catalogue: 'Products & services' }
                return (
                  <div key={key} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '16px' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 8 }}>
                      <div style={{ width: 34, height: 34, borderRadius: 8, background: c.bg, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                        <Icon size={16} style={{ color: c.color }} />
                      </div>
                      <div>
                        <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>{names[key]}</div>
                        <div style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>{descs[key]}</div>
                      </div>
                    </div>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-success-text-strong)' }}>Included free</span>
                      <span style={{ background: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)', padding: '2px 8px', borderRadius: 20, fontSize: 11, fontWeight: 600 }}>FREE</span>
                    </div>
                  </div>
                )
              })}
            </div>
          </div>

          {/* Active paid apps */}
          <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', letterSpacing: '0.06em', marginBottom: 12 }}>
            ACTIVE APPS ({tenantModules.length})
          </div>

          {loadingMine ? (
            <div style={{ textAlign: 'center', padding: 40, color: 'var(--hf-text-faint)' }}>Loading apps...</div>
          ) : tenantModules.length === 0 ? (
            <div style={{ background: 'var(--hf-surface)', border: '2px dashed var(--hf-border)', borderRadius: 14, padding: '40px', textAlign: 'center', color: 'var(--hf-text-faint)' }}>
              <Zap size={32} style={{ marginBottom: 10, opacity: 0.3 }} />
              <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)', marginBottom: 4 }}>No additional apps yet</div>
              <div style={{ fontSize: 13, marginBottom: 16 }}>Add industry or business apps to unlock more features.</div>
              <button onClick={() => setTab('subscription')}
                style={{ display: 'inline-flex', alignItems: 'center', gap: 6, padding: '9px 18px', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, fontSize: 14, fontWeight: 600, cursor: 'pointer' }}>
                <Plus size={15} /> Browse apps
              </button>
            </div>
          ) : (
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(280px, 1fr))', gap: 12 }}>
              {tenantModules.map(m => {
                const Icon = MODULE_ICONS[m.moduleKey] || Package
                const c    = MODULE_COLORS[m.moduleKey] || { bg: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)' }
                const isTrial   = m.status === 'TRIAL'
                const daysLeft  = isTrial && m.trialEndsAt ? trialDaysLeft(m.trialEndsAt) : null
                const isExpiring = daysLeft != null && daysLeft <= 14

                return (
                  <div key={m.moduleKey} style={{ background: 'var(--hf-surface)', border: `1px solid ${isExpiring ? 'var(--hf-warning-border-strong)' : 'var(--hf-border)'}`, borderRadius: 12, padding: '16px', position: 'relative' }}>
                    <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', marginBottom: 10 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                        <div style={{ width: 36, height: 36, borderRadius: 9, background: c.bg, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                          <Icon size={17} style={{ color: c.color }} />
                        </div>
                        <div>
                          <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>{m.moduleName}</div>
                          <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{m.description}</div>
                        </div>
                      </div>
                    </div>

                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <div>
                        <div style={{ fontSize: 13, fontWeight: 700, color: 'var(--hf-text)' }}>
                          R {m.monthlyPrice}/mo
                        </div>
                        {isTrial && m.trialEndsAt && (
                          <div style={{ fontSize: 11, color: isExpiring ? 'var(--hf-warning-text)' : 'var(--hf-text-muted)', marginTop: 2, display: 'flex', alignItems: 'center', gap: 4 }}>
                            {isExpiring && <AlertTriangle size={11} />}
                            {daysLeft}d trial left · until {fmtDate(m.trialEndsAt)}
                          </div>
                        )}
                        {m.status === 'ACTIVE' && (
                          <div style={{ fontSize: 11, color: 'var(--hf-text-muted)', marginTop: 2 }}>Active since {fmtDate(m.activatedAt)}</div>
                        )}
                      </div>
                      <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                        <span style={{
                          background: isTrial ? 'var(--hf-warning-soft-strong)' : 'var(--hf-success-soft-strong)',
                          color:      isTrial ? 'var(--hf-warning-text-deep)' : 'var(--hf-success-text-strong)',
                          padding: '3px 9px', borderRadius: 20, fontSize: 11, fontWeight: 600,
                        }}>{m.status}</span>
                        <button
                          onClick={() => fetchPreview.mutate(m.moduleKey)}
                          disabled={fetchPreview.isPending}
                          title="Remove app"
                          style={{ background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 7, padding: '5px 8px', cursor: 'pointer', color: 'var(--hf-danger-text)', display: 'flex' }}>
                          <X size={13} />
                        </button>
                      </div>
                    </div>
                  </div>
                )
              })}
            </div>
          )}
        </div>
      )}

      {/* ── Add Modules tab ─────────────────────────────────────────── */}
      {tab === 'subscription' && (
        <div>
          {availableToAdd.length === 0 ? (
            <div style={{ textAlign: 'center', padding: '60px 20px', color: 'var(--hf-text-faint)' }}>
              <Check size={40} style={{ marginBottom: 12, color: 'var(--hf-accent-text)', opacity: 0.6 }} />
              <div style={{ fontWeight: 600, color: 'var(--hf-text-tertiary)', marginBottom: 4 }}>All apps are active</div>
              <div style={{ fontSize: 13 }}>You have access to every available app.</div>
            </div>
          ) : (
            Object.entries(grouped).sort().map(([category, mods]) => (
              <div key={category} style={{ marginBottom: 28 }}>
                <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', letterSpacing: '0.06em', marginBottom: 12 }}>
                  {category.toUpperCase()}
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))', gap: 12 }}>
                  {mods.sort((a, b) => a.sortOrder - b.sortOrder).map(m => {
                    const Icon = MODULE_ICONS[m.key] || Package
                    const c    = MODULE_COLORS[m.key] || { bg: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)' }
                    return (
                      <div key={m.key} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '16px' }}>
                        <div style={{ display: 'flex', alignItems: 'flex-start', gap: 10, marginBottom: 12 }}>
                          <div style={{ width: 36, height: 36, borderRadius: 9, background: c.bg, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                            <Icon size={17} style={{ color: c.color }} />
                          </div>
                          <div>
                            <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>{m.name}</div>
                            <div style={{ fontSize: 12, color: 'var(--hf-text-faint)', lineHeight: 1.4 }}>{m.description}</div>
                          </div>
                        </div>
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                          <div>
                            <div style={{ fontSize: 14, fontWeight: 700, color: 'var(--hf-text)' }}>R {Number(m.monthlyPrice).toLocaleString('en-ZA')}/mo</div>
                            <div style={{ fontSize: 11, color: 'var(--hf-accent-text)', fontWeight: 500 }}>{m.trialDays ? `${m.trialDays}-day free trial` : 'Free trial'} the first time</div>
                          </div>
                          <button
                            onClick={() => setConfirmActivate(m)}
                            style={{ display: 'flex', alignItems: 'center', gap: 6, padding: '8px 14px', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: 'pointer' }}>
                            <Plus size={13} /> Add
                          </button>
                        </div>
                      </div>
                    )
                  })}
                </div>
              </div>
            ))
          )}
        </div>
      )}

      {/* ── Cancel preview modal ────────────────────────────────────── */}
      {confirmCancel && (
        <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.5)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000 }}>
          <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 460, boxShadow: '0 20px 60px rgba(0,0,0,0.2)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-text)' }}>Remove {confirmCancel.moduleName}?</h3>
              <button onClick={() => setConfirmCancel(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={20} /></button>
            </div>

            {/* Access until */}
            <div style={{ padding: '12px 16px', background: 'var(--hf-warning-soft)', border: '1px solid var(--hf-warning-border-strong)', borderRadius: 10, marginBottom: 14 }}>
              <div style={{ display: 'flex', gap: 8 }}>
                <Clock size={15} style={{ color: 'var(--hf-warning-text)', marginTop: 1, flexShrink: 0 }} />
                <div>
                  <div style={{ fontWeight: 600, fontSize: 13, color: 'var(--hf-warning-text-deep)' }}>Access continues until {fmtDate(confirmCancel.accessUntil)}</div>
                  <div style={{ fontSize: 12, color: 'var(--hf-warning-text-strong)', marginTop: 2 }}>You won't lose access immediately — billing stops at end of period.</div>
                </div>
              </div>
            </div>

            {/* Affected records */}
            {confirmCancel.affectedRecords > 0 && (
              <div style={{ padding: '12px 16px', background: 'var(--hf-danger-soft)', border: '1px solid var(--hf-danger-border)', borderRadius: 10, marginBottom: 14 }}>
                <div style={{ display: 'flex', gap: 8 }}>
                  <AlertTriangle size={15} style={{ color: 'var(--hf-danger-text)', marginTop: 1, flexShrink: 0 }} />
                  <div>
                    <div style={{ fontWeight: 600, fontSize: 13, color: 'var(--hf-danger-text)' }}>{confirmCancel.affectedRecords} records will become inaccessible</div>
                    <div style={{ fontSize: 12, color: 'var(--hf-danger-text-strong)', marginTop: 2 }}>{confirmCancel.message}</div>
                  </div>
                </div>
              </div>
            )}

            {confirmCancel.affectedRecords === 0 && (
              <div style={{ padding: '12px 16px', background: 'var(--hf-success-soft)', border: '1px solid var(--hf-success-border-subtle)', borderRadius: 10, marginBottom: 14 }}>
                <div style={{ display: 'flex', gap: 8 }}>
                  <Check size={15} style={{ color: 'var(--hf-success-text)', marginTop: 1 }} />
                  <div style={{ fontSize: 13, color: 'var(--hf-success-text-strong)' }}>No data will be affected. You can reactivate this app at any time.</div>
                </div>
              </div>
            )}

            <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginBottom: 20 }}>
              {confirmCancel.message}
            </div>

            <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end' }}>
              <button onClick={() => setConfirmCancel(null)}
                style={{ padding: '10px 18px', border: '1px solid var(--hf-border)', borderRadius: 9, background: 'var(--hf-surface)', fontSize: 14, cursor: 'pointer', color: 'var(--hf-text-secondary)' }}>
                Keep app
              </button>
              <button
                onClick={() => cancelModule.mutate(confirmCancel.moduleKey)}
                disabled={cancelModule.isPending}
                style={{ padding: '10px 20px', background: 'var(--hf-danger)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: 'pointer' }}>
                {cancelModule.isPending ? 'Removing...' : 'Yes, remove app'}
              </button>
            </div>
          </div>
        </div>
      )}
      {/* ── Confirm add modal ───────────────────────────────────────── */}
      {/* NEW: "Add" previously fired the activation immediately on click
          with no confirmation step at all — this closes that gap,
          matching the confirm-before-remove modal above. */}
      {confirmActivate && (() => {
        const Icon = MODULE_ICONS[confirmActivate.key] || Package
        const c    = MODULE_COLORS[confirmActivate.key] || { bg: 'var(--hf-surface-muted)', color: 'var(--hf-text-muted)' }
        return (
          <div style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.5)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000 }}>
            <div style={{ background: 'var(--hf-surface)', borderRadius: 16, padding: 28, width: 440, boxShadow: '0 20px 60px rgba(0,0,0,0.2)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 18 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                  <div style={{ width: 40, height: 40, borderRadius: 10, background: c.bg, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <Icon size={19} style={{ color: c.color }} />
                  </div>
                  <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: 'var(--hf-text)' }}>Add {confirmActivate.name}?</h3>
                </div>
                <button onClick={() => setConfirmActivate(null)} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--hf-text-faint)', display: 'flex' }}><X size={20} /></button>
              </div>

              <div style={{ padding: '12px 16px', background: 'var(--hf-success-soft)', border: '1px solid var(--hf-success-border-subtle)', borderRadius: 10, marginBottom: 16 }}>
                <div style={{ display: 'flex', gap: 8 }}>
                  <Zap size={15} style={{ color: 'var(--hf-success-text)', marginTop: 1, flexShrink: 0 }} />
                  <div>
                    <div style={{ fontWeight: 600, fontSize: 13, color: 'var(--hf-success-text-strong)' }}>
                      {!activation ? (activationFailed ? 'The trial could not be checked. Please close this and try again.' : 'Checking your trial…')
                        : activation.trialEndsAt ? `Free until ${fmtDate(activation.trialEndsAt)}, then R ${Number(confirmActivate.monthlyPrice).toLocaleString('en-ZA')}/mo if you subscribe`
                        : `R ${Number(confirmActivate.monthlyPrice).toLocaleString('en-ZA')}/mo, starting now`}
                    </div>
                    <div style={{ fontSize: 12, color: 'var(--hf-success-text-strong)', marginTop: 2 }}>
                      {activation?.trialEndsAt ? 'Nothing is charged when the trial ends: the app switches off until you subscribe, and your data is kept.'
                        : activation ? 'Your free trial of this app has been used. You can remove it any time.' : ''}
                    </div>
                  </div>
                </div>
              </div>

              <div style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginBottom: 20, lineHeight: 1.5 }}>
                {confirmActivate.description}
              </div>

              <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end' }}>
                <button onClick={() => setConfirmActivate(null)}
                  style={{ padding: '10px 18px', border: '1px solid var(--hf-border)', borderRadius: 9, background: 'var(--hf-surface)', fontSize: 14, cursor: 'pointer', color: 'var(--hf-text-secondary)' }}>
                  Cancel
                </button>
                <button
                  onClick={() => activate.mutate(confirmActivate.key)}
                  disabled={activate.isPending || !activation}
                  style={{ padding: '10px 20px', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: 'pointer' }}>
                  {activate.isPending ? 'Adding...' : 'Yes, add app'}
                </button>
              </div>
            </div>
          </div>
        )
      })()}
    </div>
  )
}
