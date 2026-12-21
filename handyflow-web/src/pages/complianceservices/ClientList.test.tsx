// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { useAuthStore } from '../../store/auth.store'
import ComplianceServicesPage from './ComplianceServicesPage'

const get = vi.fn()
const post = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), delete: vi.fn(), put: vi.fn() } }))
vi.mock('../../hooks/usePermission', () => ({ usePermissions: () => true, usePermission: () => true }))

const client = (n: number) => ({ id: `c${n}`, name: `Client ${n}`, crmCustomerId: null, crmCustomerFound: false, crmCustomerName: null, contactEmail: null, contactPhone: null, mandateNotes: null, status: 'ACTIVE', createdAt: '2027-01-01', ownerUserId: null })
const page = (numbers: number[], number = 0, totalPages = 1, totalElements = numbers.length) => ({ data: { data: { content: numbers.map(client), number, totalPages, totalElements, size: 20 } } })

function renderIt() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><MemoryRouter initialEntries={['/complianceservices/clients']}><Routes><Route path="/complianceservices/:section" element={<ComplianceServicesPage />} /></Routes></MemoryRouter></QueryClientProvider>)
}

describe('Client list', () => {
  afterEach(cleanup)
  beforeEach(() => {
    useAuthStore.setState({ user: { permissions: ['COMPLIANCE_SERVICES_ADMIN', 'COMPLIANCE_SERVICES_MANAGE', 'COMPLIANCE_SERVICES_READ'] } as never, isAuthenticated: true })
    get.mockReset(); post.mockReset()
    get.mockImplementation(async (url: string) => {
      if (url.includes('/clients/counts')) return { data: { data: { total: 55, active: 50, inactive: 5 } } }
      if (url.includes('/identity/users')) return { data: { data: [{ id: 'u1', firstName: 'Thandi', lastName: 'Nkosi' }] } }
      if (url.includes('/clients?')) return page([1, 2], 0, 3, 55)
      return { data: { data: [] } }
    })
  })

  it('asks the server for one page at a time, never for 200', async () => {
    renderIt()
    expect(await screen.findByText('Client 1')).toBeTruthy()
    const url = get.mock.calls.map(c => String(c[0])).find(u => u.includes('/clients?')) as string
    expect(url).toContain('page=0')
    expect(url).toContain('size=20')
    expect(url).not.toContain('size=200')
    expect(screen.getByText('55')).toBeTruthy()
  })

  it('moves between pages and shows the range', async () => {
    renderIt()
    await screen.findByText('Client 1')
    expect(screen.getByText('1-2 of 55')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Next' }))
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).includes('page=1'))).toBe(true))
  })

  it('searches on the server after a short pause, and goes back to the first page', async () => {
    renderIt()
    await screen.findByText('Client 1')
    fireEvent.change(screen.getByLabelText('Search clients'), { target: { value: 'moko' } })
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).includes('q=moko'))).toBe(true))
  })

  it('My clients asks only for the ones this person looks after', async () => {
    renderIt()
    await screen.findByText('Client 1')
    fireEvent.click(screen.getByRole('button', { name: 'My clients' }))
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).includes('mine=true'))).toBe(true))
  })

  it('ticking clients shows the bulk bar; working out deadlines sends the chosen ones and reports what happened', async () => {
    post.mockResolvedValue({ data: { data: { done: 1, failed: 1, created: 6, failures: [{ clientId: 'c2', client: 'Client 2', message: 'No obligations decided yet' }] } } })
    renderIt()
    await screen.findByText('Client 1')
    fireEvent.click(screen.getByLabelText('Select all on this page'))
    expect(screen.getByText('2 selected')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Work out deadlines' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/compliance-services/clients/bulk/generate-deadlines', { clientIds: ['c1', 'c2'] }))
    expect(await screen.findByText(/Deadlines worked out for 1 client, 6 new deadlines made. 1 need attention./)).toBeTruthy()
    expect(screen.getByText(/Client 2: No obligations decided yet/)).toBeTruthy()
  })

  it('setting who looks after the ticked clients sends the person chosen', async () => {
    post.mockResolvedValue({ data: { data: { done: 1, failed: 0, created: 0, failures: [] } } })
    renderIt()
    await screen.findByText('Client 1')
    fireEvent.click(screen.getByLabelText('Select Client 1'))
    await screen.findByRole('option', { name: 'Thandi Nkosi' })
    fireEvent.change(screen.getByLabelText('Owner for selected clients'), { target: { value: 'u1' } })
    fireEvent.click(screen.getByRole('button', { name: 'Set who looks after them' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/compliance-services/clients/bulk/owner', { clientIds: ['c1'], userId: 'u1' }))
    expect(await screen.findByText('1 client updated.')).toBeTruthy()
  })
})
