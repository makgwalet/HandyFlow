// Portal account and staff maintenance screens render with sample data, and a lease that has ended is read-only.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
vi.mock("../../api/propertyPortal.client", () => ({ propPortalClient: api }))
Object.assign(api, {
    get: vi.fn(async (url: string) => { const k = Object.keys(data).find(x => url.includes(x)); return { data: { data: k ? data[k] : [] } } }),
    post: vi.fn(async () => ({ data: {} })), put: vi.fn(async () => ({ data: {} })), delete: vi.fn(async () => ({ data: {} })),
})
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))

import PropPortalAccount from "../property-portal/PropPortalAccount"
import MaintenanceTab from "./MaintenanceTab"

const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k] })

const account = { balance: 1000, overdue: 0, credit: 0, rows: [
  { id: "c1", type: "CHARGE", chargeType: "RENT", date: "2026-12-01", dueDate: "2026-12-01", description: "Rent December 2026", amount: 1000, owing: 1000, reversed: false, invoiceNumber: "TI-1", runningBalance: 1000 }] }

describe("portal account", () => {
  it("shows the balance, the charge and the report button for an active lease", async () => {
    data["/account"] = account; data["/landlord"] = { name: "Sunrise", phone: null, email: null, readOnly: false }
    wrap(<PropPortalAccount leaseId="l1" depositAmount={0} />)
    await waitFor(() => expect(screen.getByText("Rent December 2026")).toBeTruthy())
    expect(screen.getByText("R1,000.00", { selector: "div" })).toBeTruthy()
    await waitFor(() => expect(screen.getByText("Report a problem with the unit")).toBeTruthy())
  })

  it("is read-only after the lease ends", async () => {
    data["/account"] = account; data["/landlord"] = { name: "Sunrise", phone: null, email: null, readOnly: true }
    wrap(<PropPortalAccount leaseId="l1" depositAmount={0} />)
    await waitFor(() => expect(screen.getByText(/This lease has ended/)).toBeTruthy())
    expect(screen.queryByText("Report a problem with the unit")).toBeNull()
    expect(screen.queryByText("Save my details")).toBeNull()
  })

  it("lists notices with the read button", async () => {
    data["/account"] = account; data["/landlord"] = { name: "S", phone: null, email: null, readOnly: false }
    data["/notices"] = [{ id: "n1", type: "CPA_EXPIRY", number: "NT-2026-00001", givenOn: "2026-12-01", termEnd: "2027-02-28", effectiveDate: null, proposedRent: 9180, details: null, acknowledgedAt: null }]
    wrap(<PropPortalAccount leaseId="l1" depositAmount={0} />)
    await waitFor(() => expect(screen.getByText("I have read this")).toBeTruthy())
  })
})

describe("staff maintenance", () => {
  it("shows an urgent request", async () => {
    data["/maintenance"] = [{ id: "m1", leaseId: "l1", lessee: "Thandi", unit: "1A", title: "Burst pipe", description: null, category: "PLUMBING", urgent: true, status: "OPEN", staffNote: null, createdAt: "2026-12-20T05:00:00" }]
    wrap(<MaintenanceTab />)
    await waitFor(() => expect(screen.getByText("Burst pipe")).toBeTruthy())
    expect(screen.getByText("Urgent")).toBeTruthy()
  })
})
