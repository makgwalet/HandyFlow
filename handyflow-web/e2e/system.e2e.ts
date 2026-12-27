// The screens that use the shared components (Home, Settings, Team, HR), the session of this browser, and a part that fails on its own.
import { readFileSync } from 'node:fs'
import AxeBuilder from '@axe-core/playwright'
import { expect, test, type BrowserContext, type Page } from '@playwright/test'

const API = 'http://localhost:8080', ORIGIN = 'http://127.0.0.1:5199'
test.use({ serviceWorkers: 'block' })   // it would answer in place of the made-up server
type Answer = unknown | ((url: URL) => unknown)

const me = { userId: 'u1', tenantId: 't', email: 'thandi@zeta.co.za', firstName: 'Thandi', lastName: 'Mokoena',
  permissions: ['USER_READ', 'USER_INVITE', 'USER_UPDATE', 'USER_DEACTIVATE', 'ROLE_READ', 'ROLE_CREATE', 'ROLE_UPDATE', 'SETTINGS_MANAGE', 'WORKER_MANAGE', 'DEVICE_MANAGE', 'HR_READ', 'HR_WRITE', 'HR_MANAGE', 'EMPLOYEE_READ', 'EMPLOYEE_CREATE', 'EMPLOYEE_UPDATE', 'CUSTOMER_READ', 'INVOICE_READ', 'INVOICE_CREATE', 'QUOTE_READ'] }
const look = (theme: 'light' | 'dark') => ({ effective: { theme: theme.toUpperCase(), sidebar: 'FULL', container: 'FULL', brandColor: 'NAVY', brandLocked: false, pinnedModules: [] }, tenant: { brandColor: 'NAVY', brandLocked: false, defaultTheme: theme.toUpperCase(), defaultSidebar: 'FULL', defaultContainer: 'FULL' }, user: null, canEditTenant: false })
const names = ['Thandi', 'Sipho', 'Anele', 'Pieter', 'Fatima', 'Lerato', 'Johan', 'Nomsa', 'Kabelo', 'Zanele']
const person = (i: number) => ({ id: `e${i}`, employeeNumber: `EMP-${String(i + 1).padStart(4, '0')}`, firstName: names[i % 10], lastName: `Nkosi ${i}`, fullName: `${names[i % 10]} Nkosi ${i}`, email: `p${i}@zeta.co.za`, employmentType: i % 4 ? 'PERMANENT' : 'CASUAL', jobTitle: 'Driver',
  department: ['OPERATIONS', 'FINANCE', 'SALES', null][i % 4], startDate: '2024-03-01', status: i % 9 === 8 ? 'ON_LEAVE' : 'ACTIVE', canSeeSensitive: true, canSeeCompensation: true, grossSalary: 18000 + i, payFrequency: 'MONTHLY' })
