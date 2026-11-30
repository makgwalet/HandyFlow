import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import CustomerReminderToggle from './CustomerReminderToggle'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

function show(canChange = true) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><CustomerReminderToggle customerId="c1" canChange={canChange} /></QueryClientProvider>)
}

describe('CustomerReminderToggle', () => {
  it('stops reminders for a customer who gets them', async () => {
    api.get.mockResolvedValue({ data: { data: { optedOut: false } } })
    api.put.mockResolvedValue({ data: {} })
    show()
    fireEvent.click(await screen.findByRole('button', { name: 'Stop reminders' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/customers/c1/reminders', { optedOut: true }))
    expect(await screen.findByRole('button', { name: 'Resume reminders' })).toBeTruthy()
    expect(screen.getByText(/not sent overdue reminder emails/)).toBeTruthy()
  })

  it('resumes reminders for a customer who was left out', async () => {
    api.get.mockResolvedValue({ data: { data: { optedOut: true } } })
    api.put.mockResolvedValue({ data: {} })
    show()
    fireEvent.click(await screen.findByRole('button', { name: 'Resume reminders' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/customers/c1/reminders', { optedOut: false }))
  })

  it('only describes the state to someone who cannot change it', async () => {
    api.get.mockResolvedValue({ data: { data: { optedOut: true } } })
    show(false)
    await screen.findByText(/not sent overdue reminder emails/)
    expect(screen.queryByRole('button')).toBeNull()
  })

  it('shows nothing when the answer is not understood', async () => {
    api.get.mockResolvedValue({ data: { data: { content: [] } } })
    const { container } = show()
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(container.textContent).toBe('')
  })

  it('shows the reason when the change fails', async () => {
    api.get.mockResolvedValue({ data: { data: { optedOut: false } } })
    api.put.mockRejectedValue({ response: { data: { message: 'Not allowed' } } })
    show()
    fireEvent.click(await screen.findByRole('button', { name: 'Stop reminders' }))
    expect((await screen.findByRole('alert')).textContent).toBe('Not allowed')
  })
})
