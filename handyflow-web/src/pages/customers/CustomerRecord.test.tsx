import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { readFileSync } from 'node:fs'
import CustomerRecordPage from './CustomerRecordPage'
import { RECORD_TABS, isCustomerId, recordPath, tabFrom } from './customerRecord.logic'

const ID = '11111111-1111-4111-8111-111111111111'
const get = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
vi.mock('./OpportunitiesPanel', () => ({ default: () => <div>OpportunitiesPanel here</div> }))
vi.mock('./Customer360Panel', () => ({ Customer360Panel: () => <div>Customer360Panel here</div> }))
vi.mock('./ConsentPanel', () => ({ ConsentPanel: () => <div>ConsentPanel here</div> }))
vi.mock('./StageSelector', () => ({ StageSelector: () => <div>StageSelector here</div> }))
vi.mock('./FollowUpPanel', () => ({ FollowUpPanel: () => <div>FollowUpPanel here</div> }))
vi.mock('./ContactsPanel', () => ({ ContactsPanel: () => <div>ContactsPanel here</div> }))
vi.mock('./CommunicationPanel', () => ({ CommunicationPanel: () => <div>CommunicationPanel here</div> }))
vi.mock('./CompanyGroupPanel', () => ({ CompanyGroupPanel: () => <div>CompanyGroupPanel here</div> }))

const customer = { id: ID, name: 'Thandi Zulu Trading', email: 't@example.com', phone: '+27821234567', taxNumber: null, address: null, notes: 'Pays on time', tags: ['vip'], status: 'ACTIVE', customerType: 'CUSTOMER' }
const Where = () => <div data-testid="where">{useLocation().pathname}</div>
const show = (path: string) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <MemoryRouter initialEntries={[path]}>
      <Routes><Route path="/customers/customers/:id/:tab?" element={<><CustomerRecordPage /><Where /></>} /></Routes>
    </MemoryRouter>
  </QueryClientProvider>)

beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: customer } }) })
afterEach(cleanup)

describe('customer page address', () => {
  it('knows its tabs and falls back to Overview', () => {
    expect(RECORD_TABS.map(t => t.key)).toEqual(['overview', 'contacts', 'opportunities', 'group', 'followups', 'communications', 'consent'])
    expect(tabFrom('consent')).toBe('consent')
    expect(tabFrom('nonsense')).toBe('overview')
    expect(tabFrom(undefined)).toBe('overview')
  })
  it('builds short and long addresses', () => {
    expect(recordPath(ID)).toBe(`/customers/customers/${ID}`)
    expect(recordPath(ID, 'contacts')).toBe(`/customers/customers/${ID}/contacts`)
  })
  it('only accepts a real id', () => {
    expect(isCustomerId(ID)).toBe(true)
    expect(isCustomerId('abc')).toBe(false)
    expect(isCustomerId(undefined)).toBe(false)
    expect(isCustomerId(`${ID}/../x`)).toBe(false)
  })
})

describe('customer page', () => {
  it('shows the customer and the overview', async () => {
    show(`/customers/customers/${ID}`)
    expect(await screen.findByRole('heading', { name: 'Thandi Zulu Trading' })).toBeTruthy()
    expect(screen.getByText('t@example.com')).toBeTruthy()
    expect(screen.getByText('Customer360Panel here')).toBeTruthy()
    expect(get).toHaveBeenCalledWith(`/api/v1/crm/customers/${ID}`)
  })
  it('opens the tab named in the address', async () => {
    show(`/customers/customers/${ID}/contacts`)
    expect(await screen.findByText('ContactsPanel here')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Contacts' }).getAttribute('aria-current')).toBe('page')
  })
  it('changes the address when a tab is clicked', async () => {
    show(`/customers/customers/${ID}`)
    fireEvent.click(await screen.findByRole('button', { name: 'Consent' }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe(`/customers/customers/${ID}/consent`))
    expect(await screen.findByText('ConsentPanel here')).toBeTruthy()
  })
  it('says so, and does not ask the server, for an address that is not an id', async () => {
    show('/customers/customers/not-an-id')
    expect(await screen.findByRole('alert')).toBeTruthy()
    expect(get).not.toHaveBeenCalled()
  })
  it('says so when the customer is gone or not allowed', async () => {
    get.mockRejectedValue({ response: { status: 404 } })
    show(`/customers/customers/${ID}`)
    expect(await screen.findByRole('alert')).toBeTruthy()
  })
})

describe('wiring', () => {
  it('has a route ahead of the section route, and a link from the pop-up', () => {
    const app = readFileSync('src/App.tsx', 'utf8')
    const rec = app.indexOf('path="/customers/customers/:id/:tab?"')
    expect(rec).toBeGreaterThan(0)
    expect(rec).toBeLessThan(app.indexOf('path="/customers/:section?"'))
    expect(readFileSync('src/pages/customers/CustomersPage.tsx', 'utf8')).toContain('recordPath(c.id)')
  })
})