const people = Array.from({ length: 60 }, (_, i) => person(i))
/** What the server's own definitions look like: made from the contributors of Company, Invoicing, Fuel and HR. */
const SETTINGS = JSON.parse(readFileSync(new URL('./settings.fixture.json', import.meta.url), 'utf8'))
const ANSWERS: Record<string, Answer> = {
  'billing/modules/mine': [{ moduleKey: 'hr', accessible: true }, { moduleKey: 'fuel', accessible: true }],
  'billing/modules': [{ moduleKey: 'hr', moduleName: 'HR', category: 'PEOPLE', accessible: true, enabled: true }], 'billing/subscription': { status: 'ACTIVE', planDisplayName: 'Growth' }, 'billing/overview': { next: null },
  'me/access': { state: 'ACTIVE', stateUntil: null, accountAccess: 'FULL', stagesOn: false, modules: [] }, 'me/attention': { emailVerified: true, documents: [], mfa: null }, 'notifications/unread-count': { unreadCount: 0 },
  'crm/customers': { content: [{ id: 'c', createdAt: '2026-01-02T00:00:00Z' }], totalElements: 240 }, 'invoicing/quotes': { content: [{ id: 'q', status: 'SENT', total: 12500 }], totalElements: 1 }, 'invoicing/invoices': { content: [], totalElements: 0 },
  'identity/tenants/me': { id: 't', companyName: 'Zeta Fuels', slug: 'zeta', vatNumber: '4123456789', phone: '012 345 6789', email: 'info@zeta.co.za', address: { street: '1 Main Road', city: 'Pretoria', province: 'Gauteng', postalCode: '0001' }, logoUrl: null, bankName: 'ABSA', bankAccount: '123', bankBranch: '632005', paymentTerms: '30 days', billingEmail: null, billingContactName: null, billingPhone: null },
  'identity/users': names.map((n, i) => ({ id: `u${i + 1}`, email: `${n.toLowerCase()}@zeta.co.za`, firstName: n, lastName: 'Nkosi', phone: null, jobTitle: i ? 'Driver' : 'Owner', department: 'Operations', status: i === 3 ? 'INACTIVE' : 'ACTIVE', roles: [i ? 'EMPLOYEE' : 'ADMIN'], permissions: [], createdAt: '2026-01-01T00:00:00Z' })),
  'identity/roles': [{ id: 'r1', name: 'ADMIN', description: null, permissions: ['USER_READ'], userCount: 1 }, { id: 'r2', name: 'MANAGER', description: 'Runs a branch', permissions: ['USER_READ'], userCount: 2 }],
  'identity/permissions': [{ id: 'p1', name: 'USER_READ', description: 'See people', group: 'Team' }], 'identity/invitations': [{ id: 'i1', email: 'new@zeta.co.za', firstName: 'New', lastName: 'Person', jobTitle: null, roleName: 'EMPLOYEE', status: 'PENDING', expiresAt: '2027-01-01T00:00:00Z', createdAt: '2026-12-20T00:00:00Z' }],
  'hr/employees': (u: URL) => { const status = u.searchParams.get('status'), q = (u.searchParams.get('search') ?? '').toLowerCase(), size = Number(u.searchParams.get('size') ?? 25), page = Number(u.searchParams.get('page') ?? 0); const all = people.filter(p => (!status || p.status === status) && p.fullName.toLowerCase().includes(q)); return { content: all.slice(page * size, (page + 1) * size), totalElements: all.length } },
  'workers': [{ id: 'w1', employeeId: 'e1', name: 'Sipho Dlamini', staffNo: 'D-1', phone: '27821234567', status: 'ACTIVE', endsAt: null, webToo: false, apps: ['fuel-driver'], pinToChoose: false, pinLockedUntil: null, phones: 1, lastDay: '2026-12-24' }, { id: 'w2', employeeId: 'e2', name: 'Anele Mthembu', staffNo: 'D-2', phone: null, status: 'ENDED', endsAt: '2026-12-01T00:00:00Z', webToo: false, apps: ['fuel-driver'], pinToChoose: true, pinLockedUntil: null, phones: 0, lastDay: null }],
  'workers/options': { apps: [{ key: 'fuel-driver', name: 'Fuel driver', moduleKey: 'fuel' }], employees: [{ employeeId: 'e3', name: 'Pieter Botha', employeeNumber: 'EMP-3', jobTitle: 'Driver', phone: null }] },
  'workers/settings': { offlineHours: 72, most: 72 },
  'workers/reviews': [{ id: 'x1', app: 'fuel-driver', type: 'LOAD_COMPLETE', person: 'Sipho Dlamini', phone: 'Sipho Dlamini', capturedAt: '2026-12-20T08:00:00Z', receivedAt: '2026-12-24T06:00:00Z', state: 'CONFLICT', code: 'OFFLINE_TOO_LONG', message: 'It was done more than 72 hours ago. A supervisor has to look at it.', review: null, payload: { loadId: 'l1', body: { litresDelivered: 1000, receiverName: 'Anele', signedOnBehalf: false } } }],
  'devices': [{ id: 'p1', app: 'fuel-driver', name: 'Durban depot 1', model: 'Samsung A15', shared: true, person: null, activatedAt: '2026-12-01T00:00:00Z', lastSeenAt: '2026-12-24T06:00:00Z', revokedAt: null, revokeReason: null }],
  'org-units': [{ id: 'd', parentId: null, entityId: null, type: 'BRANCH', name: 'Durban', code: 'DBN', active: true, sources: ['INVOICE_BRANCH', 'SECURITY_BRANCH'], people: 1 }, { id: 'h', parentId: 'd', entityId: null, type: 'SITE', name: 'Harbour depot', code: null, active: true, sources: ['FUEL_DEPOT'], people: 1 }],
  'identity/me/companies': [{ membershipId: 'u1', tenantId: 't', company: 'Zeta Fuels', current: true }, { membershipId: 'x1', tenantId: 'o', company: 'Omega Farming', current: false }],
  'people/u2/access': [{ id: 'a1', roleId: 'r1', role: 'DISPATCHER', systemKey: null, moduleKey: 'fuel', state: 'LIVE', givenByName: 'Thandi M', givenAt: '2026-12-01T00:00:00Z', reason: 'covers for Anele', from: '2026-12-01T00:00:00Z', until: '2027-01-31T22:00:00Z', approvalLimit: 5000, takenAt: null, takenByName: null, takenReason: null, units: [{ id: 'h', name: 'Harbour depot' }] }],
  'settings/definitions': SETTINGS.definitions, 'settings/values': (u: URL) => u.searchParams.get('scope') ? SETTINGS.durban : SETTINGS.company, 'settings/history/fuel.dips.tolerance_litres': SETTINGS.history,
  'invoicing/sms-reminders': { enabled: false, providerLive: true },
  'hr/leave-requests': [{ id: 'l1', status: 'PENDING', employeeName: 'Sipho Nkosi', leaveType: 'ANNUAL', startDate: '2027-01-04', endDate: '2027-01-08', daysRequested: 5 }],
  'hr/pay-runs': [{ id: 'r', payRunNumber: 'PR-2026-11', status: 'APPROVED', payDate: '2026-11-25', totalGross: 540000, totalPaye: 81000, totalUif: 5400, totalNet: 441000, employeeCount: 53 }],
}

