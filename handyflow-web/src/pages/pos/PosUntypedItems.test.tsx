import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import PosUntypedItems from "./PosUntypedItems"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const report = (over = {}) => ({
  from: "2026-12-01", to: "2026-12-01", timeZone: "Africa/Johannesburg", itemsChecked: 3, itemsCapped: false,
  items: [
    { itemId: "a", name: "Window wash", sku: "WW1", kind: "NO_TYPE", qtySold: 4, lastSold: null },
    { itemId: "b", name: null, sku: null, kind: "NOT_FOUND", qtySold: 2, lastSold: null },
  ],
  notes: ["Fix the type in the Catalogue. This report changes nothing."], ...over,
})

describe("PosUntypedItems", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: report() } }) })
  afterEach(cleanup)

  it("lists items with no type and those no longer found", async () => {
    render(<PosUntypedItems />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText("3 items sold checked. 2 need a look.")).toBeTruthy())
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/reports/untyped-items")
    expect(screen.getByText("Window wash")).toBeTruthy()
    expect(screen.getByText("No type set")).toBeTruthy()
    expect(screen.getByText("(item not found)")).toBeTruthy()
  })

  it("says how many were checked when none needs a look", async () => {
    get.mockResolvedValue({ data: { data: report({ items: [] }) } })
    render(<PosUntypedItems />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText("3 items sold checked. None has an unset type.")).toBeTruthy())
  })

  it("shows the server's message when it refuses", async () => {
    get.mockRejectedValue({ response: { data: { message: "Choose at most 366 days at a time" } } })
    render(<PosUntypedItems />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/366/))
  })
})
