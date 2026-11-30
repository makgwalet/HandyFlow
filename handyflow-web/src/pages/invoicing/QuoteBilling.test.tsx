import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import { InvoicePartDialog, QuoteBillingPanel } from './QuoteBillingPanel'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())
const wrap = (ui: any) => render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider></MemoryRouter>)
const none = { billedPercent: 0, remainingPercent: 100, invoices: [] }
const part = { billedPercent: 30, remainingPercent: 70, invoices: [{ invoiceId: 'i1', invoiceNumber: 'INV-1', percent: 30, total: 460, status: 'ISSUED' }] }

describe('InvoicePartDialog', () => {
  it('suggests a 30% deposit, shows about what it comes to, and sends the percentage', async () => {
    api.post.mockResolvedValue({ data: { data: 'inv9' } })
    const onDone = vi.fn()
    wrap(<InvoicePartDialog quoteId="q1" quoteNumber="Q-1" quoteTotal={1533.33} billing={none} onClose={() => {}} onDone={onDone} />)
    const d = screen.getByRole('dialog')
    expect(within(d).getByText('Invoice a deposit')).toBeTruthy()
    expect((within(d).getByLabelText('Percentage of the quote') as HTMLInputElement).value).toBe('30')
    expect(within(d).getByText(/about R\s?460[.,]00/)).toBeTruthy()
    fireEvent.click(within(d).getByRole('button', { name: 'Create invoice' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/quotes/q1/convert-to-invoice', { percent: 30 }))
    await waitFor(() => expect(onDone).toHaveBeenCalledWith('inv9'))
  })
  it('does not send more than what is left', () => {
    wrap(<InvoicePartDialog quoteId="q1" quoteNumber="Q-1" quoteTotal={1000} billing={part} onClose={() => {}} onDone={() => {}} />)
    const d = screen.getByRole('dialog')
    expect(within(d).getByText('Invoice another part')).toBeTruthy()
    fireEvent.change(within(d).getByLabelText('Percentage of the quote'), { target: { value: '80' } })
    fireEvent.click(within(d).getByRole('button', { name: 'Create invoice' }))
    expect(within(d).getByText(/Only 70% of this quote is left/)).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
  it('shows what the server refused', async () => {
    api.post.mockRejectedValue({ response: { data: { message: 'This quote has already been invoiced in full' } } })
    wrap(<InvoicePartDialog quoteId="q1" quoteNumber="Q-1" quoteTotal={1000} billing={none} onClose={() => {}} onDone={() => {}} />)
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    expect(await screen.findByText(/already been invoiced in full/)).toBeTruthy()
  })
})

describe('QuoteBillingPanel', () => {
  it('lists the invoices made so far and what is left', () => {
    wrap(<QuoteBillingPanel billing={part} />)
    expect(screen.getByRole('link', { name: 'INV-1' })).toBeTruthy()
    expect(screen.getByText(/70% is still to invoice/)).toBeTruthy()
  })
  it('shows nothing when nothing was invoiced in parts', () => {
    wrap(<QuoteBillingPanel billing={none} />)
    expect(screen.queryByLabelText('Invoiced in parts')).toBeNull()
  })
})
