import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Routes, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import axe from 'axe-core'
import { useAuthStore } from '../../store/auth.store'
import * as sample from './billing.fixtures'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { billingRoutes } from './routes'

let answers: Record<string, unknown>, previews: Record<string, unknown>
const refuse = (status: number, errorCode: string, message: string) => Promise.reject({ response: { status, data: { errorCode, message } } })

beforeEach(() => {
  useAuthStore.setState({ user: { permissions: ['BILLING_READ', 'BILLING_MANAGE'] } as never })
  answers = {
    '/billing/catalogue': sample.catalogue, '/billing/marketplace': sample.marketplace, '/billing/overview': sample.overview, '/usage/meters': sample.usage, '/billing/module-usage': sample.moduleUsage, '/billing/documents': sample.documents,
    '/billing/history': sample.history, '/billing/details': sample.details, '/billing/card': { available: false, method: null }, '/cancel-preview': sample.impact, '/activation-preview': { trialEndsAt: '2027-03-12T08:00:00Z' },
  }
  previews = { REMOVE_MODULE: sample.removal, ADD_MODULE: sample.adding, CHANGE_PLAN: sample.planUp }
  api.get.mockReset().mockImplementation((url: string) => {
    const key = Object.keys(answers).find(k => url.includes(k)), a = key && answers[key]
    return a instanceof Error || !key ? Promise.reject(a || new Error(`no answer for ${url}`)) : Promise.resolve({ data: a })
  })
  api.post.mockReset().mockImplementation((url: string, body: { changes?: { kind: string }[]; quoteId?: string }) =>
    url.endsWith('/preview') ? Promise.resolve({ data: previews[body.changes![0].kind] }) : url.endsWith('/changes') ? Promise.resolve({ data: Object.values(previews).find(p => (p as { quoteId: string }).quoteId === body.quoteId) }) : Promise.resolve({ data: null }))
  api.put.mockReset().mockResolvedValue({ data: sample.details })
  api.delete.mockReset().mockResolvedValue({ data: null })
  vi.spyOn(window, 'alert').mockImplementation(() => { throw new Error('a browser alert') })
  vi.spyOn(window, 'confirm').mockImplementation(() => { throw new Error('a browser confirm') })
})
afterEach(() => { cleanup(); vi.restoreAllMocks() })

const Where = () => { const l = useLocation(); return <span data-testid="where">{l.pathname + l.search}</span> }
const show = (at: string) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}><main><Routes>{billingRoutes}</Routes></main><Where /></MemoryRouter></QueryClientProvider>)
const text = () => document.body.textContent!.replace(/[\u00a0\u202f]/g, ' ').replace(/,(\d\d)(?!\d)/g, '.$1')
const looks = () => userEvent.setup()
const only = (...permissions: string[]) => useAuthStore.setState({ user: { permissions } as never })

const SCREENS: [string, RegExp][] = [
  ['/billing', /Growth plan/], ['/billing/applications', /Your applications \(3\)/], ['/billing/usage', /Active field workers/], ['/billing/plan', /Price arranged with HandyFlow/], ['/billing/invoices', /Tax invoice HF-INV-2027-0002/],
  ['/billing/payment-method', /VAT number 4123456789/], ['/billing/history', /Changed the HandyFlow plan to Growth/], ['/billing/marketplace', /10 modules/], ['/billing/marketplace/fleet', /What Fleet does/],
  ['/billing/change?kind=ADD_MODULE&module=fleet', /What it does to the price/], ['/billing/applications/fuel/remove', /What stops/],
]

