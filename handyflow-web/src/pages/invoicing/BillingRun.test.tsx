import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { blankRunLine, formProblem, perInvoiceTotal, readResult, summary, toBody, type RunForm } from './billingRun.logic'
import BillingRunPanel from './BillingRunPanel'
import { apiClient } from '../../api/client'

vi.mock('../../api/client')

const form = (p: Partial<RunForm> = {}): RunForm => ({ title: 'Retainer {month}', notes: '', issue: false, customerIds: ['a'], lines: [{ ...blankRunLine(), description: 'Hosting', unitPrice: '100' }], ...p })

describe('billing run logic', () => {
  it('finds what is wrong', () => {
    expect(formProblem(form())).toBeNull()
    expect(formProblem(form({ title: ' ' }))).toBeTruthy()
    expect(formProblem(form({ customerIds: [] }))).toBeTruthy()
    expect(formProblem(form({ lines: [] }))).toBeTruthy()
    expect(formProblem(form({ lines: [{ ...blankRunLine(), description: '' }] }))).toContain('Line 1')
    expect(formProblem(form({ lines: [{ ...blankRunLine(), description: 'x', quantity: '0' }] }))).toContain('quantity')
    expect(formProblem(form({ customerIds: Array.from({ length: 201 }, (_, i) => String(i)) }))).toBeTruthy()
  })
  it('adds up one invoice', () => {
    const f = form({ lines: [{ ...blankRunLine(), description: 'a', quantity: '2', unitPrice: '100' }, { ...blankRunLine(), description: 'b', unitPrice: '50', vat: 'zero' }] })
    expect(perInvoiceTotal(f)).toEqual({ subtotal: 250, total: 280 })
  })
  it('builds the request body', () => {
    const b = toBody('k', form({ notes: ' hi ' }))
    expect(b.runKey).toBe('k'); expect(b.notes).toBe('hi'); expect(b.lines[0]).toMatchObject({ description: 'Hosting', quantity: 1, unitPrice: 100, vatRate: 15 })
    expect(toBody('k', form()).notes).toBeUndefined()
  })
  it('reads and words the result', () => {
    expect(readResult(null)).toBeNull()
    const r = readResult({ runId: 'r', repeated: true, requested: 3, created: 2, issued: 1, held: 1, failed: 1, items: [{ customerId: 'a', status: 'FAILED', error: 'x' }] })!
    expect(r.items[0].error).toBe('x')
    expect(summary(r)).toBe('This run had already happened. 2 invoices created, 1 issued, 1 waiting for approval, 1 not created.')
  })
})

describe('BillingRunPanel', () => {
  beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.post).mockReset() })
  afterEach(cleanup)
  const wrap = () => render(<QueryClientProvider client={new QueryClient()}><BillingRunPanel /></QueryClientProvider>)
  async function fill() {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { content: [{ id: 'c1', name: 'Acme' }], totalElements: 1 } } })
    wrap()
    fireEvent.click(screen.getByText('Billing run'))
    fireEvent.change(screen.getByLabelText('Run title'), { target: { value: 'Retainer {month}' } })
    fireEvent.change(screen.getByLabelText('Line 1 description'), { target: { value: 'Hosting' } })
    fireEvent.click(await screen.findByLabelText('Acme'))
  }
  it('asks twice, then runs and shows each customer', async () => {
    vi.mocked(apiClient.post).mockResolvedValue({ data: { data: { runId: 'r', repeated: false, requested: 1, created: 1, issued: 0, held: 0, failed: 0, items: [{ customerId: 'c1', customerName: 'Acme', invoiceId: 'i', status: 'DRAFT', error: null }] } } })
    await fill()
    fireEvent.click(screen.getByText('Create 1 invoice'))
    expect(apiClient.post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText('Yes, start'))
    expect(await screen.findByText('1 invoice created.')).toBeTruthy()
    expect(screen.getByText('Draft created')).toBeTruthy()
    const call = vi.mocked(apiClient.post).mock.calls[0]
    expect(call[0]).toBe('/api/v1/invoicing/billing-runs')
    expect((call[1] as { runKey: string }).runKey).toMatch(/^[0-9a-f-]{36}$/)
  })
  it('sends the same key when a run is retried after an error', async () => {
    vi.mocked(apiClient.post).mockRejectedValueOnce({ response: { data: { message: 'Down' } } }).mockRejectedValueOnce({ response: { data: { message: 'Down' } } })
    await fill()
    fireEvent.click(screen.getByText('Create 1 invoice')); fireEvent.click(screen.getByText('Yes, start'))
    expect((await screen.findByRole('alert')).textContent).toContain('Down')
    fireEvent.click(screen.getByText('Yes, start'))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledTimes(2))
    const keys = vi.mocked(apiClient.post).mock.calls.map(c => (c[1] as { runKey: string }).runKey)
    expect(keys[0]).toBe(keys[1])
  })
  it('will not start with nobody chosen', () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { content: [], totalElements: 0 } } })
    wrap(); fireEvent.click(screen.getByText('Billing run'))
    expect((screen.getByText('Create 0 invoices') as HTMLButtonElement).disabled).toBe(true)
  })
})
