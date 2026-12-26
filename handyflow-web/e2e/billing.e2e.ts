import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import * as sample from '../src/pages/billing/billing.fixtures'

const API = 'http://localhost:8080'
const SCREENS: [string, string][] = [
  ['/billing', 'Growth plan'], ['/billing/applications', 'Your applications (3)'], ['/billing/usage', 'Active field workers'], ['/billing/plan', 'Price arranged with HandyFlow'], ['/billing/invoices', 'Tax invoice HF-INV-2027-0002'],
  ['/billing/payment-method', 'Your order number'], ['/billing/history', 'Changed the HandyFlow plan to Growth'], ['/billing/marketplace', '10 modules'], ['/billing/marketplace/fleet', 'What Fleet does'], ['/billing/marketplace/bookkeeping', 'Tiers'],
  ['/billing/change?kind=ADD_MODULE&module=fleet', 'What it does to the price'], ['/billing/applications/fuel/remove', 'What stops'], ['/fleet', 'Not on your plan'],
]

const me = { userId: 'u', tenantId: 't', email: 'a@b.co.za', firstName: 'Thandi', lastName: 'M' }
interface World { permissions: string[]; access: object; asked: string[]; unknown: string[]; dialogs: string[] }

async function open(page: Page, path: string, set: Partial<World> = {}): Promise<World> {
  const w: World = { permissions: ['BILLING_READ', 'BILLING_MANAGE'], access: { state: 'ACTIVE', stateUntil: null, accountAccess: 'FULL', stagesOn: false, modules: [{ key: 'fleet', open: false, readOnly: false }] }, asked: [], unknown: [], dialogs: [], ...set }
  page.on('dialog', d => { w.dialogs.push(d.message()); void d.dismiss() })
  const answers: [string, unknown][] = [
    ['/billing/catalogue', sample.catalogue], ['/billing/marketplace', sample.marketplace], ['/billing/overview', sample.overview], ['/usage/meters', sample.usage], ['/billing/documents', sample.documents], ['/billing/history', sample.history],
    ['/billing/details', sample.details], ['/billing/card', { available: true, method: { id: 'm', brand: 'visa', last4: '4081' } }], ['/billing/invoices', [{ id: 'i2', invoice_number: 'HF-INV-2027-0002', due_date: '2027-03-03', balance: '2037.92', status: 'SENT' }]],
    ['/cancel-preview', sample.impact], ['/activation-preview', { trialEndsAt: null }], ['/billing/modules/mine', [{ moduleKey: 'fuel', accessible: true }, { moduleKey: 'hr', accessible: true }]], ['/billing/modules', sample.menuRows],
    ['/me/access', w.access], ['/unread-count', { unreadCount: 0 }], ['/billing/subscription', { status: 'ACTIVE', planDisplayName: 'Growth' }],
  ]
  await page.route(`${API}/**`, async route => {
    const r = route.request(), url = r.url(), cors = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:5199', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'authorization,content-type', 'Access-Control-Allow-Methods': 'GET,POST,PUT,DELETE,OPTIONS' }
    if (r.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors })
    const body = r.postDataJSON?.() as { changes?: { kind: string }[]; quoteId?: string } | null
    if (url.endsWith('/auth/refresh')) return route.fulfill({ status: 200, headers: cors, contentType: 'application/json', body: JSON.stringify({ success: true, data: { ...me, permissions: w.permissions, accessToken: 'x.y.z' } }) })
    if (r.method() !== 'GET') w.asked.push(`${r.method()} ${url.replace(`${API}/api/v1`, '')}`)
    const byKind: Record<string, unknown> = { ADD_MODULE: sample.adding, REMOVE_MODULE: sample.removal, CHANGE_PLAN: sample.planUp }
    const data = r.method() === 'POST' && url.endsWith('/preview') ? byKind[body!.changes![0].kind] : r.method() === 'POST' && url.endsWith('/changes') ? Object.values(byKind).find(p => (p as { quoteId: string }).quoteId === body!.quoteId)
      : r.method() === 'GET' ? answers.find(([k]) => url.includes(k))?.[1] : null
    if (data === undefined) w.unknown.push(url)
    return route.fulfill({ status: 200, headers: cors, contentType: 'application/json', body: JSON.stringify({ success: true, data: data ?? null, timestamp: 'x' }) })
  })
  await page.addInitScript(u => localStorage.setItem('handyflow-auth', JSON.stringify({ state: { user: u }, version: 1 })), { ...me, permissions: w.permissions })
  await page.goto(path)
  return w
}

