// @vitest-environment jsdom
import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import { CreateInvoicePage, CreateQuotePage, EditInvoicePage, EditQuotePage } from './CreateQuotePage'

afterEach(() => cleanup())
beforeEach(() => { vi.clearAllMocks(); window.scrollTo = vi.fn() })

const one = (row: unknown) => ({ data: { data: row } })
const customers = one({ content: [{ id: 'c1', name: 'Acme Mining' }] })
const registered = one({ vatRegistered: true, ratePercent: 15 })
const notRegistered = one({ vatRegistered: false, ratePercent: 0 })

function route(map: Record<string, unknown>) {
  api.get.mockImplementation((url: string) => {
    for (const [k, v] of Object.entries(map)) if (url.includes(k)) return Promise.resolve(v)
    return Promise.resolve(one([]))
  })
}

function renderAt(path: string, pattern: string, element: React.ReactElement) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  function Where() { return <div data-testid="where">{useLocation().pathname}</div> }
  return render(<QueryClientProvider client={qc}><MemoryRouter initialEntries={[path]}><Where />
    <Routes><Route path={pattern} element={element} /><Route path="*" element={<div>elsewhere</div>} /></Routes></MemoryRouter></QueryClientProvider>)
}

/** Picks the customer, types a title and adds one line. */
async function fillBasics(price = '100', qty = '1') {
  await screen.findByText('Acme Mining')
  fireEvent.change(screen.getAllByRole('combobox')[0], { target: { value: 'c1' } })
  fireEvent.change(screen.getByPlaceholderText(/e\.g\./), { target: { value: 'Gate repair' } })
  fireEvent.click(screen.getByRole('button', { name: /Add blank/ }))
  fireEvent.change(screen.getByLabelText('Line 1 description'), { target: { value: 'Labour' } })
  fireEvent.change(screen.getByLabelText('Line 1 unit price'), { target: { value: price } })
  fireEvent.change(screen.getByLabelText('Line 1 quantity'), { target: { value: qty } })
}

describe('writing a new invoice', () => {
  it('saves the header and every line in one request, then opens the invoice', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    api.post.mockResolvedValue(one({ id: 'new-1' }))
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await fillBasics('100', '2')
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/invoices/new-1'))
    expect(api.post).toHaveBeenCalledTimes(1)
    const [url, body] = api.post.mock.calls[0]
    expect(url).toBe('/api/v1/invoicing/invoices')
    expect(body).toMatchObject({ customerId: 'c1', title: 'Gate repair' })
    expect(body.lines).toEqual([{ catalogueItemId: undefined, description: 'Labour', unit: 'Each', quantity: 2, unitPrice: 100, vatRate: 15 }])
  })

  it('shows the same cents the server will: 3 x 33.33 is 99.99 plus 15.00 VAT', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await fillBasics('33.33', '3')
    expect((await screen.findByLabelText('Line 1 total')).textContent).toMatch(/99[.,]99/)
    expect(screen.getByText(/R 114[.,]99/)).toBeTruthy()
  })

  it('charges no VAT for a company that is not VAT registered', async () => {
    route({ '/crm/customers': customers, '/vat-settings': notRegistered })
    api.post.mockResolvedValue(one({ id: 'new-2' }))
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await fillBasics('100', '1')
    expect(await screen.findByText('No VAT')).toBeTruthy()
    expect(screen.getByText('VAT (not registered)')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][1].lines[0].vatRate).toBe(0)
  })

  it('lets a registered company zero-rate a line', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    api.post.mockResolvedValue(one({ id: 'new-3' }))
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await fillBasics()
    fireEvent.change(await screen.findByLabelText('Line 1 VAT'), { target: { value: 'zero' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][1].lines[0].vatRate).toBe(0)
  })

  it('says what is missing and saves nothing', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await screen.findByText('Acme Mining')
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    expect((await screen.findAllByText('Please select a customer')).length).toBeGreaterThan(0)
    expect(screen.getAllByText('Invoice title is required').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Add at least one line item').length).toBeGreaterThan(0)
    expect(api.post).not.toHaveBeenCalled()
  })

  it('shows what the server said when it refuses, and stays on the page', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    api.post.mockRejectedValue({ response: { data: { message: 'Only a draft invoice can be edited' } } })
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await fillBasics()
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    expect((await screen.findByRole('alert')).textContent).toContain('Only a draft invoice can be edited')
    expect(screen.getByTestId('where').textContent).toBe('/invoices/new')
  })
})

describe('writing a quote', () => {
  it('saves the notes and all lines in one request (they used to be added one by one, and the notes were lost)', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    api.post.mockResolvedValue(one({ id: 'q-9' }))
    renderAt('/quotes/new', '/quotes/new', <CreateQuotePage />)
    await fillBasics()
    fireEvent.change(screen.getByPlaceholderText(/Additional notes/), { target: { value: 'Valid for 14 days' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create quote' }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/quotes/q-9'))
    expect(api.post).toHaveBeenCalledTimes(1)
    expect(api.post.mock.calls[0][0]).toBe('/api/v1/invoicing/quotes')
    expect(api.post.mock.calls[0][1]).toMatchObject({ notes: 'Valid for 14 days', lines: [{ description: 'Labour' }] })
  })
})

