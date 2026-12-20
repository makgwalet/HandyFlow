// Lease page, wizard, property page and staff access render with sample data.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
const posts: { url: string; body: unknown }[] = []
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string) => { const k = Object.keys(data).filter(x => url.includes(x)).sort((a, b) => b.length - a.length)[0]; return { status: 200, data: { data: k ? data[k] : [] } } }),
    post: vi.fn(async (url: string, body: unknown) => { posts.push({ url, body }); return { status: 200, data: { data: { id: "new-lease" } } } }),
    put: vi.fn(async () => ({ status: 200, data: {} })), delete: vi.fn(async () => ({ status: 200, data: {} })),
  },
}))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))

import LeaseDetail from "./LeaseDetail"
import LeaseWizard from "./LeaseWizard"
import PropertyDetail from "./PropertyDetail"
import AccessTab from "./AccessTab"
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k]; posts.length = 0 })

const lease = { id: "l1", lesseeName: "Thandi Dlamini", lesseeEmail: "t@x.co.za", status: "ACTIVE", startDate: "2026-01-01", endDate: "2026-12-31", monthlyRent: 8500, paymentDay: 1 }

describe("lease page", () => {
  it("shows what is owing, the deposit and the consent boxes", async () => {
    data["/ledger"] = { leaseId: "l1", balance: 8500, owing: 8500, credit: 0, overdue: 8500, rows: [{ id: "t1", type: "CHARGE", date: "2026-12-01", description: "Rent December", amount: 8500, reversed: false }] }
    data["/deposit"] = { held: 8500, required: 8500, warnings: [] }
    data["/cpa"] = { applies: true, message: "The CPA applies to this lease." }
    data["/consent"] = [{ purpose: "PROCESSING", given: true }]
    wrap(<LeaseDetail lease={lease} onClose={() => {}} />)
    await waitFor(() => expect(screen.getByText("Rent December")).toBeTruthy())
    expect(screen.getByText("The CPA applies to this lease.")).toBeTruthy()
    const boxes = screen.getAllByRole("checkbox") as HTMLInputElement[]
    expect(boxes.length).toBe(3); expect(boxes[0].checked).toBe(true); expect(boxes[1].checked).toBe(false)
    expect(screen.getByText("Download their data")).toBeTruthy()
  })
  it("asks for REMOVE before removing details", async () => {
    wrap(<LeaseDetail lease={lease} onClose={() => {}} />)
    fireEvent.click(screen.getByText("Remove their details"))
    const btn = screen.getByText("Remove details") as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Type REMOVE"), { target: { value: "REMOVE" } })
    expect(btn.disabled).toBe(false)
  })
})

describe("new lease wizard", () => {
  it("walks four steps and posts the lease, then records consent", async () => {
    data["/units"] = [{ id: "u1", unitNumber: "1A", status: "VACANT", baseRent: 8500, depositAmount: 8500 }]
    wrap(<LeaseWizard onClose={() => {}} onDone={() => {}} />)
    await waitFor(() => expect(screen.getByText(/Unit 1A/)).toBeTruthy())
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "u1" } }); fireEvent.click(screen.getByText("Next"))
    fireEvent.change(screen.getByRole("textbox", { name: /Full name/ }), { target: { value: "Thandi Dlamini" } }); fireEvent.click(screen.getByText("Next"))
    fireEvent.change(document.querySelector('input[type="date"]') as HTMLInputElement, { target: { value: "2027-01-01" } })
    expect((screen.getByText("Next") as HTMLButtonElement).disabled).toBe(false); fireEvent.click(screen.getByText("Next"))
    expect(screen.getAllByText(/month to month/i).length).toBeGreaterThan(0)
    fireEvent.click(screen.getByText("Create lease"))
    await waitFor(() => expect(posts.some(p => p.url.endsWith("/units/u1/leases"))).toBe(true))
    await waitFor(() => expect(posts.some(p => p.url.endsWith("/leases/new-lease/consent"))).toBe(true))
  })
  it("blocks the terms step when the end is before the start", async () => {
    data["/units"] = [{ id: "u1", unitNumber: "1A", status: "VACANT", baseRent: 8500 }]
    wrap(<LeaseWizard onClose={() => {}} onDone={() => {}} />)
    await waitFor(() => expect(screen.getByText(/Unit 1A/)).toBeTruthy())
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "u1" } }); fireEvent.click(screen.getByText("Next"))
    fireEvent.change(screen.getByRole("textbox", { name: /Full name/ }), { target: { value: "Thandi" } }); fireEvent.click(screen.getByText("Next"))
    const dates = document.querySelectorAll('input[type="date"]')
    fireEvent.change(dates[0], { target: { value: "2027-06-01" } }); fireEvent.change(dates[1], { target: { value: "2027-01-01" } })
    expect(screen.getByText("The end date must be after the start date.")).toBeTruthy()
    expect((screen.getByText("Next") as HTMLButtonElement).disabled).toBe(true)
  })
})

describe("property page", () => {
  it("shows occupancy, rent roll and the tenant of each unit", async () => {
    data["/properties/p1"] = { id: "p1", units: [{ id: "u1", unitNumber: "1A", baseRent: 8500 }, { id: "u2", unitNumber: "2B", baseRent: 9000 }] }
    data["/leases"] = [{ id: "l1", unitId: "u1", lesseeName: "Thandi", monthlyRent: 8500 }]
    data["/arrears"] = [{ leaseId: "l1", overdue: 1000 }]
    wrap(<PropertyDetail propertyId="p1" name="Rose Court" onClose={() => {}} />)
    await waitFor(() => expect(screen.getByText("Thandi")).toBeTruthy())
    expect(screen.getByText("1 of 2")).toBeTruthy(); expect(screen.getByText("Vacant")).toBeTruthy()
  })
})

describe("staff access", () => {
  it("saves a limit as the ticked properties", async () => {
    data["/identity/users"] = [{ id: "usr1", fullName: "Sipho" }]
    data["/properties"] = { content: [{ id: "p1", name: "Rose Court" }, { id: "p2", name: "Oak Lodge" }] }
    data["/access/users/usr1/properties"] = []
    wrap(<AccessTab />)
    await waitFor(() => expect(screen.getByText("Sipho")).toBeTruthy())
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "usr1" } })
    await waitFor(() => expect(screen.getByText("Rose Court")).toBeTruthy())
    expect(screen.getByText("No limit: all properties.")).toBeTruthy()
    fireEvent.click(screen.getByLabelText("Rose Court")); expect(screen.getByText("Limited to 1 property.")).toBeTruthy()
  })
})
