import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import OpeningDebtorsSection from '../settings/OpeningDebtorsSection'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())
const csv = 'Customer,Invoice Number,Invoice Date,Amount\nAcme,INV-1,2026-03-31,100\n'
const file = (t: string) => { const f = new File([t], 'd.csv', { type: 'text/csv' }); (f as any).text = () => Promise.resolve(t); return f }
const line = (o: any = {}) => ({ line: 2, customer: 'Acme', invoiceNumber: 'INV-1', invoiceDate: '2026-03-31', dueDate: '2026-03-31', amount: 100, problem: null, ...o })

describe('OpeningDebtorsSection', () => {
  it('previews then imports', async () => {
    api.post.mockImplementation((url: string) => url.endsWith('/preview')
      ? Promise.resolve({ data: { data: { lines: [line()], problems: 0, total: 100, canImport: true } } })
      : Promise.resolve({ data: { data: { invoices: 1, total: 100 } } }))
    render(<OpeningDebtorsSection />)
    fireEvent.change(screen.getByLabelText('Opening debtors file'), { target: { files: [file(csv)] } })
    await screen.findByText(/All rows are fine/)
    fireEvent.click(screen.getByText('Import 1 invoices'))
    await screen.findByText('Imported 1 invoices.')
    expect(api.post.mock.calls[1][1].rows[0].invoiceNumber).toBe('INV-1')
  })
  it('blocks the import when a row has a problem', async () => {
    api.post.mockResolvedValue({ data: { data: { lines: [line({ problem: 'No customer called "Acme"' })], problems: 1, total: 100, canImport: false } } })
    render(<OpeningDebtorsSection />)
    fireEvent.change(screen.getByLabelText('Opening debtors file'), { target: { files: [file(csv)] } })
    await screen.findByText(/No customer called/)
    expect((screen.getByText('Import 1 invoices') as HTMLButtonElement).disabled).toBe(true)
  })
  it('shows a header error without calling the server', async () => {
    render(<OpeningDebtorsSection />)
    fireEvent.change(screen.getByLabelText('Opening debtors file'), { target: { files: [file('Customer,Amount\nA,1')] } })
    await waitFor(() => expect(screen.getByRole('alert').textContent).toContain('invoice number'))
    expect(api.post).not.toHaveBeenCalled()
  })
})
