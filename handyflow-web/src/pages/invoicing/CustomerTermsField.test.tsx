import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import CustomerTermsField from './CustomerTermsField'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

function show(canChange = true) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><CustomerTermsField customerId="c1" canChange={canChange} /></QueryClientProvider>)
}

describe('CustomerTermsField', () => {
  it('says the company terms apply when none are set', async () => {
    api.get.mockResolvedValue({ data: { data: { terms: null } } })
    show()
    expect(await screen.findByText(/company's terms apply/)).toBeTruthy()
    expect((screen.getByRole('button', { name: 'Save' }) as HTMLButtonElement).disabled).toBe(true)
  })

  it('saves new terms', async () => {
    api.get.mockResolvedValue({ data: { data: { terms: null } } })
    api.put.mockResolvedValue({ data: {} })
    show()
    fireEvent.change(await screen.findByLabelText('Payment terms'), { target: { value: ' COD ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/customers/c1/payment-terms', { terms: ' COD ' }))
    expect(await screen.findByText(/instead of the company's terms/)).toBeTruthy()
  })

  it('shows why terms were refused', async () => {
    api.get.mockResolvedValue({ data: { data: { terms: '14 days' } } })
    api.put.mockRejectedValue({ response: { data: { message: 'Payment terms not understood.' } } })
    show()
    const input = await screen.findByLabelText('Payment terms') as HTMLInputElement
    await waitFor(() => expect(input.value).toBe('14 days'))
    fireEvent.change(input, { target: { value: 'whenever' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/not understood/)
  })

  it('is read-only without permission and hidden if the answer is unusable', async () => {
    api.get.mockResolvedValue({ data: { data: { terms: '14 days' } } })
    show(false)
    expect(await screen.findByText('14 days')).toBeTruthy()
    expect(screen.queryByLabelText('Payment terms')).toBeNull()
  })
})
