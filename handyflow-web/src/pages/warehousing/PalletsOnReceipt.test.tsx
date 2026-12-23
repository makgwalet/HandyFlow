// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { palletsBoxProblem, palletsToRecord } from "./palletsLogic"
import { usePalletsOnReceipt } from "./usePalletsOnReceipt"

const get = vi.fn(), put = vi.fn()
let perms: string[] = ["WAREHOUSING_RECEIVE"]
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (l: string[]) => l.some(p => perms.includes(p)) }))

function Harness() {
  const p = usePalletsOnReceipt("s1")
  return <div>{p.box}<span data-testid="problem">{p.problem ?? ""}</span><button onClick={() => { void p.recordAfterReceipt().then(() => (window as unknown as { done: () => void }).done()) }}>after</button></div>
}
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><Harness /></QueryClientProvider>)
const URL = "/api/v1/warehousing/inbound-shipments/s1/pallets"
const serve = (palletsReceived: number | null, charged = false) => get.mockResolvedValue({ data: { shipmentId: "s1", palletsReceived, charged } })
const run = async () => { await new Promise<void>(res => { (window as unknown as { done: () => void }).done = res; fireEvent.click(screen.getByText("after")) }) }

beforeEach(() => { get.mockReset(); put.mockReset(); put.mockResolvedValue({}); perms = ["WAREHOUSING_RECEIVE"] })
afterEach(cleanup)

describe("pallets on receipt logic", () => {
  it("only records a valid count when none exists and nothing is charged", () => {
    expect(palletsToRecord("6", null, false)).toBe(6)
    expect(palletsToRecord("0", null, false)).toBe(0)
    expect(palletsToRecord("6", 3, false)).toBeNull()
    expect(palletsToRecord("6", null, true)).toBeNull()
    expect(palletsToRecord("", null, false)).toBeNull()
    expect(palletsToRecord("10000", null, false)).toBeNull()
  })
  it("an empty box is fine, a bad one is a problem", () => {
    expect(palletsBoxProblem("")).toBeNull(); expect(palletsBoxProblem("  ")).toBeNull()
    expect(palletsBoxProblem("x")).toContain("0 to 9999"); expect(palletsBoxProblem("5")).toBeNull()
  })
})

describe("pallets box on the receive form", () => {
  it("shows when no count exists and sends the count after the receipt", async () => {
    serve(null); wrap()
    const box = await screen.findByLabelText("Pallets on this delivery")
    fireEvent.change(box, { target: { value: "4" } })
    expect(put).not.toHaveBeenCalled()
    await run()
    expect(put).toHaveBeenCalledWith(URL, { pallets: 4 })
  })
  it("sends nothing when the box is empty", async () => {
    serve(null); wrap(); await screen.findByLabelText("Pallets on this delivery")
    await run(); expect(put).not.toHaveBeenCalled()
  })
  it("is hidden when a count exists, when charged, or without the right", async () => {
    serve(3); wrap(); await waitFor(() => expect(get).toHaveBeenCalled())
    await new Promise(r => setTimeout(r, 20)); expect(screen.queryByLabelText("Pallets on this delivery")).toBeNull()
    cleanup(); serve(null, true); wrap(); await waitFor(() => expect(get).toHaveBeenCalledTimes(2))
    await new Promise(r => setTimeout(r, 20)); expect(screen.queryByLabelText("Pallets on this delivery")).toBeNull()
    cleanup(); perms = ["WAREHOUSING_READ"]; serve(null); wrap(); await waitFor(() => expect(get).toHaveBeenCalledTimes(3))
    await new Promise(r => setTimeout(r, 20)); expect(screen.queryByLabelText("Pallets on this delivery")).toBeNull()
  })
  it("reports a bad number and does not send it", async () => {
    serve(null); wrap()
    fireEvent.change(await screen.findByLabelText("Pallets on this delivery"), { target: { value: "abc" } })
    expect(screen.getByTestId("problem").textContent).toContain("0 to 9999")
    await run(); expect(put).not.toHaveBeenCalled()
  })
  it("a failed count never throws, so the receipt stands", async () => {
    serve(null); put.mockRejectedValue(new Error("no")); wrap()
    fireEvent.change(await screen.findByLabelText("Pallets on this delivery"), { target: { value: "2" } })
    await run(); expect(put).toHaveBeenCalledTimes(1)
  })
})

describe("receive form wiring", () => {
  it("saves the receipt first, then the count, and a bad count blocks Receive", async () => {
    const { readFileSync } = await import("node:fs")
    const src = readFileSync("src/pages/warehousing/WhseInboundShipmentDetail.tsx", "utf8")
    expect(src).toMatch(/const res = await apiClient\.post\([^\n]*\/receipts`[^\n]*; await pallets\.recordAfterReceipt\(\); return res/)
    expect(src).toContain("const problem = validateReceipt(f, t) ?? pallets.problem")
    expect(src).toContain("{pallets.box}")
  })
})
