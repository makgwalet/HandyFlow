import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import PosStockSourcePanel from "./PosStockSourcePanel"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { request: vi.fn() } }))

const blocked = {
  data: {
    stockSource: "POS", readyToSwitch: false,
    findings: [{ code: "OPEN_CASH_SESSION", blocking: true, message: "A cash session is open.", count: 1 }],
    rows: [{ catalogueItemId: "a", itemName: "Widget", posQty: "5", supplyChainQty: null, difference: "5" }],
  },
}
const ready = { data: { stockSource: "POS", readyToSwitch: true, findings: [], rows: [] } }

const request = apiClient.request as unknown as ReturnType<typeof vi.fn>
function mockFetch(...bodies: unknown[]) {
  request.mockReset()
  bodies.forEach((b) => request.mockResolvedValueOnce({ data: b }))
  return request
}

describe("POS stock source panel", () => {
  beforeEach(() => { request.mockReset() })
  afterEach(() => { cleanup(); vi.restoreAllMocks() })

  it("shows what blocks the switch and keeps the switch button off", async () => {
    mockFetch(blocked)
    render(<PosStockSourcePanel stockSource="POS" onChanged={() => {}} />)
    fireEvent.click(screen.getByText("Check readiness"))
    expect(await screen.findByText("A cash session is open.")).toBeTruthy()
    expect(screen.getByText("Widget")).toBeTruthy()
    expect((screen.getByText("Switch to Supply Chain stock") as HTMLButtonElement).disabled).toBe(true)
  })

  it("switches only after confirmation and tells the page to reload", async () => {
    const f = mockFetch(ready, { data: ready.data })
    vi.spyOn(window, "confirm").mockReturnValue(true)
    const onChanged = vi.fn()
    render(<PosStockSourcePanel stockSource="POS" onChanged={onChanged} />)
    fireEvent.click(screen.getByText("Check readiness"))
    await screen.findByText("Nothing is in the way.")
    fireEvent.click(screen.getByText("Switch to Supply Chain stock"))
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
    expect(f.mock.calls[1][0].url).toContain("/stock-cutover/switch")
    expect(f.mock.calls[1][0].method).toBe("POST")
  })

  it("does nothing when the confirmation is declined", async () => {
    const f = mockFetch(ready)
    vi.spyOn(window, "confirm").mockReturnValue(false)
    render(<PosStockSourcePanel stockSource="POS" onChanged={() => {}} />)
    fireEvent.click(screen.getByText("Check readiness"))
    await screen.findByText("Nothing is in the way.")
    fireEvent.click(screen.getByText("Switch to Supply Chain stock"))
    expect(f).toHaveBeenCalledTimes(1)
  })

  it("offers a way back when stock is already in Supply Chain, and shows a refusal message", async () => {
    request.mockReset()
    request.mockRejectedValue({ response: { data: { message: "Cannot go back: sales have moved stock." } } })
    vi.spyOn(window, "confirm").mockReturnValue(true)
    render(<PosStockSourcePanel stockSource="SUPPLYCHAIN" onChanged={() => {}} />)
    fireEvent.click(screen.getByText("Go back to POS stock"))
    expect(await screen.findByText("Cannot go back: sales have moved stock.")).toBeTruthy()
  })
})
