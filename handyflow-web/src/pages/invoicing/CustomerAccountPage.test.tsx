import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
const perms = vi.hoisted(() => new Set<string>())
vi.mock('../../api/client', () => ({ apiClient: api }))
vi.mock('../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.has(p) }))

import CustomerAccountPage from './CustomerAccountPage'

afterEach(() => cleanup())
beforeEach(() => { vi.clearAllMocks(); perms.clear() })

const day = (n: number) => new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Johannesburg' }).format(new Date(Date.now() + n * 86_400_000))
function show(account: any = { customerId: 'c1', owed: 700, creditAvailable: 100, creditReceipts: [], openInvoices: [
  { id: 'i1', invoiceNumber: 'INV-0001', dueDate: day(-40), total: 500, amountPaid: 0, creditedAmount: 0, balanceDue: 500, status: 'OVERDUE' },
  { id: 'i2', invoiceNumber: 'INV-0002', dueDate: day(10), total: 200, amountPaid: 0, creditedAmount: 0, balanceDue: 200, status: 'ISSUED' }] }) {
  api.get.mockImplementation(async (url: string) => {
    if (url.startsWith('/api/v1/crm/customers')) return { data: { data: { content: [{ id: 'c1', name: 'Acme Mining' }] } } }
    if (url.endsWith('/account')) return { data: { data: account } }
    if (url.endsWith('/receipts')) return { data: { data: [{ id: 'r1', receiptNumber: 'RC-0001', kind: 'PAYMENT', amount: 300, allocated: 200, available: 100, receivedOn: '2026-11-01', method: 'EFT', reference: null }] } }
    if (url.includes('/reminders')) return { data: { data: { optedOut: false } } }
    if (url.includes('/payment-terms')) return { data: { data: { terms: null } } }
    return { data: { data: [] } }
  })
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><MemoryRouter initialEntries={['/billing/accounts/c1']}><Routes><Route path="/billing/accounts/:customerId" element={<CustomerAccountPage />} /></Routes></MemoryRouter></QueryClientProvider>)
}

describe('CustomerAccountPage', () => {
  it('shows what is owed, how old it is, the open invoices and the receipts', async () => {
    show()
    expect(await screen.findByText('INV-0001')).toBeTruthy()
    expect(screen.getByText(/40 days late/)).toBeTruthy()
    expect(screen.getByRole('link', { name: 'INV-0001' }).getAttribute('href')).toBe('/invoices/i1')
    expect(await screen.findByText('RC-0001')).toBeTruthy()
    expect(screen.getByText(/How old is it/)).toBeTruthy()
    expect(screen.getByText(/net owing/)).toBeTruthy()
  })

  it('offers Receive payment only to someone who may record payments', async () => {
    show()
    await screen.findByText('INV-0001')
    expect(screen.queryByRole('button', { name: /Receive payment/ })).toBeNull()
    cleanup()
    perms.add('INVOICE_PAYMENT')
    show()
    expect(await screen.findByRole('button', { name: /Receive payment/ })).toBeTruthy()
  })

  it('says when nothing is owing', async () => {
    show({ customerId: 'c1', owed: 0, creditAvailable: 0, creditReceipts: [], openInvoices: [] })
    expect(await screen.findByText('Nothing owing.')).toBeTruthy()
  })

  it('shows an error with a retry when the account cannot be read', async () => {
    show({ nonsense: true })
    fireEvent.click(await screen.findByRole('button', { name: /try again/i }))
    await waitFor(() => expect(api.get).toHaveBeenCalled())
  })
})
