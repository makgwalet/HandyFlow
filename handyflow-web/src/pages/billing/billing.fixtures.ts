// Sample answers of the server for the component tests and the browser tests (e2e/). One company, 10 February 2027. Not used by the app.
import type { BillingDocument, Catalogue, ChangeResult, Details, HistoryEvent, Marketplace, Money, Overview, Page, RemovalImpact, SoldModule, Standing, Usage, ModuleUsage } from './billing.api'

const cents = (n: number) => n.toFixed(2)
export const money = (exVat: number, reason: string | null = null): Money => ({ exVat: cents(exVat), vat: cents(Math.round(exVat * 15) / 100), incVat: cents(exVat + Math.round(exVat * 15) / 100), reason })

const module = (key: string, shortName: string, icon: string, colour: string, category: string, price: number | null, more: Partial<SoldModule> = {}): SoldModule => ({
  key, name: shortName, shortName, summary: `${shortName} in one line`, description: `What ${shortName} does for a business.`, icon, colour, category, audience: 'BUSINESS', kind: 'SOLD', sortOrder: 1,
  price: price === null ? null : money(price), priceFrom: false, needsTier: null, tiers: [], needs: [], worksWith: [], ...more,
})

export const catalogue: Catalogue = {
  currency: 'ZAR', vatPercent: '15', trialDays: 30,
  modules: [
    module('crm', 'Customers', 'Users', 'INFO', 'OPERATIONS', null, { kind: 'CORE' }),
    module('invoicing', 'Invoices', 'FileText', 'SUCCESS', 'FINANCE', null, { kind: 'CORE' }),
    module('fuel', 'Fuel', 'Fuel', 'WARNING', 'INDUSTRY', 349, { name: 'Fuel & Deliveries', worksWith: [{ key: 'fleet', name: 'Fleet', reason: null }] }),
    module('fleet', 'Fleet', 'Car', 'SKY', 'INDUSTRY', 299, { name: 'Fleet Management', worksWith: [{ key: 'fuel', name: 'Fuel', reason: 'Fleet adds trips, services and running costs for each vehicle.' }], needs: [{ key: 'crm', name: 'Customers', reason: null }] }),
    module('hr', 'HR & Payroll', 'Briefcase', 'DANGER', 'PEOPLE', 499),
    module('tasks', 'Tasks', 'CheckSquare', 'SUCCESS', 'OPERATIONS', 149),
    module('clinic', 'Clinic', 'HeartPulse', 'DANGER', 'INDUSTRY', 749),
    module('events', 'Events', 'PartyPopper', 'SKY', 'INDUSTRY', 299),
    module('bookkeeping', 'Bookkeeping', 'BookOpen', 'INFO', 'PROFESSIONAL', 329, { audience: 'CLIENTS', needsTier: 'BUSINESS', priceFrom: true, tiers: [
      { code: 'SOLO', name: 'Solo', monthly: money(449), annual: null, unitName: null, unit: null }, { code: 'ENTERPRISE', name: 'Enterprise', monthly: null, annual: null, unitName: null, unit: null }] }),
    module('accountant', 'Accountant', 'UserCog', 'INFO', 'PROFESSIONAL', null, { audience: 'CLIENTS' }),
  ],
  plans: [
    { code: 'STARTER', name: 'Starter', monthly: money(0), annual: null, limits: { SEATS: 5, INVOICES_ISSUED: 50, QUOTES_ISSUED: 100 }, seat: money(129), worker: money(29) },
    { code: 'GROWTH', name: 'Growth', monthly: money(1299), annual: money(12990), limits: { SEATS: 20, INVOICES_ISSUED: 250, QUOTES_ISSUED: 500 }, seat: money(59), worker: money(25) },
    { code: 'BUSINESS', name: 'Business', monthly: money(2999), annual: money(29990), limits: { SEATS: 50, INVOICES_ISSUED: 1000, QUOTES_ISSUED: 2000 }, seat: money(49), worker: money(19) },
    { code: 'ENTERPRISE', name: 'Enterprise', monthly: null, annual: null, limits: {}, seat: money(45), worker: money(12) },
  ],
}

