import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"
import SettingsTab from "./SettingsTab"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => false }))
afterEach(cleanup)

const setting = { key: "fuel.costs.driver_hour", type: "MONEY", label: "Driver cost per hour", help: null, unit: null, required: true, standard: "0", least: "0", most: "99999", choices: [], perBranch: false, sensitive: false, reason: false, mayChange: true }
const section = (module: string, title: string) => ({ key: module, title, module, readOnly: false, cards: [{ key: `${module}.costs`, title: `${title} costs`, help: null, screen: null, settings: [{ ...setting, key: `${module}.costs.driver_hour` }] }] })
const value = (key: string) => ({ key, value: "150", from: { place: "COMPANY", name: null }, own: true, without: "0", withoutFrom: { place: "STANDARD", name: null }, version: "1.a", mayChange: true, booked: [] })
function show(sections: unknown[]) {
  api.get.mockImplementation(async (url: string) => ({ data: url.endsWith("/definitions") ? { sections, entities: [], units: [] } : { scope: "COMPANY", name: null, values: [value("fuel.costs.driver_hour"), value("hr.costs.driver_hour")] } }))
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><SettingsTab /></MemoryRouter></QueryClientProvider>)
}

describe("the settings of Fuel in Fuel", () => {
  it("are the same cards as in Settings, only Fuel's, and are saved there", async () => {
    api.put.mockResolvedValue({ data: { scope: "COMPANY", name: null, values: [{ ...value("fuel.costs.driver_hour"), value: "175.5", version: "2.b" }] } })
    show([section("fuel", "Fuel"), section("hr", "HR")])
    const u = userEvent.setup(), box = await screen.findByLabelText("Driver cost per hour (R)")
    expect(screen.queryByText("HR costs")).toBeNull()
    await u.clear(box); await u.type(box, "175.5"); await u.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/settings/values", { changes: [{ key: "fuel.costs.driver_hour", value: "175.5", version: "1.a" }], reason: null, startsOn: null }))
  })
  it("say so when there is nothing for this person", async () => {
    show([section("hr", "HR")])
    expect(await screen.findByText("No settings for you here")).toBeTruthy()
  })
})
