import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import SignInPauseSection from "./SignInPauseSection"
import { eventLine, numbersProblem, summaryLine, type PauseView } from "./signInPause.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn(), post: vi.fn() } }))

const off: PauseView = { own: null, effectiveAttempts: 5, effectiveMinutes: 15, defaultAttempts: 5, defaultMinutes: 15, on: true, history: [] }
const own: PauseView = { own: { attempts: 5, minutes: 20 }, effectiveAttempts: 5, effectiveMinutes: 20, defaultAttempts: 5, defaultMinutes: 15, on: true,
  history: [{ action: "SET", oldAttempts: null, oldMinutes: null, newAttempts: 5, newMinutes: 20, reason: "Agreed with owner", at: "2026-12-22T10:00:00Z" }] }

function wrap() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><SignInPauseSection /></QueryClientProvider>)
}
afterEach(() => cleanup())
beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset(); vi.mocked(apiClient.post).mockReset()
  vi.mocked(apiClient.put).mockResolvedValue({ data: {} }); vi.mocked(apiClient.post).mockResolvedValue({ data: {} }) })

describe("sign-in pause logic", () => {
  it("accepts 3 to 10 attempts and 5 to 1440 minutes, never 0 and wants a reason", () => {
    for (const ok of [["3", "5"], ["5", "15"], ["10", "1440"]]) expect(numbersProblem(ok[0], ok[1], "Agreed here")).toBeNull()
    for (const bad of [["", "15"], ["0", "15"], ["2", "15"], ["11", "15"], ["50", "15"], ["5", "4"], ["x", "15"], ["3.5", "15"], ["5", ""], ["5", "0"], ["5", "1441"], ["5", "1.5"]]) expect(numbersProblem(bad[0], bad[1], "Agreed here")).not.toBeNull()
    expect(numbersProblem("5", "15", "four")).toMatch(/reason/)
    expect(numbersProblem("5", "15", " fives ")).toBeNull()
  })
  it("says whose numbers apply and what changed", () => {
    expect(summaryLine(off)).toBe("The platform's numbers apply: 5 wrong passwords pause sign-in for 15 minutes.")
    expect(summaryLine(own)).toBe("This company's own numbers apply: 5 wrong passwords pause sign-in for 20 minutes.")
    expect(eventLine(own.history[0])).toBe("Set to 5 wrong passwords, 20 minutes (was the platform's numbers): Agreed with owner")
    expect(eventLine({ action: "SET", oldAttempts: 5, oldMinutes: 20, newAttempts: 0, newMinutes: 20, reason: "Switched off for now", at: "" })).toContain("Set to off (was 5 wrong passwords, 20 minutes)")
    expect(eventLine({ action: "DEFAULTS", oldAttempts: 5, oldMinutes: 20, newAttempts: null, newMinutes: null, reason: "Back to normal", at: "" })).toBe("Back to the platform's numbers (was 5 wrong passwords, 20 minutes): Back to normal")
  })
})

describe("SignInPauseSection", () => {
  it("shows nothing when the settings cannot be read", async () => {
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    const { container } = wrap()
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(container.textContent).toBe("")
  })
  it("saves the company's own numbers with a reason", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: off } })
    wrap()
    await screen.findByText("The platform's numbers apply: 5 wrong passwords pause sign-in for 15 minutes.")
    const save = screen.getByText("Save for this company") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    expect(screen.queryByText("Use the server's setting")).toBeNull()
    fireEvent.change(screen.getByLabelText("Wrong passwords allowed"), { target: { value: "5" } })
    fireEvent.change(screen.getByLabelText("Minutes to wait"), { target: { value: "20" } })
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Agreed with owner" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/identity/signin-lockout", { attempts: 5, minutes: 20, reason: "Agreed with owner" }))
  })
  it("goes back to the server's setting only with a reason and lists the changes", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: own } })
    wrap()
    await screen.findByText(/This company's own numbers apply/)
    expect(screen.getByLabelText("Recent changes").textContent).toContain("Agreed with owner")
    const back = screen.getByText("Use the server's setting") as HTMLButtonElement
    expect(back.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Back to normal" } })
    expect(back.disabled).toBe(false)
    fireEvent.click(back)
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/identity/signin-lockout/use-server-setting", { reason: "Back to normal" }))
  })
  it("shows the server's refusal", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: off } })
    vi.mocked(apiClient.put).mockRejectedValue({ response: { data: { message: "Wrong passwords allowed: between 3 and 10." } } })
    wrap()
    await screen.findByText(/platform's numbers apply/)
    fireEvent.change(screen.getByLabelText("Wrong passwords allowed"), { target: { value: "5" } })
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Agreed with owner" } })
    fireEvent.click(screen.getByText("Save for this company"))
    expect((await screen.findByRole("alert")).textContent).toContain("between 3 and 10")
  })
})