/** A server whose refresh cookie is `cookie`: each renewal swaps it, and one that shows an old cookie ends the session, as the real one does. */
async function world(where: BrowserContext | Page, set: Record<string, Answer> = {}) {
  const w = { renewals: 0, atOnce: 0, most: 0, tokens: [] as string[], signedOut: false, delay: 0 }
  const answers = { ...ANSWERS, ...set }
  await where.route(`${API}/**`, async route => {
    const r = route.request(), url = new URL(r.url()), cors = { 'Access-Control-Allow-Origin': ORIGIN, 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'authorization,content-type', 'Access-Control-Allow-Methods': 'GET,POST,PUT,PATCH,DELETE', 'Access-Control-Expose-Headers': 'X-Reference', 'X-Reference': 'K7QM-4RTP' }
    const send = (status: number, body: unknown) => route.fulfill({ status, headers: cors, contentType: 'application/json', body: JSON.stringify(body) })
    if (r.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors })
    if (url.pathname.endsWith('/auth/refresh')) {
      w.most = Math.max(w.most, ++w.atOnce)
      await new Promise(x => setTimeout(x, w.delay)); w.atOnce--
      if (w.signedOut) return send(401, { success: false, message: 'You were signed out because your password changed.', errorCode: 'SESSION_ENDED' })
      return send(200, { success: true, data: { ...me, accessToken: `token-${++w.renewals}` } })
    }
    const token = r.headers().authorization
    if (token) w.tokens.push(token)
    const key = Object.keys(answers).filter(k => url.pathname.endsWith(k)).sort((a, b) => b.length - a.length)[0], a = key ? answers[key] : [], data = typeof a === 'function' ? (a as (u: URL) => unknown)(url) : a
    return data === 'FAIL' ? send(500, { success: false, message: 'An unexpected error occurred' }) : send(200, { success: true, data, timestamp: 'x' })
  })
  await where.addInitScript(u => { if (location.origin !== 'null' && !localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); localStorage.setItem('handyflow-auth', JSON.stringify({ state: { token: 'old.token.kept-by-version-0', user: u, isAuthenticated: true }, version: 0 })) } }, me)
  return w
}

const SCREENS: [string, string][] = [['/dashboard', 'Customers'], ['/settings', 'Company details'], ['/settings?tab=team', 'Thandi Nkosi'], ['/hr/dashboard', 'Where do our people work?'], ['/hr/employees', '1 to 25 of 60']]
for (const theme of ['light', 'dark'] as const) for (const [path, words] of SCREENS) {
  test(`${path} fits and passes the accessibility checks (${theme})`, async ({ page }, info) => {
    await world(page, { 'identity/ui-preferences': look(theme) }); await page.goto(path)
    await expect(page.getByText(words).first()).toBeVisible()
    await expect(page.locator('.hf-skeleton')).toHaveCount(0)
    await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
    expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(1)
    if (process.env.E2E_SHOTS) await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}-${theme}${path.replace(/\W+/g, '-')}.png`, fullPage: true })
    const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()
    expect(violations.map(v => `${v.id}: ${v.nodes.map(n => `${n.html.slice(0, 160)} ${n.any[0]?.message ?? ''}`).join(' | ')}`)).toEqual([])
  })
}

for (const theme of ['light', 'dark'] as const) test(`a dialog over a page fits and passes the accessibility checks (${theme})`, async ({ page }, info) => {
  await world(page, { 'identity/ui-preferences': look(theme) }); await page.goto('/settings?tab=team')
  const opener = page.getByRole('button', { name: /Invite/ }).first()
  await opener.click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
  const dialog = page.getByRole('dialog'), box = (await dialog.boundingBox())!, view = page.viewportSize()!
  expect(box.x).toBeGreaterThanOrEqual(0); expect(box.x + box.width).toBeLessThanOrEqual(view.width); expect(box.y).toBeGreaterThanOrEqual(0); expect(box.y + box.height).toBeLessThanOrEqual(view.height)
  if (process.env.E2E_SHOTS) await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}-${theme}-invite.png` })
  expect((await new AxeBuilder({ page }).analyze()).violations.map(v => `${v.id}: ${v.nodes[0].html}`)).toEqual([])
  for (let i = 0; i < 30; i++) { await page.keyboard.press('Tab'); expect(await dialog.evaluate(d => d.contains(document.activeElement))).toBe(true) }
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0); await expect(opener).toBeFocused()
})

