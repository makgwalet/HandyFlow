import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import PosSetupPanel from "./PosSetupPanel"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { request: vi.fn() } }))
const request = apiClient.request as unknown as ReturnType<typeof vi.fn>

const item = (key: string, label: string, ok: boolean, blocking = true) => ({ key, label, ok, blocking, detail: ok ? "On." : "Turn it on." })
const wrong = { data: { data: { confirmed: false, canConfirm: false, items: [item("priceControl", "Price control", false), item("glCodes", "Ledger accounts chosen", true, false)] } } }
const right = { data: { data: { confirmed: false, canConfirm: true, items: [item("priceControl", "Price control", true)] } } }
const done = { data: { data: { confirmed: true, canConfirm: true, items: [item("priceControl", "Price control", true)] } } }

describe("POS setup panel", () => {
  beforeEach(() => { request.mockReset() })
  afterEach(() => { cleanup(); vi.restoreAllMocks() })

  it("keeps Confirm off while a blocking control is wrong, and offers the recommended controls", async () => {
    request.mockResolvedValueOnce(wrong)
    render(<PosSetupPanel onChanged={() => {}} />)
    expect(await screen.findByText("Price control")).toBeTruthy()
    expect(screen.getByText(/Selling is switched off/)).toBeTruthy()
    expect((screen.getByText("Confirm setup") as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText("Switch on recommended controls")).toBeTruthy()
  })

  it("confirms when everything blocking is right, then reloads and tells the page", async () => {
    request.mockResolvedValueOnce(right).mockResolvedValueOnce({ data: { data: {} } }).mockResolvedValueOnce(done)
    const onChanged = vi.fn()
    render(<PosSetupPanel onChanged={onChanged} />)
    await screen.findByText("Price control")
    expect(screen.queryByText("Switch on recommended controls")).toBeNull()
    fireEvent.click(screen.getByText("Confirm setup"))
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
    expect(request.mock.calls[1][0]).toMatchObject({ url: "/api/v1/pos/settings/confirm-setup", method: "POST" })
    await waitFor(() => expect(screen.queryByText("Confirm setup")).toBeNull())
  })

  it("applies the recommended controls only after the person agrees", async () => {
    request.mockResolvedValueOnce(wrong)
    vi.spyOn(window, "confirm").mockReturnValue(false)
    render(<PosSetupPanel onChanged={() => {}} />)
    await screen.findByText("Price control")
    fireEvent.click(screen.getByText("Switch on recommended controls"))
    expect(request).toHaveBeenCalledTimes(1)
  })

  it("shows who changed what", async () => {
    request.mockResolvedValueOnce(done).mockResolvedValueOnce({ data: { data: [{ changedAt: "2026-12-20T10:00:00Z", changedByName: "Ann", setting: "enforceRefundLimit", oldValue: "false", newValue: "true", source: "SETTINGS" }] } })
    render(<PosSetupPanel onChanged={() => {}} />)
    await screen.findByText("Price control")
    fireEvent.click(screen.getByText("Settings history"))
    expect(await screen.findByText("enforceRefundLimit")).toBeTruthy()
    expect(screen.getByText("Ann")).toBeTruthy()
  })

  it("shows the server's message when a call fails", async () => {
    request.mockResolvedValueOnce(right).mockRejectedValueOnce({ response: { data: { message: "Setup cannot be confirmed yet." } } })
    render(<PosSetupPanel onChanged={() => {}} />)
    await screen.findByText("Price control")
    fireEvent.click(screen.getByText("Confirm setup"))
    expect(await screen.findByText("Setup cannot be confirmed yet.")).toBeTruthy()
  })
})
