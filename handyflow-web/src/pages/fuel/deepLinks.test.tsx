import { describe, expect, it } from "vitest"
import { render, screen } from "@testing-library/react"
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom"
import { deepLinkId, fuelDetailTarget } from "./deepLinks"
import { FuelDetailRedirect } from "./FuelDetailRedirect"

const ID = "3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b"

describe("fuel notification deep links", () => {
  it("sends a tank or delivery id to its section with the record selected", () => {
    expect(fuelDetailTarget("tanks", ID)).toBe(`/fuel/tanks?tank=${ID}`)
    expect(fuelDetailTarget("deliveries", ID)).toBe(`/fuel/deliveries?delivery=${ID}`)
  })
  it("ignores anything that is not a record id", () => {
    expect(fuelDetailTarget("tanks", "utilization-forecast")).toBeNull()
    expect(fuelDetailTarget("tanks", undefined)).toBeNull()
    expect(fuelDetailTarget("stock", ID)).toBeNull()
    expect(deepLinkId("?tank=%3Cscript%3E", "tank")).toBeNull()
  })
  it("reads the record id back from the query string", () => {
    expect(deepLinkId(`?tank=${ID}`, "tank")).toBe(ID)
    expect(deepLinkId(`?tank=${ID}`, "delivery")).toBeNull()
    expect(deepLinkId("", "tank")).toBeNull()
  })
  it("redirects the route a notification opens", () => {
    function Where() { const l = useLocation(); return <div data-testid="at">{l.pathname + l.search}</div> }
    render(
      <MemoryRouter initialEntries={[`/fuel/tanks/${ID}`]}>
        <Routes>
          <Route path="/fuel/tanks/:id" element={<FuelDetailRedirect section="tanks" />} />
          <Route path="/fuel/:section?" element={<Where />} />
        </Routes>
      </MemoryRouter>)
    expect(screen.getByTestId("at").textContent).toBe(`/fuel/tanks?tank=${ID}`)
  })
})
