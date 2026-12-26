import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import * as sample from '../src/pages/auth/account.fixtures'

const API = 'http://localhost:8080'
type Answer = unknown | ((body: Record<string, unknown>) => unknown)

/** A server that knows one company. `set` replaces answers by the end of the address, for example 'auth/sessions'. */
async function world(page: Page, set: Record<string, Answer> = {}, signedIn = false) {
  const w = { asked: [] as { what: string; body: Record<string, unknown> }[], unknown: [] as string[] }
  const answers: Record<string, Answer> = {
    'onboarding/options': sample.options, 'billing/modules': sample.modules, 'legal/documents': sample.options.documents, 'me/attention': sample.calm, 'me/access': { state: 'TRIAL', stateUntil: null, accountAccess: 'FULL', stagesOn: false, modules: [] },
    'billing/modules/mine': [{ moduleKey: 'fuel', accessible: true }], 'notifications/unread-count': { unreadCount: 0 }, 'billing/subscription': { status: 'PILOT', planDisplayName: 'Essential', pilotEndsAt: '2027-01-25T08:00:00Z' },
    'me/marketing-consents': sample.options.marketing.map(m => ({ channel: m.code, wording: m.wording, granted: false, since: null })), 'identity/me': { id: 'u', firstName: 'Thandi', lastName: 'Mokoena', email: 'thandi@zeta.co.za', phone: null, jobTitle: null, department: null },
    'onboarding/checklist': sample.checklists['1'], 'people/imports': { mostRows: 1000, imports: [] }, ...set,
  }
  await page.route(`${API}/**`, async route => {
    const r = route.request(), path = new URL(r.url()).pathname, cors = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:5199', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'authorization,content-type', 'Access-Control-Allow-Methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS' }
    if (r.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors })
    let body: Record<string, unknown> = {}
    try { body = r.postDataJSON() ?? {} } catch { /* a file */ }
    if (path.endsWith('auth/refresh')) return route.fulfill({ status: 200, headers: cors, contentType: 'application/json', body: JSON.stringify({ success: true, data: sample.session }) })
    if (r.method() !== 'GET') w.asked.push({ what: `${r.method()} ${path.replace('/api/v1/', '')}`, body })
    const key = Object.keys(answers).filter(k => path.endsWith(k)).sort((a, b) => b.length - a.length)[0]
    if (!key) w.unknown.push(path)
    const a = key ? answers[key] : null, data = typeof a === 'function' ? a(body) : a
    const refused = (data as { refused?: { status: number; errorCode: string; message: string } } | null)?.refused
    return route.fulfill({ status: refused?.status ?? 200, headers: cors, contentType: 'application/json', body: JSON.stringify(refused ? { success: false, message: refused.message, errorCode: refused.errorCode, timestamp: 'x' } : { success: true, data, timestamp: 'x' }) })
  })
  if (signedIn) await page.addInitScript(s => { if (!localStorage.getItem('handyflow-auth')) localStorage.setItem('handyflow-auth', JSON.stringify({ state: { user: s }, version: 1 })) }, { ...sample.session, accessToken: undefined })
  return w
}

