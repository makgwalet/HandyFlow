import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, act, cleanup } from "@testing-library/react"
import { SessionExpiryModal } from "./SessionExpiryModal"

const state = vi.hoisted(() => ({ token: "t1", expiry: 0 }))
const logout = vi.hoisted(() => vi.fn())
vi.mock("../store/auth.store", () => {
  const store: any = (sel: any) => sel({ token: state.token, isAuthenticated: true, logout })
  store.getState = () => ({ user: { userId: "u" } })
  return { useAuthStore: store }
})
const renew = vi.hoisted(() => vi.fn())
vi.mock("../api/session", () => ({ renewSession: renew }))
vi.mock("../utils/jwt", () => ({ decodeJwtExpiry: () => state.expiry }))

beforeEach(() => {
  vi.useFakeTimers(); vi.setSystemTime(new Date("2026-10-14T10:00:00Z"))
  renew.mockReset(); renew.mockResolvedValue("t2"); logout.mockReset()
})
afterEach(() => { cleanup(); vi.useRealTimers() })

describe("SessionExpiryModal", () => {
  it("extends the session quietly while the user is working, with no warning", async () => {
    state.expiry = Date.now() + 4 * 60_000
    render(<SessionExpiryModal />)
    await act(async () => { window.dispatchEvent(new Event("mousemove")); await vi.advanceTimersByTimeAsync(5000) })
    expect(renew).toHaveBeenCalledTimes(1)
    expect(screen.queryByText("Your session is about to expire")).toBeNull()
  })

  it("leaves somebody without a signal alone: a driver's saved work is not thrown out by a token that ran out", async () => {
    const online = vi.spyOn(navigator, "onLine", "get").mockReturnValue(false)
    state.expiry = Date.now() + 60_000
    render(<SessionExpiryModal />)
    await act(async () => { await vi.advanceTimersByTimeAsync(10 * 60_000) })
    expect(logout).not.toHaveBeenCalled()
    expect(screen.queryByText("Your session is about to expire")).toBeNull()
    online.mockRestore()
  })

  it("warns someone who has gone idle", async () => {
    state.expiry = Date.now() + 20 * 60_000
    render(<SessionExpiryModal />)
    await act(async () => { await vi.advanceTimersByTimeAsync(10 * 60_000) })  // untouched for 10 minutes
    await act(async () => { await vi.advanceTimersByTimeAsync(8.5 * 60_000) }) // 1.5 minutes left
    expect(screen.getByText("Your session is about to expire")).toBeTruthy()
    expect(renew).not.toHaveBeenCalled()
  })
})