describe('the customer reference', () => {
  it('is offered on an invoice and sent with it, but not on a quote', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    api.post.mockResolvedValue(one({ id: 'i-9' }))
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await fillBasics()
    fireEvent.change(screen.getByPlaceholderText('PO 4500123'), { target: { value: ' PO 4500123 ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(1))
    expect(api.post.mock.calls[0][1]).toMatchObject({ customerReference: 'PO 4500123' })
    cleanup()
    route({ '/crm/customers': customers, '/vat-settings': registered })
    renderAt('/quotes/new', '/quotes/new', <CreateQuotePage />)
    await screen.findByPlaceholderText(/Additional notes/)
    expect(screen.queryByPlaceholderText('PO 4500123')).toBeNull()
  })
  it('is loaded back when a draft is edited', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/invoices/i1': one({ id: 'i1', status: 'DRAFT', customerId: 'c1', title: 'T', notes: '', customerReference: 'PO 77', lineItems: [] }) })
    renderAt('/invoices/i1/edit', '/invoices/:id/edit', <EditInvoicePage />)
    expect(await screen.findByDisplayValue('PO 77')).toBeTruthy()
  })
})

describe('a walk-in customer\'s address', () => {
  async function walkinInvoice() {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    api.post.mockResolvedValue(one({ id: 'i-9' }))
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await screen.findByText('Acme Mining')
    fireEvent.click(screen.getByRole('button', { name: /Walk-in client/ }))
    fireEvent.change(screen.getByPlaceholderText('e.g. John Smith'), { target: { value: 'Wendy' } })
    fireEvent.change(screen.getByPlaceholderText(/e\.g\. Gate repair/), { target: { value: 'Gate repair' } })
    fireEvent.click(screen.getByRole('button', { name: /Add blank/ }))
    fireEvent.change(screen.getByLabelText('Line 1 description'), { target: { value: 'Labour' } })
    fireEvent.change(screen.getByLabelText('Line 1 unit price'), { target: { value: '100' } })
  }
  it('is asked for on an invoice and sent with it', async () => {
    await walkinInvoice()
    fireEvent.change(screen.getByPlaceholderText(/12 Main Road/), { target: { value: ' 12 Main Road\nSandton ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(1))
    expect(api.post.mock.calls[0][1]).toMatchObject({ walkinClientName: 'Wendy', walkinClientAddress: '12 Main Road\nSandton' })
  })
  it('is not asked for on a quote', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered })
    renderAt('/quotes/new', '/quotes/new', <CreateQuotePage />)
    await screen.findByText('Acme Mining')
    fireEvent.click(screen.getByRole('button', { name: /Walk-in client/ }))
    await screen.findByPlaceholderText('e.g. John Smith')
    expect(screen.queryByPlaceholderText(/12 Main Road/)).toBeNull()
  })
  it('is loaded back when a walk-in draft is edited', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/invoices/i1': one({ id: 'i1', status: 'DRAFT', customerId: null, walkinClientName: 'Wendy', walkinClientAddress: '12 Main Road', title: 'T', notes: '', lineItems: [] }) })
    renderAt('/invoices/i1/edit', '/invoices/:id/edit', <EditInvoicePage />)
    expect(await screen.findByDisplayValue('12 Main Road')).toBeTruthy()
  })
})

describe('changing a draft', () => {
  const draftInvoice = { id: 'i1', status: 'DRAFT', customerId: 'c1', title: 'Old title', notes: 'Pay in 30 days',
    lineItems: [{ catalogueItemId: null, description: 'Labour', unit: 'hr', quantity: 2, unitPrice: 100, vatRate: 15 }] }

  it('loads the draft, saves it with PUT and goes back to it', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/invoices/i1': one(draftInvoice) })
    api.put.mockResolvedValue(one({ id: 'i1' }))
    renderAt('/invoices/i1/edit', '/invoices/:id/edit', <EditInvoicePage />)
    const title = await screen.findByDisplayValue('Old title')
    expect(screen.getByDisplayValue('Pay in 30 days')).toBeTruthy()
    expect((screen.getByLabelText('Line 1 description') as HTMLInputElement).value).toBe('Labour')
    fireEvent.change(title, { target: { value: 'New title' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/invoices/i1'))
    expect(api.put).toHaveBeenCalledTimes(1)
    expect(api.put.mock.calls[0][0]).toBe('/api/v1/invoicing/invoices/i1')
    expect(api.put.mock.calls[0][1]).toMatchObject({ title: 'New title', notes: 'Pay in 30 days', customerId: 'c1' })
    expect(api.post).not.toHaveBeenCalled()
  })

  it('refuses to edit an invoice that has been issued', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/invoices/i1': one({ ...draftInvoice, status: 'ISSUED' }) })
    renderAt('/invoices/i1/edit', '/invoices/:id/edit', <EditInvoicePage />)
    expect((await screen.findByRole('alert')).textContent).toContain('Only a draft invoice can be edited')
    expect(screen.queryByRole('button', { name: 'Save changes' })).toBeNull()
  })

  it('edits a draft quote the same way', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/quotes/q1': one({ ...draftInvoice, id: 'q1' }) })
    api.put.mockResolvedValue(one({ id: 'q1' }))
    renderAt('/quotes/q1/edit', '/quotes/:id/edit', <EditQuotePage />)
    await screen.findByDisplayValue('Old title')
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(api.put).toHaveBeenCalled())
    expect(api.put.mock.calls[0][0]).toBe('/api/v1/invoicing/quotes/q1')
  })

  it('says so when the draft cannot be loaded', async () => {
    api.get.mockImplementation((url: string) => url.includes('/invoices/i1') ? Promise.reject(new Error('404')) : Promise.resolve(one([])))
    renderAt('/invoices/i1/edit', '/invoices/:id/edit', <EditInvoicePage />)
    expect((await screen.findByRole('alert')).textContent).toContain('could not be loaded')
  })
})

