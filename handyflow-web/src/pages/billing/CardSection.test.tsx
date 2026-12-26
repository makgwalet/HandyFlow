import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { CardSection } from './CardSection'

let card: unknown, invoices: unknown[]
beforeEach(() => {
  card = { available: true, method: { id: 'm1', brand: 'visa', last4: '4081' } }
  invoices = [{ id: 'i1', invoice_number: 'HF-INV-2027-0001', due_date: '2027-03-03', balance: '343.85', status: 'SENT' }, { id: 'i2', invoice_number: 'PAID-ONE', due_date: '2027-02-03', balance: '0.00', status: 'PAID' }]
  api.get.mockImplementation((u: string) => Promise.resolve({ data: u.endsWith('/card') ? card : invoices }))
  api.post.mockReset(); api.delete.mockReset().mockResolvedValue({})
})
afterEach(cleanup)

function Where() { return <span data-testid="where">{useLocation().search}</span> }
const show = (at = '/billing') => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}><CardSection /><Where /></MemoryRouter></QueryClientProvider>)

describe('paying by card', () => {
  it('shows nothing while card payments are off', async () => {
    card = { available: false, method: null }; show()
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(screen.queryByLabelText('Pay by card')).toBeNull()
  })
  it('shows only the brand and last four digits, and only unpaid invoices', async () => {
    show()
    expect(await screen.findByText('Saved card: visa ending 4081')).toBeTruthy()
    expect(await screen.findByText(/HF-INV-2027-0001/)).toBeTruthy()
    expect(screen.queryByText(/PAID-ONE/)).toBeNull()
  })
  it('sends whether the person agreed to save the card', async () => {
    api.post.mockResolvedValue({ data: { url: 'javascript:alert(1)' } }); show()   // an address that is not https is never opened
    fireEvent.click(await screen.findByRole('button', { name: 'Pay by card' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/billing/card/session', { invoiceId: 'i1', consent: false }))
  })
  it('coming back asks the server and believes only its answer', async () => {
    api.post.mockResolvedValue({ data: { status: 'FAILED', failure: 'Insufficient Funds' } })
    show('/billing?payment=hf-1&status=success&reference=hf-1')
    expect((await screen.findByRole('status')).textContent).toBe('The payment did not go through: Insufficient Funds.')
    expect(api.post).toHaveBeenCalledTimes(1)
    expect(api.post).toHaveBeenCalledWith('/api/v1/billing/card/payments/hf-1/check')
    expect(screen.getByTestId('where').textContent).toBe('?status=success')
  })
  it('a card can be removed', async () => {
    show(); fireEvent.click(await screen.findByRole('button', { name: 'Remove' }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/billing/card/m1'))
  })
})
