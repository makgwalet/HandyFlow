import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import * as sample from './account.fixtures'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { RegisterPage } from './RegisterPage'

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><RegisterPage /></MemoryRouter></QueryClientProvider>)
const type = (label: RegExp, value: string) => fireEvent.change(screen.getByLabelText(label, { selector: 'input,select' }), { target: { value } })
const press = (name: RegExp) => fireEvent.click(screen.getByRole('button', { name }))
const you = () => { type(/name and surname/, 'Thandi Mokoena'); type(/Work email/, ' thandi@zeta.co.za '); type(/^Password/, 'long enough'); type(/Business name/, 'Zeta Fuels'); press(/^Continue/) }
const business = async (size = 'Only me') => { type(await screen.findByLabelText(/kind of business/).then(() => /kind of business/), 'FUEL'); fireEvent.click(screen.getByLabelText(size)); type(/Phone number/, ' 011 555 0100 '); press(/^Continue/) }
let optionsAnswer: () => Promise<unknown>

beforeEach(() => {
  window.scrollTo = vi.fn() as never
  api.get.mockReset(); api.post.mockReset()
  optionsAnswer = async () => ({ data: sample.options })
  api.get.mockImplementation((url: string) => url.includes('onboarding/options') ? optionsAnswer() : url.includes('billing/modules') ? Promise.resolve({ data: sample.modules }) : Promise.reject(new Error(url)))
  api.post.mockReturnValue(new Promise(() => {}))
})
afterEach(cleanup)

describe('RegisterPage', () => {
  it('asks four things first and says what is missing', async () => {
    show()
    expect(await screen.findByText(/Free for 30 days/)).toBeTruthy()
    expect(screen.getAllByRole('textbox')).toHaveLength(3)   // the password box is not a textbox to a screen reader
    press(/^Continue/)
    for (const words of ['Enter your name.', /Enter your email address/, 'Use at least 8 characters.', 'Enter the name of your business.']) expect(screen.getByText(words)).toBeTruthy()
    expect(screen.queryByText(/slug/i)).toBeNull()
  })

  it('suggests by kind of business, ticks nothing, and allows three', async () => {
    show(); you(); await business()
    const often = within(screen.getByRole('group', { name: /Often used: fuel station/ }))
    expect(often.getAllByRole('checkbox').map(c => c.closest('label')!.querySelector('strong')!.textContent)).toEqual(['Fuel', 'Fleet'])   // "gone" is not sold any more
    expect(screen.getByText(/^R 599 a month excl. VAT after the trial$/)).toBeTruthy()
    expect(screen.getByText(/Customers, Catalogue and Invoices come with every module/)).toBeTruthy()
    for (const c of screen.getAllByRole('checkbox')) expect((c as HTMLInputElement).checked).toBe(false)

    press(/Show all 3 other modules/)
    expect(screen.queryByText('Payables')).toBeNull()
    expect(screen.getByText('Price to be confirmed')).toBeTruthy()
    for (const n of [/^Fuel/, /^Fleet/, /^HR/]) fireEvent.click(screen.getByRole('checkbox', { name: n }))
    expect((screen.getByRole('checkbox', { name: /^POS/ }) as HTMLInputElement).disabled).toBe(true)
    fireEvent.click(screen.getByRole('checkbox', { name: /^HR/ }))
    expect((screen.getByRole('checkbox', { name: /^POS/ }) as HTMLInputElement).disabled).toBe(false)
  })

  it('shows the whole list at once when nothing is suggested for the kind of business, and says Free only for what is free on purpose', async () => {
    optionsAnswer = async () => ({ data: { ...sample.options, businessTypes: sample.options.businessTypes.map(t => ({ ...t, suggested: [] })) } })
    show(); you(); await business()
    expect(screen.queryByRole('group', { name: /Often used/ })).toBeNull()
    expect(within(screen.getByRole('group', { name: 'All modules' })).getAllByRole('checkbox').length).toBeGreaterThan(3)
    expect(screen.queryByRole('button', { name: /Show all/ })).toBeNull()
    expect(screen.queryByText('Free')).toBeNull()
  })

  it('sends what was asked, the versions that were shown and only the news that was ticked (M2, H13)', async () => {
    show(); you(); await business('2–10')
    fireEvent.click(screen.getByRole('checkbox', { name: /^Fuel/ }))
    press(/Start free trial/)
    expect(await screen.findByText(/You need to accept both/)).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('checkbox', { name: /I accept the/ }))
    fireEvent.click(screen.getByRole('checkbox', { name: /offers by SMS/ }))
    press(/Start free trial/)
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0]).toEqual(['/api/v1/onboarding/registrations', { fullName: 'Thandi Mokoena', email: 'thandi@zeta.co.za', password: 'long enough', businessName: 'Zeta Fuels', phone: '011 555 0100', businessType: 'FUEL', sizeBand: '2-10', moduleKeys: ['fuel'], acceptedDocuments: ['d-terms', 'd-privacy'], marketing: { SMS: true } }])
  })

  it('offers help to a large company and lets it carry on', async () => {
    show(); you(); type(await screen.findByLabelText(/kind of business/).then(() => /kind of business/), 'FUEL')
    fireEvent.click(screen.getByLabelText('More than 250'))
    expect(screen.getByText(/we can help with the setup/)).toBeTruthy()
    press(/^Continue/)
    expect(screen.getByRole('heading', { name: /What do you want to try/ })).toBeTruthy()
  })

  it('points to signing in when the address is known, and asks again when the documents changed', async () => {
    api.post.mockRejectedValueOnce({ response: { status: 409, data: { errorCode: 'ACCOUNT_EXISTS', message: 'There is already a company with this email address.' } } }).mockRejectedValueOnce({ response: { status: 409, data: { errorCode: 'VERSION_CONFLICT', message: 'The terms have changed.' } } })
    show(); you(); await business()
    fireEvent.click(screen.getByRole('checkbox', { name: /I accept the/ })); press(/Start free trial/)
    expect(await screen.findByRole('link', { name: 'Go to sign in' })).toBeTruthy()
    press(/Start free trial/)
    expect(await screen.findByText('The terms have changed.')).toBeTruthy()
    await waitFor(() => expect((screen.getByRole('checkbox', { name: /I accept the/ }) as HTMLInputElement).checked).toBe(false))
  })

  it('does not go on without the questions, and offers to try again', async () => {
    optionsAnswer = async () => { throw new Error('down') }
    show(); you()
    expect(await screen.findByText(/could not be loaded/)).toBeTruthy()
    expect((screen.getByRole('button', { name: /^Continue/ }) as HTMLButtonElement).disabled).toBe(true)
    optionsAnswer = async () => ({ data: sample.options })
    press(/Try again/)
    expect(await screen.findByLabelText(/kind of business/)).toBeTruthy()
  })
})
