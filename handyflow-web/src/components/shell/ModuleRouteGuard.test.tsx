import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, cleanup, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useAuthStore } from '../../store/auth.store'
import { ModuleRouteGuard, ReadOnlyBanner } from './ModuleRouteGuard'

const get = vi.hoisted(() => vi.fn())
vi.mock('../../api/client', () => ({ apiClient: { get } }))

const answer = (accountAccess: string, ...modules: [string, boolean][]) => get.mockResolvedValue({
  data: { state: 'READ_ONLY', stateUntil: '2027-01-14T08:00:00Z', accountAccess, stagesOn: true, modules: modules.map(([key, open]) => ({ key, open, readOnly: false })) } })
const signedInWith = (...permissions: string[]) =>
  useAuthStore.setState({ user: { userId: 'u', tenantId: 't', email: 'e', firstName: 'A', lastName: 'B', permissions } as never })

const show = (path: string) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <MemoryRouter initialEntries={[path]}><ReadOnlyBanner /><ModuleRouteGuard><p>the page</p></ModuleRouteGuard></MemoryRouter>
  </QueryClientProvider>)

beforeEach(() => signedInWith())
afterEach(() => { cleanup(); get.mockReset() })

describe('module route guard', () => {
  it('asks GET /me/access and never shows a closed page, not even for a moment', async () => {
    answer('FULL', ['fuel', false])
    show('/fuel/tanks')
    expect(screen.queryByText('the page')).toBeNull()
    expect(await screen.findByText('Not on your plan')).toBeTruthy()
    expect(get).toHaveBeenCalledWith('/api/v1/me/access')
    expect(screen.queryByText('the page')).toBeNull()
    expect(screen.queryByRole('button', { name: 'Go to Billing' })).toBeNull()
    expect(screen.getByText(/Ask the person who manages billing/)).toBeTruthy()
  })
  it('offers Billing to someone who can change it', async () => {
    signedInWith('BILLING_MANAGE'); answer('FULL', ['fuel', false]); show('/fuel')
    expect(await screen.findByRole('button', { name: 'Go to Billing' })).toBeTruthy()
  })
  it('says the subscription has ended when that is the reason', async () => {
    answer('EXPORT_ONLY', ['fuel', false]); show('/fuel')
    expect(await screen.findByText('Your subscription has ended')).toBeTruthy()
  })
  it('shows an open module, and any page when the answer fails', async () => {
    answer('FULL', ['fuel', true]); show('/fuel')
    expect(await screen.findByText('the page')).toBeTruthy()
    cleanup(); get.mockRejectedValue(new Error('down')); show('/fuel')
    expect(await screen.findByText('the page')).toBeTruthy()
  })
  it('tells a read-only company until when, and nobody else', async () => {
    answer('READ_ONLY', ['fuel', true]); show('/fuel')
    expect((await screen.findByRole('status')).textContent).toContain('read-only until 14 January 2027')
    cleanup(); answer('FULL'); show('/billing')
    await waitFor(() => expect(get).toHaveBeenCalledTimes(2))
    expect(screen.queryByRole('status')).toBeNull()
  })
})
