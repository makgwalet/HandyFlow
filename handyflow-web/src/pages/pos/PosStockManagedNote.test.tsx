import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import PosStockManagedNote from "./PosStockManagedNote"

let perms: string[] = []
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (ps: string[]) => ps.some((p) => perms.includes(p)) }))

describe("PosStockManagedNote", () => {
  beforeEach(() => { perms = [] })
  afterEach(cleanup)
  it("explains where stock is managed and links to Supply Chain", () => {
    render(<PosStockManagedNote what="stock" />)
    expect(screen.getByRole("note").textContent).toMatch(/kept in Supply Chain/)
    expect(screen.getByText("Open Supply Chain").getAttribute("href")).toBe("/supply-chain")
  })
  it("has its own wording for orders and no counts link", () => {
    perms = ["SCM_COUNT"]
    render(<PosStockManagedNote what="orders" />)
    expect(screen.getByRole("note").textContent).toMatch(/Purchasing is done in Supply Chain/)
    expect(screen.queryByText("Stock counts")).toBeNull()
  })
  it("links to stock counts only for someone who can see them", () => {
    render(<PosStockManagedNote what="stock" />)
    expect(screen.queryByText("Stock counts")).toBeNull()
    cleanup()
    perms = ["SCM_COUNT"]
    render(<PosStockManagedNote what="stock" />)
    expect(screen.getByText("Stock counts").getAttribute("href")).toBe("/supply-chain/stock-counts")
  })
})
