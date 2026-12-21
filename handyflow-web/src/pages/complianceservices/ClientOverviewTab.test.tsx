// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import ClientOverviewTab from './ClientOverviewTab'

const get = vi.fn()
const put = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))

const overview = (over: object = {}) => ({
  clientId: 'c1', ownerUserId: null, openDeadlines: 7, overdueDeadlines: 2,
  next: [{ id: 'd1', dueDate: '2027-03-05', type: 'VAT', description: 'VAT201 return', status: 'PENDING', overdue: true }],
  openRequests: 1, activeAgreements: 1, nextBilling: '2027-04-01',
  setup: [
    { id: 'crm', label: 'Link the client to a customer in CRM, so it can be invoiced', done: true, tab: 'overview' },
    { id: 'owner', label: 'Choose who looks after this client', done: false, tab: 'overview' },
    { id: 'obligations', label: 'Decide which obligations apply', done: false, tab: 'obligations' },
  ], setupDone: 1, ...over,
})

function renderIt(canManage = true, onGo = vi.fn()) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(<QueryClientProvider client={qc}><ClientOverviewTab clientId="c1" canManage={canManage} onGo={onGo} /></QueryClientProvider>)
  return onGo
}

describe('ClientOverviewTab', () => {
  afterEach(cleanup)
  beforeEach(() => {
    get.mockReset(); put.mockReset()
    get.mockImplementation(async (url: string) => {
      if (url.endsWith('/overview')) return { data: { data: overview() } }
      return { data: { data: [{ id: 'u1', firstName: 'Thandi', lastName: 'Nkosi' }] } }
    })
    put.mockResolvedValue({ data: { data: null } })
  })

  it('shows the counts, what is coming up, and the setup steps with how many are done', async () => {
    renderIt()
    expect(await screen.findByText('VAT201 return')).toBeTruthy()
    expect(screen.getByText('7')).toBeTruthy()
    expect(screen.getByText('Overdue', { selector: 'span' })).toBeTruthy()
    expect(screen.getByText(/Setting up this client: 1 of 3 done/)).toBeTruthy()
    expect(screen.getByText(/Next bill 2027-04-01/)).toBeTruthy()
  })

  it('a setup step on another tab has a Go button that opens that tab; one on this page does not', async () => {
    const go = renderIt()
    await screen.findByText(/Decide which obligations apply/)
    expect(screen.getAllByRole('button', { name: 'Go' }).length).toBe(1)
    fireEvent.click(screen.getByRole('button', { name: 'Go' }))
    expect(go).toHaveBeenCalledWith('obligations')
  })

  it('choosing who looks after the client saves it, and choosing nobody clears it', async () => {
    renderIt()
    const select = await screen.findByLabelText('Looked after by')
    await screen.findByRole('option', { name: 'Thandi Nkosi' })
    fireEvent.change(select, { target: { value: 'u1' } })
    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/v1/compliance-services/clients/c1/owner', { userId: 'u1' }))
    fireEvent.change(select, { target: { value: '' } })
    await waitFor(() => expect(put).toHaveBeenLastCalledWith('/api/v1/compliance-services/clients/c1/owner', { userId: null }))
  })

  it('someone who cannot manage sees who looks after the client but cannot change it', async () => {
    get.mockImplementation(async (url: string) => url.endsWith('/overview') ? { data: { data: overview({ ownerUserId: 'u1' }) } } : { data: { data: [{ id: 'u1', firstName: 'Thandi', lastName: 'Nkosi' }] } })
    renderIt(false)
    expect(await screen.findByText('Thandi Nkosi')).toBeTruthy()
    expect(screen.queryByRole('combobox')).toBeNull()
  })

  it('says so when there is nothing open', async () => {
    get.mockImplementation(async (url: string) => url.endsWith('/overview') ? { data: { data: overview({ openDeadlines: 0, overdueDeadlines: 0, next: [], setup: [], setupDone: 0 }) } } : { data: { data: [] } })
    renderIt()
    expect(await screen.findByText('No open deadlines.')).toBeTruthy()
    expect(screen.getByText('Everything is set up.')).toBeTruthy()
  })
})
