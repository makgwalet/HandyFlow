import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { currencyError, moneyIn, randOf, rateOfText, readCurrencies, readView, suggestedRate } from './currency.logic'
import { emptyForm, blankLine, formErrors, formFromDocument, toPayload, DEFAULT_TREATMENT } from './document.logic'
import { ForeignCurrencyNote } from './ForeignCurrencyNote'
import { apiClient } from '../../api/client'

vi.mock('../../api/client')

describe('currency logic', () => {
  it('reads a rate with up to six decimals and nothing else', () => {
    expect(rateOfText('18.5')).toBe(18.5)
    expect(rateOfText('0.000001')).toBe(0.000001)
    expect(rateOfText('0')).toBeNull()
    expect(rateOfText('-1')).toBeNull()
    expect(rateOfText('1.1234567')).toBeNull()
    expect(rateOfText('abc')).toBeNull()
    expect(rateOfText(undefined)).toBeNull()
  })
  it('needs a rate only for a foreign currency', () => {
    expect(currencyError(undefined, '')).toBeNull()
    expect(currencyError('USD', '')).toContain('exchange rate')
    expect(currencyError('USD', '18.5')).toBeNull()
  })
  it('writes money in the currency and converts to rand', () => {
    expect(moneyIn('USD', 1234.5)).toMatch(/^USD 1\s234[.,]50$/)
    expect(moneyIn('USD', -5)).toMatch(/^−USD 5/)
    expect(randOf(100, 18.555)).toBe(1855.5)
  })
  it('reads tolerant shapes', () => {
    expect(readCurrencies(undefined)).toEqual({ supported: [], lastRates: {} })
    expect(readCurrencies({ supported: ['USD', 1], lastRates: { USD: 18.5, EUR: 'x' } })).toEqual({ supported: ['USD'], lastRates: { USD: 18.5 } })
    expect(readView(null)).toBeNull()
    expect(readView({})).toBeNull()
    expect(readView({ currency: 'USD', rate: 18, foreignTotal: 10, lines: [{ id: 'a', foreignUnitPrice: 5 }] })?.lines[0].foreignUnitPrice).toBe(5)
    expect(suggestedRate({ supported: [], lastRates: { USD: 18.5 } }, 'USD')).toBe('18.5')
    expect(suggestedRate(undefined, 'USD')).toBe('')
  })
})

describe('the form with a currency', () => {
  const base = () => ({ ...emptyForm(), customerId: 'c', title: 't', lines: [{ ...blankLine(), description: 'x' }] })
  it('rejects a foreign currency without a rate', () => {
    expect(formErrors('invoice', { ...base(), currency: 'USD', exchangeRate: '' }).currency).toBeTruthy()
    expect(formErrors('invoice', { ...base(), currency: 'USD', exchangeRate: '18.5' }).currency).toBeUndefined()
    expect(formErrors('invoice', base()).currency).toBeUndefined()
  })
  it('sends the currency and rate, or neither for rand', () => {
    const p = toPayload({ ...base(), currency: 'USD', exchangeRate: '18.5' }, DEFAULT_TREATMENT)
    expect(p.currency).toBe('USD'); expect(p.exchangeRate).toBe(18.5)
    const r = toPayload({ ...base(), currency: undefined, exchangeRate: '18.5' }, DEFAULT_TREATMENT)
    expect(r.currency).toBeUndefined(); expect(r.exchangeRate).toBeUndefined()
  })
  it('loads the foreign prices into a saved draft', () => {
    const f = formFromDocument(
      { customerId: 'c', lineItems: [{ description: 'a', quantity: 1, unitPrice: 185 }] },
      { currency: 'USD', rate: 18.5, foreignSubtotal: 10, foreignVat: 1.5, foreignTotal: 11.5, lines: [{ id: 'l', foreignUnitPrice: 10, foreignLineTotal: 10 }] })
    expect(f.currency).toBe('USD'); expect(f.exchangeRate).toBe('18.5'); expect(f.lines[0].unitPrice).toBe('10')
    expect(formFromDocument({ customerId: 'c', lineItems: [{ description: 'a', quantity: 1, unitPrice: 185 }] }).lines[0].unitPrice).toBe('185')
  })
})

describe('ForeignCurrencyNote', () => {
  beforeEach(() => { vi.mocked(apiClient.get).mockReset() })
  const wrap = () => render(<QueryClientProvider client={new QueryClient()}><ForeignCurrencyNote kind="invoices" id="i1" /></QueryClientProvider>)
  it('says nothing for a rand document', async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: null } })
    wrap()
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByRole('note')).toBeNull()
  })
  it('shows the currency, rate and totals', async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { currency: 'USD', rate: 18.5, foreignSubtotal: 100, foreignVat: 15, foreignTotal: 115, lines: [] } } })
    wrap()
    expect((await screen.findByRole('note')).textContent).toContain('USD')
    expect(screen.getByRole('note').textContent).toContain('18.5')
  })
})
