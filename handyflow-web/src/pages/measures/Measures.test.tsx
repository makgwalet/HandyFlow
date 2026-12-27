import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactElement } from 'react'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { useAuthStore } from '../../store/auth.store'
import { ArrangeHome } from './ArrangeHome'
import { FigureTile } from './FigureTile'
import { MeasurePage } from './MeasurePage'
import { ReportsPage } from './ReportsPage'
import { definition, figure, home, late } from './measures.fixtures'
import type { Report, Schedule } from './measures.api'

const show = (at: string, path: string, page: ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}><Routes><Route path={path} element={page} /></Routes></MemoryRouter></QueryClientProvider>)
const as = (...permissions: string[]) => useAuthStore.setState({ user: { userId: 'me', tenantId: 't', firstName: 'Sipho', lastName: 'Dlamini', email: 's@example.com', permissions } as never })
const report = (over: Partial<Report> = {}): Report => ({ id: 'r1', measure: 'invoicing.sales', title: 'Sales', from: '2026-12-01', to: '2026-12-27', unit: null, part: null, state: 'READY', scheduled: false, askedAt: '2026-12-27T08:00:00Z', finishedAt: null, expiresAt: '2027-01-03T08:00:00Z', rows: 2, size: 900, problem: null, ...over })
const schedule = (over: Partial<Schedule> = {}): Schedule => ({ id: 's1', name: 'Sales on Monday', measure: 'invoicing.sales', period: 'LAST_WEEK', unitId: null, unit: null, frequency: 'WEEKLY', day: 1, active: true, nextRun: '2026-12-28', lastRun: null, madeBy: 'Lerato', mine: true, people: [{ id: 'me', name: 'Sipho', lastResult: 'SENT', lastAt: '2026-12-21T05:07:00Z' }, { id: 'p2', name: 'Thabo', lastResult: 'NO_RIGHT', lastAt: '2026-12-21T05:07:00Z' }], ...over })
let answers: Record<string, unknown>
beforeEach(() => {
  as('INVOICE_READ')
  answers = { '/measures/units': home().units, '/measures/reports': [], '/measures/schedules': [], '/api/v1/measures': [definition(), late], '/measures/schedules/people': [{ id: 'me', name: 'Sipho' }, { id: 'p2', name: 'Thabo' }] }
  api.get.mockImplementation((u: string) => {
    if (u.includes('/records')) return Promise.resolve({ data: u.includes('cursor=') ? { items: [{ id: '2', day: '2026-12-02', part: 'Pretoria', values: { number: 'INV-2', amount: '200.00' }, link: '/invoices/2' }], nextCursor: null, total: null } : { items: [{ id: '1', day: '2026-12-03', part: 'Durban', values: { number: 'INV-1', amount: '1000.50' }, link: '/invoices/1' }], nextCursor: 'c1', total: null } })
    if (u.includes('/measures/invoicing.sales')) return Promise.resolve({ data: { definition: definition(), figure: answers.figure ?? figure(), currency: 'ZAR' } })
    const key = Object.keys(answers).sort((a, b) => b.length - a.length).find(k => u.split('?')[0].endsWith(k))
    return key ? Promise.resolve({ data: answers[key] }) : Promise.reject(new Error(u))
  })
})
afterEach(() => { cleanup(); vi.clearAllMocks() })

it('shows zero as a number, and what is not known in words', () => {
  render(<MemoryRouter><FigureTile about={late} figure={figure({ key: late.key, value: '0', previous: null })} pick={{}} /><FigureTile about={definition()} figure={figure({ state: 'NO_DATA', value: null, note: 'No data yet. Send your first invoice' })} pick={{}} /><FigureTile about={definition({ name: 'Profit' })} figure={figure({ state: 'NOT_FOR_BRANCH', value: null, note: 'Only for people who cover the whole company' })} pick={{}} /></MemoryRouter>)
  const [zero, none, branch] = screen.getAllByRole('link')
  expect(within(zero).getByText('0')).toBeTruthy()
  expect(none.textContent).toContain('No data yet. Send your first invoice'); expect(none.textContent).not.toMatch(/\d/)
  expect(branch.textContent).toContain('Only for people who cover the whole company'); expect(branch.textContent).not.toMatch(/\d/)
})

it('opens a figure with its question, its groups and its records, a page at a time', async () => {
  show('/measures/invoicing.sales?period=THIS_MONTH&unit=u1', '/measures/:key', <MeasurePage />)
  expect(await screen.findByRole('heading', { name: 'How much did we sell?' })).toBeTruthy()
  expect((await screen.findByRole('link', { name: 'INV-1' })).getAttribute('href')).toBe('/invoices/1')
  expect(screen.getByText(/1 of 2, the newest first/)).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Show more' }))
  expect(await screen.findByRole('link', { name: 'INV-2' })).toBeTruthy()
  expect(api.get.mock.calls.filter(c => String(c[0]).includes('invoicing.sales')).every(c => String(c[0]).includes('unit=u1') && String(c[0]).includes('period=THIS_MONTH'))).toBe(true)
  expect(screen.getByText('Invoices sent, less credit notes')).toBeTruthy()
  fireEvent.change(screen.getByLabelText('Period'), { target: { value: 'CHOSEN' } })
  expect(await screen.findByText('Choose the first and the last day.')).toBeTruthy()
})