describe('every screen', () => {
  it.each(SCREENS)('%s opens, and automated accessibility checks find nothing', async (path, words) => {
    show(path)
    await waitFor(() => expect(text()).toMatch(words))
    await waitFor(() => expect(document.querySelector('.hf-skeleton')).toBeNull())
    // jsdom has no layout, so contrast is checked in the browser tests.
    const { violations } = await axe.run(document.body, { rules: { 'color-contrast': { enabled: false }, region: { enabled: false } } })
    expect(violations.map(v => `${v.id}: ${v.nodes.map(n => n.html).join(' | ')}`)).toEqual([])
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1)
  })

  it.each(SCREENS)('%s asks nothing of someone without a billing right', async path => {
    only('USER_READ'); show(path)
    expect(await screen.findByText('Billing is not open to you')).toBeTruthy()
    expect(api.get).not.toHaveBeenCalled(); expect(api.post).not.toHaveBeenCalled()
  })

  it.each(SCREENS)('%s offers no change to someone who may only look', async (path, words) => {
    only('BILLING_READ'); show(path)
    if (path.endsWith('/remove')) { expect(await screen.findByText(/You can look, but not change this/)).toBeTruthy(); expect(api.post).not.toHaveBeenCalled(); return }
    await waitFor(() => expect(text()).toMatch(words))
    for (const label of [/^Undo/, /^Keep/, /^Remove /, /^Add Fleet/, /^Save details/, /^Look at (Business|Starter)/]) { expect(screen.queryByRole('button', { name: label })).toBeNull(); expect(screen.queryByRole('link', { name: label })).toBeNull() }
  })

  it.each(['/billing', '/billing/applications', '/billing/usage', '/billing/plan', '/billing/invoices', '/billing/history', '/billing/marketplace'])('%s says so when it cannot be loaded, and tries again', async path => {
    const working = answers
    answers = Object.fromEntries(Object.keys(answers).map(k => [k, new Error('down')])); show(path)
    const retry = (await screen.findAllByRole('button', { name: 'Try again' }))[0]
    expect(screen.getAllByRole('alert')[0].textContent).toMatch(/We could not load/)
    answers = working; fireEvent.click(retry)
    await waitFor(() => expect(text()).toMatch(SCREENS.find(s => s[0] === path)![1]))
  })

  it('shows that it is loading, and says it to a screen reader', () => {
    api.get.mockReturnValue(new Promise(() => {})); show('/billing')
    expect(screen.getByRole('status', { name: 'Loading your billing overview' })).toBeTruthy()
  })

  it('nothing is ticked or chosen beforehand', async () => {
    answers['/billing/card'] = { available: true, method: null }
    for (const [path, words] of SCREENS) {
      show(path); await waitFor(() => expect(text()).toMatch(words))
      expect(document.querySelectorAll('input:checked')).toHaveLength(0)
      cleanup()
    }
  })
})

describe('overview', () => {
  it('shows the next charge with and without VAT, and takes a booked change back', async () => {
    show('/billing')
    await waitFor(() => expect(text()).toMatch(/Next charge, 1 March 2027R 2 037\.92 incl\. VATR 1 772\.10 excl\. VAT, plus R 265\.82 VAT/))
    expect(await screen.findByText('Clinic ends on 28 February 2027')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Undo the change to Clinic' }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/billing/changes/c-clinic'))
    expect(await screen.findByText(/The change was taken back/)).toBeTruthy()
  })
  it('does not say that a change was taken back when the server refuses', async () => {
    api.delete.mockImplementation(() => refuse(409, 'CHANGE_ALREADY_STARTED', 'This change has already started')); show('/billing')
    fireEvent.click(await screen.findByRole('button', { name: 'Undo the change to Clinic' }))
    expect((await screen.findByRole('alert')).textContent).toBe('This change has already started')
    expect(screen.queryByText(/taken back/)).toBeNull()
  })
  it('a trial gives a date, not a countdown', async () => {
    answers['/billing/overview'] = { ...sample.overview, status: 'PILOT', tier: null, trialEndsAt: '2027-03-03T08:00:00Z', next: { ...sample.overview.next!, afterTrial: true }, changes: [] }; show('/billing')
    await waitFor(() => expect(text()).toMatch(/No plan chosen yet.*On trial.*Each month after the trial, if you keep everything/))
    expect(text()).toMatch(/Your trial ends on 3 March 2027\. Nothing is charged before then\./)
    expect(text()).not.toMatch(/days left/i)
  })
  it('says what is overdue and until when everything works', async () => {
    answers['/billing/overview'] = { ...sample.overview, status: 'PAST_DUE', balance: '2037.92', overdue: { since: '2027-02-04T00:00:00Z', readOnlyFrom: '2027-02-11T00:00:00Z', restrictedFrom: '2027-03-13T00:00:00Z', access: 'FULL' } }; show('/billing')
    expect((await screen.findByRole('alert')).textContent).toMatch(/overdue since 4 February 2027\..* before 11 February 2027 to keep full use/)
  })
  it('sends someone who comes back from the payment page to the page that asks the server', async () => {
    answers['/billing/card'] = { available: true, method: null }
    api.post.mockResolvedValue({ data: { status: 'FAILED', failure: 'Insufficient Funds' } }); show('/billing?payment=hf-1&status=success')
    expect((await screen.findByText(/did not go through/)).textContent).toBe('The payment did not go through: Insufficient Funds.')
    expect(screen.getByTestId('where').textContent).toMatch(/^\/billing\/payment-method/)
  })
})

