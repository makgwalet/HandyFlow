import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { readFileSync } from 'node:fs'
import { CustomersPage } from './CustomersPage'
import { CRM_SECTIONS, findSection } from '../../navigation/moduleSections'

const get = vi.fn()
vi.mock('../../hooks/usePermission', () => ({ usePermission: () => true, usePermissions: () => true }))
vi.mock('../../store/auth.store', () => ({ useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: 'me', permissions: ['CUSTOMER_READ', 'CUSTOMER_CREATE', 'CUSTOMER_UPDATE'] }, tenant: { id: 't' } }) }))
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() } }))
const row = { id: 'l1', name: 'Cape Wines', customerType: 'LEAD', status: 'ACTIVE', email: 'a@b.co', tags: [], pipelineStage: 'NEW' }
const wrap = (ui: React.ReactElement) => render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider></MemoryRouter>)
beforeEach(() => { get.mockReset(); get.mockImplementation(async (u: string) => String(u).startsWith('/api/v1/crm/customers?') ? { data: { data: { content: [row], totalElements: 1, totalPages: 1, number: 0 } } } : { data: { data: [] } }) })
afterEach(cleanup)
const customerCalls = () => get.mock.calls.filter(([u]) => String(u).startsWith('/api/v1/crm/customers?'))

describe('Leads screen', () => {
  it('is a section of its own, first in the Customers group, and CrmPage renders it fixed to leads', () => {
    const ids = CRM_SECTIONS.groups.find(g => g.label === 'Customers')!.sections.map(s => s.id)
    expect(ids[0]).toBe('leads'); expect(ids).toContain('customers'); expect(findSection(CRM_SECTIONS, 'leads')?.section.label).toBe('Leads')
    expect(readFileSync('src/pages/customers/CrmPage.tsx', 'utf8')).toContain('id === "leads" ? <CustomersPage only="LEAD" />')
  })
  it('lists leads only, says Leads, and has no type filter', async () => {
    wrap(<CustomersPage only="LEAD" />)
    expect((await screen.findByRole('heading', { name: 'Leads' })).textContent).toBe('Leads')
    await screen.findByText('Cape Wines')
    await waitFor(() => expect(customerCalls().length).toBeGreaterThan(0))
    for (const [u] of customerCalls()) expect(String(u)).toContain('type=LEAD')
    expect(screen.queryByLabelText('Filter by type')).toBeNull()
    expect(screen.getByText('Add Lead')).toBeTruthy()
  })
  it('the ordinary Customers screen is unchanged: all types, type filter, Add Customer', async () => {
    wrap(<CustomersPage />)
    expect((await screen.findByRole('heading', { name: 'Customers' })).textContent).toBe('Customers')
    await screen.findByText('Cape Wines')
    expect(screen.getByLabelText('Filter by type')).toBeTruthy(); expect(screen.getByText('Add Customer')).toBeTruthy()
    for (const [u] of customerCalls()) expect(String(u)).not.toContain('type=')
  })
  it('the fixed type is not counted as a filter the person set, and an empty list says leads', async () => {
    get.mockImplementation(async (u: string) => String(u).startsWith('/api/v1/crm/customers?') ? { data: { data: { content: [], totalElements: 0, totalPages: 0, number: 0 } } } : { data: { data: [] } })
    wrap(<CustomersPage only="LEAD" />)
    await screen.findByText('No leads yet'); expect(screen.queryByText(/^Clear \d+ filter/)).toBeNull()
    expect(screen.getByText('Add your first lead to start working your pipeline.')).toBeTruthy()
  })
  it('Add Lead opens the form with the type set to lead', async () => {
    wrap(<CustomersPage only="LEAD" />)
    fireEvent.click(await screen.findByText('Add Lead'))
    const sel = await screen.findByDisplayValue('Lead') as HTMLSelectElement
    expect(sel.tagName).toBe('SELECT')
  })
})
