import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import EquityWorksheetsPanel from "./EquityWorksheetsPanel"
import { canSeeEquityPay, movementCsv, movementUrl, payCsv, payUrl, periodProblem, type EquityMovement, type EquityPay } from "./equityWorksheets.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))

const cols = ["AFRICAN_MALE", "AFRICAN_FEMALE"]
const z = (o: Record<string, number> = {}) => Object.fromEntries(cols.map(c => [c, o[c] ?? 0]))
const move: EquityMovement = { from: "2025-10-01", to: "2026-09-30", columns: cols, notes: ["worksheet", "Promotions are not shown."],
  recruitment: [{ level: "TOP_MANAGEMENT", label: "Top management", counts: z({ AFRICAN_FEMALE: 1 }), total: 1, disabled: 0 }, { level: "TOTAL", label: "Total", counts: z({ AFRICAN_FEMALE: 1 }), total: 1, disabled: 0 }],
  terminations: [{ level: "TOTAL", label: "Total", counts: z(), total: 0, disabled: 0 }] }
const pay: EquityPay = { asOf: "2026-12-22", notCounted: 1, notes: ["worksheet", "Annual basic salary only.", "foreign", "1 people are not in this table"],
  groups: [{ level: "TOP_MANAGEMENT", label: "Top management", column: null, count: 2, highest: 900000, lowest: 700000, mean: 800000, median: 800000 },
           { level: "TOP_MANAGEMENT", label: "Top management", column: "AFRICAN_FEMALE", count: 1, highest: 700000, lowest: 700000, mean: 700000, median: 700000 }] }
const all = ["HR_SENSITIVE_READ", "HR_REPORT_READ", "PAYROLL_READ"]

afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) => url.includes("/movement") ? { data: { data: move } } : { data: { data: pay } })
})

describe("equity worksheet logic", () => {
  it("builds urls and checks the period like the server", () => {
    expect(movementUrl("2025-10-01", "2026-09-30")).toBe("/api/v1/hr/equity/movement?from=2025-10-01&to=2026-09-30")
    expect(payUrl("2026-12-22")).toBe("/api/v1/hr/equity/pay?asOf=2026-12-22")
    expect(periodProblem("2025-10-01", "2026-09-30")).toBeNull()
    expect(periodProblem("2025-10-01", "2026-10-02")).not.toBeNull()
    expect(periodProblem("2025-10-01", "2026-10-01")).toBeNull()
    expect(periodProblem("2026-10-01", "2025-10-01")).not.toBeNull()
    expect(periodProblem("", "2025-10-01")).not.toBeNull()
  })
  it("pay needs the sensitive, report and payroll rights", () => {
    expect(canSeeEquityPay(all)).toBe(true)
    expect(canSeeEquityPay(["HR_SENSITIVE_READ", "HR_REPORT_READ"])).toBe(false)
    expect(canSeeEquityPay(["HR_REPORT_READ", "PAYROLL_READ"])).toBe(false)
  })
  it("makes spreadsheets with readable headings", () => {
    const m = movementCsv(move)
    expect(m).toContain("Recruitment"); expect(m).toContain("Terminations"); expect(m).toContain("African, female")
    const p = payCsv(pay)
    expect(p).toContain("All in this level"); expect(p).toContain("700000")
  })
})

describe("EquityWorksheetsPanel", () => {
  it("shows nothing without access to sensitive records and fetches nothing until asked", () => {
    const { container } = render(<EquityWorksheetsPanel permissions={["HR_REPORT_READ"]} />)
    expect(container.textContent).toBe(""); expect(apiClient.get).not.toHaveBeenCalled()
    cleanup()
    render(<EquityWorksheetsPanel permissions={all} />)
    expect(apiClient.get).not.toHaveBeenCalled()
  })
  it("shows who joined and left, with its notes", async () => {
    render(<EquityWorksheetsPanel permissions={all} />)
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2025-10-01" } }); fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-09-30" } })
    fireEvent.click(screen.getByText("Show who joined and left"))
    expect(await screen.findByLabelText("Recruitment")).toBeTruthy(); expect(screen.getByLabelText("Terminations")).toBeTruthy()
    expect(screen.getByText("Promotions are not shown.")).toBeTruthy()
    expect(vi.mocked(apiClient.get).mock.calls[0][0]).toBe("/api/v1/hr/equity/movement?from=2025-10-01&to=2026-09-30")
  })
  it("refuses a period over a year before asking the server", () => {
    render(<EquityWorksheetsPanel permissions={all} />)
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2024-01-01" } }); fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-01-01" } })
    expect((screen.getByText("Show who joined and left") as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText("The period is at most one year.")).toBeTruthy()
  })
  it("shows annual basic pay only to someone who may see pay", async () => {
    render(<EquityWorksheetsPanel permissions={["HR_SENSITIVE_READ", "HR_REPORT_READ"]} />)
    expect(screen.queryByText("Show annual basic pay")).toBeNull()
    cleanup()
    render(<EquityWorksheetsPanel permissions={all} />)
    fireEvent.click(screen.getByText("Show annual basic pay"))
    const region = await screen.findByLabelText("Annual basic pay")
    expect(/R\s?900\D?000/.test(region.textContent ?? "")).toBe(true)
    expect(/R\s?700\D?000/.test(region.textContent ?? "")).toBe(true)
    expect(screen.getByText("Annual basic salary only.")).toBeTruthy()
  })
  it("explains a refusal", async () => {
    vi.mocked(apiClient.get).mockRejectedValue({ response: { data: { message: "The period is at most one year." } } })
    render(<EquityWorksheetsPanel permissions={all} />)
    fireEvent.click(screen.getByText("Show who joined and left"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("at most one year"))
  })
})