describe('applications', () => {
  it('Remove stands next to Change, as large and as plain', async () => {
    show('/billing/applications')
    const change = await screen.findByRole('link', { name: 'Change Fuel' }), remove = screen.getByRole('link', { name: 'Remove Fuel' }), add = screen.getByRole('link', { name: 'Add application' })
    expect(remove.className).toBe(change.className); expect(remove.className).toBe(add.className)
    const row = remove.closest('tr')!
    expect(row.textContent!.replace(/[\u00a0\u202f]/g, ' ')).toMatch(/Subscribed/); expect(row.textContent).toMatch(/Volume discount for 3 modules/); expect(row.textContent).toMatch(/1 March 2027/)
  })
  it('an application that ends can be kept', async () => {
    show('/billing/applications')
    expect(await screen.findByText(/Clinic ends on 28 February 2027\. Your records are kept\./)).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Keep Clinic' }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/billing/changes/c-clinic'))
  })
})

describe('usage and plan', () => {
  it('usage: shows what an application uses, what it costs and a cheaper tier, and says so when it is not known', async () => {
    show('/billing/usage'); await screen.findByText('Applications priced by what you use')
    expect(text()).toContain('75 active clients'); expect(text()).toMatch(/55 extra ones: R\s?1 265.00 a month incl. VAT if it is the same at the end of the month/)
    expect(text()).toMatch(/Growth would cost R\s?470.35 less a month/)
    expect(screen.getByRole('link', { name: 'See what it costs' }).getAttribute('href')).toBe('/billing/change?kind=CHANGE_TIER&module=accountant&tier=GROWTH')
    expect(text()).toContain('Not knownWe could not count this just now.'); expect(text()).toContain('1 managed caseShown for information. Nothing is charged for it.')
  })

  it('a tier that includes less says what the others will cost, outside the price', async () => {
    previews.CHANGE_TIER = { ...sample.adding, impact: [{ kind: 'UNITS', used: 23, limit: 20, unit: 'active clients', extra: { exVat: '60.00', vat: '9.00', incVat: '69.00' } }] }
    show('/billing/change?kind=CHANGE_TIER&module=fuel&tier=ENTRY'); await screen.findByText(/You have 23 active clients/)
    expect(text()).toMatch(/This tier includes 20. The others cost R\s?69.00 a month incl. VAT, counted at the end of each month/)
  })

  it('a meter that nobody measures is not shown as zero', async () => {
    show('/billing/usage')
    const storage = (await screen.findByRole('heading', { name: 'File storage' })).closest('li')!
    expect(storage.textContent).toMatch(/Not known.*We do not measure this yet\. Nothing is charged for it\./)
    expect(screen.getByRole('meter', { name: 'Invoices sent' }).getAttribute('aria-valuetext')).toBe('210 of 250')
    expect(text()).toMatch(/At this pace you will reach 588 by the end of the month, above your limit\./)
  })
  it('marks the plan and what is over its limit, and a plan without a price cannot be chosen', async () => {
    show('/billing/plan')
    const card = async (n: string) => (await screen.findByRole('heading', { name: n, level: 2 })).closest('li')!
    await waitFor(async () => expect((await card('Growth')).textContent).toMatch(/Your plan.*This is your plan/))
    expect((await card('Starter')).textContent).toMatch(/You use 210, more than this plan includes/)
    expect(within(await card('Enterprise')).getByRole('link', { name: 'Ask for a price' })).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Yearly' }))
    expect((await card('Starter')).textContent).toMatch(/Monthly only/)
    expect(within(await card('Growth')).getByRole('link', { name: 'Pay yearly' }).getAttribute('href')).toBe('/billing/change?kind=CHANGE_PERIOD&period=ANNUAL')
  })
})