const standing = (key: string, state: Standing['state'], more: Partial<Standing> = {}): Standing => ({
  key, state, charged: false, tier: null, tierName: null, price: null, yearly: false, discount: null, renewsOn: null, since: null, trialEndsAt: null, endsAt: null, open: false, changeId: null, trialUsed: false, people: 0, ...more,
})
export const marketplace: Marketplace = {
  modules: [
    standing('crm', 'INCLUDED', { open: true }), standing('invoicing', 'INCLUDED', { open: true }),
    standing('fuel', 'SUBSCRIBED', { open: true, charged: true, price: money(331.55), discount: 'VOLUME:3 modules', renewsOn: '2027-03-01', since: '2026-11-10T08:00:00Z', trialUsed: true, people: 4 }),
    standing('fleet', 'AVAILABLE', { people: 2 }),
    standing('hr', 'ON_TRIAL', { open: true, charged: true, price: money(474.05), trialEndsAt: '2027-03-03T08:00:00Z', trialUsed: true, people: 1 }),
    standing('tasks', 'SETUP', { open: true, charged: true, price: money(141.55), renewsOn: '2027-03-01', trialUsed: true }),
    standing('clinic', 'CANCELLED', { open: true, endsAt: '2027-02-28T21:59:59Z', changeId: 'c-clinic', trialUsed: true }),
    standing('events', 'CANCELLED', { endsAt: '2026-10-31T06:00:00Z', trialUsed: true }),
    standing('bookkeeping', 'HIGHER_TIER'), standing('accountant', 'AVAILABLE'),
  ],
  suggestions: [{ key: 'fleet', because: 'fuel', reason: 'Fleet adds trips, services and running costs for each vehicle.' }],
}

export const overview: Overview = {
  status: 'ACTIVE', tier: 'GROWTH', annual: false, trialEndsAt: null, balance: '0.00', overdue: null,
  next: { from: '2027-03-01', afterTrial: false, total: { exVat: '1772.10', vat: '265.82', incVat: '2037.92' }, lines: [
    { description: 'HandyFlow Growth', gross: '1299.00', discount: '0.00', discountSource: null, net: '1299.00' },
    { description: 'Fuel & Deliveries', gross: '349.00', discount: '17.45', discountSource: 'VOLUME:3 modules', net: '331.55' },
    { description: 'Task Management', gross: '149.00', discount: '7.45', discountSource: 'VOLUME:3 modules', net: '141.55' }] },
  changes: [{ id: 'c-clinic', kind: 'REMOVE_MODULE', moduleKey: 'clinic', tier: null, effectiveOn: '2027-03-01' }],
}

const extra = (exVat: string, incVat: string) => ({ exVat, vat: (Number(incVat) - Number(exVat)).toFixed(2), incVat })
export const moduleUsage: ModuleUsage[] = [
  { moduleKey: 'accountant', name: 'Accounting Practice', unit: 'active client', units: 'active clients', used: 75, included: 20, percent: 375, tierName: 'Entry', unitPrice: extra('20.00', '23.00'), extra: extra('1100.00', '1265.00'),
    cheaper: { tierCode: 'GROWTH', tierName: 'Growth', monthly: extra('1190.00', '1368.50'), saves: extra('409.00', '470.35') } },
  { moduleKey: 'legalcompliance', name: 'Legal', unit: 'legal entity', units: 'legal entities', used: null, included: 3, percent: null, tierName: 'Growth', unitPrice: extra('290.00', '333.50'), extra: null, cheaper: null },
  { moduleKey: 'debtcollection', name: 'Debt Collection', unit: 'managed case', units: 'managed cases', used: 1, included: null, percent: null, tierName: null, unitPrice: null, extra: null, cheaper: null },
]

export const usage: Usage = { period: '2027-02', current: true, tier: 'GROWTH', lines: [
  { key: 'SEATS', label: 'People', unit: 'people', used: 12, limit: 20, percent: 60, level: 'NONE', forecast: null, monthly: false },
  { key: 'ACTIVE_WORKERS', label: 'Active field workers', unit: 'workers', used: null, limit: null, percent: null, level: 'NO_LIMIT', forecast: null, monthly: true },
  { key: 'INVOICES_ISSUED', label: 'Invoices sent', unit: 'invoices', used: 210, limit: 250, percent: 84, level: 'NEAR_LIMIT', forecast: 588, monthly: true },
  { key: 'QUOTES_ISSUED', label: 'Quotes sent', unit: 'quotes', used: 30, limit: 500, percent: 6, level: 'NONE', forecast: 84, monthly: true },
  { key: 'STORAGE_MB', label: 'File storage', unit: 'MB', used: null, limit: null, percent: null, level: 'NO_LIMIT', forecast: null, monthly: false },
  { key: 'MESSAGES', label: 'Emails and SMS', unit: 'messages', used: null, limit: null, percent: null, level: 'NO_LIMIT', forecast: null, monthly: true }] }