it('says that a long report is made in the background', async () => {
  api.post.mockResolvedValue({ data: report({ state: 'WAITING', rows: null, size: null }) })
  show('/measures/invoicing.sales', '/measures/:key', <MeasurePage />)
  fireEvent.click(await screen.findByRole('button', { name: 'Download as CSV' }))
  expect(await screen.findByText(/You get a notice when it is ready/)).toBeTruthy()
  expect(api.post).toHaveBeenCalledTimes(1); expect(api.post.mock.calls[0][0]).toBe('/api/v1/measures/invoicing.sales/reports')
})

it('offers no list when nothing was recorded', async () => {
  answers.figure = figure({ state: 'NO_DATA', value: null, records: 0, parts: [], note: 'No data yet. Send your first invoice' })
  show('/measures/invoicing.sales', '/measures/:key', <MeasurePage />)
  expect(await screen.findByText('No data yet. Send your first invoice')).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Download as CSV' })).toBeNull(); expect(api.get.mock.calls.some(c => String(c[0]).includes('/records'))).toBe(false)
})

it('arranges a home page with buttons, and says what changed', async () => {
  api.put.mockResolvedValue({ data: null })
  const close = vi.fn()
  show('/', '/', <ArrangeHome home={home()} onClose={close} />)
  expect(screen.queryByLabelText('Whose page')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Move Loads late up' }))
  expect(screen.getByRole('status').textContent).toBe('Loads late is now number 1')
  fireEvent.change(screen.getByLabelText('Add a figure'), { target: { value: 'invoicing.overdue' } })
  fireEvent.click(screen.getByRole('button', { name: 'Remove Sales' }))
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(close).toHaveBeenCalled())
  expect(api.put).toHaveBeenCalledWith('/api/v1/home/layout', { tiles: ['fuel.loads-late', 'invoicing.overdue'] })
})

it('lets an administrator set the page of a role, with figures of that role only', async () => {
  as('SETTINGS_MANAGE'); api.put.mockResolvedValue({ data: null })
  answers['/home/roles'] = [{ roleId: 'r1', role: 'Depot manager', tiles: null, mayShow: [{ key: 'fuel.loads-late', module: 'fuel', name: 'Loads late' }] }]
  show('/', '/', <ArrangeHome home={home()} onClose={() => {}} />)
  await screen.findByRole('option', { name: 'Everybody with the role Depot manager' })
  fireEvent.change(screen.getByLabelText('Whose page'), { target: { value: 'r1' } })
  expect(within(await screen.findByLabelText('Add a figure')).getAllByRole('option').map(o => o.textContent)).toEqual(['Choose one', 'Fuel: Loads late'])
  fireEvent.change(screen.getByLabelText('Add a figure'), { target: { value: 'fuel.loads-late' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/home/roles/r1', { tiles: ['fuel.loads-late'] }))
})

it('lists reports with why one was not made, and schedules with who did not get it', async () => {
  answers['/measures/reports'] = [report(), report({ id: 'r2', title: 'Margin a litre', state: 'REFUSED', rows: null, size: null, problem: 'You may not see this any more' })]
  answers['/measures/schedules'] = [schedule(), schedule({ id: 's2', name: 'From the office', mine: false })]
  show('/reports', '/reports', <ReportsPage />)
  expect(await screen.findByRole('button', { name: 'Download Sales' })).toBeTruthy()
  expect(screen.getByText(/You may not see this any more/)).toBeTruthy(); expect(screen.queryByRole('button', { name: 'Download Margin a litre' })).toBeNull()
  expect(await screen.findByText(/Not sent: may not see this now/)).toBeTruthy()
  expect(screen.getAllByText(/Every Monday/).length).toBe(2)
  expect(screen.queryByRole('button', { name: 'Change From the office' })).toBeNull()
  api.post.mockResolvedValue({ data: null })
  fireEvent.click(screen.getByRole('button', { name: 'Stop getting From the office' }))
  fireEvent.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Stop getting it' }))
  await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/measures/schedules/s2/leave'))
})

it('makes a schedule for myself, and for others only with the right', async () => {
  api.post.mockResolvedValue({ data: null })
  show('/reports', '/reports', <ReportsPage />)
  fireEvent.click(await screen.findByRole('button', { name: 'Add one' }))
  const box = await screen.findByRole('dialog')
  fireEvent.change(await within(box).findByLabelText(/^Name/), { target: { value: 'Late loads' } })
  fireEvent.change(within(box).getByLabelText(/^Figure/), { target: { value: 'fuel.loads-late' } })
  fireEvent.change(within(box).getByLabelText('How often'), { target: { value: 'WEEKLY' } })
  expect(within(box).queryByText('Who gets it')).toBeNull()
  fireEvent.click(within(box).getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/measures/schedules', { name: 'Late loads', measure: 'fuel.loads-late', period: 'LAST_MONTH', unit: null, frequency: 'WEEKLY', day: 1, active: true, people: ['me'] }))
})
