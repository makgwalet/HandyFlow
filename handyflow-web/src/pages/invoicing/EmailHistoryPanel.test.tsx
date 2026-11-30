import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import EmailHistoryPanel from './EmailHistoryPanel'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

const item = (o: any = {}) => ({ id: 'e1', kind: 'REMINDER', to: 'a@b.co', subject: 'Reminder: Invoice INV-1 is overdue', status: 'SENT', attempts: 1, lastError: null,
  createdAt: '2026-11-20T08:00:00Z', sentAt: '2026-11-20T08:01:00Z', ...o })

function show(canRetryEmails = true) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><EmailHistoryPanel docType="invoices" docId="i1" canRetryEmails={canRetryEmails} /></QueryClientProvider>)
}

describe('EmailHistoryPanel', () => {
  it('shows nothing when no email was sent', async () => {
    api.get.mockResolvedValue({ data: { data: [] } })
    const { container } = show()
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(container.textContent).toBe('')
  })

  it('ignores an answer that is not a list', async () => {
    api.get.mockResolvedValue({ data: { data: { content: [] } } })
    const { container } = show()
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(container.textContent).toBe('')
  })

  it('lists emails, flags the undelivered one and retries it', async () => {
    api.get.mockResolvedValue({ data: { data: [item(), item({ id: 'e2', kind: 'RECEIPT', status: 'FAILED', attempts: 5, lastError: 'Mailbox full', subject: 'Payment received' })] } })
    api.post.mockResolvedValue({ data: {} })
    show()
    expect(await screen.findByText('Emails · 1 not delivered')).toBeTruthy()
    expect(screen.getByText(/Overdue reminder/)).toBeTruthy()
    expect(screen.getByText('Sent')).toBeTruthy()
    expect(screen.getByText('To a@b.co · Mailbox full')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Try again: Payment received' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/emails/e2/retry'))
  })

  it('does not offer a retry to someone who cannot send', async () => {
    api.get.mockResolvedValue({ data: { data: [item({ status: 'FAILED', lastError: 'x' })] } })
    show(false)
    await screen.findByText('Not delivered')
    expect(screen.queryByRole('button', { name: /Try again/ })).toBeNull()
  })

  it('reports a bounce, and lets the address be used again', async () => {
    api.get.mockResolvedValue({ data: { data: [item({ id: 'e1' }), item({ id: 'e3', subject: 'Receipt', bouncedAt: '2026-11-21T08:00:00Z', bounceReason: '550 no such user' })] } })
    api.post.mockResolvedValue({ data: {} })
    show()
    expect(await screen.findByText('Emails · 1 not delivered')).toBeTruthy()
    expect(screen.getByText('Bounced')).toBeTruthy()
    expect(screen.getByText('To a@b.co · 550 no such user')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Report bounce: Reminder: Invoice INV-1 is overdue' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/emails/bounces', expect.objectContaining({ email: 'a@b.co', kind: 'HARD' })))
    fireEvent.click(screen.getByRole('button', { name: 'Allow emails again: Receipt' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/emails/bounces/clear', { email: 'a@b.co' }))
  })

  it('hides both bounce buttons from someone who cannot send', async () => {
    api.get.mockResolvedValue({ data: { data: [item(), item({ id: 'e3', bouncedAt: '2026-11-21T08:00:00Z' })] } })
    show(false)
    await screen.findByText('Bounced')
    expect(screen.queryByRole('button', { name: /Report bounce|Allow emails again/ })).toBeNull()
  })
})