describe('choosing a customer in a large company', () => {
  const cut = one({ content: [{ id: 'c1', name: 'Acme Mining' }], totalElements: 600 })

  it('asks for a short page, says it is cut, and searches on the server as the person types', async () => {
    route({ '/crm/customers': cut, '/vat-settings': registered })
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await screen.findByText('Acme Mining')
    expect(api.get.mock.calls.some(c => String(c[0]) === '/api/v1/crm/customers?size=25&sort=name,asc')).toBe(true)
    expect(screen.getByRole('note').textContent).toBe('Showing the first 1 of 600 customers. Type to narrow the list.')
    fireEvent.change(screen.getByLabelText('Search customers'), { target: { value: 'Zulu' } })
    await waitFor(() => expect(api.get.mock.calls.some(c => String(c[0]).endsWith('&search=Zulu'))).toBe(true))
  })

  it('still shows the customer already on a draft when the list does not include them', async () => {
    const draft = { id: 'i1', status: 'DRAFT', customerId: 'c9', title: 'T', notes: '', lineItems: [] }
    api.get.mockImplementation((url: string) => {
      if (url.includes('/crm/customers/c9')) return Promise.resolve(one({ id: 'c9', name: 'Zulu Traders' }))
      if (url.includes('/crm/customers')) return Promise.resolve(cut)
      if (url.includes('/vat-settings')) return Promise.resolve(registered)
      if (url.includes('/invoices/i1')) return Promise.resolve(one(draft))
      return Promise.resolve(one([]))
    })
    renderAt('/invoices/i1/edit', '/invoices/:id/edit', <EditInvoicePage />)
    expect(await screen.findByText('Zulu Traders')).toBeTruthy()
    expect((screen.getAllByRole('combobox')[0] as HTMLSelectElement).value).toBe('c9')
  })
})

describe('the company\'s default notes', () => {
  const defaults = one({ invoiceNotes: 'Pay by EFT within 30 days.', quoteNotes: 'Valid for 30 days.' })
  const notes = () => screen.getByPlaceholderText(/Additional notes/) as HTMLTextAreaElement

  it('start a new invoice and a new quote with their own wording', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/settings/documents': defaults })
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await waitFor(() => expect(notes().value).toBe('Pay by EFT within 30 days.'))
    cleanup()
    renderAt('/quotes/new', '/quotes/new', <CreateQuotePage />)
    await waitFor(() => expect(notes().value).toBe('Valid for 30 days.'))
  })

  it('are sent with the document, and the person can clear them first', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/settings/documents': defaults })
    api.post.mockResolvedValue(one({ id: 'new-9' }))
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    await waitFor(() => expect(notes().value).toBe('Pay by EFT within 30 days.'))
    await fillBasics()
    fireEvent.change(notes(), { target: { value: '' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create invoice' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(1))
    expect(api.post.mock.calls[0][1].notes ?? '').toBe('')
  })

  it('never replace notes the person has already typed', async () => {
    let release: (v: unknown) => void = () => {}
    api.get.mockImplementation((url: string) => {
      if (url.includes('/settings/documents')) return new Promise(r => { release = r })
      if (url.includes('/vat-settings')) return Promise.resolve(registered)
      if (url.includes('/crm/customers')) return Promise.resolve(customers)
      return Promise.resolve(one([]))
    })
    renderAt('/invoices/new', '/invoices/new', <CreateInvoicePage />)
    fireEvent.change(await screen.findByPlaceholderText(/Additional notes/), { target: { value: 'My own note' } })
    release(defaults)
    await new Promise(r => setTimeout(r, 50))
    expect(notes().value).toBe('My own note')
  })

  it('are not put on a draft that is being changed', async () => {
    route({ '/crm/customers': customers, '/vat-settings': registered, '/settings/documents': defaults,
      '/invoices/d1': one({ id: 'd1', status: 'DRAFT', title: 'T', notes: '', customerId: 'c1', lineItems: [] }) })
    renderAt('/invoices/d1/edit', '/invoices/:id/edit', <EditInvoicePage />)
    await screen.findByDisplayValue('T')
    await new Promise(r => setTimeout(r, 50))
    expect(notes().value).toBe('')
  })
})
