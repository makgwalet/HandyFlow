// @vitest-environment jsdom
import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
const perms = new Set<string>()
vi.mock('../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.has(p) }))

import InvoiceDetailPage from './InvoiceDetailPage'
import InvoicesListPage from './InvoicesListPage'
import { QuoteDetailPage } from '../quotes/QuoteDetailPage'

afterEach(() => cleanup())
beforeEach(() => { vi.clearAllMocks(); perms.clear() })

const one = (row: unknown) => ({ data: { data: row } })
const invoice = (o: Record<string, unknown> = {}) => ({ id: 'i1', invoiceNumber: 'INV-0001', customerId: 'c1', status: 'ISSUED', issuedAt: '2026-11-01T10:00:00Z',
  dueDate: '2026-12-01', subtotal: 100, vatTotal: 15, total: 115, amountPaid: 0, lineItems: [{ id: 'l1', description: 'Site fee', quantity: 1, unitPrice: 100, vatRate: 15, lineTotal: 100 }],
  createdAt: '2026-11-01T10:00:00Z', invoiceType: 'STANDARD', recurringScheduleId: null, committedHours: null, ratePerHour: null, hoursConsumed: null, walkinClientName: null, ...o })

function route(map: Record<string, unknown>) {
  // The invoice's own sub-resources come first so '/invoices/i1' does not answer for them.
  const all = { '/invoices/i1/credit-notes': one([]), '/invoices/i1/credit': one([]), ...map }
  api.get.mockImplementation((url: string) => {
    for (const [k, v] of Object.entries(all)) if (url.includes(k)) return Promise.resolve(v)
    return Promise.resolve(one([]))
  })
}
function renderAt(path: string, pattern: string, element: React.ReactElement) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  function Where() { return <div data-testid="where">{useLocation().pathname}</div> }
  return render(<QueryClientProvider client={qc}><MemoryRouter initialEntries={[path]}><Where />
    <Routes><Route path={pattern} element={element} /><Route path="*" element={<div>elsewhere</div>} /></Routes></MemoryRouter></QueryClientProvider>)
}

describe('emailing an invoice', () => {
  it('sends it and says who it went to', async () => {
    perms.add('INVOICE_SEND')
    route({ '/invoices/i1': one(invoice()), '/crm/customers/c1': one({ name: 'Acme', email: 'a@b.co' }) })
    api.post.mockResolvedValue(one({ invoiceNumber: 'INV-0001', sentTo: 'a@b.co' }))
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    fireEvent.click(await screen.findByRole('button', { name: /Email invoice/ }))
    expect(await screen.findByText('Invoice emailed to a@b.co.')).toBeTruthy()
    expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/invoices/i1/send')
  })

  it('shows the reason when the email could not be sent', async () => {
    perms.add('INVOICE_SEND')
    route({ '/invoices/i1': one(invoice()) })
    api.post.mockRejectedValue({ response: { data: { message: 'There is no email address on file for this client. Add one and try again' } } })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    fireEvent.click(await screen.findByRole('button', { name: /Email invoice/ }))
    expect((await screen.findByRole('alert')).textContent).toContain('no email address')
    expect(screen.queryByText(/Invoice emailed to/)).toBeNull()
  })

  it('is not offered on a draft, a cancelled invoice, or without permission', async () => {
    perms.add('INVOICE_SEND')
    route({ '/invoices/i1': one(invoice({ status: 'DRAFT' })) })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    await screen.findAllByText('INV-0001')
    expect(screen.queryByRole('button', { name: /Email invoice/ })).toBeNull()
    cleanup()
    route({ '/invoices/i1': one(invoice({ status: 'CANCELLED' })) })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    await screen.findAllByText('INV-0001')
    expect(screen.queryByRole('button', { name: /Email invoice/ })).toBeNull()
    cleanup(); perms.clear()
    route({ '/invoices/i1': one(invoice()) })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    await screen.findAllByText('INV-0001')
    expect(screen.queryByRole('button', { name: /Email invoice/ })).toBeNull()
  })
})

describe('editing a draft', () => {
  it('offers Edit draft on a standard draft invoice to someone who can create invoices', async () => {
    perms.add('INVOICE_CREATE')
    route({ '/invoices/i1': one(invoice({ status: 'DRAFT' })) })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    fireEvent.click(await screen.findByRole('button', { name: /Edit draft/ }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/invoices/i1/edit'))
  })

  it('does not offer it once issued, for a retainer, or without permission', async () => {
    perms.add('INVOICE_CREATE')
    route({ '/invoices/i1': one(invoice()) })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    await screen.findAllByText('INV-0001')
    expect(screen.queryByRole('button', { name: /Edit draft/ })).toBeNull()
    cleanup()
    route({ '/invoices/i1': one(invoice({ status: 'DRAFT', invoiceType: 'RETAINER', committedHours: 10, ratePerHour: 100, hoursConsumed: 0 })) })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    await screen.findAllByText('INV-0001')
    expect(screen.queryByRole('button', { name: /Edit draft/ })).toBeNull()
    cleanup(); perms.clear()
    route({ '/invoices/i1': one(invoice({ status: 'DRAFT' })) })
    renderAt('/invoices/i1', '/invoices/:id', <InvoiceDetailPage />)
    await screen.findAllByText('INV-0001')
    expect(screen.queryByRole('button', { name: /Edit draft/ })).toBeNull()
  })

  it('offers Edit draft on a draft quote only', async () => {
    perms.add('INVOICE_CREATE')
    const quote = (status: string) => one({ id: 'q1', quoteNumber: 'QT-0001', title: 'Job', status, total: 115, subtotal: 100, vatTotal: 15, expiresAt: null,
      createdAt: '2026-11-01T10:00:00Z', customerId: 'c1', lineItems: [{ id: 'l1', description: 'Fee', unit: 'each', quantity: 1, unitPrice: 100, vatRate: 15, lineTotal: 100 }] })
    route({ '/quotes/q1': quote('DRAFT') })
    renderAt('/quotes/q1', '/quotes/:id', <QuoteDetailPage />)
    fireEvent.click(await screen.findByRole('button', { name: /Edit draft/ }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/quotes/q1/edit'))
    cleanup()
    route({ '/quotes/q1': quote('SENT') })
    renderAt('/quotes/q1', '/quotes/:id', <QuoteDetailPage />)
    await screen.findAllByText('QT-0001')
    expect(screen.queryByRole('button', { name: /Edit draft/ })).toBeNull()
  })
})

describe('starting an invoice from the list', () => {
  it('has a New invoice button for people who can create invoices', async () => {
    perms.add('INVOICE_CREATE')
    route({ '/invoices': one({ content: [], totalElements: 0 }) })
    renderAt('/invoices', '/invoices', <InvoicesListPage />)
    fireEvent.click(await screen.findByRole('button', { name: /New invoice/ }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/invoices/new'))
  })
})
