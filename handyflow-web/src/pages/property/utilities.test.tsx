// Utilities: meters, rate, charging a month and sharing a municipal bill (PR-27).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const calls: { url: string; body?: unknown }[] = []
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => {
    if (url.endsWith("/owners/properties")) return { status: 200, data: { data: [{ propertyId: "p1", name: "Block A", ownerId: null }] } }
    if (url.endsWith("/meters")) return { status: 200, data: { data: [{ id: "m1", propertyId: "p1", unitId: "u1", unit: "3", kind: "ELECTRICITY", number: "E-100", lastReading: 1125.5, lastDate: "2026-11-30", active: true }] } }
    if (url.endsWith("/tariffs")) return { status: 200, data: { data: [{ kind: "ELECTRICITY", effectiveFrom: "2026-07-01", ratePerUnit: 2.8561, basicCharge: 0 }] } }
    if (url.endsWith("/preview")) return { status: 200, data: { data: { billed: 0, skipped: 0, lines: [{ unitId: "u1", unit: "3", leaseId: "l1", lessee: "A Dube", previous: 1000, current: 1125.5, consumption: 125.5, amount: 358.44, billed: false, problem: null }, { unitId: "u2", unit: "4", leaseId: null, lessee: null, previous: null, current: null, consumption: null, amount: null, billed: false, problem: "No electricity meter on this unit" }] } } }
    if (url.includes("/api/v1/property/units")) return { status: 200, data: { data: { content: [{ id: "u1", unitNumber: "3" }] } } }
    return { status: 200, data: { data: [] } }
  }),
  put: vi.fn(async (url: string, body: unknown) => { calls.push({ url, body }); return { status: 200, data: { data: [] } } }),
  post: vi.fn(async (url: string, body: unknown) => { calls.push({ url, body }); return { status: 200, data: { data: { billed: 1, skipped: 0, lines: [] } } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
import UtilitiesPanel from "./UtilitiesPanel"
afterEach(() => { cleanup(); calls.length = 0 })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><UtilitiesPanel /></QueryClientProvider>)
const pick = async () => { await screen.findByText("Block A"); fireEvent.change(screen.getByLabelText("Utilities property"), { target: { value: "p1" } }) }

describe("utilities", () => {
  it("shows the meters and the rate once a property is chosen", async () => {
    wrap(); await pick()
    expect(await screen.findByText("E-100")).toBeTruthy()
    expect(await screen.findByText(/a unit/)).toBeTruthy()
  })
  it("previews the month and shows why a unit is left out", async () => {
    wrap(); await pick()
    fireEvent.click(await screen.findByText("Look at the month"))
    expect(await screen.findByText("A Dube")).toBeTruthy()
    expect(await screen.findByText("No electricity meter on this unit")).toBeTruthy()
  })
  it("charges from readings", async () => {
    wrap(); await pick()
    fireEvent.click(await screen.findByText("Charge from readings"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/utilities/bill")
  })
  it("shares a municipal bill by use", async () => {
    wrap(); await pick()
    fireEvent.change(await screen.findByLabelText("Municipal bill"), { target: { value: "9000" } })
    fireEvent.click(screen.getByText("Charge shares"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].body).toMatchObject({ kind: "ELECTRICITY", billTotal: 9000, method: "BY_USE", post: true })
  })
  it("saves a reading", async () => {
    wrap(); await pick()
    fireEvent.change(await screen.findByLabelText("Reading meter"), { target: { value: "m1" } })
    fireEvent.change(screen.getByLabelText("Reading value"), { target: { value: "1200" } })
    fireEvent.click(screen.getByText("Save reading"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/meters/m1/readings")
  })
})
