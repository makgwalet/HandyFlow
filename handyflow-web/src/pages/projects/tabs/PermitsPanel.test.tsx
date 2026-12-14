// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { PermitsPanel } from './PermitsPanel'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))

const data = {
  summary: { activePermits: 1, expiredPermits: 1, inductedPeople: 2, inductionsExpiring: 1, inductionsExpired: 0 },
  permits: [
    { id: 'p1', label: 'PTW-001', permitType: 'HOT_WORK', description: 'Welding on level 2', location: null, holderName: 'Zane', holderCompany: null, precautions: null, validFrom: '2026-12-01', validUntil: '2026-12-10', status: 'ISSUED', state: 'EXPIRED', issuedByName: 'Amy', closedOn: null, closeNote: null },
    { id: 'p2', label: 'PTW-002', permitType: 'HEIGHTS', description: 'Roof edge', location: null, holderName: 'Lee', holderCompany: null, precautions: null, validFrom: '2026-12-01', validUntil: '2026-12-30', status: 'CLOSED', state: 'CLOSED', issuedByName: 'Amy', closedOn: '2026-12-05', closeNote: null },
  ],
  inductions: [{ id: 'i1', personName: 'Sipho', company: 'ACME', inductedOn: '2026-01-01', validUntil: '2026-12-20', topics: null, inductedBy: 'Amy', state: 'EXPIRING' }],
}

function mount() {
  api.get.mockResolvedValue({ data })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PermitsPanel projectId="p1" /></QueryClientProvider>)
}

describe('PermitsPanel', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ']) })
  afterEach(() => cleanup())

  it('shows permits with their state and the inductions', async () => {
    mount()
    expect(await screen.findByText('PTW-001')).toBeTruthy()
    expect(screen.getByText('Expired')).toBeTruthy()
    expect(screen.getByText('Closed')).toBeTruthy()
    expect(screen.getByText('Expiring')).toBeTruthy()
    expect(screen.getByText('Sipho')).toBeTruthy()
  })

  it('shows no buttons to a read-only person', async () => {
    mount()
    await screen.findByText('PTW-001')
    expect(screen.queryByText('Issue permit')).toBeNull()
    expect(screen.queryByText('Record induction')).toBeNull()
    expect(screen.queryByRole('button', { name: 'Close' })).toBeNull()
  })

  it('offers close and cancel only on an issued permit, and cancel needs approve', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount()
    await screen.findByText('PTW-001')
    expect(screen.getAllByRole('button', { name: 'Close' })).toHaveLength(1)
    expect(screen.queryByRole('button', { name: 'Cancel' })).toBeNull()
  })

  it('will not issue a permit that ends before it starts', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE', 'PM_APPROVE'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: 'Issue permit' }))
    fireEvent.change(screen.getByLabelText('Issued to'), { target: { value: 'Zane' } })
    fireEvent.change(screen.getByLabelText('Work covered'), { target: { value: 'Grinding' } })
    const dates = document.querySelectorAll('input[type="date"]')
    fireEvent.change(dates[0], { target: { value: '2026-12-20' } })
    fireEvent.change(dates[1], { target: { value: '2026-12-19' } })
    fireEvent.click(screen.getAllByRole('button', { name: 'Issue permit' }).pop()!)
    expect(await screen.findByText('The permit cannot end before it starts')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('sends a valid induction', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: 'Record induction' }))
    fireEvent.change(screen.getByLabelText('Person'), { target: { value: 'Thandi' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][0]).toBe('/api/v1/projects/p1/safety/inductions')
    expect(api.post.mock.calls[0][1]).toMatchObject({ personName: 'Thandi', validUntil: null })
  })
})
