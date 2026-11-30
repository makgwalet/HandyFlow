import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
const perm = vi.hoisted(() => ({ create: true }))
vi.mock('../../hooks/usePermission', () => ({ usePermission: (p: string) => (p === 'INVOICE_CREATE' ? perm.create : true) }))

import RetainerOveragePanel from './RetainerOveragePanel'

afterEach(() => cleanup())
beforeEach(() => { vi.clearAllMocks(); perm.create = true })

const view = (o: any = {}) => ({ retainerId: 'r1', committed: 40, consumed: 45.5, billed: 0, unbilled: 5.5, ratePerHour: 250, amountExVat: 1375, problem: null, invoices: [], ...o })
const show = (v: any) => {
  api.get.mockResolvedValue({ data: { data: v } })
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  function Where() { return <div data-testid="where">{useLocation().pathname}</div> }
  return render(<QueryClientProvider client={qc}><MemoryRouter initialEntries={['/invoices/r1']}><Where /><Routes>
    <Route path="/invoices/r1" element={<RetainerOveragePanel invoiceId="r1" />} /><Route path="*" element={<div />} />
  </Routes></MemoryRouter></QueryClientProvider>)
}

describe('RetainerOveragePanel', () => {
  it('says how many hours are unbilled and what they come to', async () => {
    show(view())
    expect(await screen.findByText(/5\.5h used beyond the commitment and not billed/)).toBeTruthy()
    expect(screen.getByText(/before VAT at/)).toBeTruthy()
  })
  it('drafts the invoice and opens it', async () => {
    api.post.mockResolvedValue({ data: { data: { id: 'new-1' } } })
    show(view())
    fireEvent.click(await screen.findByRole('button', { name: 'Create a draft for 5.5 extra hours' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/invoices/r1/overage-invoice'))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/invoices/new-1'))
  })
  it('shows what the server said when it refuses', async () => {
    api.post.mockRejectedValue({ response: { data: { message: 'No hours over the commitment are waiting to be billed.' } } })
    show(view())
    fireEvent.click(await screen.findByRole('button', { name: /Create a draft/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/No hours over/)
  })
  it('gives no button to someone who cannot create invoices', async () => {
    perm.create = false
    show(view())
    await screen.findByText(/5\.5h used/)
    expect(screen.queryByRole('button')).toBeNull()
  })
  it('explains why there is no button, instead of hiding the hours', async () => {
    show(view({ problem: 'Issue the retainer invoice first.' }))
    expect(await screen.findByText(/Issue the retainer invoice first/)).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
  })
  it('lists the overage invoices already made and links to them', async () => {
    show(view({ unbilled: 0, billed: 5.5, invoices: [{ invoiceId: 'o1', invoiceNumber: 'FPS-INV-00050', status: 'PARTIALLY_PAID', hours: 5.5, total: 1581.25 }] }))
    const link = await screen.findByRole('link', { name: 'FPS-INV-00050' })
    expect(link.getAttribute('href')).toBe('/invoices/o1')
    expect(screen.getByText(/partially paid/)).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
  })
  it('shows nothing when no hours are over and no invoice was made', async () => {
    show(view({ unbilled: 0, consumed: 30 }))
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByLabelText('Hours over the retainer')).toBeNull()
    expect(screen.queryByRole('button')).toBeNull()
  })
})
