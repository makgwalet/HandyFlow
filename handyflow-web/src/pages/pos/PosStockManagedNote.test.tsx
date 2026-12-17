import { describe, it, expect, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import PosStockManagedNote from "./PosStockManagedNote"

describe("PosStockManagedNote", () => {
  afterEach(cleanup)
  it("explains where stock is managed and links to Supply Chain", () => {
    render(<PosStockManagedNote what="stock" />)
    expect(screen.getByRole("note").textContent).toMatch(/kept in Supply Chain/)
    expect(screen.getByRole("link").getAttribute("href")).toBe("/supply-chain")
  })
  it("has its own wording for orders", () => {
    render(<PosStockManagedNote what="orders" />)
    expect(screen.getByRole("note").textContent).toMatch(/Purchasing is done in Supply Chain/)
  })
})