describe('invoices, payment method and history', () => {
  it('keeps invoices, credit notes, payments and refunds in one list, with a download for documents only', async () => {
    show('/billing/invoices')
    await screen.findByText(/Tax invoice HF-INV-2027-0002/)
    expect(text()).toMatch(/Refund.*For HF-INV-2027-0001, by card/); expect(text()).toMatch(/PaymentFor HF-INV-2027-0001, by EFT, reference FNB123/)
    expect(screen.getAllByRole('button', { name: /^Download/ }).map(b => b.getAttribute('aria-label'))).toEqual(['Download HF-INV-2027-0002 as PDF', 'Download HF-CN-2027-0001 as PDF'])
    expect(screen.getByRole('link', { name: 'Pay HF-INV-2027-0002' })).toBeTruthy()
  })
  it('an empty list says why it is empty and offers one thing to do', async () => {
    answers['/billing/documents'] = { items: [], total: 0 }; answers['/billing/history'] = { items: [], total: 0 }
    show('/billing/invoices'); expect(await screen.findByText('No invoices yet')).toBeTruthy(); cleanup()
    show('/billing/history'); expect(await screen.findByText('Nothing has changed yet')).toBeTruthy()
  })
  it('checks the address when the field is left, and says Saved only after the server', async () => {
    let answer!: (v: unknown) => void
    api.put.mockReturnValue(new Promise(r => { answer = r })); show('/billing/payment-method')
    const u = looks(), email = await screen.findByLabelText('Send invoices to')
    await u.type(email, 'accounts@'); await u.tab()
    expect(email.getAttribute('aria-invalid')).toBe('true'); expect(screen.getByText(/Enter an email address like/)).toBeTruthy()
    await u.click(screen.getByRole('button', { name: 'Save details' })); expect(api.put).not.toHaveBeenCalled(); expect(document.activeElement).toBe(email)
    await u.type(email, 'zeta.co.za'); await u.type(screen.getByLabelText('Your order number'), 'PO-7'); await u.click(screen.getByRole('button', { name: 'Save details' }))
    expect(api.put).toHaveBeenCalledWith('/api/v1/billing/details', { contactName: 'Lindiwe', email: 'accounts@zeta.co.za', phone: '', purchaseOrderNumber: 'PO-7' })
    expect(screen.queryByText('Saved.')).toBeNull()
    answer({ data: sample.details }); expect(await screen.findByText('Saved.')).toBeTruthy()
  })
  it('an announced price stands beside the price of today, on both pages', async () => {
    answers['/billing/marketplace'] = { ...sample.marketplace, modules: sample.marketplace.modules.map(m => m.key === 'fuel' ? { ...m, nextPrice: sample.money(379.05), nextPriceFrom: '2027-05-01' } : m) }
    for (const path of ['/billing/applications', '/billing/marketplace/fuel']) {
      show(path); await waitFor(() => expect(text()).toMatch(/From 1 May 2027: R ?435\.91 a month incl\. VAT \(R ?379\.05 excl\. VAT\)\./)); cleanup()
    }
  })
  it('history says who, when and what it did to the price', async () => {
    show('/billing/history')
    const row = (await screen.findByText(/^Removed Clinic/)).closest('tr')!
    expect(row.textContent!.replace(/[\u00a0\u202f]/g, ' ').replace(/,(\d\d)(?!\d)/g, '.$1')).toMatch(/From 1 March 20279 February 2027, 12:15Thandi Mokoena-R 711\.55R 2 483\.65 to R 1 772\.10 excl\. VAT/)
  })
})

