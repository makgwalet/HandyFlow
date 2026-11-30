import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import BranchesSection from '../settings/BranchesSection'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())
const one = (d: unknown) => ({ data: { data: d } })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><BranchesSection /></QueryClientProvider>)

describe('BranchesSection', () => {
  beforeEach(() => {
    api.get.mockImplementation((url: string) => Promise.resolve(url.includes('/identity/users')
      ? one([{ id: 'u1', firstName: 'Thabo', lastName: 'M' }])
      : one([{ id: 'b1', code: 'JHB', name: 'Johannesburg', active: true, userIds: [] }])))
  })
  it('adds a branch with a cleaned code', async () => {
    api.post.mockResolvedValue(one({}))
    show()
    await screen.findByText('Johannesburg')
    fireEvent.change(screen.getByLabelText('Branch code'), { target: { value: 'cpt' } })
    fireEvent.change(screen.getByLabelText('Branch name'), { target: { value: 'Cape Town' } })
    fireEvent.click(screen.getByText('Add branch'))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/branches', { code: 'CPT', name: 'Cape Town' }))
  })
  it('refuses a bad code without calling the server', async () => {
    show()
    await screen.findByText('Johannesburg')
    fireEvent.change(screen.getByLabelText('Branch code'), { target: { value: 'J-B' } })
    fireEvent.change(screen.getByLabelText('Branch name'), { target: { value: 'X' } })
    fireEvent.click(screen.getByText('Add branch'))
    expect(screen.getByRole('alert').textContent).toContain('1 to 6')
    expect(api.post).not.toHaveBeenCalled()
  })
  it('limits a person to a branch', async () => {
    api.put.mockResolvedValue(one(null))
    show()
    await screen.findByText('Johannesburg')
    fireEvent.click(screen.getByText('People'))
    fireEvent.click(await screen.findByLabelText('Thabo M on JHB'))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/branches/b1/users', { userIds: ['u1'] }))
  })
  it('switches a branch off', async () => {
    api.put.mockResolvedValue(one(null))
    show()
    await screen.findByText('Johannesburg')
    fireEvent.click(screen.getByText('Switch off'))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/branches/b1', { name: 'Johannesburg', active: false }))
  })
})
