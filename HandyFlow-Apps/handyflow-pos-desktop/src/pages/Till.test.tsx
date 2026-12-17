import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'

vi.mock('../api/pos', () => ({
  downloadPrices: vi.fn(), lookupBarcode: vi.fn(), priceCart: vi.fn(), receipt: vi.fn(), sell: vi.fn(),
  posSettings: vi.fn(), cardsOn: vi.fn(), searchCustomers: vi.fn(), lookupCard: vi.fn(),
  offlineSettings: vi.fn(), offlineSnapshot: vi.fn(),
}))
import * as api from '../api/pos'
import { Till } from './Till'
import { useSettings } from '../store/settings'
import { useSession } from '../store/session'
import { kv, queue } from '../lib/shared'
import { savePrices } from '../lib/snapshot'
import { saveServerOffline } from '../lib/offlineServer'
import { saveShift } from '../lib/shift'

const mug = { catalogueItemId: 'c1', itemName: 'Mug', sku: 'M1', barcode: '6001', sellingPrice: 115, vatRate: 15, qtyOnHand: 5 }
const m = api as unknown as Record<string, ReturnType<typeof vi.fn>>

function setup(online = true, offline: Partial<ReturnType<typeof useSettings.getState>['settings']['offline']> = {}) {
  const props = { online, markConnection: vi.fn(), onQueued: vi.fn() }
  useSettings.getState().save({ printMode: 'none', offline: { enabled: false, maxSaleValue: null, maxTotalValue: null, maxSales: null, maxSnapshotAgeHours: null, deviceCode: '', ...offline } })
  render(<Till {...props} />)
  return props
}

beforeEach(() => {
  localStorage.clear(); cleanup()
  Object.values(m).forEach((f) => f.mockReset())
  m.downloadPrices.mockResolvedValue({ items: [mug], pricesIncludeVat: true, skipped: 0 })
  m.posSettings.mockResolvedValue({ enforcePriceControl: true, maxDiscountPctWithoutOverride: 10, cashMovements: false, pricesIncludeVat: true })
  m.offlineSettings.mockRejectedValue({ response: { status: 403 } })
  m.cardsOn.mockResolvedValue(true); m.searchCustomers.mockResolvedValue([])
  m.priceCart.mockResolvedValue({ subtotal: 100, discount: 0, vat: 15, total: 115 })
  m.receipt.mockResolvedValue({ tenantName: 'Corner Shop', transactionNumber: 'POS-000042', createdAt: '2026-12-17T10:00:00Z', items: [], totalAmount: 115, paymentMethod: 'CASH' })
  useSession.getState().signIn({ userId: 'u', email: 'a@b.c', name: 'Ann', permissions: ['POS_SELL'] }, 't')
  for (const k of queue.list()) queue.discard(k.id, 'x')
})
afterEach(() => cleanup())

async function addMug() { fireEvent.click(await screen.findByRole('button', { name: /Mug/ })) }