async function signUp(page: Page, size: string, modules: string[]) {
  await page.goto('/register')
  await page.getByLabel('Your name and surname').fill('Thandi Mokoena')
  await page.getByLabel('Work email').fill('thandi@zeta.co.za')
  await page.getByRole('textbox', { name: 'Password' }).or(page.locator('input[type=password]')).first().fill('a long password')
  await page.getByLabel('Business name').fill('Zeta Fuels')
  await page.getByRole('button', { name: 'Continue' }).click()
  await page.getByLabel('What kind of business is it?').selectOption('FUEL')
  await page.getByRole('radio', { name: size, exact: true }).check()
  await page.getByRole('button', { name: 'Continue' }).click()
  await expect(page.getByRole('heading', { name: 'What do you want to try?' })).toBeFocused()
  expect(await page.getByRole('checkbox', { checked: true }).count()).toBe(0)
  for (const m of modules) await page.getByRole('checkbox', { name: new RegExp(`^${m}`) }).check()
  await page.getByRole('checkbox', { name: /I accept the/ }).check()
  await page.getByRole('button', { name: 'Start free trial' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)
  await expect(page.locator('.hf-setup')).toBeVisible()   // the sign-up page stays until Home has been fetched
}

const registered = (size: string) => ({ 'onboarding/registrations': { session: sample.session, checklist: sample.checklists[size] }, 'onboarding/checklist': sample.checklists[size], 'me/attention': sample.newOwner })
const steps = (page: Page) => page.locator('.hf-setup li strong').allTextContents()

test('sole owner: account, kind, one module, then the first invoice; nothing about teams', async ({ page }) => {
  const w = await world(page, registered('1'))
  await signUp(page, 'Only me', ['Fuel'])
  expect(w.asked[0].body).toMatchObject({ businessType: 'FUEL', sizeBand: '1', moduleKeys: ['fuel'], acceptedDocuments: ['d-terms', 'd-privacy'], marketing: {} })
  await expect(page.getByRole('heading', { name: 'Set up your business' })).toBeVisible()
  expect(await steps(page)).toEqual(['Add your first tank', 'Create your first invoice', 'Turn on two-step sign-in'])
  await expect(page.locator('.hf-setup')).not.toContainText(/team|branch|role/i)
  await page.getByRole('link', { name: /^Start ?: Create your first invoice/ }).click()
  await expect(page).toHaveURL(/\/invoices\/new$/)
})

test('small business: the checklist is shared out, a step is skipped, and the address is confirmed first', async ({ page }) => {
  const list = sample.checklists['2-10']
  const w = await world(page, { ...registered('2-10'), 'onboarding/checklist': (b: Record<string, unknown>) => b.item ? { ...list, done: 1, items: list.items.map(i => i.key === b.item ? { ...i, state: b.state } : i) } : list, 'me/verification-email': null })
  await signUp(page, '2–10', ['Fuel', 'Fleet'])
  await page.getByRole('button', { name: 'Show all 9 steps' }).click()
  expect(await steps(page)).toEqual(expect.arrayContaining(['Invite your team', 'Choose roles from the templates', 'Add your logo', 'Add your bank account']))
  await page.getByRole('button', { name: /^Skip ?: Add your logo/ }).click()
  await expect(page.getByRole('button', { name: /^Put back ?: Add your logo/ })).toBeVisible()
  await expect(page.getByText('1 of 9 done')).toBeVisible()
  await expect(page.getByText(/Confirm your email address to invite people/)).toBeVisible()
  await page.getByRole('button', { name: 'Send a new link' }).click()
  await expect(page.getByText('We sent you a new link')).toBeVisible()
  expect(w.asked.map(a => a.what)).toEqual(['POST onboarding/registrations', 'PATCH onboarding/checklist', 'POST identity/me/verification-email'])
})

test('medium business: from the checklist to a people import with a preview and a file of problems', async ({ page }) => {
  let job = sample.checked
  const w = await world(page, { ...registered('51-250'), 'people/imports': (b: Record<string, unknown>) => w.asked.at(-1)?.what === 'POST people/imports' && !b.x && job.status === 'CHECKED' ? job : { mostRows: 1000, imports: [] }, 'j1/start': () => (job = { ...job, status: 'RUNNING', invited: 25, ready: 955 }), 'imports/j1': () => job, 'j1/problems': 'line,problem' })
  await signUp(page, '51–250', ['Fuel'])
  await page.getByRole('button', { name: /Show all/ }).click()
  await expect(page.locator('li', { hasText: 'Set approval rules' })).toContainText('Someone with more rights has to do this')
  await page.getByRole('link', { name: /^Start ?: Import people from a file/ }).click()
  await page.getByTestId('people-file').setInputFiles({ name: 'people.csv', mimeType: 'text/csv', buffer: Buffer.from('email,first_name,last_name\n') })
  await expect(page.getByText('980 people can be invited. 20 lines have a problem and will be left out.')).toBeVisible()
  expect(await page.getByRole('row').count()).toBe(21)
  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Download these lines to correct them' }).click()
  expect((await download).suggestedFilename()).toBe('people-problems.csv')
  await page.getByRole('button', { name: 'Invite 980 people' }).click()
  await expect(page.getByText('25 of 980 invited')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Inviting people' })).toBeFocused()
})

test('enterprise: a call is offered, and carrying on alone works', async ({ page }) => {
  await world(page, registered('250+'))
  await page.goto('/register')
  await signUp(page, 'More than 250', [])
  await page.getByRole('button', { name: /Show all/ }).click()
  expect(await steps(page)).toEqual(expect.arrayContaining(['Connect single sign-on', 'Plan the setup with HandyFlow', 'Import people from a file']))
})

test('signing in: company, then the app because the role needs it, then the recovery codes', async ({ page }) => {
  const w = await world(page, {
    'auth/sessions': (b: Record<string, unknown>) => b.companySlug ? { next: 'MFA_SETUP_REQUIRED', session: null, challengeId: 'c', companies: [] } : { next: 'CHOOSE_COMPANY', session: null, challengeId: null, companies: [{ slug: 'alpha', name: 'Alpha' }, { slug: 'zeta', name: 'Zeta Fuels' }] },
    'mfa/setup': { secret: 'ABCDEFGHIJKLMNOP', uri: 'otpauth://totp/HandyFlow:t?secret=ABCDEFGHIJKLMNOP' }, 'mfa/confirm': (b: Record<string, unknown>) => b.code === '123456' ? { session: sample.session, recoveryCodes: sample.codes } : { refused: { status: 422, errorCode: 'MFA_CODE_WRONG', message: 'That code is not right.' } },
  })
  await page.goto('/login')
  await page.getByLabel('Email address').fill('thandi@zeta.co.za')
  await page.locator('input[type=password]').fill('a long password')
  await page.keyboard.press('Enter')
  await page.getByRole('button', { name: 'Zeta Fuels' }).click()
  await page.getByRole('button', { name: 'Set it up' }).click()
  await expect(page.getByAltText('QR code for your authenticator app')).toBeVisible()
  await page.getByLabel('Six-digit code from the app').fill('000000')
  await page.keyboard.press('Enter')
  await expect(page.getByText('That code is not right.')).toBeVisible()
  await page.getByLabel('Six-digit code from the app').fill('123456')
  await page.keyboard.press('Enter')
  await expect(page.getByRole('heading', { name: 'Keep these recovery codes' })).toBeFocused()
  const { violations } = await new AxeBuilder({ page }).analyze()
  expect(violations.map(v => v.id)).toEqual([])
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: 'Continue' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)
  expect(w.asked.map(a => a.what.replace('POST auth/', ''))).toEqual(['sessions', 'sessions', 'sessions/mfa/setup', 'sessions/mfa/confirm', 'sessions/mfa/confirm'])
})

test('an invitation opens without signing in, also for someone who has an account', async ({ page }) => {
  const w = await world(page, { 'validate/abc': { firstName: 'Sipho', lastName: 'D', email: 'sipho@x.co.za', roleName: 'EMPLOYEE', hasAccount: true }, 'invitations/accept': sample.session })
  await page.goto('/invite/accept?token=abc')
  await expect(page.getByRole('heading', { name: 'Accept with your existing account' })).toBeVisible()
  await page.locator('input[type=password]').fill('a long password')
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: 'Accept and sign in' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)
  expect(w.asked[0].body).toMatchObject({ token: 'abc', existingAccount: true })
})

