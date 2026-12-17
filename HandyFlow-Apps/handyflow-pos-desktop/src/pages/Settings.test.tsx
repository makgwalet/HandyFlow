import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'

vi.mock('../api/pos', () => ({ registerOfflineDevice: vi.fn(), offlineSettings: vi.fn() }))
import * as api from '../api/pos'
import { Settings } from './Settings'
import { useSettings } from '../store/settings'
import { useSession } from '../store/session'
import { kv } from '../lib/shared'
import { deviceId } from '../lib/diskkv'
import { loadServerOffline } from '../lib/offlineServer'
const m = api as unknown as Record<string, ReturnType<typeof vi.fn>>

beforeEach(() => {
  localStorage.clear(); cleanup(); Object.values(m).forEach((f) => f.mockReset())
  useSettings.getState().save({ offline: { enabled: false, maxSaleValue: null, maxTotalValue: null, maxSales: null, maxSnapshotAgeHours: null, deviceCode: 'tl1' }, tillId: '' })
})
afterEach(cleanup)
const asAdmin = (p: string[]) => useSession.getState().signIn({ userId: 'u', email: 'a@b.c', name: 'Ann', permissions: p }, 't')

describe('Settings, offline', () => {
  it('registers this till under its own id and the code in capitals', async () => {
    asAdmin(['POS_ADMIN']); m.registerOfflineDevice.mockResolvedValue({ code: 'TL1' })
    render(<Settings />)
    fireEvent.click(screen.getByRole('button', { name: /Register this till/ }))
    await waitFor(() => expect(m.registerOfflineDevice).toHaveBeenCalled())
    expect(m.registerOfflineDevice.mock.calls[0][0]).toMatchObject({ clientDeviceId: deviceId(kv), code: 'TL1', tillId: null })
    expect(await screen.findByText(/registered as TL1/)).toBeTruthy()
  })
  it('does not offer registering to someone who is not an administrator', () => {
    asAdmin(['POS_SELL']); render(<Settings />)
    expect(screen.queryByRole('button', { name: /Register this till/ })).toBeNull()
  })
  it('shows the server\'s refusal in words', async () => {
    asAdmin(['POS_ADMIN']); m.registerOfflineDevice.mockRejectedValue({ response: { data: { message: 'That code is used by another till.' } } })
    render(<Settings />); fireEvent.click(screen.getByRole('button', { name: /Register this till/ }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/used by another till/)
  })
  it('asks the server what offline selling is set to and keeps the answer', async () => {
    asAdmin(['POS_SELL']); m.offlineSettings.mockResolvedValue({ enabled: true, ready: false, maxSaleValue: null, maxTotalValue: null, maxSales: null, maxSnapshotAgeHours: null, priceTolerancePct: null, maxClockSkewMinutes: null })
    render(<Settings />); fireEvent.click(screen.getByRole('button', { name: /Check with the server/ }))
    expect(await screen.findByText(/a limit is missing/)).toBeTruthy()
    expect(loadServerOffline(kv)?.enabled).toBe(true)
  })
})
