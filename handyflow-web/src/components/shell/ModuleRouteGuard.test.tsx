import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, cleanup, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useAuthStore } from '../../store/auth.store'
import { ModuleRouteGuard, ReadOnlyBanner } from './ModuleRouteGuard'
import { catalogue, menuRows } from '../../pages/billing/billing.fixtures'

const get = vi.hoisted(() => vi.fn())
vi.mock('../../api/client', () => ({ apiClient: { get } }))

const answerIn = (state: string, accountAccess: string, stagesOn: boolean, modules: [string, boolean][]) => get.mockImplementation((url: string) => Promise.resolve({
  data: url.endsWith('/catalogue') ? catalogue : url.endsWith('/billing/modules') ? menuRows : { state, stateUntil: '2027-01-14T08:00:00Z', accountAccess, stagesOn, modules: modules.map(([key, open]) => ({ key, open, readOnly: false })) } }))
const answer = (accountAccess: string, ...modules: [string, boolean][]) => answerIn('READ_ONLY', accountAccess, true, modules)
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
    expect(screen.queryByRole('link', { name: 'Look at Fuel' })).toBeNull()
    expect(screen.getByText(/Ask the person who manages billing/)).toBeTruthy()
  })
  it('the upgrade page says what the module does and costs, and leads to it', async () => {
    signedInWith('BILLING_READ', 'BILLING_MANAGE'); answer('FULL', ['fuel', false]); show('/fuel')
    expect((await screen.findByRole('link', { name: 'Look at Fuel' })).getAttribute('href')).toBe('/billing/marketplace/fuel')
    expect(await screen.findByText('What Fuel does for a business.')).toBeTruthy()
    expect(document.body.textContent!.replace(/[\u00a0\u202f]/g, ' ')).toMatch(/R 401.35 a month incl\. VATR 349.00 excl\. VAT/)
  })
  it('still names a module when the names cannot be loaded', async () => {
    get.mockImplementation((url: string) => url.endsWith('/me/access') ? Promise.resolve({ data: { state: 'ACTIVE', accountAccess: 'FULL', stagesOn: false, modules: [{ key: 'supply_chain', open: false, readOnly: false }] } }) : Promise.reject(new Error('down')))
    show('/supply-chain'); expect(await screen.findByRole('heading', { name: 'Supply chain' })).toBeTruthy()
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
    expect(screen.getByRole('status').textContent).toContain('Ask the person who manages billing')
    cleanup(); get.mockClear(); answer('FULL'); show('/billing')
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(screen.queryByRole('status')).toBeNull()
  })
  it('warns the people who run billing while an invoice is overdue, but only when something will really close', async () => {
    signedInWith('BILLING_READ'); answerIn('PAST_DUE', 'FULL', true, []); show('/billing')
    expect((await screen.findByRole('status')).textContent).toMatch(/An invoice is overdue\. Everything works until 14 January 2027/)
    expect(screen.getByRole('link', { name: 'Go to Billing' }).getAttribute('href')).toBe('/billing')
    for (const [stagesOn, right] of [[false, 'BILLING_READ'], [true, 'HR_READ']] as const) {
      cleanup(); get.mockClear(); signedInWith(right); answerIn('PAST_DUE', 'FULL', stagesOn, []); show('/billing')
      await waitFor(() => expect(get).toHaveBeenCalled()); expect(screen.queryByRole('status')).toBeNull()
    }
  })
  it('says that only exports are left', async () => {
    answer('EXPORT_ONLY'); show('/billing'); expect((await screen.findByRole('status')).textContent).toMatch(/closed except for exports/)
  })
})
