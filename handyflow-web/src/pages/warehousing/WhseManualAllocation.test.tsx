// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WhseManualAllocation from "./WhseManualAllocation"
import { allocationProblem, chosenTotal, parseQty, reasonProblem, requestBody, startingQuantities, whyBlocked, type AllocOption } from "./manualAllocationLogic"

const get = vi.fn(); const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))

const opt = (o: Partial<AllocOption> = {}): AllocOption => ({ inventoryId: "i1", lotId: "l1", lotNumber: "L1", expiryDate: "2027-01-31", lotBlocked: false, locationId: "loc1",
  locationCode: "A-01", status: "AVAILABLE", availableForLine: 10, heldByLine: 0, blockedBecause: null, ...o })

describe("manual allocation rules", () => {
  it("parses quantities", () => {
    expect(parseQty("2,5")).toBe(2.5); expect(parseQty("")).toBeNull(); expect(parseQty("0")).toBeNull(); expect(parseQty("-1")).toBeNull()
    expect(parseQty("1.2345")).toBeNull(); expect(parseQty("abc")).toBeNull()
  })
  it("totals without rounding drift", () => {
    const o = [opt({ inventoryId: "a" }), opt({ inventoryId: "b" }), opt({ inventoryId: "c" })]
    expect(chosenTotal(o, { a: "1.1", b: "2.2", c: "3.3" })).toBe(6.6)
  })
  it("needs the total to match exactly", () => {
    const o = [opt({ inventoryId: "a" }), opt({ inventoryId: "b" })]
    expect(allocationProblem(o, { a: "4", b: "6" }, 10)).toBeNull()
    expect(allocationProblem(o, { a: "4", b: "5" }, 10)).toContain("chosen 9")
    expect(allocationProblem(o, { a: "4", b: "7" }, 10)).toContain("chosen 11")
    expect(allocationProblem(o, {}, 10)).toBe("Choose at least one position.")
  })
  it("refuses more than is free, blocked stock and bad numbers", () => {
    expect(allocationProblem([opt({ availableForLine: 3 })], { i1: "4" }, 4)).toContain("only 3")
    expect(allocationProblem([opt({ blockedBecause: "MANUAL_LOT_BLOCKED" })], { i1: "4" }, 4)).toContain("cannot be used")
    expect(allocationProblem([opt()], { i1: "x" }, 4)).toContain("enter a quantity")
    expect(allocationProblem([opt()], { i1: "10" }, 10)).toBeNull()
  })
  it("starts from what the line holds", () => {
    expect(startingQuantities([opt({ heldByLine: 6 }), opt({ inventoryId: "z", heldByLine: 0 })])).toEqual({ i1: "6" })
  })
  it("checks the reason length after trimming", () => {
    expect(reasonProblem("  abcd  ")).toContain("at least 5"); expect(reasonProblem("abcde")).toBeNull(); expect(reasonProblem("x".repeat(301))).toContain("at most 300")
  })
  it("sends only chosen pieces with a trimmed reason", () => {
    expect(requestBody([opt({ inventoryId: "a" }), opt({ inventoryId: "b" })], { a: "3", b: "" }, " because ")).toEqual({ pieces: [{ inventoryId: "a", qty: 3 }], reason: "because" })
  })
  it("words the blocked codes", () => {
    expect(whyBlocked(null)).toBeNull(); expect(whyBlocked("MANUAL_LOT_EXPIRED")).toBe("lot has expired"); expect(whyBlocked("ZZZ")).toBe("cannot be used")
  })
})

const wrap = (done = vi.fn(), close = vi.fn()) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
  <WhseManualAllocation orderId="o1" lineId="ln1" sku="SKU1" onClose={close} onDone={done} /></QueryClientProvider>)
const data = (over: Record<string, unknown> = {}) => ({ data: { lineId: "ln1", required: 10, canChange: true, cannotChangeBecause: null, options: [
  opt({ inventoryId: "a", locationCode: "A-01", heldByLine: 10, availableForLine: 10 }), opt({ inventoryId: "b", locationCode: "B-02", availableForLine: 8 }),
  opt({ inventoryId: "c", locationCode: "C-03", blockedBecause: "MANUAL_LOT_BLOCKED" })], ...over } })

describe("manual allocation dialog", () => {
  beforeEach(() => { get.mockReset(); post.mockReset() })
  afterEach(cleanup)

  it("loads the options, starts from the current allocation and sends the choice with the reason", async () => {
    get.mockResolvedValue(data()); post.mockResolvedValue({})
    const done = vi.fn(); wrap(done)
    await waitFor(() => expect(screen.getByLabelText("Quantity from A-01")).toBeTruthy())
    expect(get).toHaveBeenCalledWith("/api/v1/warehousing/outbound-orders/o1/lines/ln1/allocation-options")
    const save = screen.getByText("Use this stock") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Quantity from A-01"), { target: { value: "4" } })
    fireEvent.change(screen.getByLabelText("Quantity from B-02"), { target: { value: "6" } })
    fireEvent.change(screen.getByLabelText(/Reason/), { target: { value: "Customer wants the older lot" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/warehousing/outbound-orders/o1/lines/ln1/manual-allocation")
    expect(post.mock.calls[0][1]).toEqual({ pieces: [{ inventoryId: "a", qty: 4 }, { inventoryId: "b", qty: 6 }], reason: "Customer wants the older lot" })
    await waitFor(() => expect(done).toHaveBeenCalled())
  })
  it("disables blocked stock and shows why", async () => {
    get.mockResolvedValue(data()); wrap()
    await waitFor(() => expect(screen.getByLabelText("Quantity from C-03")).toBeTruthy())
    expect((screen.getByLabelText("Quantity from C-03") as HTMLInputElement).disabled).toBe(true)
    expect(screen.getByText(/lot is blocked/)).toBeTruthy()
  })
  it("shows why the line cannot be changed and offers no save", async () => {
    get.mockResolvedValue(data({ canChange: false, cannotChangeBecause: "Picking has started on this line." })); wrap()
    await waitFor(() => expect(screen.getByText("Picking has started on this line.")).toBeTruthy())
    expect((screen.getByText("Use this stock") as HTMLButtonElement).disabled).toBe(true)
    expect((screen.getByLabelText("Quantity from B-02") as HTMLInputElement).disabled).toBe(true)
  })
})
