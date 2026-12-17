import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act, cleanup, render, screen } from '@testing-library/react'

vi.mock('./api/pos', () => ({ login: vi.fn(), sell: vi.fn() }))
vi.mock('./lib/useConnection', () => ({ useConnection: () => ({ online: true, mark: vi.fn() }) }))
vi.mock('./pages/Till', () => ({ Till: () => <div>till</div> }))
vi.mock('./lib/kiosk', () => ({ setFullScreen: vi.fn().mockResolvedValue(true), blockContextMenu: () => () => {} }))
import { App } from './App'
import { useSession } from './store/session'
import { useSettings } from './store/settings'

beforeEach(() => {
  cleanup(); vi.useFakeTimers()
  useSettings.setState({ settings: { ...useSettings.getState().settings, lockAfterMinutes: 2 } })
  useSession.setState({ user: { userId: 'u1', email: 'a@b', name: 'Thandi', permissions: ['POS_SELL'] }, token: 't', locked: false })
})
afterEach(() => { cleanup(); vi.useRealTimers() })

describe('idle lock', () => {
  it('locks after the idle time and not before', () => {
    render(<App />)
    act(() => { vi.advanceTimersByTime(90_000) })
    expect(useSession.getState().locked).toBe(false)
    act(() => { vi.advanceTimersByTime(45_000) })
    expect(useSession.getState().locked).toBe(true)
    expect(screen.getByRole('dialog', { name: 'Till locked' })).toBeTruthy()
  })

  it('a touch resets the clock', () => {
    render(<App />)
    act(() => { vi.advanceTimersByTime(100_000) })
    act(() => { window.dispatchEvent(new Event('pointerdown')) })
    act(() => { vi.advanceTimersByTime(100_000) })
    expect(useSession.getState().locked).toBe(false)
  })

  it('never locks by itself when set to 0', () => {
    useSettings.setState({ settings: { ...useSettings.getState().settings, lockAfterMinutes: 0 } })
    render(<App />)
    act(() => { vi.advanceTimersByTime(6 * 3600_000) })
    expect(useSession.getState().locked).toBe(false)
  })
})
