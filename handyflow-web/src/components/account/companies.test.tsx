import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { ProfileMenu } from '../shell/ProfileMenu'
import { CompaniesCard } from './CompaniesCard'
import { useAuthStore } from '../../store/auth.store'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
vi.mock('../../api/session', () => ({ renewSession: () => Promise.resolve('t') }))

const company = (name: string, over = {}) => ({ membershipId: `m-${name}`, tenantId: `t-${name}`, name, slug: name, link: 'LINKED', current: false, open: true, ...over })
const mine = [company('Zeta', { current: true }), company('Omega'), company('Delta', { link: 'OFFERED' }), company('Gone', { open: false })]
const session = { accessToken: 'new', userId: 'm-Omega', tenantId: 't-Omega', email: 'a@b.c', firstName: 'T', lastName: 'M', permissions: [] }
const show = (ui: React.ReactNode) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>)

beforeEach(() => { api.get.mockReset().mockResolvedValue({ data: mine }); api.post.mockReset(); useAuthStore.setState({ token: 'x', user: { ...session, userId: 'm-Zeta', tenantId: 't-Zeta' }, isAuthenticated: true }) })
afterEach(cleanup)

describe('more than one company', () => {
  it('the menu offers only linked companies that are open, and switching asks for no password', async () => {
    api.post.mockResolvedValue({ data: { next: 'SIGNED_IN', session, challengeId: null, companies: [] } })
    const u = userEvent.setup(); show(<ProfileMenu />)
    await u.click(screen.getByRole('button', { name: /Account menu/ }))
    await screen.findByRole('menuitem', { name: 'Switch to Omega' })
    expect(screen.queryByRole('menuitem', { name: /Delta|Gone/ })).toBeNull()
    await u.click(screen.getByRole('menuitem', { name: 'Switch to Omega' }))
    await waitFor(() => expect(useAuthStore.getState().user?.tenantId).toBe('t-Omega'))
    expect(api.post.mock.calls).toEqual([['/api/v1/auth/sessions/switch', { membershipId: 'm-Omega' }]])
    expect(useAuthStore.getState().token).toBe('new')
  })

  it('asks for the code when the other company needs one, and stays here until it is right', async () => {
    api.post.mockResolvedValueOnce({ data: { next: 'MFA_REQUIRED', session: null, challengeId: 'c', companies: [] } })
      .mockRejectedValueOnce({ response: { status: 422, data: { message: 'That code is not right.' } } }).mockResolvedValueOnce({ data: session })
    const u = userEvent.setup(); show(<CompaniesCard />)
    await u.click(await screen.findByRole('button', { name: 'Switch to Omega' }))
    await u.type(await screen.findByLabelText(/Six-digit code/), '111111'); await u.click(screen.getByRole('button', { name: 'Continue' }))
    expect(await screen.findByText('That code is not right.')).toBeTruthy()
    expect(useAuthStore.getState().user?.tenantId).toBe('t-Zeta')
    await u.click(screen.getByRole('button', { name: 'Continue' }))
    await waitFor(() => expect(useAuthStore.getState().user?.tenantId).toBe('t-Omega'))
  })

  it('links a company only when asked, with its own password', async () => {
    api.post.mockResolvedValue({ data: mine.map(c => ({ ...c, link: 'LINKED' })) })
    const u = userEvent.setup(); show(<CompaniesCard />)
    expect(await screen.findByText(/You also use this address at another company/)).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    await u.click(screen.getByRole('button', { name: 'Link Delta' }))
    await u.type(screen.getByLabelText('Your password at Delta'), 'secret'); await u.click(screen.getByRole('button', { name: 'Link' }))
    await screen.findByRole('button', { name: 'Switch to Delta' })
    expect(api.post).toHaveBeenCalledWith('/api/v1/identity/me/companies/m-Delta/link', { password: 'secret' })
  })
})