for (const theme of ['light', 'dark'] as const) for (const [path, words] of SCREENS) {
  test(`${path} fits, reads and passes the accessibility checks (${theme})`, async ({ page }, info) => {
    const w = await open(page, path)
    await expect(page.getByText(words, { exact: false }).first()).toBeVisible()
    await expect(page.locator('.hf-skeleton')).toHaveCount(0)
    await page.evaluate(t => document.documentElement.setAttribute('data-theme', t), theme)
    // Nothing is wider than the window, and nothing sticks out of its panel.
    const wide = await page.evaluate(() => [document.documentElement.scrollWidth - innerWidth, ...[...document.querySelectorAll('.hf-bill-panel, .hf-bill-card, .hf-bill-notice, .hf-facts, .hf-grid-body')].map(e => e.scrollWidth - e.clientWidth)].filter(d => d > 1))
    expect(wide).toEqual([])
    if (process.env.E2E_SHOTS && theme === 'light') await page.screenshot({ path: `${process.env.E2E_SHOTS}/${info.project.name}${path.replace(/\W+/g, '-')}.png`, fullPage: true })
    const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()
    expect(violations.map(v => `${v.id}: ${v.nodes.map(n => `${n.html.slice(0, 160)} ${n.any[0]?.message ?? ''}`).join(' | ')}`)).toEqual([])
    expect(w.dialogs).toEqual([])
    expect(w.unknown.filter(u => /billing|usage/.test(u))).toEqual([])
  })
}

test('removing a module with the keyboard alone', async ({ page }) => {
  const w = await open(page, '/billing/applications')
  const press = async (name: string, role: 'button' | 'link' = 'button') => {
    const target = page.getByRole(role, { name, exact: true })
    await expect(target).toBeVisible()
    for (let i = 0; i < 80 && !(await target.evaluate(e => e === document.activeElement)); i++) await page.keyboard.press('Tab')
    await expect(target).toBeFocused()
    expect(await target.evaluate(e => getComputedStyle(e).boxShadow)).not.toBe('none')   // the focus can be seen
    await page.keyboard.press('Enter')
  }
  await press('Remove Fuel', 'link')
  await expect(page.getByRole('heading', { name: 'What stops' })).toBeFocused()
  await press('Continue')
  await expect(page.getByRole('heading', { name: 'Take a copy, if you want one' })).toBeFocused()
  await press('Continue')
  await expect(page.getByRole('heading', { name: 'Remove Fuel after 28 February 2027?' })).toBeFocused()
  expect(w.asked.filter(a => a === 'POST /billing/changes')).toEqual([])
  await press('Remove Fuel')
  await expect(page.getByRole('heading', { name: 'Fuel ends on 28 February 2027' })).toBeFocused()
  await press('Undo')
  await expect(page.getByRole('heading', { name: 'Fuel stays' })).toBeFocused()
  expect(w.asked).toContain('DELETE /billing/changes/c-new')
  expect(w.dialogs).toEqual([])
})

test('adding a module from the marketplace', async ({ page }) => {
  const w = await open(page, '/billing/marketplace?q=fleet')
  await page.getByRole('link', { name: 'Look and add: Fleet' }).click()
  await page.getByRole('link', { name: 'Add Fleet' }).click()
  await expect(page.getByRole('row', { name: /Next month, with this change/ })).toContainText('2')
  await page.getByRole('button', { name: 'Add Fleet' }).click()
  await expect(page.getByRole('heading', { name: 'Done' })).toBeFocused()
  expect(w.asked.at(-1)).toBe('POST /billing/changes')
})

test('add and remove are the same size in the same place', async ({ page }) => {
  await open(page, '/billing/marketplace/fleet')
  const add = await page.getByRole('link', { name: 'Add Fleet' }).boundingBox()
  await page.goto('/billing/marketplace/fuel')
  const remove = await page.getByRole('link', { name: 'Remove Fuel' }).boundingBox()
  expect(remove!.height).toBe(add!.height); expect(remove!.width).toBeGreaterThanOrEqual(add!.width)
  expect(add!.height).toBeGreaterThanOrEqual(24)   // WCAG 2.2, target size
})

test('the read-only banner is on every page and leads to Billing', async ({ page }) => {
  await open(page, '/billing/usage', { access: { state: 'READ_ONLY', stateUntil: '2027-03-13T08:00:00Z', accountAccess: 'READ_ONLY', stagesOn: true, modules: [] } })
  const banner = page.getByRole('status').filter({ hasText: 'read-only until 13 March 2027' })
  await expect(banner).toBeVisible()
  await banner.getByRole('link', { name: 'Go to Billing' }).click()
  await expect(page).toHaveURL(/\/billing$/)
})

test('someone without a billing right finds nothing here, not even in the menu', async ({ page }) => {
  const w = await open(page, '/billing/plan', { permissions: ['HR_READ'] })
  await expect(page.getByText('Billing is not open to you')).toBeVisible()
  await expect(page.locator('.hf-sidebar a[href="/billing"]')).toHaveCount(0)
  expect(w.asked).toEqual([])
})
