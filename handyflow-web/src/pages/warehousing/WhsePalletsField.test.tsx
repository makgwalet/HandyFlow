// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WhsePalletsField from "./WhsePalletsField"
import { palletsNote, palletsProblem, parsePallets } from "./palletsLogic"
import { eventLabel, RATED_EVENTS } from "./activityBillingLogic"

const get = vi.fn(); const put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))
let perms = ["WAREHOUSING_MANAGE"]
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (l: string[]) => l.some(p => perms.includes(p)) }))

describe("pallet rules", () => {
  it("accepts whole numbers 0 to 9999 only", () => {
    expect(parsePallets("0")).toBe(0); expect(parsePallets(" 12 ")).toBe(12); expect(parsePallets("9999")).toBe(9999)
    expect(parsePallets("10000")).toBeNull(); expect(parsePallets("-1")).toBeNull(); expect(parsePallets("1.5")).toBeNull(); expect(parsePallets("")).toBeNull(); expect(parsePallets("abc")).toBeNull()
    expect(palletsProblem("x")).toContain("0 to 9999"); expect(palletsProblem("3")).toBeNull()
  })
  it("explains the state", () => {
    expect(palletsNote(null, false)).toContain("Not recorded"); expect(palletsNote(4, false)).toContain("Charged per pallet"); expect(palletsNote(4, true)).toContain("fixed")
  })
  it("pallets are a priced event with wording", () => {
    expect((RATED_EVENTS as readonly string[]).includes("PALLET_RECEIVED")).toBe(true); expect(eventLabel("PALLET_RECEIVED")).toContain("pallet")
  })
})

const wrap = (cancelled = false) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WhsePalletsField shipmentId="s1" cancelled={cancelled} /></QueryClientProvider>)
describe("pallets field", () => {
  beforeEach(() => { get.mockReset(); put.mockReset(); perms = ["WAREHOUSING_MANAGE"] })
  afterEach(cleanup)
  it("records a count", async () => {
    get.mockResolvedValue({ data: { shipmentId: "s1", palletsReceived: null, charged: false } }); put.mockResolvedValue({}); wrap()
    await waitFor(() => expect(screen.getByLabelText("Pallets received")).toBeTruthy())
    fireEvent.change(screen.getByLabelText("Pallets received"), { target: { value: "8" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/warehousing/inbound-shipments/s1/pallets", { pallets: 8 }))
  })
  it("refuses a bad count before sending", async () => {
    get.mockResolvedValue({ data: { shipmentId: "s1", palletsReceived: 2, charged: false } }); wrap()
    await waitFor(() => expect(screen.getByLabelText("Pallets received")).toBeTruthy())
    fireEvent.change(screen.getByLabelText("Pallets received"), { target: { value: "-3" } })
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
  })
  it("is read only once charged, when cancelled, and without the right", async () => {
    get.mockResolvedValue({ data: { shipmentId: "s1", palletsReceived: 5, charged: true } }); wrap()
    await waitFor(() => expect(screen.getByText("5")).toBeTruthy()); expect(screen.queryByRole("textbox")).toBeNull()
    cleanup(); get.mockResolvedValue({ data: { shipmentId: "s1", palletsReceived: 5, charged: false } }); wrap(true)
    await waitFor(() => expect(screen.getByText("5")).toBeTruthy()); expect(screen.queryByRole("textbox")).toBeNull()
    cleanup(); perms = ["WAREHOUSING_READ"]; wrap()
    await waitFor(() => expect(screen.getByText("5")).toBeTruthy()); expect(screen.queryByRole("textbox")).toBeNull()
  })
})
