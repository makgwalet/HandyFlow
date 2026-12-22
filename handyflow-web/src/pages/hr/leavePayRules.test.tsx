import { readFileSync } from "node:fs"
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import LeavePayRulesPanel from "./LeavePayRulesPanel"
import {
  canSetLeavePay, formFor, leavePayBody, leavePayProblem, ruleTypeLabel, unchanged, type LeavePayRuleRow,
} from "./leavePayRules.logic"
import { leaveLabel } from "./selfService.logic"

const get = vi.fn()
const put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))
const wrap = (ui: React.ReactElement) =>
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: unknown) => Promise.resolve({ data: { data } })

const row = (over: Partial<LeavePayRuleRow> = {}): LeavePayRuleRow =>
  ({ leaveType: "MATERNITY", mode: "FULL", percent: null, summary: "Paid in full", chosen: false, setAt: null, ...over })

describe("leave pay rule checks", () => {
  it("lets only payroll configuration admins change a rule", () => {
    expect(canSetLeavePay(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true)
    expect(canSetLeavePay(["HR_MANAGE", "PAYROLL_APPROVE"])).toBe(false)
  })
  it("catches a bad percentage or a missing reason before saving", () => {
    expect(leavePayProblem({ mode: "NONE", percent: "", reason: "Policy 2027" })).toBeNull()
    expect(leavePayProblem({ mode: "FULL", percent: "", reason: "Policy 2027" })).toBeNull()
    expect(leavePayProblem({ mode: "PERCENT", percent: "60", reason: "Policy 2027" })).toBeNull()
    expect(leavePayProblem({ mode: "PERCENT", percent: "60,5", reason: "Policy 2027" })).toBeNull()
    expect(leavePayProblem({ mode: "PERCENT", percent: "", reason: "Policy 2027" })).toMatch(/percentage of pay/)
    expect(leavePayProblem({ mode: "PERCENT", percent: "abc", reason: "Policy 2027" })).toMatch(/percentage of pay/)
    expect(leavePayProblem({ mode: "PERCENT", percent: "0", reason: "Policy 2027" })).toMatch(/more than 0/)
    expect(leavePayProblem({ mode: "PERCENT", percent: "100", reason: "Policy 2027" })).toMatch(/less than 100/)
    expect(leavePayProblem({ mode: "PERCENT", percent: "99.9", reason: "Policy 2027" })).toBeNull()
    expect(leavePayProblem({ mode: "HALF", percent: "", reason: "Policy 2027" })).toMatch(/Choose/)
    expect(leavePayProblem({ mode: "NONE", percent: "", reason: "ok" })).toMatch(/reason/)
    expect(leavePayProblem({ mode: "NONE", percent: "", reason: "     " })).toMatch(/reason/)
  })
  it("sends a percentage only for a percentage rule", () => {
    expect(leavePayBody({ mode: "PERCENT", percent: "60,5", reason: " Policy 2027 " })).toEqual({ mode: "PERCENT", percent: 60.5, reason: "Policy 2027" })
    expect(leavePayBody({ mode: "NONE", percent: "60", reason: "Policy 2027" })).toEqual({ mode: "NONE", percent: null, reason: "Policy 2027" })
  })
  it("starts the form from what is saved and knows when nothing changed", () => {
    expect(formFor(row({ mode: "PERCENT", percent: "60.00" }))).toEqual({ mode: "PERCENT", percent: "60", reason: "" })
    expect(formFor(row())).toEqual({ mode: "FULL", percent: "", reason: "" })
    expect(unchanged(row(), { mode: "FULL", percent: "", reason: "x" })).toBe(true)
    expect(unchanged(row(), { mode: "NONE", percent: "", reason: "x" })).toBe(false)
    expect(unchanged(row({ mode: "PERCENT", percent: "60.00" }), { mode: "PERCENT", percent: "60", reason: "" })).toBe(true)
    expect(unchanged(row({ mode: "PERCENT", percent: "60.00" }), { mode: "PERCENT", percent: "50", reason: "" })).toBe(false)
  })
  it("names the leave types, including parental", () => {
    expect(ruleTypeLabel("PARENTAL")).toBe("Parental leave")
    expect(ruleTypeLabel("MATERNITY")).toBe("Maternity leave")
    expect(leaveLabel("PARENTAL")).toBe("Parental")
  })
})

describe("Pay during leave panel", () => {
  beforeEach(() => { get.mockReset(); put.mockReset() })
  afterEach(cleanup)
  const rules = [row(), row({ leaveType: "PARENTAL", mode: "PERCENT", percent: 60, summary: "Paid at 60% of pay", chosen: true })]

  it("says plainly that an unchosen rule means full pay", async () => {
    get.mockImplementation(() => ok(rules))
    wrap(<LeavePayRulesPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    expect(await screen.findByText(/Not chosen yet: paid in full/)).toBeTruthy()
    expect(screen.getByText("Paid at 60% of pay")).toBeTruthy()
  })
  it("saves a rule with its reason", async () => {
    get.mockImplementation(() => ok(rules))
    put.mockResolvedValue(ok(rules))
    wrap(<LeavePayRulesPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    await screen.findByText(/Not chosen yet/)
    fireEvent.change(document.getElementById("lpr-MATERNITY-mode")!, { target: { value: "NONE" } })
    fireEvent.change(document.getElementById("lpr-MATERNITY-why")!, { target: { value: "Company leave policy 2027" } })
    fireEvent.click(screen.getByLabelText("Save Maternity leave rule"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/hr/leave-pay-rules/MATERNITY", { mode: "NONE", percent: null, reason: "Company leave policy 2027" }))
  })
  it("keeps Save off until something changed and a reason is given", async () => {
    get.mockImplementation(() => ok(rules))
    wrap(<LeavePayRulesPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    await screen.findByText(/Not chosen yet/)
    const save = screen.getByLabelText("Save Maternity leave rule") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(document.getElementById("lpr-MATERNITY-mode")!, { target: { value: "NONE" } })
    expect(save.disabled).toBe(true)
    fireEvent.change(document.getElementById("lpr-MATERNITY-why")!, { target: { value: "Company leave policy 2027" } })
    expect(save.disabled).toBe(false)
  })
  it("shows the server's reason when a rule is refused", async () => {
    get.mockImplementation(() => ok(rules))
    put.mockRejectedValue({ response: { data: { message: "Give a reason for the change." } } })
    wrap(<LeavePayRulesPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    await screen.findByText(/Not chosen yet/)
    fireEvent.change(document.getElementById("lpr-MATERNITY-mode")!, { target: { value: "NONE" } })
    fireEvent.change(document.getElementById("lpr-MATERNITY-why")!, { target: { value: "Company leave policy 2027" } })
    fireEvent.click(screen.getByLabelText("Save Maternity leave rule"))
    expect(await screen.findByText("Give a reason for the change.")).toBeTruthy()
  })
  it("shows the rules but no way to change them without payroll configuration access", async () => {
    get.mockImplementation(() => ok(rules))
    wrap(<LeavePayRulesPanel permissions={["HR_MANAGE"]} />)
    expect(await screen.findByText(/Not chosen yet/)).toBeTruthy()
    expect(screen.queryByLabelText("Save Maternity leave rule")).toBeNull()
    expect(screen.getByText(/Only someone with payroll configuration access/)).toBeTruthy()
  })
})

describe("Payroll checks screen", () => {
  it("shows the Pay during leave panel to the person's own permissions", () => {
    const src = readFileSync("src/pages/hr/PayrollChecksTab.tsx", "utf8")
    expect(src).toContain("<LeavePayRulesPanel permissions={user?.permissions ?? []} />")
  })
})
