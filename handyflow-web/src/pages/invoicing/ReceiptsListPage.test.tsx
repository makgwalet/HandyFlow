import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import ReceiptsListPage from './ReceiptsListPage'
import { blobText } from './blobText'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

const row = (o: any = {}) => ({ id: 'r1', receiptNumber: 'RC-0001', customerId: 'c1', kind: 'PAYMENT', amount: 1000, allocated: 700, unused: 300, receivedOn: '2026-11-20', method: 'EFT', reference: 'REF9', ...o })
const page = (rows: any[], o: any = {}) => ({ data: { data: { rows, total: rows.length, summary: { count: rows.length, received: 1000, allocated: 700, unused: 300 }, ...o } } })

function show() {
  api.get.mockImplementation(async (url: string) => {
    if (url.startsWith('/api/v1/crm/customers')) return { data: { data: { content: [{ id: 'c1', name: 'Acme Mining' }] } } }
    return page([row()])
  })
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><MemoryRouter><ReceiptsListPage /></MemoryRouter></QueryClientProvider>)
}

describe('ReceiptsListPage', () => {
  it('lists receipts with the customer, what was used and what is left', async () => {
    show()
    expect(await screen.findByText('RC-0001')).toBeTruthy()
    expect(await screen.findByText('Acme Mining')).toBeTruthy()
    expect(screen.getByText('REF9')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Acme Mining' }).getAttribute('href')).toBe('/billing/accounts/c1')
    expect(screen.getByText(/Credit still unused/)).toBeTruthy()
  })

  it('asks the server again when a filter changes', async () => {
    show()
    await screen.findByText('RC-0001')
    fireEvent.click(screen.getByRole('button', { name: /Payments/ }))
    await waitFor(() => expect(api.get.mock.calls.some(c => String(c[0]).includes('/receipts?') && String(c[0]).includes('kind=PAYMENT'))).toBe(true))
    fireEvent.click(screen.getByLabelText(/Only receipts with credit left/))
    await waitFor(() => expect(api.get.mock.calls.some(c => String(c[0]).includes('unusedOnly=true'))).toBe(true))
  })

  it('says so when nothing matches', async () => {
    api.get.mockImplementation(async (url: string) => url.startsWith('/api/v1/crm') ? { data: { data: { content: [] } } } : page([], { total: 0, summary: { count: 0, received: 0, allocated: 0, unused: 0 } }))
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(<QueryClientProvider client={qc}><MemoryRouter><ReceiptsListPage /></MemoryRouter></QueryClientProvider>)
    expect(await screen.findByText('No receipts match')).toBeTruthy()
  })
})

describe('ReceiptsListPage export', () => {
  it('reads every page with the same filters and saves them', async () => {
    const urls: Blob[] = []
    ;(URL as any).createObjectURL = (b: Blob) => { urls.push(b); return 'blob:x' }
    ;(URL as any).revokeObjectURL = () => {}
    show()
    await screen.findByText('RC-0001')
    fireEvent.click(screen.getByRole('button', { name: /Export CSV/ }))
    await waitFor(() => expect(urls.length).toBe(1))
    expect(api.get.mock.calls.some(c => String(c[0]).includes('size=200'))).toBe(true)
    expect((await blobText(urls[0])).text).toContain('RC-0001,Acme Mining,Payment,EFT,REF9')
  })
})
