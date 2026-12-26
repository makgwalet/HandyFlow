import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { useAuthStore } from '../../store/auth.store'
import { asLines, withBelow, type OrgUnit } from './orgUnits.api'
import { TeamPlaces } from './TeamPlaces'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

const unit = (id: string, name: string, parentId: string | null = null, over: Partial<OrgUnit> = {}): OrgUnit => ({ id, name, parentId, entityId: null, type: 'BRANCH', code: null, active: true, sources: [], people: 0, ...over })
const units = [unit('c', 'Coast'), unit('d', 'Durban', 'c', { sources: ['INVOICE_BRANCH', 'SECURITY_BRANCH'] }), unit('h', 'Harbour depot', 'd', { type: 'SITE', sources: ['FUEL_DEPOT'], people: 2 }), unit('p', 'Pretoria', null, { active: false })]
const signedIn = (permissions: string[]) => useAuthStore.setState({ token: 'x', isAuthenticated: true, user: { userId: 'u', tenantId: 't', email: 'a', firstName: 'T', lastName: 'M', permissions } })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><TeamPlaces /></MemoryRouter></QueryClientProvider>)

beforeEach(() => { api.get.mockReset().mockResolvedValue({ data: units }); api.post.mockReset().mockResolvedValue({}); api.put.mockReset().mockResolvedValue({}); signedIn(['SETTINGS_MANAGE']) })
afterEach(cleanup)

describe('branches and sites', () => {
  it('puts each under what it belongs to, and loses none', () => {
    expect(asLines(units).map(l => [l.unit.id, l.depth])).toEqual([['c', 0], ['d', 1], ['h', 2], ['p', 0]])
    expect(asLines([unit('x', 'X', 'gone')]).length).toBe(1)
    expect([...withBelow(units, 'c')].sort()).toEqual(['c', 'd', 'h'])
  })

  it('says what each stands for and how many roles are limited to it', async () => {
    show()
    expect((await screen.findByText('Harbour depot')).closest('li')!.textContent).toMatch(/Site.*Under Durban · Fuel depot · 2 roles are limited to it/)
    expect(screen.getByText('Pretoria').closest('li')!.textContent).toContain('Closed')
  })

  it('adds one, and moves one but never under itself', async () => {
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'Add a branch or site' }))
    let d = within(screen.getByRole('dialog'))
    await u.click(d.getByRole('button', { name: 'Save' })); expect(api.post).not.toHaveBeenCalled()
    await u.type(d.getByLabelText('Name'), 'Night team'); await u.selectOptions(d.getByLabelText('What is it?'), 'TEAM'); await u.selectOptions(d.getByLabelText('Belongs to'), 'd')
    await u.click(d.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/org-units', { name: 'Night team', type: 'TEAM', code: null, parentId: 'd', entityId: null, active: true }))
    await u.click(await screen.findByRole('button', { name: 'Change Durban' })); d = within(screen.getByRole('dialog'))
    expect([...(d.getByLabelText('Belongs to') as HTMLSelectElement).options].map(o => o.value)).toEqual(['', 'c', 'p'])
    await u.selectOptions(d.getByLabelText('Belongs to'), 'p'); await u.click(d.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/org-units/d', expect.objectContaining({ name: 'Durban', parentId: 'p' })))
  })

  it('is only for looking without the right to change settings', async () => {
    signedIn([]); show(); await screen.findByText('Durban')
    expect(screen.queryByRole('button')).toBeNull()
  })
})
