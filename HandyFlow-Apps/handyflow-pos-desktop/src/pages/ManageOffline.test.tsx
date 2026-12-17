import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'

vi.mock('../api/pos', () => ({ offlineSettings: vi.fn(), saveOfflineSettings: vi.fn(), offlineDevices: vi.fn(), registerOfflineDevice: vi.fn(), revokeOfflineDevice: vi.fn(), offlineExceptions: vi.fn(), dismissOfflineException: vi.fn(), postOfflineException: vi.fn() }))
import * as api from '../api/pos'
import { ManageOffline } from './ManageOffline'
import { useSession } from '../store/session'
const m = api as unknown as Record<string, ReturnType<typeof vi.fn>>

const settings = { enabled: false, ready: false, maxSaleValue: null, maxTotalValue: null, maxSales: null, maxSnapshotAgeHours: null, priceTolerancePct: null, maxClockSkewMinutes: null }
const as = (...p: string[]) => useSession.getState().signIn({ userId: 'u', email: 'a@b.c', name: 'Ann', permissions: p }, 't')
beforeEach(() => {
  cleanup(); Object.values(m).forEach((f) => f.mockReset())
  m.offlineSettings.mockResolvedValue(settings); m.offlineDevices.mockResolvedValue([]); m.offlineExceptions.mockResolvedValue([])
})
afterEach(cleanup)

