import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import EquityProfilePanel from "./EquityProfilePanel"
import { canSeeProfile, canSetLevels, columnLabel, profileCsv, profileFileName } from "./equity.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn() } }))

const cols = ["AFRICAN_MALE", "AFRICAN_FEMALE", "FOREIGN_MALE", "FOREIGN_FEMALE", "NOT_RECORDED"]
const z = (o: Record<string, number> = {}) => Object.fromEntries(cols.map(c => [c, o[c] ?? 0]))
const profile = {
  asOf: "2026-12-22", columns: cols, peopleWithoutLevel: 1, peopleNotRecorded: 0, notes: ["worksheet", "1 person has no occupational level yet."],
  rows: [
    { level: "TOP_MANAGEMENT", label: "Top management", counts: z({ AFRICAN_FEMALE: 1 }), total: 1, disabled: 1 },
    { level: "NOT_SET", label: "No level set yet", counts: z({ AFRICAN_MALE: 1 }), total: 1, disabled: 0 },
    { level: "TOTAL", label: "Total", counts: z({ AFRICAN_FEMALE: 1, AFRICAN_MALE: 1 }), total: 2, disabled: 1 },
  ],
}
const people = { people: [{ employeeId: "e1", employeeName: "Thandi Zulu", jobTitle: "Manager", department: null, level: null }], levels: { TOP_MANAGEMENT: "Top management" } }

function wrap(perms: string[]) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><EquityProfilePanel permissions={perms} /></QueryClientProvider>)
}
afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) => url.includes("/profile") ? { data: { data: profile } } : { data: { data: people } })
  vi.mocked(apiClient.put).mockResolvedValue({ data: { data: null } })
})

describe("equity logic", () => {
  it("needs sensitive access to see it and HR_MANAGE to set levels", () => {
    expect(canSeeProfile(["HR_SENSITIVE_READ", "HR_REPORT_READ"])).toBe(true)
    expect(canSeeProfile(["HR_REPORT_READ"])).toBe(false)
    expect(canSeeProfile(["HR_SENSITIVE_READ"])).toBe(false)
    expect(canSetLevels(["HR_MANAGE"])).toBe(true)
    expect(canSetLevels(["HR_REPORT_READ"])).toBe(false)
  })
  it("labels the columns", () => {
    expect(columnLabel("AFRICAN_FEMALE")).toBe("African, female")
    expect(columnLabel("WHITE_MALE")).toBe("White, male")
    expect(columnLabel("FOREIGN_MALE")).toBe("Foreign national, male")
    expect(columnLabel("FOREIGN_FEMALE")).toBe("Foreign national, female")
    expect(columnLabel("NOT_RECORDED")).toBe("Not recorded")
  })
  it("writes a spreadsheet with headings, a row per level and the total", () => {
    const csv = profileCsv(profile as any)
    const lines = csv.split("\r\n")
    expect(lines[0]).toBe("\uFEFFOccupational level,African, male".replace("African, male", '"African, male"') + ',"African, female","Foreign national, male","Foreign national, female",Not recorded,Total,Of whom with a disability')
    expect(lines[1]).toBe("Top management,0,1,0,0,0,1,1")
    expect(lines[3]).toBe("Total,1,1,0,0,0,2,1")
    expect(profileFileName("2026-12-22")).toBe("equity-profile-2026-12-22.csv")
  })
})

describe("EquityProfilePanel", () => {
  it("shows nothing without sensitive access and does not ask for the data", async () => {
    const { container } = wrap(["HR_REPORT_READ"])
    expect(container.querySelector("section")).toBeNull()
    expect(apiClient.get).not.toHaveBeenCalled()
  })
  it("shows the profile with its worksheet warning", async () => {
    wrap(["HR_SENSITIVE_READ", "HR_REPORT_READ"])
    expect(await screen.findByText("Top management")).toBeTruthy()
    expect(screen.getByText(/not an Employment Equity form/)).toBeTruthy()
    expect(screen.getByText("No level set yet")).toBeTruthy()
    expect(screen.queryByText("Set occupational levels")).toBeNull()
  })
  it("lets an HR manager set a person's level", async () => {
    wrap(["HR_SENSITIVE_READ", "HR_REPORT_READ", "HR_MANAGE"])
    fireEvent.click(await screen.findByText("Set occupational levels"))
    const pick = await screen.findByLabelText("Occupational level for Thandi Zulu")
    fireEvent.change(pick, { target: { value: "TOP_MANAGEMENT" } })
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/equity/people/e1/level", { level: "TOP_MANAGEMENT" }))
  })
  it("shows nothing when the profile cannot be read", async () => {
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    const { container } = wrap(["HR_SENSITIVE_READ", "HR_REPORT_READ"])
    await waitFor(() => expect(container.querySelector("section")).toBeNull())
  })
})
