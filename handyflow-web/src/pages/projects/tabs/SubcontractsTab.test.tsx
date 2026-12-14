// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { SubcontractsTab } from './SubcontractsTab'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

type Row = Record<string, unknown>
const BASE = '/api/v1/projects/p1/subcontracts'
const pkg: Row = { id: 'k1', packageNumber: 1, name: 'Electrical', scope: null, budgetLineId: null, budgetAmount: 500000, status: 'OPEN', orderedAmount: 120000 }
const order = (o: Row = {}): Row => ({ id: 'o1', packageId: 'k1', packageName: 'Electrical', orderNumber: 1, label: 'SC-001', supplierId: 's1', supplierName: 'Volt Pty Ltd', amount: 120000,
  retentionPct: 10, startDate: null, endDate: null, status: 'DRAFT', committed: 0, complianceOverrideReason: null, overrideByName: null, issuedAt: null, ...o })
const detail = (o: Row) => ({ order: o, lines: [{ id: 'l1', lineNumber: 1, description: 'Wiring', amount: 120000 }], compliance: { overall: 'COMPLIANT', problems: [], blocked: false } })

function mount(orders: Row[] = [order()]) {
  api.get.mockImplementation(async (url: string) => {
    if (url === `${BASE}/packages`) return { data: [pkg] }
    if (url === `${BASE}/orders`) return { data: orders }
    if (url === `${BASE}/claims`) return { data: [] }
    if (url === `${BASE}/suppliers`) return { data: [{ id: 's1', name: 'Volt Pty Ltd' }] }
    if (url.startsWith(`${BASE}/orders/o1`) && url.endsWith('/retention')) return { data: { held: 0, released: 0, available: 0, releases: [] } }
    if (url === `${BASE}/orders/o1`) return { data: detail(orders[0]) }
    return { data: [] }
  })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SubcontractsTab projectId="p1" /></QueryClientProvider>)
}

describe('SubcontractsTab', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ', 'PM_COST_READ']) })
  afterEach(() => cleanup())

  it('tells a person without cost access why it is empty, and asks the server for nothing', async () => {
    perms.have = new Set(['PM_READ'])
    mount()
    expect(await screen.findByText(/only for people who may see project costs/)).toBeTruthy()
    expect(api.get).not.toHaveBeenCalled()
  })

  it('lists packages and orders with amounts', async () => {
    mount()
    expect((await screen.findAllByText('Electrical')).length).toBeGreaterThanOrEqual(1)
    expect(await screen.findByText('SC-001')).toBeTruthy()
    expect(screen.getByText('Volt Pty Ltd')).toBeTruthy()
  })

  it('hides every action from a read-only person', async () => {
    mount()
    await screen.findByText('SC-001')
    expect(screen.queryByText('New package')).toBeNull()
    expect(screen.queryByText('New subcontract order')).toBeNull()
    expect(screen.queryByText('Record a claim')).toBeNull()
  })

  it('refuses a package with no name and sends a valid one', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_WRITE'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: 'New package' }))
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Give the package a name and a budget of zero or more')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'Roofing' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${BASE}/packages`, expect.objectContaining({ name: 'Roofing', budgetAmount: 0 })))
  })

  it('refuses an order with no subcontractor', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_WRITE'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: 'New subcontract order' }))
    fireEvent.click(screen.getByRole('button', { name: 'Save draft' }))
    expect(await screen.findByText('Choose the package and the supplier')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('offers Issue on a draft order to an approver, and Mark complete only on an issued one', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_WRITE', 'PM_APPROVE'])
    mount([order()])
    fireEvent.click(await screen.findByText('SC-001'))
    expect(await screen.findByRole('button', { name: 'Issue order' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Mark complete' })).toBeNull()
    cleanup(); vi.clearAllMocks()
    mount([order({ status: 'ISSUED', committed: 120000 })])
    fireEvent.click(await screen.findByText('SC-001'))
    expect(await screen.findByRole('button', { name: 'Mark complete' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Issue order' })).toBeNull()
  })
})