describe('ManageOffline limits', () => {
  it('saves the limits an administrator typed, as numbers', async () => {
    as('POS_READ', 'POS_MANAGE', 'POS_ADMIN'); m.saveOfflineSettings.mockResolvedValue({ ...settings, enabled: true, ready: true })
    render(<ManageOffline online />)
    await screen.findByLabelText(/Most one offline sale/)
    fireEvent.change(screen.getByLabelText(/Most one offline sale/), { target: { value: '500' } })
    fireEvent.change(screen.getByLabelText(/Most one till may hold unsent/), { target: { value: '2000' } })
    fireEvent.change(screen.getByLabelText(/Most unsent sales/), { target: { value: '10' } })
    fireEvent.change(screen.getByLabelText(/How old a till/), { target: { value: '48' } })
    fireEvent.click(screen.getByLabelText(/Allow offline selling/))
    fireEvent.click(screen.getByRole('button', { name: 'Save limits' }))
    await waitFor(() => expect(m.saveOfflineSettings).toHaveBeenCalled())
    expect(m.saveOfflineSettings.mock.calls[0][0]).toEqual({ enabled: true, maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48, priceTolerancePct: null, maxClockSkewMinutes: null })
  })
  it('will not send a switch-on with a limit missing', async () => {
    as('POS_READ', 'POS_ADMIN'); render(<ManageOffline online />)
    await screen.findByLabelText(/Most one offline sale/)
    fireEvent.click(screen.getByLabelText(/Allow offline selling/)); fireEvent.click(screen.getByRole('button', { name: 'Save limits' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/all four limits/); expect(m.saveOfflineSettings).not.toHaveBeenCalled()
  })
  it('shows the limits read-only to someone who cannot administer, and offers no tills to a non-manager', async () => {
    as('POS_READ'); render(<ManageOffline online />)
    const f = (await screen.findByLabelText(/Most one offline sale/)) as HTMLInputElement
    expect(f.closest('fieldset')?.disabled).toBe(true)
    expect(screen.getByText(/Tills and held sales are for managers/)).toBeTruthy(); expect(m.offlineDevices).not.toHaveBeenCalled()
  })
})

describe('ManageOffline tills', () => {
  const till = { id: 'd1', clientDeviceId: 'till-abc', code: 'TL1', name: 'Front', tillId: null, registeredAt: '2026-12-17T08:00:00Z', lastSyncAt: null, revoked: false, revokedAt: null, revokedReason: null }
  it('registers a till with the code in capitals, and lists it', async () => {
    as('POS_READ', 'POS_MANAGE', 'POS_ADMIN'); m.registerOfflineDevice.mockResolvedValue(till)
    render(<ManageOffline online />)
    fireEvent.change(await screen.findByLabelText('Till id'), { target: { value: ' till-abc ' } })
    fireEvent.change(screen.getByLabelText(/Short code/), { target: { value: 'tl1' } })
    fireEvent.click(screen.getByRole('button', { name: 'Register' }))
    await waitFor(() => expect(m.registerOfflineDevice).toHaveBeenCalledWith({ clientDeviceId: 'till-abc', code: 'TL1', name: null, tillId: null }))
  })
  it('stops a till only with a reason', async () => {
    as('POS_READ', 'POS_MANAGE', 'POS_ADMIN'); m.offlineDevices.mockResolvedValue([till]); m.revokeOfflineDevice.mockResolvedValue({ ...till, revoked: true })
    render(<ManageOffline online />)
    fireEvent.click(await screen.findByRole('button', { name: 'Stop' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/reason/); expect(m.revokeOfflineDevice).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('Reason for stopping TL1'), { target: { value: 'Till stolen' } }); fireEvent.click(screen.getByRole('button', { name: 'Stop' }))
    await waitFor(() => expect(m.revokeOfflineDevice).toHaveBeenCalledWith('d1', 'Till stolen'))
  })
  it('does not let a manager who is not an administrator register or stop tills', async () => {
    as('POS_READ', 'POS_MANAGE'); m.offlineDevices.mockResolvedValue([till])
    render(<ManageOffline online />)
    await screen.findByText('TL1')
    expect(screen.queryByRole('button', { name: 'Stop' })).toBeNull(); expect(screen.queryByRole('button', { name: 'Register' })).toBeNull()
  })
})

describe('ManageOffline held sales', () => {
  const held = { id: 'e1', clientTransactionId: 'sale-1', result: 'EXCEPTION', reason: 'The price is not the current price.', localNumber: 'OFF-TL1-000007', soldAt: null, receivedAt: '2026-12-17T10:00:00Z', deviceId: 'd1',
    payload: JSON.stringify({ items: [{ itemName: 'Mug', qty: 2, unitPrice: 49.9 }] }), stockNote: null, saleId: null }
  const short = { ...held, id: 'e2', result: 'ACCEPTED', reason: null, localNumber: 'OFF-TL1-000008', payload: null, stockNote: "Insufficient stock for 'Mug'", saleId: 's1' }
  it('lists a held sale with its reason and items, and a stock-short sale as saved', async () => {
    as('POS_READ', 'POS_MANAGE'); m.offlineExceptions.mockResolvedValue([held, short])
    render(<ManageOffline online />)
    expect(await screen.findByText(/Held, not saved/)).toBeTruthy(); expect(screen.getByText(/Saved, stock was short/)).toBeTruthy()
    expect(screen.getByText('The price is not the current price.')).toBeTruthy(); expect(screen.getByText(/Insufficient stock for 'Mug'/)).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Show items' })); expect(screen.getByText(/2 × Mug at R 49.90/)).toBeTruthy()
  })
  it('records a decision only with a note, and says plainly that nothing else changes', async () => {
    as('POS_READ', 'POS_MANAGE'); m.offlineExceptions.mockResolvedValue([held]); m.dismissOfflineException.mockResolvedValue({})
    render(<ManageOffline online />)
    const card = (await screen.findByText(/OFF-TL1-000007/)).closest('.card') as HTMLElement
    fireEvent.click(within(card).getByRole('button', { name: 'Record decision' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/Say what was done/); expect(m.dismissOfflineException).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('Note for OFF-TL1-000007'), { target: { value: 'Re-entered as POS-100' } }); fireEvent.click(within(card).getByRole('button', { name: 'Record decision' }))
    await waitFor(() => expect(m.dismissOfflineException).toHaveBeenCalledWith('e1', 'Re-entered as POS-100'))
    expect(screen.getByText(/does not change a sale or stock/)).toBeTruthy()
  })
  it('says when nothing needs a decision, and shows a failed load in words', async () => {
    as('POS_READ', 'POS_MANAGE'); render(<ManageOffline online />)
    expect(await screen.findByText('Nothing needs a decision.')).toBeTruthy()
    cleanup(); m.offlineExceptions.mockRejectedValue({ response: { data: { message: 'No right.' } } }); render(<ManageOffline online />)
    expect((await screen.findAllByRole('alert')).some((a) => /No right/.test(a.textContent ?? ''))).toBe(true)
  })

  it('posts a held sale only with a note, and reports the sale number and any short stock', async () => {
    as('POS_READ', 'POS_MANAGE'); m.offlineExceptions.mockResolvedValue([held]); m.postOfflineException.mockResolvedValue({ saleId: 's9', transactionNumber: 'POS-000077', stockNote: "Insufficient stock for 'Mug'" })
    render(<ManageOffline online />)
    const card = (await screen.findByText(/OFF-TL1-000007/)).closest('.card') as HTMLElement
    fireEvent.click(within(card).getByRole('button', { name: 'Post this sale' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/Say why/); expect(m.postOfflineException).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('Note for OFF-TL1-000007'), { target: { value: 'Cashier confirmed' } }); fireEvent.click(within(card).getByRole('button', { name: 'Post this sale' }))
    await waitFor(() => expect(m.postOfflineException).toHaveBeenCalledWith('e1', 'Cashier confirmed'))
    expect((await screen.findByText(/Posted as POS-000077/)).textContent).toMatch(/below zero/)
  })
  it('offers no post for a refused sale or a stock-short sale, and shows the server\'s reason when posting is refused', async () => {
    as('POS_READ', 'POS_MANAGE'); m.offlineExceptions.mockResolvedValue([{ ...held, id: 'e3', result: 'REJECTED', localNumber: 'OFF-TL1-000009' }, short])
    render(<ManageOffline online />); await screen.findByText(/OFF-TL1-000009/)
    expect(screen.queryByRole('button', { name: 'Post this sale' })).toBeNull()
    cleanup(); m.offlineExceptions.mockResolvedValue([held]); m.postOfflineException.mockRejectedValue({ response: { data: { message: 'No open shift on this till.' } } })
    render(<ManageOffline online />); await screen.findByText(/OFF-TL1-000007/)
    fireEvent.change(screen.getByLabelText('Note for OFF-TL1-000007'), { target: { value: 'ok' } }); fireEvent.click(screen.getByRole('button', { name: 'Post this sale' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/No open shift/)
  })
})
