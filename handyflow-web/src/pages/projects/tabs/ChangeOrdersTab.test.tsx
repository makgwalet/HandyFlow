// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ChangeOrdersTab } from './ChangeOrdersTab'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

type Row = Record<string, unknown>
const P = '/api/v1/projects/p1'
const co = (o: Row = {}): Row => ({ id: 'c1', projectId: 'p1', changeNumber: 'CO-001', title: 'Extra footings', description: null, reason: null, status: 'DRAFT', revision: 1,
  costImpact: 25000, priceImpact: null, scheduleImpact: 5, scopeImpact: null, riskImpact: null, procurementImpact: null, approvedByName: null, approvedAt: null,
  rejectionReason: null, rejectedAt: null, withdrawnReason: null, withdrawnAt: null, clientApprovedAt: null, clientDisputeOpen: false, clientDisputedAt: null,
  clientDisputeReason: null, clientDisputeResolvedAt: null, clientDisputeResolution: null, appliedAt: null, baselineVersion: null, createdAt: '2026-12-01T08:00:00Z', ...o })
const impact = { changeOrderId: 'c1', changeNumber: 'CO-001', warnings: [],
  cost: { declaredCostImpact: 25000, revisedBudgetBefore: 1000000, revisedBudgetAfter: 1025000, contingencyRemaining: 50000, exceedsContingency: false, problems: [] },
  schedule: { declaredScheduleImpactDays: 5, forecastFinishBefore: null, forecastFinishAfter: null, computedFinishDeltaDays: null, affectedTaskCount: 0, newlyCriticalTaskIds: [], cycleDetected: false } }

function mount(orders: Row[]) {
  api.get.mockImplementation(async (url: string) => {
    if (url === `${P}/change-orders`) return { data: orders }
    if (url === `${P.replace('/p1', '')}/change-orders/c1`) return { data: { changeOrder: orders[0], costLines: [], affectedTasks: [], revisions: [], linkedRfiIds: [] } }
    if (url.endsWith('/impact-analysis')) return { data: impact }
    return { data: [] }
  })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ChangeOrdersTab projectId="p1" /></QueryClientProvider>)
}

describe('ChangeOrdersTab', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ']) })
  afterEach(() => cleanup())

  it('lists change orders with status, cost and time', async () => {
    mount([co(), co({ id: 'c2', changeNumber: 'CO-002', title: 'Roof change', status: 'APPROVED', costImpact: -4000, scheduleImpact: 0, clientApprovedAt: '2026-12-03T08:00:00Z' })])
    expect(await screen.findByText('CO-001')).toBeTruthy()
    expect(screen.getByText('Roof change')).toBeTruthy()
    expect(screen.getByText('Client approved')).toBeTruthy()
    expect(screen.getByText('+5 d')).toBeTruthy()
  })

  it('says so when there are none, and hides New change order from a read-only person', async () => {
    mount([])
    expect(await screen.findByText('No change orders yet.')).toBeTruthy()
    expect(screen.queryByText(/New change order/)).toBeNull()
  })

  it('filters by status', async () => {
    mount([co(), co({ id: 'c2', changeNumber: 'CO-002', title: 'Roof change', status: 'APPROVED' })])
    await screen.findByText('CO-001')
    fireEvent.click(screen.getByRole('button', { name: /^Approved \(1\)/ }))
    expect(screen.queryByText('CO-001')).toBeNull()
    expect(screen.getByText('CO-002')).toBeTruthy()
  })

  it('a writer can submit a draft but cannot approve', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount([co()])
    fireEvent.click(await screen.findByText('CO-001'))
    expect(await screen.findByRole('button', { name: 'Submit for approval' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Approve…' })).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Submit for approval' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/projects/change-orders/c1/submit', {}))
  })

  it('shows Approve and Reject on a submitted change order only to an approver', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount([co({ status: 'SUBMITTED' })])
    fireEvent.click(await screen.findByText('CO-001'))
    await screen.findByRole('button', { name: 'Withdraw' })
    expect(screen.queryByRole('button', { name: 'Reject' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Approve…' })).toBeNull()
    cleanup(); vi.clearAllMocks()
    perms.have = new Set(['PM_READ', 'PM_WRITE', 'PM_APPROVE'])
    mount([co({ status: 'SUBMITTED' })])
    fireEvent.click(await screen.findByText('CO-001'))
    expect(await screen.findByRole('button', { name: 'Reject' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Approve…' })).toBeTruthy()
  })

  it('will not save a new change order without a title', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount([])
    fireEvent.click(await screen.findByRole('button', { name: /New change order/ }))
    fireEvent.click(await screen.findByRole('button', { name: 'Save draft' }))
    expect(await screen.findByText('A title is required')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
})