describe('marketplace', () => {
  it('shows each of the states with one action, and why something is suggested', async () => {
    show('/billing/marketplace')
    const card = async (n: string) => (await screen.findByRole('heading', { name: n, level: 2 })).closest('li')!
    for (const [name, state, action] of [['Fuel', 'Subscribed', 'Change or remove: Fuel'], ['HR & Payroll', 'On trial', 'Change or remove: HR & Payroll'], ['Fleet', 'Available', 'Look and add: Fleet'], ['Bookkeeping', 'Needs a higher plan', 'See plans: Bookkeeping'],
      ['Tasks', 'Waiting for set-up', 'Change or remove: Tasks'], ['Events', 'Cancelled', 'Take back: Events'], ['Customers', 'Included', 'About Customers']]) {
      const c = await card(name)
      expect(c.textContent).toContain(state)
      expect(within(c).getAllByRole('link').filter(l => l.className.includes('hf-btn')).map(l => l.getAttribute('aria-label'))).toEqual([action])
    }
    expect((await card('Accountant')).textContent).toContain('Price not set yet')
    expect(text()).toMatch(/You use Fuel\. Fleet adds trips, services and running costs for each vehicle\./)
  })
  describe('a module that is not offered (V1545)', () => {
    const texts = (key: string, shortName: string) => ({ ...sample.catalogue.modules[2], key, name: shortName, shortName, price: null, worksWith: [], sortOrder: 99 })
    const row = (key: string, state: string, more = {}) => ({ ...sample.marketplace.modules[4], key, state, price: null, renewsOn: null, trialEndsAt: null, offered: false, ...more })
    const mine = (...modules: unknown[]) => { answers['/billing/marketplace'] = { ...sample.marketplace, modules: [...sample.marketplace.modules, ...modules], notOffered: [texts('auditpractice', 'Audit Firm'), texts('bookingagency', 'Booking Agency')] } }

    it('stays with whoever has it: name, Remove and no Add', async () => {
      mine(row('auditpractice', 'SUBSCRIBED')); show('/billing/marketplace/auditpractice')
      expect(await screen.findByRole('link', { name: 'Remove Audit Firm' })).toBeTruthy()
      expect(text()).toContain('It is not offered to new customers. You keep it.'); expect(text()).not.toContain('Price not set yet')
      cleanup(); show('/billing/applications'); await waitFor(() => expect(text()).toContain('Audit Firm'))
      cleanup(); show('/billing/marketplace'); await waitFor(() => expect(text()).toContain('11 modules'))
    })
    it('a trial says when it stops, and does not promise that it can be added again', async () => {
      mine(row('bookingagency', 'ON_TRIAL', { trialEndsAt: '2027-02-20T08:00:00Z' })); show('/billing/marketplace/bookingagency')
      await waitFor(() => expect(text()).toContain('Free until 20 February 2027')); expect(text()).toContain('write to support@handyflow.co.za')
      cleanup(); show('/billing/applications'); await waitFor(() => expect(text()).toContain('Booking Agency')); expect(text()).toContain('Stops then')
    })
    it('once it has ended it is not in the marketplace and cannot be taken back', async () => {
      mine(row('bookingagency', 'CANCELLED', { open: false, endsAt: '2027-01-31T08:00:00Z' })); show('/billing/marketplace')
      await waitFor(() => expect(text()).toContain('10 modules')); expect(text()).not.toContain('Booking Agency')
      cleanup(); show('/billing/marketplace/bookingagency'); await waitFor(() => expect(text()).toContain('It cannot be added at the moment.')); expect(screen.queryByRole('link', { name: /^Add / })).toBeNull()
    })
    it('free on purpose is called Free', async () => {
      answers['/billing/catalogue'] = { ...sample.catalogue, modules: sample.catalogue.modules.map(m => m.key === 'accountant' ? { ...m, free: true } : m) }; show('/billing/marketplace?q=accountant')
      const card = (await screen.findByRole('heading', { name: 'Accountant', level: 2 })).closest('li')!
      expect(card.textContent).toContain('Free'); expect(card.textContent).not.toContain('not set')
    })
  })
  it('filters from the address, counts, and clears', async () => {
    show('/billing/marketplace?for=CLIENTS&q=book')
    await waitFor(() => expect(text()).toContain('1 module'))
    expect(screen.getByRole('heading', { name: 'Bookkeeping' })).toBeTruthy(); expect(screen.queryByRole('heading', { name: 'Fuel' })).toBeNull(); expect(screen.queryByText('Suggested')).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Clear all (2)' }))
    await waitFor(() => expect(text()).toContain('10 modules')); expect(screen.getByTestId('where').textContent).toBe('/billing/marketplace')
    fireEvent.change(screen.getByLabelText('Status'), { target: { value: 'SETUP' } })
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/billing/marketplace?state=SETUP'))
    fireEvent.change(screen.getByLabelText('Search'), { target: { value: 'zzz' } }); expect(await screen.findByText('Nothing matches')).toBeTruthy()
  })
  it('the detail page says what a trial means, who will see it, and what it works with', async () => {
    show('/billing/marketplace/fleet')
    await waitFor(() => expect(text()).toMatch(/Free until 12 March 2027\. One trial for each module\./))
    expect(text()).toMatch(/2 people have a role with rights in it, and will see it as soon as you add it/); expect(text()).toMatch(/Works withFuel, you have it/); expect(text()).toMatch(/NeedsCustomers, included/)
    expect(screen.getByRole('link', { name: 'Add Fleet' }).getAttribute('href')).toBe('/billing/change?kind=ADD_MODULE&module=fleet')
    cleanup(); answers['/activation-preview'] = { trialEndsAt: null }; show('/billing/marketplace/fleet')
    expect(await screen.findByText(/You have used the free trial, so it is charged from the day you add it/)).toBeTruthy()
  })
  it('what is held offers Remove where the others offer Add, and an unknown address says so', async () => {
    show('/billing/marketplace/fuel')
    expect((await screen.findByRole('link', { name: 'Remove Fuel' })).className).toBe('hf-btn primary')
    cleanup(); show('/billing/marketplace/nonsense'); expect(await screen.findByText('We do not have this module')).toBeTruthy()
  })
})

