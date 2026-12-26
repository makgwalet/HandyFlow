import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { RegisterPage } from './RegisterPage'

const entry = (key: string, monthlyPrice: number, more = {}) => ({ key, name: key, shortName: key.charAt(0).toUpperCase() + key.slice(1), summary: '', description: '', icon: 'Car', colour: 'SKY', category: 'INDUSTRY', kind: 'SOLD', atSignup: true, monthlyPrice, trialDays: 30, ...more })
const free = { kind: 'CORE', category: 'OPERATIONS' }
const show = () => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><RegisterPage /></MemoryRouter></QueryClientProvider>)
const click = (name: RegExp) => fireEvent.click(screen.getByRole('button', { name }))
const type = (placeholder: string, value: string) => fireEvent.change(screen.getByPlaceholderText(placeholder), { target: { value } })

function toModules(plan: RegExp) {
  fireEvent.click(screen.getByText(plan)); click(/^Continue/)
  type('Zeta Earthmoving (Pty) Ltd', 'Zeta Plant'); type('+27 11 555 0100', ' 011 555 0100 '); click(/^Continue/)
}

beforeEach(() => { api.get.mockReset(); api.post.mockReset(); api.get.mockResolvedValue({ data: [entry('crm', 0, { ...free, shortName: 'Customers' }), entry('catalogue', 0, free), entry('invoicing', 199, { ...free, shortName: 'Invoices' }), entry('fleet', 299), entry('security', 349), entry('warehousing', 699, { atSignup: false }), entry('ap', 0, { kind: 'SERVICE' })] }) })
afterEach(cleanup)

describe('RegisterPage', () => {
  it('shows the prices and trial length the server gives, and only modules it still sells', async () => {
    show()
    expect(await screen.findByText(/Start a free 30-day pilot/)).toBeTruthy()
    expect(api.get).toHaveBeenCalledWith('/api/v1/billing/modules')
    toModules(/Start a free 30-day pilot/)
    expect(screen.getByText('R 299/mo excl. VAT after trial')).toBeTruthy()   // Fleet; the page used to say 199
    expect(screen.getByText('R 349/mo excl. VAT after trial')).toBeTruthy()   // Security; it used to say 299
    expect(screen.queryByText('Clinic')).toBeNull(); expect(screen.queryByText('Warehousing')).toBeNull(); expect(screen.queryByText('Ap')).toBeNull()
    expect(document.body.textContent).toMatch(/Customers, Catalogue and Invoices are always free/)   // the names come from the catalogue
    expect(document.body.textContent).not.toMatch(/60/)
  })

  it('keeps the core modules free whatever the price list says', async () => {
    show(); await screen.findByText(/30-day pilot/)
    toModules(/full module access/)
    expect(screen.getAllByText('Included free')).toHaveLength(3)
    expect(screen.queryByText(/R 199/)).toBeNull()
  })

  it('does not let anyone go on without prices, and offers to try again', async () => {
    api.get.mockRejectedValueOnce(new Error('down'))
    show(); toModules(/full module access/)
    expect(await screen.findByText(/could not be loaded/)).toBeTruthy()
    expect((screen.getByRole('button', { name: /Continue with/ }) as HTMLButtonElement).disabled).toBe(true)
    click(/Try again/)
    await waitFor(() => expect((screen.getByRole('button', { name: /Continue with/ }) as HTMLButtonElement).disabled).toBe(false))
  })

  it('sends the phone number (M2)', async () => {
    api.post.mockReturnValue(new Promise(() => {}))
    show(); await screen.findByText(/30-day pilot/)
    toModules(/Start a free 30-day pilot/)
    fireEvent.click(screen.getByText('Fleet')); click(/^Continue/)
    type('Jane', 'Thandi'); type('Dlamini', 'Mokoena'); type('jane@company.co.za', 't@zeta.co.za')
    type('At least 8 characters', 'long enough'); type('Re-enter your password', 'long enough')
    fireEvent.click(screen.getByText(/I agree to HandyFlow/)); click(/Start free pilot/)
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][1]).toMatchObject({ phone: '011 555 0100', slug: 'zeta-plant', moduleKeys: ['crm', 'catalogue', 'invoicing', 'fleet'] })
  })

  it('modules are buttons that a keyboard can use, none is chosen beforehand, and the free ones cannot be unchosen', async () => {
    show(); await screen.findByText(/30-day pilot/); toModules(/full module access/)
    const fleet = screen.getByRole('button', { name: /^Fleet/ })
    expect(screen.getAllByRole('button', { pressed: false })).toHaveLength(2); expect(screen.queryAllByRole('button', { pressed: true })).toHaveLength(0)
    expect(screen.queryByRole('button', { name: /^Customers/ })).toBeNull()
    fireEvent.click(fleet); expect(fleet.getAttribute('aria-pressed')).toBe('true'); expect(screen.getByText('R 299/mo')).toBeTruthy()
  })
})
