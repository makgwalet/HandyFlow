import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import DipToleranceSettings from "./DipToleranceSettings"

const get = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))

function mount() { render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DipToleranceSettings /></QueryClientProvider>) }

describe("DipToleranceSettings", () => {
  beforeEach(() => { get.mockReset(); put.mockReset(); get.mockResolvedValue({ data: { data: { toleranceLitres: null, tolerancePct: null, smsLitres: null, smsPct: null } } }) })
  afterEach(cleanup)

  it("starts with nothing set and says every shortfall alerts", async () => {
    mount()
    expect(await screen.findByText(/Every shortfall below the book raises an alert/)).toBeTruthy()
  })

  it("saves the numbers entered and leaves blanks as not set", async () => {
    put.mockResolvedValue({ data: { data: {} } })
    mount()
    fireEvent.change(await screen.findByLabelText("Tolerance in litres"), { target: { value: "50" } })
    fireEvent.change(screen.getByLabelText("SMS limit in litres"), { target: { value: "300" } })
    fireEvent.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fuel/dip-tolerance", { toleranceLitres: 50, tolerancePct: null, smsLitres: 300, smsPct: null }))
  })

  it("will not save an SMS limit below the tolerance", async () => {
    mount()
    fireEvent.change(await screen.findByLabelText("Tolerance in litres"), { target: { value: "100" } })
    fireEvent.change(screen.getByLabelText("SMS limit in litres"), { target: { value: "50" } })
    expect(await screen.findByRole("alert")).toBeTruthy()
    expect((screen.getByRole("button", { name: "Save" }) as HTMLButtonElement).disabled).toBe(true)
    expect(put).not.toHaveBeenCalled()
  })
})