describe('changing', () => {
  it('previews with the server, and says it is done only with the server’s answer', async () => {
    let answer!: (v: unknown) => void
    answers['/activation-preview'] = { trialEndsAt: null }; show('/billing/change?kind=ADD_MODULE&module=fleet')
    await waitFor(() => expect(text()).toMatch(/Next month, with this changeR 2 071\.10R 310\.67R 2 381\.77Charged today, 19 of 28 daysR 202\.89/))
    expect(api.post).toHaveBeenCalledWith('/api/v1/billing/changes/preview', { changes: [{ kind: 'ADD_MODULE', moduleKey: 'fleet', tier: undefined, discountCode: undefined }] })
    api.post.mockReturnValue(new Promise(r => { answer = r }))
    fireEvent.click(screen.getByRole('button', { name: 'Add Fleet' }))
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith('/api/v1/billing/changes', { quoteId: 'q-add' }))
    expect(screen.queryByText('Done')).toBeNull(); expect((screen.getByRole('button', { name: 'Working' }) as HTMLButtonElement).disabled).toBe(true)
    answer({ data: { ...sample.adding, invoiceNumber: 'HF-INV-2027-0003' } })
    const done = await screen.findByRole('heading', { name: 'Done' })
    expect(document.activeElement).toBe(done); expect(text()).toMatch(/is on invoice HF-INV-2027-0003/)
  })
  it('an old or changed price is shown again instead of being charged', async () => {
    show('/billing/change?kind=ADD_MODULE&module=fleet'); const add = await screen.findByRole('button', { name: 'Add Fleet' })
    api.post.mockImplementationOnce(() => refuse(409, 'QUOTE_CHANGED', 'Something changed'))
    fireEvent.click(add); expect((await screen.findByRole('alert')).textContent).toMatch(/Nothing was changed/)
    const before = api.post.mock.calls.length; fireEvent.click(screen.getByRole('button', { name: 'Look again' }))
    await waitFor(() => expect(api.post.mock.calls.length).toBe(before + 1)); expect(api.post.mock.lastCall![0]).toBe('/api/v1/billing/changes/preview')
  })
  it('a lower plan says when it starts, that there is no refund, and who is above the limit', async () => {
    previews.CHANGE_PLAN = sample.planDown; show('/billing/change?kind=CHANGE_PLAN&plan=STARTER&period=MONTHLY')
    await waitFor(() => expect(text()).toMatch(/Starts on 1 March 2027.*There is no refund/)); expect(text()).toMatch(/You have 12 people and this plan includes 5\. The others are charged as extra people; nobody loses access\./)
    fireEvent.click(screen.getByRole('button', { name: 'Change to the Starter plan' })); expect(await screen.findByRole('heading', { name: 'Your change is booked' })).toBeTruthy()
  })
  it('a discount code is asked about with the price', async () => {
    show('/billing/change?kind=ADD_MODULE&module=fleet')
    fireEvent.change(await screen.findByLabelText(/Discount code/), { target: { value: ' WELCOME ' } }); fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    await waitFor(() => expect(api.post.mock.lastCall![1]).toEqual({ changes: [{ kind: 'ADD_MODULE', moduleKey: 'fleet', tier: undefined, discountCode: 'WELCOME' }] }))
  })
  it('a refusal is shown on the page', async () => {
    api.post.mockImplementation(() => refuse(409, 'CHANGE_ALREADY_SCHEDULED', 'A change to this is already waiting')); show('/billing/change?kind=CHANGE_PLAN&plan=BUSINESS')
    expect((await screen.findByRole('alert')).textContent).toMatch(/A change to this is already waiting/); cleanup()
    show('/billing/change?kind=NONSENSE'); expect(screen.getByRole('alert').textContent).toMatch(/does not say what to change/); cleanup()
    api.post.mockImplementation(() => refuse(403, 'TIER_REQUIRED', 'HR & Payroll needs a higher HandyFlow plan')); show('/billing/change?kind=ADD_MODULE&module=hr')
    expect((await screen.findByRole('alert')).textContent).toMatch(/needs a higher HandyFlow plan/)
  })
})

