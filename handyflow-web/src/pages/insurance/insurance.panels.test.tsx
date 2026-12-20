import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../api/recipientAccess.client", () => ({ saveBlob: vi.fn(), filenameFrom: () => null }))
import { apiClient } from "../../api/client"
import { ContactsPanel, DocumentsPanel, ItemsPanel } from "./policyParts"
import OverviewTab from "./OverviewTab"
import { contactProblem, emptyItem, fileProblem, itemProblem, itemsTotalNote } from "./insurance.logic"

afterEach(() => { cleanup(); vi.clearAllMocks() })
const wrap = (ui: React.ReactNode) => <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>
const get = apiClient.get as any, post = apiClient.post as any

describe("item, contact and file checks", () => {
  it("items need a description and a sum of 0 or more", () => {
    expect(itemProblem({ ...emptyItem(), description: " " })).toBeTruthy()
    expect(itemProblem({ ...emptyItem(), description: "Hilux", sumInsured: "-1" })).toBeTruthy()
    expect(itemProblem({ ...emptyItem(), description: "Hilux", sumInsured: "250000" })).toBeNull()
  })
  it("notices a schedule that does not add up to the policy", () => {
    expect(itemsTotalNote([{ sumInsured: 100 }, { sumInsured: 50 }], 150).text).toBeNull()
    expect(itemsTotalNote([{ sumInsured: 100 }, { sumInsured: 100 }], 150).text).toMatch(/more than/)
    expect(itemsTotalNote([{ sumInsured: 100 }], 150).text).toMatch(/less than/)
    expect(itemsTotalNote([], 150).text).toBeNull()
    expect(itemsTotalNote([{ sumInsured: 0.1 }, { sumInsured: 0.2 }], 0.3).text).toBeNull()
  })
  it("contacts need a name and a sensible email", () => {
    expect(contactProblem({ role: "BROKER", name: "", phone: "", email: "" })).toBeTruthy()
    expect(contactProblem({ role: "BROKER", name: "Sam", phone: "", email: "nope" })).toBeTruthy()
    expect(contactProblem({ role: "BROKER", name: "Sam", phone: "", email: "sam@x.co.za" })).toBeNull()
  })
  it("files: type and size", () => {
    expect(fileProblem(null)).toBeTruthy()
    expect(fileProblem({ name: "a.exe", size: 10 })).toBeTruthy()
    expect(fileProblem({ name: "a.pdf", size: 16 * 1024 * 1024 })).toMatch(/larger/)
    expect(fileProblem({ name: "Schedule.PDF", size: 1000 })).toBeNull()
  })
})

describe("items panel", () => {
  it("lists items with a total and warns when it differs from the policy", async () => {
    get.mockResolvedValue({ data: [{ id: "1", description: "Toyota Hilux", assetType: "VEHICLE", assetReference: "CA 123", sumInsured: 200000, notes: null }] })
    render(wrap(<ItemsPanel policyId="p1" policySum={300000} canWrite open />))
    expect(await screen.findByText("Toyota Hilux")).toBeTruthy()
    expect(screen.getByText(/less than the policy/)).toBeTruthy()
  })
  it("adds an item", async () => {
    get.mockResolvedValue({ data: [] }); post.mockResolvedValue({ data: {} })
    render(wrap(<ItemsPanel policyId="p1" policySum={null} canWrite open />))
    fireEvent.click(await screen.findByText("Add item"))
    const add = () => screen.getAllByText("Add item").at(-1) as HTMLElement
    expect((add().closest("button") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getAllByRole("textbox")[1], { target: { value: "Forklift" } })
    fireEvent.click(add())
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/insurance/policies/p1/items")
    expect(post.mock.calls[0][1].description).toBe("Forklift")
  })
  it("hides the buttons from read-only users and on finished policies", async () => {
    get.mockResolvedValue({ data: [{ id: "1", description: "Hilux", assetType: null, assetReference: null, sumInsured: null, notes: null }] })
    render(wrap(<ItemsPanel policyId="p1" policySum={null} canWrite={false} open />))
    await screen.findByText("Hilux")
    expect(screen.queryByText("Add item")).toBeNull(); expect(screen.queryByText("Remove")).toBeNull()
    cleanup()
    render(wrap(<ItemsPanel policyId="p1" policySum={null} canWrite open={false} />))
    await screen.findByText("Hilux")
    expect(screen.queryByText("Add item")).toBeNull()
  })
})

describe("contacts and documents", () => {
  it("shows a contact as a phone and email link", async () => {
    get.mockResolvedValue({ data: [{ id: "c", role: "CLAIMS", name: "Claims desk", phone: "0860 100 200", email: "claims@ins.co.za" }] })
    render(wrap(<ContactsPanel policyId="p1" canWrite open />))
    expect(await screen.findByText("Claims desk")).toBeTruthy()
    expect((screen.getByText("claims@ins.co.za") as HTMLAnchorElement).href).toMatch(/^mailto:/)
  })
  it("documents can still be added after the policy has ended; upload needs a valid file", async () => {
    get.mockResolvedValue({ data: [] })
    render(wrap(<DocumentsPanel policyId="p1" canWrite />))
    fireEvent.click(await screen.findByText("Add document"))
    const upload = screen.getByText("Upload").closest("button") as HTMLButtonElement
    expect(upload.disabled).toBe(true)
    const file = new File(["%PDF-1.4"], "schedule.pdf", { type: "application/pdf" })
    fireEvent.change(screen.getByLabelText("Document file"), { target: { files: [file] } })
    await waitFor(() => expect(upload.disabled).toBe(false))
    post.mockResolvedValue({ data: {} })
    fireEvent.click(upload)
    await waitFor(() => expect(post).toHaveBeenCalled())
    const [url, body] = post.mock.calls[0] as [string, FormData]
    expect(url).toBe("/api/v1/insurance/policies/p1/documents"); expect(body.get("docType")).toBe("SCHEDULE")
  })
})

describe("overview", () => {
  it("shows totals and what is ending", async () => {
    get.mockResolvedValue({ data: { totalSumInsured: 1150000, yearlyPremium: 5300, inForce: 3, startingLater: 0, endingSoon: 1, endedWithoutRenewal: 0,
      byLine: [{ lineOfBusiness: "MOTOR", policies: 2, sumInsured: 250000, yearlyPremium: 1300 }],
      soon: [{ id: "x", policyNumber: "A1", insurerName: "Santam", lineOfBusiness: "MOTOR", assetReference: "CA 1", expiryDate: "2027-01-05", daysLeft: 10 }] } })
    render(wrap(<OverviewTab />))
    expect(await screen.findByText("A1")).toBeTruthy()
    expect(screen.getByText("In 10 days")).toBeTruthy()
    expect(screen.getByText(/3 policies in force/)).toBeTruthy()
    expect(screen.getByText("With no renewal lined up")).toBeTruthy()
  })
})