export const documents: Page<BillingDocument> = { total: 4, items: [
  { kind: 'INVOICE', id: 'i2', number: 'HF-INV-2027-0002', at: '2027-02-01T06:00:00Z', total: '2037.92', vat: '265.82', status: 'SENT', balance: '2037.92', dueDate: '2027-03-03', about: null, method: null, pdf: '/api/v1/billing/invoices/i2/pdf' },
  { kind: 'REFUND', id: 'r1', number: null, at: '2027-01-20T06:00:00Z', total: '11.50', vat: null, status: 'PENDING', balance: null, dueDate: null, about: 'HF-INV-2027-0001', method: 'CARD', pdf: null },
  { kind: 'CREDIT_NOTE', id: 'n1', number: 'HF-CN-2027-0001', at: '2027-01-18T06:00:00Z', total: '11.50', vat: '1.50', status: 'APPROVED', balance: null, dueDate: null, about: 'HF-INV-2027-0001', method: null, pdf: '/api/v1/billing/credit-notes/n1/pdf' },
  { kind: 'PAYMENT', id: 'p1', number: 'FNB123', at: '2027-01-12T22:00:00Z', total: '2037.92', vat: null, status: 'RECEIVED', balance: null, dueDate: null, about: 'HF-INV-2027-0001', method: 'EFT', pdf: null }] }

export const history: Page<HistoryEvent> = { total: 3, items: [
  { id: 'h3', at: '2027-02-09T10:15:00Z', kind: 'REMOVE_MODULE', moduleKey: 'clinic', who: 'Thandi Mokoena', actor: 'CUSTOMER', reason: null, before: { nextMonthExVat: '2483.65' }, after: { nextMonthExVat: '1772.10', effectiveOn: '2027-03-01' }, monthlyChange: '-711.55' },
  { id: 'h2', at: '2027-02-01T08:00:00Z', kind: 'CHANGE_PLAN', moduleKey: 'platform', who: 'Thandi Mokoena', actor: 'CUSTOMER', reason: null, before: { nextMonthExVat: '1184.65' }, after: { nextMonthExVat: '2483.65', tier: 'GROWTH', effectiveOn: '2027-02-01' }, monthlyChange: '1299.00' },
  { id: 'h1', at: '2027-01-31T22:05:00Z', kind: 'CHANGE_STARTED', moduleKey: 'tasks', who: 'HandyFlow', actor: 'SYSTEM', reason: 'CHANGE_TIER', before: null, after: null, monthlyChange: null }] }

export const details: Details = { companyName: 'Zeta Plant', companyEmail: 'info@zeta.co.za', vatNumber: '4123456789', contactName: 'Lindiwe', email: null, phone: null, purchaseOrderNumber: null }

export const impact: RemovalImpact = { moduleKey: 'fuel', moduleName: 'Fuel & Deliveries', affectedRecords: 164, message: '164 records are kept and come back when you add the module again.', accessUntil: '2027-02-28T21:59:59Z',
  counts: [{ group: 'RECORDS', label: 'tanks', count: 4 }, { group: 'RECORDS', label: 'deliveries', count: 160 }, { group: 'RECURRING', label: 'reorder rules', count: 0 }], people: 4, linked: [{ key: 'fleet', name: 'Fleet', needsIt: false }] }

const change = (kind: string, moduleKey: string, status: string, effectiveOn: string, tier: string | null = null) => ({ id: 'c-new', kind, moduleKey, tier, effectiveOn, status })
export const removal: ChangeResult = { quoteId: 'q-remove', expiresAt: '2027-02-10T10:00:00Z', effective: 'LATER', current: money(1772.1), next: money(1448), difference: { exVat: '-324.10', vat: '-48.62', incVat: '-372.72' }, chargeNow: money(0),
  nextLines: [], chargeLines: [], changes: [change('REMOVE_MODULE', 'fuel', 'SCHEDULED', '2027-03-01')], impact: [], invoiceNumber: null }
export const adding: ChangeResult = { ...removal, quoteId: 'q-add', effective: 'NOW', next: money(2071.1), difference: money(299), chargeNow: money(202.89, '19 of 28 days'), changes: [change('ADD_MODULE', 'fleet', 'APPLIED', '2027-02-10')] }
export const planUp: ChangeResult = { ...adding, quoteId: 'q-plan', changes: [change('CHANGE_PLAN', 'platform', 'APPLIED', '2027-02-10', 'BUSINESS')], impact: [{ kind: 'SEATS', used: 12, limit: 50 }] }
export const planDown: ChangeResult = { ...removal, quoteId: 'q-down', changes: [change('CHANGE_PLAN', 'platform', 'SCHEDULED', '2027-03-01', 'STARTER')], impact: [{ kind: 'SEATS', used: 12, limit: 5 }] }

/** Rows of GET /api/v1/billing/modules, for the menus and the sign-up page. */
export const menuRows = catalogue.modules.map(m => ({ ...m, monthlyPrice: m.price?.exVat ?? 0, trialDays: 30, atSignup: ['crm', 'invoicing', 'fuel', 'fleet', 'hr'].includes(m.key) }))