describe('removing', () => {
  it('three screens with the keyboard alone, then the reason, which may stay empty', async () => {
    show('/billing/applications/fuel/remove'); const u = looks()
    const first = await screen.findByRole('heading', { name: 'What stops' }); expect(document.activeElement).toBe(first)
    await waitFor(() => expect(text()).toContain('4 people will no longer be able to open it.'))
    expect(text()).toContain('Kept, but closed: 4 tanks, 160 deliveries.'); expect(text()).toContain('No longer gets anything from Fuel: Fleet.'); expect(text()).toContain('Nothing is deleted.'); expect(text()).not.toContain('reorder rules')
    expect(screen.queryByRole('textbox')).toBeNull()
    const press = async (name: string) => { while (document.activeElement?.textContent !== name) await u.tab(); await u.keyboard('{Enter}') }
    await press('Continue')
    expect(document.activeElement).toBe(await screen.findByRole('heading', { name: 'Take a copy, if you want one' })); expect(text()).toContain('step 2 of 3')
    await press('Continue')
    expect(document.activeElement).toBe(await screen.findByRole('heading', { name: 'Remove Fuel after 28 February 2027?' })); expect(screen.queryByRole('textbox')).toBeNull()
    expect(api.post).toHaveBeenCalledTimes(1)
    await press('Remove Fuel')
    expect(document.activeElement).toBe(await screen.findByRole('heading', { name: 'Fuel ends on 28 February 2027' })); expect(api.post).toHaveBeenLastCalledWith('/api/v1/billing/changes', { quoteId: 'q-remove' })
    await u.type(screen.getByLabelText(/You do not have to say/), 'Too dear'); await u.click(screen.getByRole('button', { name: 'Send' }))
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith('/api/v1/billing/changes/c-new/reason', { reason: 'Too dear' }))
    await u.click(screen.getByRole('button', { name: 'Undo' })); expect(await screen.findByRole('heading', { name: 'Fuel stays' })).toBeTruthy(); expect(api.delete).toHaveBeenCalledWith('/api/v1/billing/changes/c-new')
  })
  it('says that it does not know, never that nothing is affected', async () => {
    answers['/cancel-preview'] = { ...sample.impact, affectedRecords: null, counts: [] }; show('/billing/applications/fuel/remove')
    await waitFor(() => expect(text()).toContain('We could not count your records just now. Whatever is there is kept.')); expect(text()).not.toMatch(/no data|nothing has been entered/i)
  })
  it('stays on the last screen when the server refuses', async () => {
    show('/billing/applications/fuel/remove'); for (let i = 0; i < 2; i++) fireEvent.click(await screen.findByRole('button', { name: 'Continue' }))
    api.post.mockImplementation(() => refuse(409, 'QUOTE_EXPIRED', 'This price is more than 30 minutes old')); fireEvent.click(await screen.findByRole('button', { name: 'Remove Fuel' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/30 minutes old/); expect(screen.queryByText(/Fuel ends on/)).toBeNull()
  })
})
