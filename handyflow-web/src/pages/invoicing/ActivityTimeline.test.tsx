import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import ActivityTimeline from './ActivityTimeline'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

const ev = (o: any = {}) => ({ at: '2026-11-03T12:05:00Z', kind: 'PAYMENT', title: 'Payment received', detail: 'RC-0007 · bank transfer', amount: 500, tone: 'good', ...o })

function show() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><ActivityTimeline invoiceId="i1" fallback={<p>simple steps</p>} /></QueryClientProvider>)
}

describe('ActivityTimeline', () => {
  it('shows the simple steps while there is nothing to list', async () => {
    api.get.mockResolvedValue({ data: { data: [] } })
    show()
    await waitFor(() => expect(api.get).toHaveBeenCalledWith('/api/v1/invoicing/invoices/i1/activity'))
    expect(screen.getByText('simple steps')).toBeTruthy()
  })

  it('falls back when the answer is not a list', async () => {
    api.get.mockResolvedValue({ data: { data: { oops: true } } })
    show()
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(screen.getByText('simple steps')).toBeTruthy()
  })

  it('lists what happened with amounts and times', async () => {
    api.get.mockResolvedValue({ data: { data: [ev(), ev({ at: '2026-11-01T08:00:00Z', kind: 'ISSUED', title: 'Issued to the customer', detail: null, amount: null, tone: 'info' })] } })
    show()
    expect(await screen.findByText(/Payment received/)).toBeTruthy()
    expect(screen.getByText(/3 Nov 2026,\s*14:05 · RC-0007 · bank transfer/)).toBeTruthy()
    expect(screen.getByText(/Issued to the customer/)).toBeTruthy()
    expect(screen.queryByText('simple steps')).toBeNull()
  })

  it('shows the latest six and the rest on request', async () => {
    api.get.mockResolvedValue({ data: { data: Array.from({ length: 8 }, (_, i) => ev({ at: `2026-11-0${i + 1}T08:00:00Z`, title: `Step ${i + 1}`, amount: null })) } })
    show()
    expect(await screen.findByText(/Step 8/)).toBeTruthy()
    expect(screen.queryByText(/Step 1$/)).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Show all 8' }))
    expect(await screen.findByText(/Step 1$/)).toBeTruthy()
  })
})
