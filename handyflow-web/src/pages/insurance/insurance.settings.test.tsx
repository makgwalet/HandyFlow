import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import SettingsTab from "./SettingsTab"
import { isScopeRefusal, scopeText, settingsProblem, settingsRequest, toggleLine } from "./insurance.logic"

const get = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a), post: vi.fn(), delete: vi.fn() } }))
afterEach(() => { cleanup(); get.mockReset(); put.mockReset() })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SettingsTab /></QueryClientProvider>)

describe("access logic", () => {
  it("describes and toggles", () => {
    expect(scopeText([])).toBe("All types of cover")
    expect(scopeText(["PROPERTY", "MOTOR"])).toBe("Motor, Property")
    expect(toggleLine(["MOTOR"], "PROPERTY")).toEqual(["MOTOR", "PROPERTY"])
    expect(toggleLine(["MOTOR"], "MOTOR")).toEqual([])
  })
  it("checks and builds the settings request", () => {
    expect(settingsProblem("")).toBeNull(); expect(settingsProblem("-1")).toMatch(/0 or more/); expect(settingsProblem("abc")).toMatch(/0 or more/)
    expect(settingsRequest(true, "5000")).toEqual({ separateSettlement: true, settlementApprovalOver: 5000, approveCancel: false, approveLowerSum: false })
    expect(settingsRequest(false, "5000")).toEqual({ separateSettlement: false, settlementApprovalOver: null, approveCancel: false, approveLowerSum: false })
    expect(settingsRequest(true, " ")).toEqual({ separateSettlement: true, settlementApprovalOver: null, approveCancel: false, approveLowerSum: false })
  })
  it("spots a limited-access refusal", () => {
    expect(isScopeRefusal({ response: { status: 403 } })).toBe(true)
    expect(isScopeRefusal({ response: { status: 500 } })).toBe(false)
    expect(isScopeRefusal(null)).toBe(false)
  })
})

describe("SettingsTab", () => {
  const answer = async (url: string) => url.endsWith("/users")
    ? { data: { data: [{ id: "u1", name: "Amy Ash", email: "a@x.co", lines: ["MOTOR"] }, { id: "u2", name: "Zed Zulu", email: "z@x.co", lines: [] }] } }
    : { data: { data: { separateSettlement: false, settlementApprovalOver: null, approveCancel: false, approveLowerSum: false } } }
  it("saves the settlement check", async () => {
    get.mockImplementation(answer); put.mockResolvedValue({ data: {} })
    wrap()
    await userEvent.click(await screen.findByRole("checkbox", { name: "" }).catch(() => screen.getAllByRole("checkbox")[0]))
    await userEvent.type(await screen.findByLabelText("Threshold"), "5000")
    await userEvent.click(screen.getAllByText("Save")[0])
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/insurance/settings", { separateSettlement: true, settlementApprovalOver: 5000, approveCancel: false, approveLowerSum: false }))
  })
  it("limits a person to a type of cover", async () => {
    get.mockImplementation(answer); put.mockResolvedValue({ data: {} })
    wrap()
    await userEvent.click(await screen.findByRole("checkbox", { name: "Zed Zulu: Property" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/insurance/settings/users/u2/scope", { lines: ["PROPERTY"] }))
  })
})
