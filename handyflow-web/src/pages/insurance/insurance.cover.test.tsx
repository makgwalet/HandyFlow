import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => true, usePermission: () => true }))
import { apiClient } from "../../api/client"
import CoverGapTab from "./CoverGapTab"
import { CoverBadge } from "./CoverBadge"
import { ItemsPanel } from "./policyParts"
import { gapHeadline, itemRequest, emptyItem } from "./insurance.logic"

afterEach(() => { cleanup(); vi.clearAllMocks() })
const wrap = (ui: React.ReactNode) => <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>
const get = apiClient.get as any, post = apiClient.post as any
const NOW = new Date("2026-12-20T10:00:00")
const row = (o: any) => ({ source: "fleet", sourceName: "Fleet", assetId: "a" + Math.random(), name: "Hilux", reference: "CA 1", assetType: "VEHICLE", acquiredOn: null, state: "NONE", coveredUntil: null, policyId: null, policyNumber: null, excluded: false, excludeReason: null, ...o })

describe("the one-line message", () => {
  it("names the vehicles bought this year that are not on a policy", () => {
    const rows = [row({ acquiredOn: "2026-03-01" }), row({ acquiredOn: "2026-05-01" }), row({ acquiredOn: "2026-06-01" }), row({ acquiredOn: "2024-01-01" }), row({ state: "COVERED", acquiredOn: "2026-02-01" })]
    expect(gapHeadline(rows, NOW)).toBe("Three vehicles bought this year are not on any policy.")
  })
  it("uses the singular, and the right noun for the kind of asset", () => {
    expect(gapHeadline([row({ acquiredOn: "2026-03-01" })], NOW)).toBe("One vehicle bought this year is not on any policy.")
    expect(gapHeadline([row({ assetType: "EQUIPMENT", acquiredOn: "2026-03-01" }), row({ assetType: "EQUIPMENT", acquiredOn: "2026-03-02" })], NOW)).toBe("Two machines bought this year are not on any policy.")
    expect(gapHeadline([row({ assetType: "PROPERTY" })], NOW)).toBe("One building is not on any policy.")
    expect(gapHeadline([row({ acquiredOn: "2026-03-01" }), row({ assetType: "PROPERTY", acquiredOn: "2026-03-01" })], NOW)).toBe("Two assets bought this year are not on any policy.")
  })
  it("ignores covered and 'not needed' assets, and handles empty and all-covered", () => {
    expect(gapHeadline([row({ state: "COVERED" }), row({ excluded: true })], NOW)).toBe("Every asset we know about is on a policy.")
    expect(gapHeadline([], NOW)).toMatch(/No vehicles/)
    expect(gapHeadline([row({ state: "LAPSED" })], NOW)).toBe("One vehicle is not on any policy.")
    expect(gapHeadline(Array.from({ length: 12 }, () => row({})), NOW)).toBe("12 vehicles are not on any policy.")
  })
})

const GAP = { total: 3, covered: 1, lapsed: 0, startsLater: 0, uncovered: 2, excluded: 0, sourcesChecked: ["Fleet"],
  rows: [row({ assetId: "x1", name: "Ford Ranger", reference: "CA 2", acquiredOn: "2026-04-01" }), row({ assetId: "x2", name: "Toyota Hilux", state: "COVERED", coveredUntil: "2027-03-01", policyId: "p1", policyNumber: "P-1" }), row({ assetId: "x3", name: "Old bakkie" })] }

describe("cover gaps screen", () => {
  it("shows what needs attention first, and the covered ones on request", async () => {
    get.mockResolvedValue({ data: GAP })
    render(wrap(<CoverGapTab />))
    expect(await screen.findByText("Ford Ranger")).toBeTruthy()
    expect(screen.queryByText("Toyota Hilux")).toBeNull()
    fireEvent.click(screen.getByText("Covered"))
    expect(await screen.findByText("Toyota Hilux")).toBeTruthy()
    expect(screen.getByText("P-1")).toBeTruthy()
  })
  it("marks an asset as not needed, with a reason", async () => {
    get.mockResolvedValue({ data: GAP }); post.mockResolvedValue({ data: {} })
    render(wrap(<CoverGapTab />))
    await screen.findByText("Ford Ranger")
    fireEvent.click(screen.getAllByText("Not needed")[1]) // [0] is the filter button
    fireEvent.change(await screen.findByRole("textbox"), { target: { value: "Owner insures it" } })
    fireEvent.click(screen.getByText("Mark as not needed"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/insurance/cover-gap/exclusions")
    expect(post.mock.calls[0][1]).toMatchObject({ source: "fleet", assetId: "x1", reason: "Owner insures it" })
  })
})

describe("cover badge", () => {
  it("says covered until when covered, and shows nothing if the call fails", async () => {
    get.mockResolvedValueOnce({ data: { state: "COVERED", coveredUntil: "2027-03-01", policyNumber: "P-1", insurerName: "Santam" } })
    render(wrap(<CoverBadge source="fleet" assetId="v1" />))
    expect(await screen.findByText(/Covered until/)).toBeTruthy()
    cleanup()
    get.mockRejectedValueOnce(new Error("x"))
    const { container } = render(wrap(<CoverBadge source="fleet" assetId="v2" />))
    await waitFor(() => expect(get).toHaveBeenCalledTimes(2))
    expect(container.textContent).toBe("")
  })
})

describe("linking an item to an asset", () => {
  it("picks an asset from the search, fills the item and sends the link", async () => {
    get.mockImplementation(async (url: string) => url.endsWith("/items") ? { data: [] } : { data: [{ source: "fleet", sourceName: "Fleet", assetId: "v1", name: "Toyota Hilux 2019", reference: "CA 123", assetType: "VEHICLE", state: "NONE", coveredUntil: null }] })
    post.mockResolvedValue({ data: {} })
    render(wrap(<ItemsPanel policyId="p1" policySum={null} canWrite open />))
    fireEvent.click(await screen.findByText("Add item"))
    fireEvent.click(await screen.findByText(/Toyota Hilux 2019/))
    expect(await screen.findByText("Toyota Hilux 2019", { selector: "b" })).toBeTruthy()
    fireEvent.click(screen.getAllByText("Add item").at(-1) as HTMLElement)
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][1]).toMatchObject({ description: "Toyota Hilux 2019", assetType: "VEHICLE", assetReference: "CA 123", assetSource: "fleet", assetId: "v1" })
  })
  it("sends no link for a hand-typed item", () => {
    expect(itemRequest({ ...emptyItem(), description: "Generator" })).toMatchObject({ assetSource: null, assetId: null })
  })
})
