import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const get = vi.hoisted(() => vi.fn())
vi.mock('../../api/client', () => ({ apiClient: { get } }))
vi.mock('../../components/layout/NotificationDrawer', () => ({ NotificationDrawer: () => null }))
import { menuRows } from '../billing/billing.fixtures'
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
