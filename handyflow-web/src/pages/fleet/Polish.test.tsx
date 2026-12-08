import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import VehicleLink, { vehiclePath } from "./VehicleLink"
import LoadFailed from "./LoadFailed"
import ModalKeys from "./ModalKeys"
import { buildAlerts } from "./fuelAnalytics.logic"

afterEach(cleanup)

describe("vehicle link", () => {
  it("builds the vehicle page address, with an optional tab", () => {
    expect(vehiclePath("abc")).toBe("/fleet/vehicles/abc"); expect(vehiclePath("a b", "Fuel & Usage")).toBe("/fleet/vehicles/a%20b?tab=Fuel%20%26%20Usage")
  })
  it("links the registration inside the app", () => {
    render(<MemoryRouter><VehicleLink vehicleId="v1" registration="CA 1" /></MemoryRouter>)
    expect(screen.getByText("CA 1").closest("a")?.getAttribute("href")).toBe("/fleet/vehicles/v1")
  })
  it("stays plain text with no vehicle id, no registration or no router", () => {
    const { container, unmount } = render(<MemoryRouter><VehicleLink registration="CA 1" /></MemoryRouter>); expect(container.querySelector("a")).toBeNull(); unmount()
    const r2 = render(<VehicleLink vehicleId="v1" registration="CA 1" />); expect(r2.container.querySelector("a")).toBeNull(); expect(r2.container.textContent).toBe("CA 1"); r2.unmount()
    expect(render(<VehicleLink vehicleId="v1" />).container.textContent).toBe("—")
  })
})

describe("load failed", () => {
  it("says it could not load and offers a retry", () => {
    const retry = vi.fn(); render(<LoadFailed what="trips" onRetry={retry} />)
    expect(screen.getByRole("alert").textContent).toMatch(/Couldn't load trips/); fireEvent.click(screen.getByText("Try again")); expect(retry).toHaveBeenCalled()
  })
})

describe("modal keys", () => {
  const modal = (onClose: () => void) => render(<button>opener</button>) && render(
    <div role="dialog" aria-modal="true" data-fleet-modal=""><ModalKeys onClose={onClose} /><h3>Start Trip</h3><input aria-label="First" /></div>)
  it("closes on Escape, names the dialog and focuses the first field", () => {
    const close = vi.fn(); modal(close)
    expect(screen.getByRole("dialog", { name: "Start Trip" })).toBeTruthy(); expect(document.activeElement).toBe(screen.getByLabelText("First"))
    fireEvent.keyDown(document, { key: "Escape" }); expect(close).toHaveBeenCalledTimes(1)
  })
  it("ties a label to the field beside it", () => {
    render(<div role="dialog" aria-modal="true" data-fleet-modal=""><ModalKeys onClose={() => {}} /><h3>Log fuel</h3><div><label>Litres</label><input /></div><div><label>Station</label><select><option>a</option></select></div></div>)
    expect(screen.getByLabelText("Litres").tagName).toBe("INPUT"); expect(screen.getByLabelText("Station").tagName).toBe("SELECT")
  })
  it("ignores other keys", () => { const close = vi.fn(); modal(close); fireEvent.keyDown(document, { key: "a" }); expect(close).not.toHaveBeenCalled() })
})

describe("alerts carry the vehicle", () => {
  it("passes the vehicle id for compliance and service alerts", () => {
    const a = buildAlerts({ fuel: [], accidents: [], vehicles: [{ id: "v9", registration: "X", status: "AVAILABLE", licenceExpiringSoon: true, licenceDiscExpiry: "2000-01-01", dueForService: true }] as never })
    expect(a.length).toBe(2); expect(a.every(x => x.vehicleId === "v9")).toBe(true)
  })
})