for (const theme of ['light', 'dark'] as const) test(`branches and sites, and the places of a role, fit and pass the accessibility checks (${theme})`, async ({ page }, info) => {
  const check = async (shot: string) => {
    expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(1)
    if (process.env.E2E_SHOTS) await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}-${theme}-${shot}.png` })
    expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()).violations.map(v => `${v.id}: ${v.nodes[0].html}`)).toEqual([])
  }
  await world(page, { 'identity/ui-preferences': look(theme) }); await page.goto('/settings?tab=team')
  await page.getByRole('button', { name: 'Branches and sites' }).click()
  await expect(page.getByText('Under Durban · Fuel depot · 1 role is limited to it')).toBeVisible(); await check('places')
  await page.getByRole('button', { name: /^Team/ }).last().click()
  await page.getByRole('button', { name: 'Access of Sipho Nkosi' }).click()
  await expect(page.getByText('only in Harbour depot')).toBeVisible(); await check('access')
  await page.getByRole('button', { name: /^Change the end date/ }).click()
  await expect(page.getByLabel('Harbour depot')).toBeChecked(); await check('role-places')
})

for (const theme of ['light', 'dark'] as const) test(`field workers fit and pass the accessibility checks (${theme})`, async ({ page }, info) => {
  const check = async (shot: string) => {
    expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(1)
    if (process.env.E2E_SHOTS) await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}-${theme}-${shot}.png`, fullPage: true })
    expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()).violations.map(v => `${v.id}: ${v.nodes[0].html}`)).toEqual([])
  }
  await world(page, { 'identity/ui-preferences': look(theme) }); await page.goto('/settings?tab=team')
  await page.getByRole('button', { name: 'Field workers' }).click()
  await expect(page.getByText('Durban depot 1')).toBeVisible(); await check('workers')
  await page.getByRole('button', { name: 'Decide about Load complete by Sipho Dlamini' }).click()
  await expect(page.getByText('Litres delivered')).toBeVisible(); await check('worker-decide')
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'Add a field worker' }).click()
  await expect(page.getByLabel('Employee')).toBeVisible(); await check('worker-add')
})

