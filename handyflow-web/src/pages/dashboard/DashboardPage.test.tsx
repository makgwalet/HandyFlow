import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const get = vi.hoisted(() => vi.fn())
vi.mock('../../api/client', () => ({ apiClient: { get } }))
vi.mock('../../components/layout/NotificationDrawer', () => ({ NotificationDrawer: () => null }))
import { menuRows } from '../billing/billing.fixtures'
import { figure, home } from '../measures/measures.fixtures'
import { useAuthStore } from '../../store/auth.store'
import { DashboardPage } from './DashboardPage'

afterEach(cleanup)

it('gives the day a trial ends, never a countdown, and names the modules as the catalogue does', async () => {
  get.mockImplementation((u: string) => Promise.resolve({ data:
    u.endsWith('/subscription') ? { status: 'PILOT', planDisplayName: 'Essential', pilotEndsAt: '2027-03-03T08:00:00Z', pilotDaysRemaining: 21 }
    : u.endsWith('/modules/mine') ? [{ moduleKey: 'fuel', accessible: true }] : u.endsWith('/billing/modules') ? menuRows : u.includes('size=') ? { content: [] } : null }))
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><DashboardPage /></MemoryRouter></QueryClientProvider>)
  expect(await screen.findByText(/Ends 0?3 March 2027/)).toBeTruthy()
  expect(await screen.findByText('Fuel in one line')).toBeTruthy(); expect(screen.getByText('Customers in one line')).toBeTruthy()
  expect(document.body.textContent).not.toMatch(/days? left|pilot days|\b21\b/i)
})

const show = (page: unknown, tasks: unknown = []) => {
  get.mockImplementation((u: string) => Promise.resolve({ data: u.includes('/api/v1/home') ? page : u.endsWith('/tasks/my') ? tasks : u.endsWith('/billing/modules') ? menuRows : u.endsWith('/modules/mine') ? [] : null }))
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><DashboardPage /></MemoryRouter></QueryClientProvider>)
}

it('shows the figures the server gives for this person, each with the records behind it', async () => {
  show(home({ from: 'ROLE', roles: ['Depot manager'], tiles: [figure(), figure({ key: 'fuel.loads-late', state: 'NO_DATA', value: null, note: 'No data yet. Plan a delivery first' })] }))
  expect((await screen.findByRole('link', { name: /Sales/ })).getAttribute('href')).toBe('/measures/invoicing.sales?period=THIS_MONTH')
  expect(screen.getByText('No data yet. Plan a delivery first')).toBeTruthy(); expect(screen.getByText('As set for Depot manager')).toBeTruthy()
  fireEvent.change(screen.getByLabelText('Branch'), { target: { value: 'u1' } })
  await waitFor(() => expect(get).toHaveBeenCalledWith('/api/v1/home?period=THIS_MONTH&unit=u1'))
  // The figures come from the server and are not added up from the newest hundred records any more.
  expect(get.mock.calls.some(c => /size=100/.test(c[0]))).toBe(false)
})

it('has no empty box for somebody without figures', async () => {
  show(home({ tiles: [], available: [], units: [] }))
  await screen.findByText('Your applications')
  await waitFor(() => expect(screen.queryByLabelText('Key figures')).toBeNull())
  expect(screen.queryByText('Key figures')).toBeNull()
})

it('lists my open tasks, the oldest due date first', async () => {
  useAuthStore.setState({ user: { userId: 'me', tenantId: 't', firstName: 'Sipho', permissions: ['TASKS_READ'] } as never })
  show(home(), [{ id: '1', boardId: 'b', title: 'Later', status: 'TODO', dueDate: '2027-01-05', overdue: false }, { id: '2', boardId: 'b', title: 'Sooner', status: 'TODO', dueDate: '2026-12-01', overdue: true }, { id: '3', boardId: 'b', title: 'Finished', status: 'DONE', dueDate: null, overdue: false }])
  const mine = await screen.findByRole('region', { name: 'My tasks' })
  expect([...mine.querySelectorAll('li a')].map(a => a.textContent)).toEqual(['Sooner', 'Later']); expect(mine.textContent).toContain('Late, was due')
})

it('has the workspace pages that the menu has on other pages, by right', async () => {
  useAuthStore.setState({ user: { userId: 'me', tenantId: 't', firstName: 'Sipho', permissions: ['BILLING_READ'] } as never })
  show(home())
  const links = (await screen.findByRole('navigation', { name: 'Workspace' })).querySelectorAll('a')
  expect([...links].map(a => a.getAttribute('href'))).toEqual(['/quotes', '/reports', '/billing', '/settings', '/control-exceptions'])
})
