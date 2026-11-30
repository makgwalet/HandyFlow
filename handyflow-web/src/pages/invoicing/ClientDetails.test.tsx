import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import ClientDetailsDialog from './ClientDetailsDialog'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())
const show = (onClose = vi.fn()) => {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <ClientDetailsDialog invoiceId="i1" invoiceNumber="INV-1" current={{ walkin: true, name: 'Biggie', address: '', vatNumber: '' }} onClose={onClose} /></QueryClientProvider>)
  return onClose
}

describe('ClientDetailsDialog', () => {
  it('saves address and VAT number', async () => {
    api.put.mockResolvedValue({ data: { data: {} } })
    const onClose = show()
    fireEvent.change(screen.getByLabelText('Address'), { target: { value: '12 Main Road\nSandton' } })
    fireEvent.change(screen.getByLabelText(/VAT number/), { target: { value: '4123 456 789' } })
    fireEvent.click(screen.getByText('Save details'))
    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/invoices/i1/client-details', { address: '12 Main Road\nSandton', vatNumber: '4123456789' })
  })
  it('refuses a bad VAT number without calling the server', () => {
    show()
    fireEvent.change(screen.getByLabelText(/VAT number/), { target: { value: '123' } })
    fireEvent.click(screen.getByText('Save details'))
    expect(screen.getByText(/starts with 4/, { selector: 'div,p,span' })).toBeTruthy()
    expect(api.put).not.toHaveBeenCalled()
  })
  it('shows the server message when saving fails', async () => {
    api.put.mockRejectedValue({ response: { data: { message: 'A cancelled invoice cannot be changed' } } })
    show()
    fireEvent.click(screen.getByText('Save details'))
    await screen.findByText('A cancelled invoice cannot be changed')
  })
})
