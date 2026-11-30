import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import CustomerPriceListField from './CustomerPriceListField'
import { CreateQuotePage } from './CreateQuotePage'

afterEach(() => cleanup())
beforeEach(() => { vi.clearAllMocks(); window.scrollTo = vi.fn() })
const one = (row: unknown) => ({ data: { data: row } })
const lists = [{ id: 'r', name: 'Retail', defaultList: true }, { id: 't', name: 'Trade', defaultList: false }]
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>)

describe('CustomerPriceListField', () => {
  const setup = (assignment: unknown) => api.get.mockImplementation(async (url: string) => url.endsWith('/price-lists') ? one(lists) : one(assignment))

  it('saves the chosen list and can go back to the normal prices', async () => {
    setup(null); api.put.mockResolvedValue(one({}))
    wrap(<CustomerPriceListField customerId="c1" canChange />)
    const sel = await screen.findByLabelText('Price list')
    expect(screen.getByText(/normal prices apply/)).toBeTruthy()
    fireEvent.change(sel, { target: { value: 't' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/customers/c1/price-list', { priceListId: 't' }))
  })
  it('shows the list in use and sends null to remove it', async () => {
    setup({ priceListId: 't', name: 'Trade' }); api.put.mockResolvedValue(one(null))
    wrap(<CustomerPriceListField customerId="c1" canChange />)
    expect(await screen.findByText(/start from the Trade prices/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText('Price list'), { target: { value: '' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/customers/c1/price-list', { priceListId: null }))
  })
  it('shows nothing when the company has only the default list', async () => {
    api.get.mockImplementation(async (url: string) => url.endsWith('/price-lists') ? one([lists[0]]) : one(null))
    const { container } = wrap(<CustomerPriceListField customerId="c1" canChange />)
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(container.querySelector('section')).toBeNull()
  })
  it('only reads for someone who cannot change it', async () => {
    setup({ priceListId: 't', name: 'Trade' })
    wrap(<CustomerPriceListField customerId="c1" canChange={false} />)
    expect(await screen.findByText('Trade')).toBeTruthy()
    expect(screen.queryByLabelText('Price list')).toBeNull()
  })
})

describe('quote editor for a customer on a price list', () => {
  it("adds a catalogue item at the customer's price", async () => {
    api.get.mockImplementation(async (url: string) => {
      if (url.includes('/crm/customers')) return one({ content: [{ id: 'c1', name: 'Acme Mining' }] })
      if (url.includes('/vat-settings')) return one({ vatRegistered: true, ratePercent: 15 })
      if (url.includes('/customers/c1/price-list')) return one({ priceListId: 't', name: 'Trade' })
      if (url.includes('/catalogue/items')) return one([{ id: 'i1', name: 'Paint', unit: 'Each', defaultPrice: 100, vatRate: 15, categoryName: null }])
      return one([])
    })
    api.post.mockImplementation(async (url: string) => url.endsWith('/item-prices') ? one([{ itemId: 'i1', price: 80, onList: true }]) : one({}))
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={['/quotes/new']}>
      <Routes><Route path="/quotes/new" element={<CreateQuotePage />} /></Routes></MemoryRouter></QueryClientProvider>)
    await screen.findByText('Acme Mining')
    fireEvent.change(screen.getAllByRole('combobox')[0], { target: { value: 'c1' } })
    fireEvent.click(await screen.findByRole('button', { name: /Search catalogue/ }))
    expect(await screen.findByText('Trade price')).toBeTruthy()
    expect(screen.getByText(/R\s?80[.,]00/)).toBeTruthy()
    fireEvent.click(screen.getByText('Paint'))
    expect((await screen.findByLabelText('Line 1 unit price') as HTMLInputElement).value).toBe('80')
  })
})
