// Sample answers for the tests of signing up and signing in. No test invents its own.
import type { Attention, ImportJob, SetupChecklist, SetupItem, SignupOptions } from '../../api/account.api'
import type { AuthResponse } from '../../types/auth.types'

const module = (key: string, shortName: string, monthlyPrice: number, more = {}) => ({ key, name: shortName, shortName, summary: `What ${shortName} does`, description: '', icon: 'Car', colour: 'SKY', category: 'INDUSTRY', kind: 'SOLD', audience: 'BUSINESS', monthlyPrice, sortOrder: 1, trialDays: 30, ...more })
export const modules = [
  module('crm', 'Customers', 0, { kind: 'CORE' }), module('catalogue', 'Catalogue', 0, { kind: 'CORE' }), module('invoicing', 'Invoices', 199, { kind: 'CORE' }), module('ap', 'Payables', 0, { kind: 'SERVICE' }),
  module('fuel', 'Fuel', 599), module('fleet', 'Fleet', 299), module('pos', 'POS & Stock', 249), module('hr', 'HR & Payroll', 449), module('warehousing', 'Warehousing', 0),
]
export const options: SignupOptions = {
  businessTypes: [{ code: 'FUEL', label: 'Fuel station or depot', suggested: ['fuel', 'fleet', 'gone'] }, { code: 'OTHER', label: 'Something else', suggested: ['hr'] }],
  sizeBands: ['1', '2-10', '11-50', '51-250', '250+'], mostModules: 3, trialDays: 30,
  documents: [{ id: 'd-terms', type: 'TERMS', version: 0, title: 'Terms of Service', body: 'This document is not final.', placeholder: true, publishedAt: '2026-12-26T08:00:00Z' }, { id: 'd-privacy', type: 'PRIVACY', version: 0, title: 'Privacy Policy', body: 'This document is not final.', placeholder: true, publishedAt: '2026-12-26T08:00:00Z' }],
  marketing: [{ code: 'EMAIL', wording: 'HandyFlow may send me news and offers by email.' }, { code: 'SMS', wording: 'HandyFlow may send me news and offers by SMS.' }],
}
export const session: AuthResponse = { accessToken: 'x.y.z', tokenType: 'Bearer', expiresIn: 900, userId: 'u', tenantId: 't', email: 'thandi@zeta.co.za', firstName: 'Thandi', lastName: 'Mokoena', permissions: ['ONBOARDING_MANAGE', 'USER_INVITE', 'USER_READ', 'USER_UPDATE', 'ROLE_READ', 'SETTINGS_MANAGE', 'INVOICE_CREATE'], subscriptionStatus: 'PILOT' }

const item = (key: string, title: string, more: Partial<SetupItem> = {}): SetupItem => ({ key, module: null, title, why: 'Why it helps.', path: '/settings', must: true, state: 'OPEN', seen: false, canSkip: true, mine: true, who: null, ...more })
const tank = item('MODULE:fuel', 'Add your first tank', { module: 'fuel', path: '/fuel', why: null }), invoice = item('MODULE:invoicing', 'Create your first invoice', { module: 'invoicing', path: '/invoices/new', why: null })
const twoStep = item('TWO_FACTOR', 'Turn on two-step sign-in', { path: '/profile', canSkip: false }), verify = item('VERIFY_EMAIL', 'Confirm your email address', { path: '/profile', canSkip: false })
const list = (sizeBand: string, items: SetupItem[]): SetupChecklist => ({ sizeBand, items, done: items.filter(i => i.state !== 'OPEN').length, total: items.length })
/** By size, as the server makes them (SetupStep.java). */
export const checklists: Record<string, SetupChecklist> = {
  '1': list('1', [tank, invoice, { ...twoStep, must: false }]),
  '2-10': list('2-10', [tank, invoice, verify, item('BUSINESS_DETAILS', 'Add your business details', { must: false }), item('LOGO', 'Add your logo', { must: false }), item('ROLES', 'Choose roles from the templates'), item('INVITE_TEAM', 'Invite your team', { path: '/settings?tab=team' }), item('BANK_ACCOUNT', 'Add your bank account', { must: false }), twoStep]),
  '51-250': list('51-250', [tank, invoice, verify, item('BUSINESS_DETAILS', 'Add your business details'), item('BRANCHES', 'Add your branches'), item('DEPARTMENTS', 'Decide on your departments'), item('IMPORT_PEOPLE', 'Import people from a file', { path: '/settings/people-import' }), item('APPROVAL_RULES', 'Set approval rules', { mine: false, who: 'APPROVALS_MANAGE' }), item('OPENING_BALANCES', 'Bring in what customers owe you', { must: false }), twoStep]),
  '250+': list('250+', [tank, invoice, verify, item('IMPORT_PEOPLE', 'Import people from a file', { path: '/settings/people-import' }), item('SINGLE_SIGN_ON', 'Connect single sign-on'), item('SETUP_CALL', 'Plan the setup with HandyFlow', { must: false }), twoStep]),
}
export const calm: Attention = { emailVerified: true, emailCheckFrom: null, twoStep: { on: true, required: true, due: null, recoveryCodesLeft: 10 }, documents: [] }
export const newOwner: Attention = { emailVerified: false, emailCheckFrom: null, twoStep: { on: false, required: true, due: '2027-01-10T08:00:00Z', recoveryCodesLeft: 0 }, documents: [] }

export const checked: ImportJob = { id: 'j1', fileName: 'people.csv', status: 'CHECKED', note: null, rows: 1000, ready: 980, errors: 20, invited: 0, failed: 0, seatsLeft: null, createdAt: '2026-12-26T08:00:00Z', finishedAt: null,
  problems: Array.from({ length: 20 }, (_, i) => ({ line: (i + 1) * 50 + 1, email: i % 2 ? '' : `u${i}@example.com`, problem: i % 2 ? 'The email address is missing.' : 'The same address is on line 2.' })) }
export const codes = Array.from({ length: 10 }, (_, i) => `K7QM${'ABCDEFGHJK'[i]}-4RTPA`)