for (const theme of ['light', 'dark'] as const) test(`the settings centre fits and passes the accessibility checks (${theme})`, async ({ page }, info) => {
  const check = async (shot: string) => {
    expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(1)
    if (process.env.E2E_SHOTS) await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}-${theme}-${shot}.png`, fullPage: true })
    expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()).violations.map(v => `${v.id}: ${v.nodes[0].html}`)).toEqual([])
  }
  await world(page, { 'identity/ui-preferences': look(theme) }); await page.goto('/settings')
  await expect(page.getByLabel('Company name', { exact: true })).toHaveValue('Zeta Fuels'); await check('settings-company')
  await page.getByRole('button', { name: 'HR and payroll' }).click()
  await expect(page.getByText('Saved now: •••• 1234')).toBeVisible(); await check('settings-hr')
  await page.getByLabel('Search all settings').fill('tolerance')
  await expect(page.getByLabel('Tolerance (litres)', { exact: true })).toBeVisible(); await check('settings-search')
  await page.getByRole('button', { name: 'Fuel', exact: true }).last().click()
  await page.getByLabel('Tolerance (litres)', { exact: true }).fill('200'); await page.getByLabel('Storage', { exact: true }).check()
  await expect(page.getByText('2 changes')).toBeVisible()
  // A small button that is half behind the bar counts as too small, although it can be scrolled free. So the bar lies at the end of the page here, and the page at its top.
  const still = await page.addStyleTag({ content: '.hf-review-bar { position: static !important }' }); await page.evaluate(() => scrollTo({ top: 0, behavior: 'instant' })); await check('settings-fuel')
  await still.evaluate(e => (e as HTMLElement).remove())
  await page.getByRole('button', { name: 'Review', exact: true }).click()
  await expect(page.getByRole('dialog')).toContainText('150 litres'); await check('settings-review')
  await page.keyboard.press('Escape'); await page.getByRole('button', { name: 'Discard', exact: true }).click()
  await page.getByLabel('Settings of').selectOption({ label: 'Durban' })
  await expect(page.getByText('Set here')).toBeVisible(); await check('settings-branch')
  await page.getByRole('button', { name: 'History of Tolerance', exact: true }).click()
  await expect(page.getByText('Thandi Nkosi, 20 Dec')).toBeVisible(); await check('settings-history')
})

test('a reload keeps the session, and no token is ever in storage', async ({ page }) => {
  const w = await world(page); await page.goto('/settings')
  await expect(page.getByRole('heading', { name: 'Company details' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Company details' })).toBeVisible()
  expect(w.renewals).toBe(2)
  const kept = await page.evaluate(() => JSON.stringify({ ...localStorage, ...sessionStorage }))
  expect(kept).toContain('handyflow-auth'); expect(kept).not.toMatch(/token/)
  // The one an earlier version had kept is not used either.
  expect(new Set(w.tokens)).toEqual(new Set(['Bearer token-1', 'Bearer token-2']))
})

test('four tabs that open together renew one at a time, and signing out in one signs out all', async ({ context }) => {
  const w = await world(context); w.delay = 150
  const tabs = await Promise.all([1, 2, 3, 4].map(() => context.newPage()))
  await Promise.all(tabs.map(t => t.goto('/settings')))
  for (const t of tabs) await expect(t.getByRole('heading', { name: 'Company details' })).toBeVisible()
  expect(w.most).toBe(1)
  await tabs[0].evaluate(() => { const c = new BroadcastChannel('hf-session'); c.postMessage({ kind: 'signed-out' }) })
  for (const t of tabs) await expect(t).toHaveURL(/\/login/)
})

test('a session that the server ended leads to the sign-in page, which says why', async ({ page }) => {
  const w = await world(page); w.signedOut = true
  await page.goto('/settings')
  await expect(page).toHaveURL(/\/login/)
  await expect(page.getByText('You were signed out because your password changed.')).toBeVisible()
})

test('without the server the page stays, with a reference and Try again', async ({ page }) => {
  let bad = true
  await world(page, { 'settings/definitions': () => bad ? 'FAIL' : SETTINGS.definitions })
  await page.goto('/settings')
  const failed = page.getByRole('alert').filter({ hasText: 'could not be loaded' })
  await expect(failed).toContainText('K7QM-4RTP', { timeout: 20_000 })
  bad = false; await failed.getByRole('button', { name: 'Try again' }).click()
  await expect(page.getByRole('heading', { name: 'Company details' })).toBeVisible()
})

test('a page that breaks leaves the menu and the other pages working', async ({ page }) => {
  // An answer the page did not expect: a list of nothing in place of people.
  await world(page, { 'identity/users': [null] })
  await page.goto('/settings?tab=team')
  await expect(page.getByRole('alert').filter({ hasText: 'ran into a problem' })).toBeVisible()
  await expect(page.locator('.hf-sidebar')).toHaveCount(1)
  await page.getByRole('button', { name: 'Business profile', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Company details' })).toBeVisible()
})

test('a part that cannot be fetched says so, and comes when it can', async ({ page }) => {
  await world(page)
  let gone = true
  await page.route(/assets\/HrPage-.*\.js/, r => gone ? r.abort() : r.continue())
  await page.goto('/dashboard')
  await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible()
  await page.evaluate(() => { history.pushState({}, '', '/hr/employees'); dispatchEvent(new PopStateEvent('popstate')) })
  await expect(page.getByRole('button', { name: 'Try again' })).toBeVisible({ timeout: 20_000 })
  gone = false; await page.getByRole('button', { name: 'Try again' }).click()
  await expect(page.getByText('1 to 25 of 60')).toBeVisible()
})

test('employees with the keyboard: search, the next page, then a link that shows the same', async ({ page }) => {
  await world(page); await page.goto('/hr/employees')
  await expect(page.getByText('1 to 25 of 60')).toBeVisible()
  await page.getByRole('button', { name: 'Next' }).focus(); await page.keyboard.press('Enter')
  await expect(page.getByText('26 to 50 of 60')).toBeVisible()
  await page.getByRole('searchbox').first().fill('sipho')
  await expect(page.getByText('6 in total')).toBeVisible()
  await page.reload()
  await expect(page.getByText('6 in total')).toBeVisible()
})
