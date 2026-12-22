import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import UifDeclarationSettingsPanel from "./UifDeclarationSettingsPanel"
import UifDeclarationButton from "./UifDeclarationButton"
import { canSetUifDeclaration, uifDeclarationCheckUrl, uifDeclarationUrl, uifSettingsBody, uifSettingsProblem, validFileNumber, type UifDeclarationCheck, type UifDeclarationSettings } from "./uifDeclaration.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn() } }))

const unset: UifDeclarationSettings = { set: false, uifReference: null, payeNumber: null, contactPerson: null, contactPhone: null, contactEmail: null }
const check: UifDeclarationCheck = { filename: "01234568.001", employees: 2, totalRemuneration: 3000, totalSubjectToUif: 3000, totalUif: 60, agreesWithEmp201: true, problems: ["Nkosi Sipho (E1): no date of birth on record."] }
const client = () => new QueryClient({ defaultOptions: { queries: { retry: false } } })

afterEach(() => cleanup())
beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset() })

describe("UIF declaration logic", () => {
  it("builds the urls, test file by default in the check", () => {
    expect(uifDeclarationUrl("a", false, 2)).toBe("/api/v1/hr/emp201/a/uif-declaration?live=false&fileNumber=2")
    expect(uifDeclarationUrl("a", true, 2)).toContain("live=true")
    expect(uifDeclarationCheckUrl("a", 1)).toBe("/api/v1/hr/emp201/a/uif-declaration/check?fileNumber=1")
    expect(validFileNumber(0)).toBe(false); expect(validFileNumber(999)).toBe(true); expect(validFileNumber(1000)).toBe(false); expect(validFileNumber(1.5)).toBe(false)
  })
  it("checks the details and sends blanks as nulls", () => {
    expect(uifSettingsProblem("1234567/8", "7123456789", "Thandi", "011", "a@b.co", "first time")).toBeNull()
    expect(uifSettingsProblem("ABC", "", "T", "1", "", "first time")).not.toBeNull()
    expect(uifSettingsProblem("1234567/8", "8123456789", "T", "1", "", "first time")).not.toBeNull()
    expect(uifSettingsProblem("1234567/8", "", "", "1", "", "first time")).not.toBeNull()
    expect(uifSettingsProblem("1234567/8", "", "T", "", "", "first time")).not.toBeNull()
    expect(uifSettingsProblem("1234567/8", "", "T", "1", "bad", "first time")).not.toBeNull()
    expect(uifSettingsProblem("1234567/8", "", "T", "1", "", "no")).not.toBeNull()
    expect(uifSettingsBody(" 1234567/8 ", "", " T ", " 1 ", "", " why now ")).toEqual({ uifReference: "1234567/8", payeNumber: null, contactPerson: "T", contactPhone: "1", contactEmail: null, reason: "why now" })
    expect(canSetUifDeclaration(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true); expect(canSetUifDeclaration(["PAYROLL_READ"])).toBe(false)
  })
})

describe("UifDeclarationSettingsPanel", () => {
  const wrap = (perms: string[]) => render(<QueryClientProvider client={client()}><UifDeclarationSettingsPanel permissions={perms} /></QueryClientProvider>)
  it("says nothing is set, and saves with a reason", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: unset } }); vi.mocked(apiClient.put).mockResolvedValue({ data: { data: unset } })
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    expect(await screen.findByText(/Not set yet/)).toBeTruthy()
    const save = screen.getByLabelText("Save UIF declaration details") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("UIF reference number"), { target: { value: "1234567/8" } })
    fireEvent.change(screen.getByLabelText("Contact person"), { target: { value: "Thandi" } })
    fireEvent.change(screen.getByLabelText("Contact telephone"), { target: { value: "0115550000" } })
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "first set up" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(apiClient.put).toHaveBeenCalled())
    expect(vi.mocked(apiClient.put).mock.calls[0][1]).toEqual({ uifReference: "1234567/8", payeNumber: null, contactPerson: "Thandi", contactPhone: "0115550000", contactEmail: null, reason: "first set up" })
  })
  it("is read-only without the configure right and hidden when the call is refused", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { ...unset, set: true, uifReference: "1234568" } } })
    wrap(["PAYROLL_READ"])
    expect(await screen.findByText(/Only someone who configures payroll/)).toBeTruthy()
    expect(screen.queryByLabelText("Save UIF declaration details")).toBeNull()
    cleanup()
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    const { container } = wrap(["PAYROLL_READ"])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(container.textContent).toBe("")
  })
})

describe("UifDeclarationButton", () => {
  it("shows what needs a look and downloads a TEST file by default", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({ data: { data: check } }).mockResolvedValueOnce({ data: "x" })
    ;(globalThis.URL as any).createObjectURL = vi.fn(() => "blob:x"); (globalThis.URL as any).revokeObjectURL = vi.fn()
    render(<UifDeclarationButton emp201Id="e1" period="2026-11" />)
    fireEvent.click(screen.getByLabelText("UIF declaration 2026-11"))
    expect(await screen.findByText(/no date of birth on record/)).toBeTruthy()
    expect(screen.getByText(/Nothing is sent from here/)).toBeTruthy()
    fireEvent.click(screen.getByText("Download TEST file"))
    await waitFor(() => expect(vi.mocked(apiClient.get).mock.calls[1][0]).toBe("/api/v1/hr/emp201/e1/uif-declaration?live=false&fileNumber=1"))
  })
  it("warns when the total does not agree with the EMP201 and explains a refusal", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({ data: { data: { ...check, agreesWithEmp201: false, problems: [] } } })
    render(<UifDeclarationButton emp201Id="e1" period="2026-11" />)
    fireEvent.click(screen.getByLabelText("UIF declaration 2026-11"))
    expect(await screen.findByText(/does not agree with the EMP201/)).toBeTruthy()
    expect(screen.getByText("Nothing needs a look.")).toBeTruthy()
    cleanup()
    vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.get).mockRejectedValue(new Error("409"))
    render(<UifDeclarationButton emp201Id="e1" period="2026-11" />)
    fireEvent.click(screen.getByLabelText("UIF declaration 2026-11"))
    expect(await screen.findByText(/could not be made/)).toBeTruthy()
  })
})