const SCREENS: [string, string, boolean][] = [
  ['/register', 'Free for 30 days', false], ['/login', 'Start a free trial', false], ['/forgot-password', 'We send you a link', false], ['/invite/accept?token=abc', 'Welcome, Sipho', false], ['/verify-email?token=t', 'Your address is confirmed', false],
  ['/terms', 'not final', false], ['/settings/people-import', 'Fill in the template', true],
]
for (const theme of ['light', 'dark'] as const) for (const [path, words, signedIn] of SCREENS) {
  test(`${path} fits and passes the accessibility checks (${theme})`, async ({ page }, info) => {
    await world(page, { 'validate/abc': { firstName: 'Sipho', lastName: 'D', email: 'sipho@x.co.za', roleName: 'EMPLOYEE' }, 'auth/verify-email': null, 'me/attention': { ...sample.newOwner, documents: [{ ...sample.options.documents[0], placeholder: false, version: 1 }] } }, signedIn)
    await page.goto(path)
    await expect(page.getByText(words).first()).toBeVisible()
    await page.evaluate(t => document.documentElement.setAttribute('data-theme', t), theme)
    expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(1)
    if (process.env.E2E_SHOTS) await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}-${theme}${path.replace(/\W+/g, '-')}.png`, fullPage: true })
    const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()
    expect(violations.map(v => `${v.id}: ${v.nodes.map(n => `${n.html.slice(0, 160)} ${n.any[0]?.message ?? ''}`).join(' | ')}`)).toEqual([])
  })
}

for (const theme of ['light', 'dark'] as const) test(`the sign-up steps, the notices and the checklist pass the accessibility checks (${theme})`, async ({ page }, info) => {
  await world(page, registered('2-10'))
  await page.addInitScript(t => document.addEventListener('DOMContentLoaded', () => document.documentElement.setAttribute('data-theme', t)), theme)
  const look = async (name: string, only?: string[]) => {
    await page.evaluate(t => document.documentElement.setAttribute('data-theme', t), theme)
    if (process.env.E2E_SHOTS) await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}-${theme}-${name}.png`, fullPage: true })
    const axe = new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    const { violations } = await (only ? only.reduce((a, s) => a.include(s), axe) : axe).analyze()
    expect(violations.map(v => `${name} ${v.id}: ${v.nodes.map(n => `${n.html.slice(0, 160)} ${n.any[0]?.message ?? ''}`).join(' | ')}`)).toEqual([])
    if (!only) expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(1)
  }
  await page.goto('/register')
  await page.getByRole('button', { name: 'Continue' }).click()
  await expect(page.getByText('Enter your name.')).toBeVisible()
  await look('step-1-missing')
  await page.getByLabel('Your name and surname').fill('T M'); await page.getByLabel('Work email').fill('t@z.co.za'); await page.locator('input[type=password]').fill('a long password'); await page.getByLabel('Business name').fill('Zeta Fuels')
  await page.getByRole('button', { name: 'Continue' }).click()
  await page.getByRole('radio', { name: 'More than 250' }).check()
  await look('step-2')
  await page.getByLabel('What kind of business is it?').selectOption('FUEL')
  await page.getByRole('button', { name: 'Continue' }).click()
  await page.getByRole('button', { name: /Show all/ }).click()
  await page.getByRole('checkbox', { name: /^Fuel/ }).check()
  await look('step-3')
  await page.getByRole('checkbox', { name: /I accept the/ }).check()
  await page.getByRole('button', { name: 'Start free trial' }).click()
  await expect(page.getByRole('heading', { name: 'Set up your business' })).toBeVisible()
  await look('dashboard')
  await page.goto('/profile')
  await expect(page.getByRole('button', { name: 'Turn on two-step sign-in' })).toBeVisible()
  await look('profile', ['#two-step'])
})
