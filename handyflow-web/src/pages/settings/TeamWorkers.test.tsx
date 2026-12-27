import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { useAuthStore } from '../../store/auth.store'
import { endOf } from './access.api'
import { TeamWorkers } from './TeamWorkers'
import { factsOf, workName } from './workers.api'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

const worker = (over = {}) => ({ id: 'w1', employeeId: 'e1', name: 'Sipho Dlamini', staffNo: 'D-1', phone: null, status: 'ACTIVE', endsAt: null, webToo: false, apps: ['fuel-driver'], pinToChoose: false, pinLockedUntil: null, phones: 1, lastDay: '2026-12-24', ...over })
const phone = { id: 'p1', app: 'fuel-driver', name: 'Durban depot 1', model: 'Samsung', shared: true, person: null, activatedAt: '2026-12-01T00:00:00Z', lastSeenAt: '2026-12-24T06:00:00Z', revokedAt: null, revokeReason: null }
const item = { id: 'x1', app: 'fuel-driver', type: 'LOAD_COMPLETE', person: 'Sipho Dlamini', phone: 'P', capturedAt: '2026-12-20T08:00:00Z', receivedAt: '2026-12-24T06:00:00Z', state: 'CONFLICT', code: 'OFFLINE_TOO_LONG', message: 'It was done more than 72 hours ago.', review: null, payload: { loadId: 'l1', body: { litresDelivered: 1000, signedOnBehalf: false, onBehalfOf: null } } }
const code = { code: 'ABCD-2345', expiresAt: '2026-12-27T08:15:00Z', app: 'fuel-driver' }
let data: Record<string, unknown>

const signedIn = (...permissions: string[]) => useAuthStore.setState({ token: 'x', isAuthenticated: true, user: { userId: 'u', tenantId: 't', email: 'a', firstName: 'T', lastName: 'M', permissions } })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><TeamWorkers /></MemoryRouter></QueryClientProvider>)

beforeEach(() => {
  data = { '/api/v1/workers': [worker()], '/api/v1/devices': [phone], '/api/v1/workers/reviews': [item], '/api/v1/workers/settings': { offlineHours: 72, most: 72 }, '/api/v1/org-units': [],
    '/api/v1/workers/options': { apps: [{ key: 'fuel-driver', name: 'Fuel driver', moduleKey: 'fuel' }], employees: [{ employeeId: 'e3', name: 'Pieter Botha', employeeNumber: 'EMP-3', jobTitle: 'Driver', phone: null }] } }
  for (const f of Object.values(api)) f.mockReset().mockResolvedValue({ data: null })
  api.get.mockImplementation((u: string) => Promise.resolve({ data: data[u] }))
  signedIn('WORKER_MANAGE', 'DEVICE_MANAGE', 'USER_DEACTIVATE')
})
afterEach(cleanup)

