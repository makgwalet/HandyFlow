// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import ClientCustomerLink from './ClientCustomerLink'

const get = vi.fn()
const post = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))

function renderIt(onLinked = vi.fn()) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(<QueryClientProvider client={qc}><ClientCustomerLink clientId="c1" onLinked={onLinked} /></QueryClientProvider>)
  return onLinked
}

describe('ClientCustomerLink', () => {
  afterEach(cleanup)
  beforeEach(() => { get.mockReset(); post.mockReset(); get.mockResolvedValue({ data: { data: [{ id: 'k1', name: 'Mokoena Trading' }, { id: 'k2', name: 'Dlamini Farms' }] } }) })

  it('adds the client to CRM as a new customer', async () => {
    post.mockResolvedValue({ data: { data: { customerId: 'k9', customerName: 'Mokoena Trading' } } })
    const done = renderIt()
    fireEvent.click(screen.getByRole('button', { name: 'Add to CRM as a new customer' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/compliance-services/clients/c1/crm-customer/create', {}))
    await waitFor(() => expect(done).toHaveBeenCalled())
  })

  it('links to the customer that was picked, and not before one is picked', async () => {
    post.mockResolvedValue({ data: { data: {} } })
    const done = renderIt()
    await screen.findByRole('option', { name: 'Dlamini Farms' })
    const link = screen.getByRole('button', { name: 'Link' }) as HTMLButtonElement
    expect(link.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Existing customer'), { target: { value: 'k2' } })
    fireEvent.click(link)
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/compliance-services/clients/c1/crm-customer/link', { customerId: 'k2' }))
    await waitFor(() => expect(done).toHaveBeenCalled())
  })

  it('shows the reason when CRM already has that customer, and does not report it as linked', async () => {
    post.mockRejectedValue({ response: { data: { message: "A customer with email 'a@b.co.za' already exists. Link this client to that customer instead." } } })
    const done = renderIt()
    fireEvent.click(screen.getByRole('button', { name: 'Add to CRM as a new customer' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/Link this client to that customer instead/)
    expect(done).not.toHaveBeenCalled()
  })
})
