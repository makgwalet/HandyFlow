import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { useAuthStore } from '../../store/auth.store'
import { amountOf, endOf, lastDay, startOf } from './access.api'
import { PersonAccess } from './PersonAccess'
import type { TeamUser } from './team.shared'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

const sipho = { id: 'u2', email: 's@x.co', firstName: 'Sipho', lastName: 'Dlamini', phone: null, jobTitle: null, department: null, status: 'ACTIVE', roles: [], permissions: [], createdAt: '2026-01-01T00:00:00Z' } as TeamUser
const line = (over = {}) => ({ id: 'a1', roleId: 'r1', role: 'DISPATCHER', systemKey: null, moduleKey: 'fuel', state: 'LIVE', givenByName: 'Thandi M', givenAt: '2026-12-01T00:00:00Z', reason: 'covers for Anele', from: '2026-12-01T00:00:00Z', until: endOf('2027-01-31'), approvalLimit: 5000, takenAt: null, takenByName: null, takenReason: null, ...over })
const old = line({ id: 'a0', role: 'CASHIER', state: 'TAKEN', reason: 'first job', until: null, approvalLimit: null, takenAt: '2026-11-30T10:00:00Z', takenByName: 'Thandi M', takenReason: 'moved to fuel' })
const roles = [{ id: 'r1', name: 'DISPATCHER', description: null, permissions: [], userCount: 1 }, { id: 'r2', name: 'CASHIER', description: 'Till', permissions: [], userCount: 0 }]
const units = [{ id: 'd', parentId: null, entityId: null, type: 'BRANCH', name: 'Durban', code: null, active: true, sources: ['INVOICE_BRANCH'], people: 0 }, { id: 'h', parentId: 'd', entityId: null, type: 'SITE', name: 'Harbour depot', code: null, active: true, sources: ['FUEL_DEPOT'], people: 1 }]
const answer = { person: 'Sipho Dlamini', permission: 'AP_PAY', allowed: false, applications: [], checks: [{ question: 'MEMBERSHIP', ok: true, detail: 'Active' }, { question: 'ASSIGNMENT', ok: false, detail: 'None of their roles gives it. These do: OWNER' }, { question: 'SCOPE', ok: null, detail: 'Depends on the role' }] }
const all = { person: 'Sipho Dlamini', permission: null, allowed: null, checks: [], applications: [{ key: 'fuel', name: 'Fuel', onPlan: true, rights: [{ permission: 'FUEL_READ', description: 'See fuel', sensitive: false, because: [{ role: 'DISPATCHER' }] }] }] }

const signedIn = (userId: string, permissions: string[]) => useAuthStore.setState({ token: 'x', isAuthenticated: true, user: { userId, tenantId: 't', email: 'a', firstName: 'T', lastName: 'M', permissions } })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><PersonAccess user={sipho} onClose={() => {}} /></MemoryRouter></QueryClientProvider>)

beforeEach(() => {
  api.get.mockReset().mockImplementation((u: string, c?: { params?: { permission?: string } }) => Promise.resolve({ data: u.endsWith('/access') ? [line(), old] : u.endsWith('/roles') ? roles : u.endsWith('/org-units') ? units : c?.params?.permission ? answer : all }))
  api.post.mockReset().mockResolvedValue({ data: null }); api.put.mockReset().mockResolvedValue({ data: null })
  signedIn('u1', ['ROLE_READ', 'USER_UPDATE'])
})
afterEach(cleanup)

