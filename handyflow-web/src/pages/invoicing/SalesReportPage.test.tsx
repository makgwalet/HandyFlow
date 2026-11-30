import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import SalesReportPage from './SalesReportPage'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

const line = (o: any = {}) => ({ key: '2026-11', invoices: 4, invoiced: 1000, invoicedVat: 150, creditNotes: 1, credited: 100, creditedVat: 15, ...o })
const report = (lines: any[], group = 'MONTH') => ({ data: { data: {
  from: '2026-01-01', to: '2026-11-30', groupBy: group, lines,
  totals: { invoices: 4, invoiced: 1000, invoicedVat: 150, creditNotes: 1, credited: 100, creditedVat: 15, net: 900, netVat: 135, netTotal: 1035 },
} } })

function show(lines: any[], fail = false) {
  api.get.mockImplementation(async (url: string) => {
    if (url.startsWith('/api/v1/crm/customers')) return { data: { data: { content: [{ id: 'c1', name: 'Acme Mining' }] } } }
    if (fail) throw new Error('boom')
    return report(lines, url.includes('groupBy=customer') ? 'CUSTOMER' : 'MONTH')
  })
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><MemoryRouter><SalesReportPage /></MemoryRouter></QueryClientProvider>)
}

describe('SalesReportPage', () => {
  it('shows each month with credit notes taken off', async () => {
    show([line()])
    expect(await screen.findByText('November 2026')).toBeTruthy()
    expect(screen.getByText('Total')).toBeTruthy()
    expect(screen.getByText(/drafts and cancelled invoices are left out/)).toBeTruthy()
  })
  it('asks the server for customers when switched, and links them to their account', async () => {
    show([line()])
    await screen.findByText('November 2026')
    api.get.mockImplementation(async (url: string) => url.startsWith('/api/v1/crm/customers')
      ? { data: { data: { content: [{ id: 'c1', name: 'Acme Mining' }] } } } : report([line({ key: 'c1' })], 'CUSTOMER'))
    fireEvent.click(screen.getByRole('button', { name: 'Customer' }))
    const link = await screen.findByRole('link', { name: 'Acme Mining' })
    expect(link.getAttribute('href')).toBe('/billing/accounts/c1')
    expect(api.get.mock.calls.some(c => String(c[0]).includes('groupBy=customer'))).toBe(true)
  })
  it('does not ask the server for a period that ends before it starts', async () => {
    show([line()])
    await screen.findByText('November 2026')
    const calls = api.get.mock.calls.length
    fireEvent.change(screen.getByLabelText('From date'), { target: { value: '2999-01-01' } })
    expect(await screen.findByText('The last day is before the first day.')).toBeTruthy()
    await waitFor(() => expect(api.get.mock.calls.length).toBe(calls))
  })
  it('says so when there are no sales', async () => {
    show([])
    expect(await screen.findByText('No sales in this period')).toBeTruthy()
  })
  it('offers a retry when the report fails', async () => {
    show([], true)
    expect(await screen.findByRole('alert')).toBeTruthy()
  })
})