describe('field workers', () => {
  it('adds an employee and shows the PIN and the code once', async () => {
    api.post.mockResolvedValue({ data: { workerId: 'w3', staffNo: 'EMP-3', pin: '804716', code } })
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'Add a field worker' }))
    const d = within(await screen.findByRole('dialog', { name: 'Add a field worker' }))
    await u.click(await d.findByRole('button', { name: 'Add' })); expect(api.post).not.toHaveBeenCalled()
    await u.type(d.getByLabelText('Employee'), 'piet'); await u.click(await screen.findByRole('option', { name: /Pieter Botha/ }))
    await u.type(d.getByLabelText(/^Last day/), '2099-01-31'); await u.click(d.getByRole('button', { name: 'Add' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/workers', { employeeId: 'e3', app: 'fuel-driver', staffNo: null, phone: null, unitIds: [], endsAt: endOf('2099-01-31') }))
    const s = within(await screen.findByRole('dialog', { name: 'Pieter Botha is ready' }))
    expect(s.getByText('ABCD-2345')).toBeTruthy(); expect(s.getByText('804716')).toBeTruthy()
    await u.click(s.getByRole('button', { name: 'Done' })); expect(screen.queryByText('804716')).toBeNull()
  })

  it('blocks a lost phone only with a reason, and says what happens to work on it', async () => {
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'Lost or stolen: Durban depot 1' }))
    const d = within(screen.getByRole('dialog', { name: 'Block Durban depot 1?' }))
    expect(d.getByText(/also work that was not sent yet/)).toBeTruthy()
    await u.click(d.getByRole('button', { name: 'Block the phone' })); expect(api.delete).not.toHaveBeenCalled()
    await u.type(d.getByLabelText('Why'), 'Left in a taxi'); await u.click(d.getByRole('button', { name: 'Block the phone' }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/devices/p1', { data: { reason: 'Left in a taxi' } }))
  })

  it('decides about work that did not fit, and stays open when it is refused again', async () => {
    api.post.mockResolvedValueOnce({ data: { state: 'CONFLICT', message: 'The load was given to somebody else.' } }).mockResolvedValue({ data: { state: 'SYNCED' } })
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'Decide about Load complete by Sipho Dlamini' }))
    const d = within(screen.getByRole('dialog', { name: 'Load complete by Sipho Dlamini' }))
    expect(d.getByText('Litres delivered').nextSibling!.textContent).toBe('1000'); expect(d.queryByText(/l1/)).toBeNull()
    await u.selectOptions(d.getByLabelText('What to do'), 'again'); await u.type(d.getByLabelText('Why'), 'Checked'); await u.click(d.getByRole('button', { name: 'Confirm' }))
    expect(await d.findByText('Not saved: The load was given to somebody else.')).toBeTruthy()
    await u.click(d.getByRole('button', { name: 'Confirm' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(api.post).toHaveBeenLastCalledWith('/api/v1/workers/reviews/fuel-driver/x1', { again: true, note: 'Checked' })
  })

  it('ends the access of a worker, but only takes the app from somebody who also works on the web', async () => {
    data['/api/v1/workers'] = [worker(), worker({ id: 'w2', name: 'Anele M', webToo: true })]
    const u = userEvent.setup(); show()
    await u.click(await screen.findByRole('button', { name: 'End access of Sipho Dlamini' })); await u.type(screen.getByLabelText('Why'), 'Left'); await u.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'End access' }))
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith('/api/v1/people/w1/end', { reason: 'Left', at: null }))
    await u.click(await screen.findByRole('button', { name: 'Take the app away from Anele M' })); await u.type(screen.getByLabelText('Why'), 'Office'); await u.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Take it away' }))
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith('/api/v1/workers/w2/apps/fuel-driver/take-away', { reason: 'Office' }))
  })

  it('keeps the time without signal between 1 and 72 hours', async () => {
    const u = userEvent.setup(); show(); await screen.findByLabelText('Hours without contact')
    const box = screen.getByLabelText('Hours without contact')
    await u.clear(box); await u.type(box, '73'); await u.click(screen.getByRole('button', { name: 'Save' })); expect(api.put).not.toHaveBeenCalled()
    await u.clear(box); await u.type(box, '24'); await u.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/workers/settings', { offlineHours: 24 }))
  })

  it('shows each only what they may do', async () => {
    signedIn('DEVICE_MANAGE'); show(); await screen.findByText('Sipho Dlamini')
    expect(screen.queryByRole('button', { name: /Add a field worker|New PIN|End access|Decide/ })).toBeNull(); expect(screen.getByRole('button', { name: /Phone code for/ })).toBeTruthy(); cleanup()
    signedIn('WORKER_MANAGE'); show(); await screen.findByText('Sipho Dlamini')
    expect(screen.queryByRole('button', { name: /Phone code for|Lost or stolen|End access/ })).toBeNull(); expect(screen.getByRole('button', { name: 'New PIN for Sipho Dlamini' })).toBeTruthy()
  })

  it('reads what a phone sent like a person', () => {
    expect(workName('LOAD_COMPLETE')).toBe('Load complete')
    expect(factsOf(item.payload)).toEqual([['Litres delivered', '1000'], ['Signed on behalf', 'No']]); expect(factsOf(null)).toEqual([])
  })
})
