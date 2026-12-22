import { readFileSync } from "node:fs"
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import RetentionPanel from "./RetentionPanel"
import { ANONYMISE_WARNING, canAnonymise, canSetRetention, retentionBody, retentionProblem, sameAsSaved, summary, type RetentionView } from "./retention.logic"

const get = vi.fn()
const put = vi.fn()
const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a), post: (...a: unknown[]) => post(...a) } }))
const wrap = (ui: React.ReactElement) =>
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: unknown) => Promise.resolve({ data: { data } })

const off: RetentionView = { retention: { years: null, setAt: null, minimumYears: 5 }, leavers: [] }
const on: RetentionView = {
  retention: { years: 5, setAt: "2026-12-01T10:00:00Z", minimumYears: 5 },
  leavers: [
    { employeeId: "e1", employeeNumber: "E-001", name: "Lerato Dlamini", endDate: "2020-01-31", eligibleFrom: "2025-01-31", due: true, anonymised: false },
    { employeeId: "e2", employeeNumber: "E-002", name: "Sipho Mthembu", endDate: "2023-06-30", eligibleFrom: "2028-06-30", due: false, anonymised: false },
  ],
}

describe("retention checks", () => {
  it("lets payroll configuration set the period and HR managers with sensitive access anonymise", () => {
    expect(canSetRetention(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true)
    expect(canSetRetention(["HR_MANAGE"])).toBe(false)
    expect(canAnonymise(["HR_MANAGE", "HR_SENSITIVE_READ"])).toBe(true)
    expect(canAnonymise(["HR_MANAGE"])).toBe(false)
    expect(canAnonymise(["HR_SENSITIVE_READ"])).toBe(false)
  })
  it("refuses less than five years, a fraction or a missing reason, and allows blank to switch off", () => {
    expect(retentionProblem({ years: "5", reason: "Adviser says so" })).toBeNull()
    expect(retentionProblem({ years: "", reason: "Switching off" })).toBeNull()
    expect(retentionProblem({ years: "4", reason: "Adviser says so" })).toMatch(/at least 5 years/)
    expect(retentionProblem({ years: "5.5", reason: "Adviser says so" })).toMatch(/whole number/)
    expect(retentionProblem({ years: "abc", reason: "Adviser says so" })).toMatch(/whole number/)
    expect(retentionProblem({ years: "51", reason: "Adviser says so" })).toMatch(/50 years/)
    expect(retentionProblem({ years: "7", reason: "ok" })).toMatch(/reason/)
  })
  it("sends null years to switch off and knows when nothing changed", () => {
    expect(retentionBody({ years: " 7 ", reason: " Adviser " })).toEqual({ years: 7, reason: "Adviser" })
    expect(retentionBody({ years: "", reason: "Off" })).toEqual({ years: null, reason: "Off" })
    expect(sameAsSaved(on.retention, { years: "5", reason: "" })).toBe(true)
    expect(sameAsSaved(on.retention, { years: "6", reason: "" })).toBe(false)
    expect(sameAsSaved(off.retention, { years: "", reason: "" })).toBe(true)
  })
  it("says plainly that nobody is anonymised until a period is set", () => {
    expect(summary(off.retention)).toMatch(/nobody is anonymised/)
    expect(summary(on.retention)).toMatch(/5 years/)
  })
})

describe("Keeping leavers' details panel", () => {
  beforeEach(() => { get.mockReset(); put.mockReset(); post.mockReset() })
  afterEach(cleanup)

  it("shows no leavers while no period is set", async () => {
    get.mockReturnValue(ok(off))
    wrap(<RetentionPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    expect(await screen.findByText(/nobody is anonymised/i)).toBeTruthy()
    expect(screen.queryByText(/People who have left/)).toBeNull()
  })
  it("saves a period with its reason", async () => {
    get.mockReturnValue(ok(off))
    put.mockReturnValue(ok(on))
    wrap(<RetentionPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    await screen.findByLabelText(/Years to keep/)
    fireEvent.change(screen.getByLabelText(/Years to keep/), { target: { value: "5" } })
    fireEvent.change(screen.getByLabelText(/Reason for the change/), { target: { value: "Adviser says 5 years" } })
    fireEvent.click(screen.getByLabelText("Save retention period"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/hr/retention", { years: 5, reason: "Adviser says 5 years" }))
  })
  it("keeps Save off for four years", async () => {
    get.mockReturnValue(ok(off))
    wrap(<RetentionPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    await screen.findByLabelText(/Years to keep/)
    fireEvent.change(screen.getByLabelText(/Years to keep/), { target: { value: "4" } })
    fireEvent.change(screen.getByLabelText(/Reason for the change/), { target: { value: "Adviser says so" } })
    expect((screen.getByLabelText("Save retention period") as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/at least 5 years/)).toBeTruthy()
  })
  it("offers Anonymise only for a leaver whose period has run out, and asks first", async () => {
    get.mockReturnValue(ok(on))
    post.mockReturnValue(ok(on))
    wrap(<RetentionPanel permissions={["HR_MANAGE", "HR_SENSITIVE_READ"]} />)
    await screen.findByText("Lerato Dlamini")
    expect(screen.queryByLabelText("Anonymise Sipho Mthembu")).toBeNull()
    expect(screen.getByText(/Kept until 2028-06-30/)).toBeTruthy()
    fireEvent.click(screen.getByLabelText("Anonymise Lerato Dlamini"))
    expect(screen.getByText(ANONYMISE_WARNING)).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText("Anonymise now"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/hr/retention/employees/e1/anonymise"))
  })
  it("cancelling the question anonymises nobody", async () => {
    get.mockReturnValue(ok(on))
    wrap(<RetentionPanel permissions={["HR_MANAGE", "HR_SENSITIVE_READ"]} />)
    await screen.findByText("Lerato Dlamini")
    fireEvent.click(screen.getByLabelText("Anonymise Lerato Dlamini"))
    fireEvent.click(screen.getByText("Cancel"))
    expect(post).not.toHaveBeenCalled()
    expect(screen.queryByText("Anonymise now")).toBeNull()
  })
  it("hides the button from someone without sensitive access and says why", async () => {
    get.mockReturnValue(ok(on))
    wrap(<RetentionPanel permissions={["PAYROLL_READ"]} />)
    await screen.findByText("Lerato Dlamini")
    expect(screen.queryByLabelText("Anonymise Lerato Dlamini")).toBeNull()
    expect(screen.getByText(/needs HR management and access to sensitive records/)).toBeTruthy()
  })
  it("shows the server's refusal", async () => {
    get.mockReturnValue(ok(on))
    post.mockRejectedValue({ response: { data: { message: "Their details are kept until 2025-01-31." } } })
    wrap(<RetentionPanel permissions={["HR_MANAGE", "HR_SENSITIVE_READ"]} />)
    await screen.findByText("Lerato Dlamini")
    fireEvent.click(screen.getByLabelText("Anonymise Lerato Dlamini"))
    fireEvent.click(screen.getByText("Anonymise now"))
    expect(await screen.findByRole("alert")).toBeTruthy()
    expect(screen.getByText(/kept until 2025-01-31/)).toBeTruthy()
  })
  it("copes with an odd answer", async () => {
    get.mockReturnValue(ok({}))
    wrap(<RetentionPanel permissions={[]} />)
    expect(await screen.findByText(/Keeping leavers/)).toBeTruthy()
  })
  it("is part of the Payroll checks tab", () => {
    expect(readFileSync("src/pages/hr/PayrollChecksTab.tsx", "utf8")).toContain("<RetentionPanel permissions={user?.permissions ?? []} />")
  })
})
