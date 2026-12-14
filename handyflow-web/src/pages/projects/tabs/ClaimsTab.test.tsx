// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ClaimsTab } from './ClaimsTab'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

const P = '/api/v1/projects/p1'
const lines = [{ id: 'l1', lineNumber: 1, description: 'Foundations', amount: 100000, changeOrderId: null, claimedToDate: 40000 }]
const claims = [{ id: 'c1', claimNumber: 1, periodEnd: '2026-11-30', status: 'SUBMITTED', retentionPct: 10, grossToDate: 40000, retentionToDate: 4000, netToDate: 36000,
  amountDue: 36000, notes: null, createdByName: 'Amy', submittedAt: '2026-12-01T08:00:00Z', createdAt: '2026-12-01T08:00:00Z' }]

function mount(l = lines, c = claims) {
  api.get.mockImplementation(async (url: string) => (url === `${P}/contract-lines` ? { data: l } : url === `${P}/claims` ? { data: c } : { data: [] }))
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ClaimsTab projectId="p1" /></QueryClientProvider>)
}

describe('ClaimsTab', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ', 'PM_COST_READ']) })
  afterEach(() => cleanup())

  it('tells a person without cost access why it is empty, and asks for nothing', async () => {
    perms.have = new Set(['PM_READ'])
    mount()
    expect(await screen.findByText(/only for people who may see project costs/)).toBeTruthy()
    expect(api.get).not.toHaveBeenCalled()
  })

  it('shows contract lines and the claim history', async () => {
    mount()
    expect(await screen.findByText('Foundations')).toBeTruthy()
    expect(screen.getByText('Submitted')).toBeTruthy()
  })

  it('hides every action from a read-only person', async () => {
    mount()
    await screen.findByText('Foundations')
    expect(screen.queryByText('Add line')).toBeNull()
    expect(screen.queryByText('Import BoQ')).toBeNull()
    expect(screen.queryByText('New claim')).toBeNull()
  })

  it('offers the quick start only while there are no lines, and no New claim without lines', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_WRITE'])
    mount([], [])
    expect(await screen.findByText(/No contract lines yet/)).toBeTruthy()
    expect(screen.getByRole('button', { name: 'One line for the whole contract' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'New claim' })).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'One line for the whole contract' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${P}/contract-lines/quick-start`))
  })

  it('refuses a contract line with no description', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_WRITE'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: 'Add line' }))
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Give the line a description and an amount of zero or more')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
})
