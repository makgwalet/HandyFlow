import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { BillingPage } from './BillingPage'

let trialEndsAt: string | null
beforeEach(() => {
  api.get.mockImplementation((u: string) => Promise.resolve({ data:
    u.endsWith('/activation-preview') ? { moduleKey: 'fleet', trialEndsAt }
    : u.endsWith('/modules') ? [{ id: '1', key: 'fleet', name: 'Fleet', description: 'Vehicles', monthlyPrice: 299, currency: 'ZAR', category: 'Industry', sortOrder: 1, trialDays: 30 }]
    : u.endsWith('/mine') ? [] : { status: 'ACTIVE', planDisplayName: 'Essential', currentPeriodEnd: '2027-01-01T00:00:00Z', priceInRands: 599 } }))
})
afterEach(cleanup)

async function add() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><BillingPage /></MemoryRouter></QueryClientProvider>)
  fireEvent.click(screen.getByRole('button', { name: /Add Apps/ }))
  fireEvent.click(await screen.findByRole('button', { name: /^Add$/ }))
}

describe('adding an app', () => {
  it('says when the trial ends', async () => {
    trialEndsAt = '2027-01-25T10:00:00Z'; await add()
    expect(await screen.findByText(/Free until 25 Jan 2027, then R 299\/mo if you subscribe/)).toBeTruthy()
  })
  it('does not promise a free trial that has been used: billing starts now', async () => {
    trialEndsAt = null; await add()
    expect(await screen.findByText('R 299/mo, starting now')).toBeTruthy()
    expect(screen.getByText(/free trial of this app has been used/)).toBeTruthy()
  })
})