describe('Till', () => {
  it('sells for cash with the server total and the sale id, and shows the number', async () => {
    m.sell.mockResolvedValue({ id: 's1', transactionNumber: 'POS-000042', totalAmount: 115, changeGiven: 35, createdAt: '2026-12-17T10:00:00Z' })
    setup(); await addMug()
    await waitFor(() => expect(screen.getByRole('button', { name: /Charge R 115.00/ })).toBeTruthy())
    fireEvent.change(screen.getByLabelText(/Cash handed over/), { target: { value: '150' } })
    expect(screen.getByRole('status').textContent).toMatch(/Change R 35.00/)
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    await waitFor(() => expect(m.sell).toHaveBeenCalled())
    const [, body, key] = m.sell.mock.calls[0]
    expect(body).toMatchObject({ paymentMethod: 'CASH', amountTendered: 150, paymentRef: null, items: [{ catalogueItemId: 'c1', qty: 1, unitPrice: 115 }] })
    expect(body.clientTransactionId).toBe(key)
    await waitFor(() => expect(screen.getByText(/Sale POS-000042 done/)).toBeTruthy())
  })

  it('refuses a card number in the reference and never calls the server', async () => {
    setup(); await addMug()
    fireEvent.click(screen.getByRole('button', { name: 'Card' }))
    fireEvent.change(screen.getByLabelText(/Approval or reference/), { target: { value: '4111 1111 1111 1111' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/card number/)
    expect(m.sell).not.toHaveBeenCalled()
  })

  it('will not charge cash that is short', async () => {
    setup(); await addMug()
    fireEvent.change(screen.getByLabelText(/Cash handed over/), { target: { value: '100' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/less than the total/)
    expect(m.sell).not.toHaveBeenCalled()
  })

  it('keeps a cash sale on the till when the connection drops, under the same sale id', async () => {
    m.sell.mockRejectedValue({ message: 'Network Error' })
    const props = setup(true, { enabled: true, maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48, deviceCode: 'T1' })
    await addMug()
    fireEvent.change(screen.getByLabelText(/Cash handed over/), { target: { value: '200' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    await waitFor(() => expect(props.onQueued).toHaveBeenCalled())
    const held = queue.list()
    expect(held).toHaveLength(1)
    expect(held[0].number).toBe('OFF-T1-000001'); expect(held[0].id).toBe(m.sell.mock.calls[0][2]); expect(props.markConnection).toHaveBeenCalledWith(false)
  })

  it('says so, and keeps nothing, when the connection drops and offline selling is off', async () => {
    m.sell.mockRejectedValue({ message: 'Network Error' })
    setup(); await addMug()
    fireEvent.change(screen.getByLabelText(/Cash handed over/), { target: { value: '200' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/not certain the sale went through/)
    expect(queue.list()).toHaveLength(0)
  })

  it('offers only cash while offline, and refuses a sale that offline selling does not allow', async () => {
    savePrices(kv, { at: new Date().toISOString(), pricesIncludeVat: true, items: [mug], skipped: 0 })   // downloaded earlier, while online
    setup(false)
    await addMug()
    expect((screen.getByRole('button', { name: 'Card' }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Cash handed over/), { target: { value: '200' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/switched off/)
    expect(m.sell).not.toHaveBeenCalled()
  })

  it('takes a split payment whose parts add up, and sends the legs', async () => {
    m.sell.mockResolvedValue({ id: 's2', transactionNumber: 'POS-000043', totalAmount: 115, changeGiven: 0, createdAt: '2026-12-17T10:00:00Z' })
    setup(); await addMug()
    await waitFor(() => expect(screen.getByRole('button', { name: /Charge R 115.00/ })).toBeTruthy())
    fireEvent.click(screen.getByRole('button', { name: 'Split' }))
    fireEvent.change(screen.getByLabelText('Part 1 amount'), { target: { value: '100' } })
    fireEvent.change(screen.getByLabelText('Part 2 amount'), { target: { value: '10' } })
    fireEvent.change(screen.getByLabelText('Part 2 reference'), { target: { value: 'AUTH77' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/add up to 110.00, not the total 115.00/)
    expect(m.sell).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Last part = rest' }))
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    await waitFor(() => expect(m.sell).toHaveBeenCalled())
    expect(m.sell.mock.calls[0][1]).toMatchObject({ paymentMethod: 'SPLIT', splitPayments: [{ paymentMethod: 'CASH', amount: 100 }, { paymentMethod: 'CARD', amount: 15, paymentRef: 'AUTH77' }] })
  })

  it('will not put a sale on account without a customer', async () => {
    setup(); await addMug()
    fireEvent.click(screen.getByRole('button', { name: 'On account' }))
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/Choose the customer/)
    expect(m.sell).not.toHaveBeenCalled()
  })

  it('caps a cashier at the price-control limit', async () => {
    setup(); await addMug()
    await waitFor(() => expect(m.posSettings).toHaveBeenCalled())
    await new Promise((r) => setTimeout(r, 0))
    fireEvent.change(screen.getByLabelText('Discount percent on Mug'), { target: { value: '15' } })
    expect((await screen.findByRole('alert')).textContent).toMatch(/above 10% needs a supervisor/)
  })

  it('puts a sale on hold and brings it back', async () => {
    setup(); await addMug()
    fireEvent.click(screen.getByRole('button', { name: 'Hold sale' }))
    await waitFor(() => expect(screen.getByText('Scan or pick an item')).toBeTruthy())
    fireEvent.click(screen.getByRole('button', { name: /Held sales \(1\)/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Recall' }))
    await waitFor(() => expect(screen.getByLabelText('Quantity of Mug')).toBeTruthy())
  })

  it('ignores a barcode scan while the till is locked', async () => {
    setup(); await waitFor(() => expect(screen.getByText('Mug')).toBeTruthy())
    useSession.setState({ locked: true })
    for (const ch of '6001234567890') fireEvent.keyDown(window, { key: ch })
    fireEvent.keyDown(window, { key: 'Enter' })
    expect(m.lookupBarcode).not.toHaveBeenCalled()
    useSession.setState({ locked: false })
  })

  it('works to the server\'s offline limits, not the till\'s own, once they are known', async () => {
    savePrices(kv, { at: new Date().toISOString(), pricesIncludeVat: true, items: [mug], skipped: 0 })
    saveServerOffline(kv, { enabled: true, ready: true, maxSaleValue: 100, maxTotalValue: 1000, maxSales: 5, maxSnapshotAgeHours: 48, priceTolerancePct: null, maxClockSkewMinutes: null })
    setup(false, { enabled: true, deviceCode: 'TILL1', maxSaleValue: 5000, maxTotalValue: 50000, maxSales: 50, maxSnapshotAgeHours: 500 })
    await addMug()
    fireEvent.change(screen.getByLabelText(/Cash handed over/), { target: { value: '200' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/more than the offline limit for one sale/)
    expect(queue.list()).toHaveLength(0)
  })

  it('shows the last known stock offline and warns, without blocking the sale, when the cart is more than that', async () => {
    savePrices(kv, { at: new Date().toISOString(), pricesIncludeVat: true, items: [{ ...mug, qtyOnHand: 1 }], skipped: 0 })
    setup(false)
    expect(await screen.findByText(/^Stock 1 at /)).toBeTruthy()
    await addMug(); fireEvent.click(screen.getByRole('button', { name: 'More Mug' }))
    expect((await screen.findByText(/Stock may be short: 1 at/)).textContent).toMatch(/The sale still goes ahead/)
    expect((screen.getByRole('button', { name: /Charge/ }) as HTMLButtonElement).disabled).toBe(false)
  })

  it('notes the shift the till knew to be open on an offline sale, outside the sale body', async () => {
    savePrices(kv, { at: new Date().toISOString(), pricesIncludeVat: true, items: [mug], skipped: 0 }); saveShift(kv, 'sess-9')
    setup(false, { enabled: true, deviceCode: 'TILL1', maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48 })
    await addMug()
    fireEvent.change(screen.getByLabelText(/Cash handed over/), { target: { value: '200' } })
    fireEvent.click(screen.getByRole('button', { name: /Charge/ }))
    await waitFor(() => expect(queue.list()).toHaveLength(1))
    expect(queue.list()[0].shiftId).toBe('sess-9'); expect(queue.list()[0].body).not.toHaveProperty('shiftId')
  })
})
