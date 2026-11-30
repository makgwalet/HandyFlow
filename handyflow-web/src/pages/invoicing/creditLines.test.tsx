import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import { CreditNoteDialog } from './dialogs'
import { creditLinesError, creditableQty, remainingByLine } from './billing.logic'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const lines: any[] = [
  { id: 'a', description: 'Paint', quantity: 4, unitPrice: 100, vatRate: 15, lineTotal: 400 },
  { id: 'b', description: 'Labour', quantity: 2, unitPrice: 100, vatRate: 15, lineTotal: 200 }]
const invoice: any = { id: 'i1', invoiceNumber: 'INV-1', total: 690, lineItems: lines }

describe('credit line helpers', () => {
  it('reads the server list and ignores anything odd', () => {
    expect(remainingByLine([{ lineItemId: 'a', credited: 3, remaining: 1 }])).toEqual({ a: 1 })
    expect(remainingByLine({ id: 'i1' })).toEqual({})
    expect(remainingByLine(undefined)).toEqual({})
  })
  it('limits a line to what is left, and to the invoiced quantity when nothing is known', () => {
    expect(creditableQty(lines[0], { a: 1 })).toBe(1)
    expect(creditableQty(lines[0], {})).toBe(4)
    expect(creditableQty(lines[0])).toBe(4)
  })
  it('explains a line that is already credited', () => {
    expect(creditLinesError('Damaged', lines, { a: '2' }, { a: 1 })).toMatch(/only 1 is left to credit/)
    expect(creditLinesError('Damaged', lines, { a: '1' }, { a: 0 })).toMatch(/already been credited in full/)
    expect(creditLinesError('Damaged', lines, { a: '1' }, { a: 1 })).toBeNull()
    expect(creditLinesError('Damaged', lines, { a: '5' })).toMatch(/invoiced for 4/)
  })
})

describe('CreditNoteDialog with credited lines', () => {
  const open = () => { api.get.mockResolvedValue({ data: { data: [
    { lineItemId: 'a', description: 'Paint', invoiced: 4, credited: 3, remaining: 1 }, { lineItemId: 'b', description: 'Labour', invoiced: 2, credited: 2, remaining: 0 }] } })
    wrap(<CreditNoteDialog invoice={invoice} onClose={() => {}} />) }

  it('shows what is left and locks a line that is fully credited', async () => {
    open()
    const d = screen.getByRole('dialog')
    fireEvent.click(within(d).getByRole('button', { name: 'Invoice lines' }))
    expect(await within(d).findByText(/1 left to credit/)).toBeTruthy()
    expect(within(d).getByText(/already credited in full/)).toBeTruthy()
    expect((within(d).getByLabelText('Quantity to credit: Labour') as HTMLInputElement).disabled).toBe(true)
    expect((within(d).getByLabelText('Quantity to credit: Paint') as HTMLInputElement).max).toBe('1')
  })

  it('does not send more than what is left', async () => {
    open()
    const d = screen.getByRole('dialog')
    fireEvent.click(within(d).getByRole('button', { name: 'Invoice lines' }))
    await within(d).findByText(/1 left to credit/)
    fireEvent.change(within(d).getByLabelText('Reason'), { target: { value: 'Damaged' } })
    fireEvent.change(within(d).getByLabelText('Quantity to credit: Paint'), { target: { value: '2' } })
    fireEvent.click(within(d).getByRole('button', { name: 'Issue credit note' }))
    expect(await within(d).findByText(/only 1 is left to credit/)).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
})