describe('access of a person', () => {
  it('shows each role with who gave it, why, until when and up to how much; what was before is a click away', async () => {
    const u = userEvent.setup(); show()
    const item = (await screen.findByText('DISPATCHER')).closest('li')!
    expect(item.textContent).toMatch(/Now.*Given by Thandi M · covers for Anele · until 31 Jan 2027 · approves up to R\s?5\s?000/)
    expect(screen.queryByText('CASHIER')).toBeNull()
    await u.click(screen.getByRole('button', { name: 'Show what was before (1)' }))
    expect(screen.getByText('CASHIER').closest('li')!.textContent).toMatch(/Taken away.*by Thandi M: moved to fuel/)
  })

  it('gives a role only with a reason, offers none that they hold, and sends days as moments', async () => {
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'Give a role' }))
    const d = within(screen.getByRole('dialog', { name: 'Give Sipho a role' }))
    await d.findByRole('option', { name: 'CASHIER: Till' })
    expect(d.queryByRole('option', { name: 'DISPATCHER' })).toBeNull()
    await u.selectOptions(d.getByLabelText(/^Role/), 'r2'); await u.click(d.getByRole('button', { name: 'Give the role' }))
    expect(d.getAllByText('Say why, in a few words.').length).toBeGreaterThan(0); expect(api.post).not.toHaveBeenCalled()
    await u.type(d.getByLabelText(/^Why/), 'December rush'); await u.type(d.getByLabelText(/^Last day/), '2099-01-31'); await u.type(d.getByLabelText(/May approve/), '5 000')
    await u.click(d.getByRole('button', { name: 'Give the role' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/people/u2/assignments', { roleId: 'r2', reason: 'December rush', from: null, until: endOf('2099-01-31'), approvalLimit: 5000, unitIds: [] }))
  })

  it('takes a role away with a reason, and shows why the server refused', async () => {
    api.post.mockRejectedValueOnce({ response: { status: 409, data: { message: 'They are the only Owner.' } } })
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'Take away DISPATCHER' }))
    await u.type(screen.getByLabelText(/^Why/), 'left'); await u.click(screen.getByRole('button', { name: 'Take it away' }))
    expect(await screen.findByText('They are the only Owner.')).toBeTruthy()
    await u.click(screen.getByRole('button', { name: 'Take it away' }))
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith('/api/v1/people/u2/assignments/a1/take-away', { reason: 'left' }))
  })

  it('limits a role to places, and says where it counts', async () => {
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'Change the end date, limit or places of DISPATCHER' }))
    const d = within(screen.getByRole('dialog', { name: 'DISPATCHER of Sipho Dlamini' }))
    await u.type(d.getByLabelText(/^Why/), 'moved'); await u.click(await d.findByLabelText('Only in some branches or sites')); await u.click(d.getByRole('button', { name: 'Save changes' }))
    expect(d.getAllByText('Choose at least one branch or site, or the whole company.').length).toBeGreaterThan(0); expect(api.put).not.toHaveBeenCalled()
    await u.click(d.getByLabelText('Harbour depot')); await u.click(d.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/people/u2/assignments/a1', { reason: 'moved', until: endOf('2027-01-31'), approvalLimit: 5000, unitIds: ['h'] }))
    cleanup(); api.get.mockImplementation(() => Promise.resolve({ data: [line({ units: [{ id: 'h', name: 'Harbour depot' }] })] })); show()
    expect((await screen.findByText('DISPATCHER')).closest('li')!.textContent).toContain('only in Harbour depot · Given by')
  })

  it('explains a no, question by question', async () => {
    const u = userEvent.setup(); show()
    await u.click(screen.getByRole('button', { name: 'What can they do?' }))
    expect(await screen.findByText('Fuel (1)')).toBeTruthy()
    await u.type(screen.getByLabelText('Permission'), 'ap_pay'); await u.click(screen.getByRole('button', { name: 'Explain' }))
    expect(await screen.findByText('No, Sipho cannot.')).toBeTruthy()
    expect(api.get).toHaveBeenLastCalledWith('/api/v1/people/u2/access/explain', { params: { permission: 'AP_PAY' } })
    expect(screen.getByText(/These do: OWNER/).closest('li')!.querySelector('[aria-label="No"]')).toBeTruthy()
  })

  it('offers no change to oneself or without the right', async () => {
    signedIn('u2', ['USER_UPDATE']); show(); await screen.findByText('DISPATCHER')
    expect(screen.queryByRole('button', { name: /Give a role|Take away/ })).toBeNull(); cleanup()
    signedIn('u1', ['ROLE_READ']); show(); await screen.findByText('DISPATCHER')
    expect(screen.queryByRole('button', { name: /Give a role|Take away/ })).toBeNull()
  })

  it('counts the last day in full', () => {
    expect(lastDay(endOf('2027-01-31'))).toBe('2027-01-31'); expect(new Date(endOf('2027-01-31')!).getTime() - new Date(startOf('2027-01-31')!).getTime()).toBe(86_400_000)
    expect([endOf(''), startOf(''), lastDay(null), amountOf(' '), amountOf('5 000,50'.replace(',', '.'))]).toEqual([null, null, '', null, 5000.5])
  })
})
