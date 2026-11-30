import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
const perms = new Set<string>()
vi.mock('../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.has(p) }))

import InvoiceDetailPage from './InvoiceDetailPage'
import ApprovalSection from '../settings/ApprovalSection'

afterEach(() => cleanup())
beforeEach(() => { vi.clearAllMocks(); perms.clear() })
const one = (row: unknown) => ({ data: { data: row } })
const client = () => new QueryClient({ defaultOptions: { queries: { retry: false } } })
const draft = (o: any = {}) => ({ id: 'i1', invoiceNumber: 'INV-0001', customerId: 'c1', status: 'DRAFT', issuedAt: null, dueDate: null, subtotal: 21739.13, vatTotal: 3260.87,
  total: 25000, amountPaid: 0, lineItems: [{ id: 'l1', description: 'Site fee', quantity: 1, unitPrice: 21739.13, vatRate: 15, lineTotal: 21739.13 }], createdAt: new Date().toISOString(),
  invoiceType: 'STANDARD', recurringScheduleId: null, committedHours: null, ratePerHour: null, hoursConsumed: null, walkinClientName: null, ...o })

function openDraft(approval: unknown, inv = draft()) {
  api.get.mockImplementation((url: string) => {
    if (url.endsWith('/approval')) return Promise.resolve(one(approval))
    if (url.includes('/invoicing/invoices/i1')) return Promise.resolve(one(inv))
    if (url.includes('/crm/customers/c1')) return Promise.resolve(one({ name: 'Acme Mining', email: 'ap@acme.test' }))
    return Promise.resolve(one([]))
  })
  render(<QueryClientProvider client={client()}><MemoryRouter initialEntries={['/invoices/i1']}><Routes><Route path="/invoices/:id" element={<InvoiceDetailPage />} /></Routes></MemoryRouter></QueryClientProvider>)
}
const waiting = { status: 'PENDING', total: 25000, requestedBy: 'u1' }

describe('a large draft invoice', () => {
  it('says it was sent for approval after Issue, and stays a draft', async () => {
    perms.add('INVOICE_CREATE')
    api.post.mockResolvedValue({ data: { message: 'Invoices from R 10,000.00 need someone else to approve them before they are issued. It has been sent for approval.', data: draft() } })
    openDraft(null)
    fireEvent.click(await screen.findByRole('button', { name: 'Issue invoice' }))
    expect(await screen.findByText(/sent for approval/)).toBeTruthy()
  })
  it('shows who can act the waiting banner and approves in one step', async () => {
    perms.add('INVOICE_APPROVE'); api.post.mockResolvedValue({ data: {} })
    openDraft(waiting)
    expect(await screen.findByText(/Waiting for approval/)).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Approve and issue' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/invoices/i1/approval/approve', {}))
  })
  it('does not show the approve buttons to someone without the right', async () => {
    openDraft(waiting)
    expect(await screen.findByText(/Waiting for approval/)).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Approve and issue' })).toBeNull()
  })
  it('asks for a reason before refusing', async () => {
    perms.add('INVOICE_APPROVE'); api.post.mockResolvedValue({ data: {} })
    openDraft(waiting)
    fireEvent.click(await screen.findByRole('button', { name: 'Do not approve' }))
    const d = screen.getByRole('dialog')
    fireEvent.change(within(d).getByLabelText('Reason'), { target: { value: 'no' } })
    fireEvent.click(within(d).getByRole('button', { name: 'Do not approve' }))
    expect(within(d).getByText(/at least 5 characters/)).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    fireEvent.change(within(d).getByLabelText('Reason'), { target: { value: 'Price is wrong' } })
    fireEvent.click(within(d).getByRole('button', { name: 'Do not approve' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/invoices/i1/approval/reject', { reason: 'Price is wrong' }))
  })
  it('explains a refusal', async () => {
    openDraft({ status: 'REJECTED', total: 25000, reason: 'Price is wrong' })
    expect(await screen.findByText(/Not approved: Price is wrong/)).toBeTruthy()
  })
})

describe('ApprovalSection', () => {
  const wrap = () => render(<QueryClientProvider client={client()}><ApprovalSection /></QueryClientProvider>)
  it('saves a limit and clears it', async () => {
    api.get.mockResolvedValue(one({ threshold: null })); api.put.mockResolvedValue(one({ threshold: 10000 }))
    wrap()
    const box = await screen.findByLabelText('Approval limit')
    fireEvent.change(box, { target: { value: '10000' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save approval limit' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/settings/approval', { threshold: 10000 }))
    expect(await screen.findByText(/Larger invoices now wait for approval/)).toBeTruthy()
    api.put.mockResolvedValue(one({ threshold: null }))
    fireEvent.change(screen.getByLabelText('Approval limit'), { target: { value: '' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save approval limit' }))
    await waitFor(() => expect(api.put).toHaveBeenLastCalledWith('/api/v1/invoicing/settings/approval', { threshold: null }))
  })
  it('does not send nonsense', async () => {
    api.get.mockResolvedValue(one({ threshold: 5000 }))
    wrap()
    fireEvent.change(await screen.findByLabelText('Approval limit'), { target: { value: 'abc' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save approval limit' }))
    expect(screen.getByRole('alert').textContent).toMatch(/at most two decimals/)
    expect(api.put).not.toHaveBeenCalled()
  })
})
