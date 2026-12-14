// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { BudgetTab } from './BudgetTab'
import type { Project } from '../ProjectDetailTab'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

const line = { id: 'b1', category: 'MATERIALS', description: 'Concrete', budgetedAmount: 100000, committedAmount: 20000, actualAmount: 30000, variance: 70000, isProvisional: true, isPrimeCost: false }
const project = { taskCount: 10, completedTaskCount: 4 } as unknown as Project

function mount() {
  api.get.mockImplementation(async (url: string) => (url === '/api/v1/projects/p1/budget' ? { data: [line] } : { data: {} }))
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><BudgetTab projectId="p1" project={project} /></QueryClientProvider>)
}

describe('BudgetTab', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ', 'PM_COST_READ']) })
  afterEach(() => cleanup())

  it('tells a person without cost access why it is empty, and asks for nothing', () => {
    perms.have = new Set(['PM_READ'])
    mount()
    expect(screen.getByText(/only for people who may see project costs/)).toBeTruthy()
    expect(api.get).not.toHaveBeenCalled()
  })

  it('shows the budget lines with their flags', async () => {
    mount()
    expect(await screen.findByText('Concrete')).toBeTruthy()
    expect(screen.getByText('PS')).toBeTruthy()
    expect(screen.getByText('1 budget line')).toBeTruthy()
  })

  it('hides Add and remove from anyone who is not a project administrator, since the server refuses them', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_WRITE'])
    mount()
    await screen.findByText('Concrete')
    expect(screen.queryByText(/Add Budget Line/)).toBeNull()
    expect(screen.queryByText('×')).toBeNull()
  })

  it('lets an administrator add a line, but not with an empty form', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_ADMIN'])
    mount()
    await screen.findByText('Concrete')
    fireEvent.click(screen.getByText(/Add Budget Line/))
    fireEvent.click(await screen.findByRole('button', { name: 'Add Line' }))
    expect(await screen.findByText('Description and amount required')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('confirms before removing a line', async () => {
    perms.have = new Set(['PM_READ', 'PM_COST_READ', 'PM_ADMIN'])
    api.delete.mockResolvedValue({ data: {} })
    mount()
    await screen.findByText('Concrete')
    fireEvent.click(screen.getByText('×'))
    expect(await screen.findByText('Remove this budget line?')).toBeTruthy()
    expect(api.delete).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Remove' }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/projects/budget/b1'))
  })
})
