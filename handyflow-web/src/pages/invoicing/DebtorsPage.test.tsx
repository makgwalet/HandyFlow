import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import DebtorsPage from './DebtorsPage'
import { blobText } from './blobText'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

const row = (o: any = {}) => ({ customerId: 'c1', walkinName: null, invoices: 2, current: 100, d30: 0, d60: 0, d90: 0, d90p: 0, total: 100, ...o })
const report = (rows: any[]) => ({ data: { data: {
  asAt: '2026-11-30', rows,
  totals: { customers: rows.length, invoices: 5, current: 100, d30: 50, d60: 0, d90: 0, d90p: 300, total: 450, overdue: 350 },
} } })

function show(rows: any[], fail = false) {
  api.get.mockImplementation(async (url: string) => {
    if (url.startsWith('/api/v1/crm/customers')) return { data: { data: { content: [{ id: 'c1', name: 'Acme Mining' }, { id: 'c2', name: 'Zulu Foods' }] } } }
    if (fail) throw new Error('boom')
    return report(rows)
  })
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><MemoryRouter><DebtorsPage /></MemoryRouter></QueryClientProvider>)
}

describe('DebtorsPage', () => {
  it('lists customers with a link to their account and shows the totals', async () => {
    show([row(), row({ customerId: 'c2', current: 0, d90p: 300, total: 300 })])
    const link = await screen.findByRole('link', { name: 'Acme Mining' })
    expect(link.getAttribute('href')).toBe('/billing/accounts/c1')
    expect(screen.getByText('All customers')).toBeTruthy()
    expect(screen.getByText(/78% of what is owed/)).toBeTruthy()
    expect(screen.getByText(/As at/)).toBeTruthy()
  })
  it('shows a walk-in without a link', async () => {
    show([row({ customerId: null, walkinName: 'Joe Soap' })])
    expect(await screen.findByText('Joe Soap')).toBeTruthy()
    expect(screen.queryByRole('link', { name: 'Joe Soap' })).toBeNull()
  })
  it('narrows to customers with late invoices', async () => {
    show([row(), row({ customerId: 'c2', current: 0, d30: 50, total: 50 })])
    await screen.findByRole('link', { name: 'Zulu Foods' })
    fireEvent.click(screen.getByLabelText(/Only customers with late invoices/))
    expect(screen.queryByRole('link', { name: 'Acme Mining' })).toBeNull()
    expect(screen.getByRole('link', { name: 'Zulu Foods' })).toBeTruthy()
  })
  it('says so when nobody owes anything', async () => {
    show([])
    expect(await screen.findByText('Nobody owes you anything')).toBeTruthy()
  })
  it('offers a retry when the report fails', async () => {
    show([], true)
    expect(await screen.findByRole('alert')).toBeTruthy()
  })
})

describe('DebtorsPage export', () => {
  it('saves a CSV with the customer names', async () => {
    const urls: Blob[] = []
    ;(URL as any).createObjectURL = (b: Blob) => { urls.push(b); return 'blob:x' }
    ;(URL as any).revokeObjectURL = () => {}
    show([row()])
    await screen.findByRole('link', { name: 'Acme Mining' })
    fireEvent.click(screen.getByRole('button', { name: /Export CSV/ }))
    await vi.waitFor(() => expect(urls.length).toBe(1))
    const { text, bom } = await blobText(urls[0])
    expect(text).toContain('Acme Mining,2,100')
    expect(bom).toBe(true)
  })
})
