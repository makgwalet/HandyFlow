import { readFileSync } from "node:fs"
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import MyPay from "./MyPay"
import MyLeave from "./MyLeave"
import { HR_SECTIONS } from "../../navigation/moduleSections"
import {
  balanceLine, canCancelOwn, cancelHelp, certificateNote, leaveLabel, myRequestBody, myRequestProblem, newestFirst, notLinkedText, payslipFileName, rand,
  statusLabel, EMPTY_MY_LEAVE, type MyPayslip,
} from "./selfService.logic"

const get = vi.fn()
const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))

const wrap = (ui: React.ReactElement) =>
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: unknown) => Promise.resolve({ data: { data } })
const ME = { linked: true, employeeId: "e1", fullName: "Thandi Nkosi", employeeNumber: "E001", jobTitle: "Clerk", reason: null }
const slip = (over: Partial<MyPayslip> = {}): MyPayslip => ({ id: "s1", payRunNumber: "PR-2026-11", taxYear: 2027, createdAt: "2026-11-25T08:00:00Z", grossSalary: 20000, totalEarnings: 20000, totalDeductions: 4500.5, netPay: 15499.5, payeAmount: 3000, uifEmployee: 177.12, ...over })

describe("self-service wording", () => {
  it("shows rand amounts with spaces and two decimals", () => {
    expect(rand(15499.5)).toBe("R 15 499.50")
    expect(rand("1234567.8")).toBe("R 1 234 567.80")
    expect(rand(null)).toBe("R 0.00")
    expect(rand(-50)).toBe("-R 50.00")
  })
  it("names the PDF from the pay run", () => {
    expect(payslipFileName({ payRunNumber: "PR-2026/11" })).toBe("payslip-PR-2026_11.pdf")
  })
  it("lists the newest payslip first", () => {
    const rows = newestFirst([slip({ id: "a", createdAt: "2026-10-25T08:00:00Z", payRunNumber: "PR-10" }), slip({ id: "b", createdAt: "2026-11-25T08:00:00Z", payRunNumber: "PR-11" })])
    expect(rows.map(r => r.id)).toEqual(["b", "a"])
  })
  it("words the leave types and statuses", () => {
    expect(leaveLabel("FAMILY_RESPONSIBILITY")).toBe("Family responsibility")
    expect(leaveLabel("SABBATICAL")).toBe("Sabbatical")
    expect(leaveLabel("ANNUAL")).toBe("Annual")
    expect(leaveLabel("UNPAID")).toBe("Unpaid")
    expect(statusLabel("PENDING")).toBe("Waiting for approval")
    expect(statusLabel("REJECTED")).toBe("Not approved")
  })
  it("words a balance", () => {
    expect(balanceLine({ availableDays: 12, takenDays: 8, pendingDays: 2 })).toBe("12 days available (8 taken, 2 waiting for approval)")
    expect(balanceLine({ availableDays: 1, takenDays: 0, pendingDays: 0 })).toBe("1 day available")
  })
  it("lets an employee cancel only a request that is waiting", () => {
    expect(canCancelOwn({ status: "PENDING" })).toBe(true)
    expect(canCancelOwn({ status: "APPROVED" })).toBe(false)
    expect(canCancelOwn({ status: "REJECTED" })).toBe(false)
    expect(canCancelOwn({ status: "CANCELLED" })).toBe(false)
    expect(cancelHelp({ status: "APPROVED" })).toMatch(/manager or HR/)
    expect(cancelHelp({ status: "PENDING" })).toBeNull()
  })
  it("catches a bad request before sending it", () => {
    const f = { ...EMPTY_MY_LEAVE }
    expect(myRequestProblem(f)).toMatch(/first and last day/)
    expect(myRequestProblem({ ...f, startDate: "2026-12-10", endDate: "2026-12-09" })).toMatch(/before the first/)
    expect(myRequestProblem({ ...f, startDate: "2026-12-10", endDate: "2026-12-11", halfDay: true })).toMatch(/half day/)
    expect(myRequestProblem({ ...f, startDate: "2026-12-12", endDate: "2026-12-13" })).toMatch(/no working day/)
    expect(myRequestProblem({ ...f, startDate: "2026-12-10", endDate: "2026-12-11" })).toBeNull()
  })
  it("sends no employee id and leaves a blank reason out", () => {
    const body = myRequestBody({ ...EMPTY_MY_LEAVE, startDate: "2026-12-10", endDate: "2026-12-11", reason: "  " })
    expect(body).toEqual({ leaveType: "ANNUAL", startDate: "2026-12-10", endDate: "2026-12-11", halfDay: false, reason: null, medicalCertificate: false })
    expect(Object.keys(body)).not.toContain("employeeId")
  })
  it("reminds about a certificate for longer sick leave only", () => {
    expect(certificateNote({ ...EMPTY_MY_LEAVE, leaveType: "SICK", startDate: "2026-12-08", endDate: "2026-12-10" })).toMatch(/medical certificate/)
    expect(certificateNote({ ...EMPTY_MY_LEAVE, leaveType: "SICK", startDate: "2026-12-08", endDate: "2026-12-09" })).toBeNull()
    expect(certificateNote({ ...EMPTY_MY_LEAVE, leaveType: "ANNUAL", startDate: "2026-12-08", endDate: "2026-12-12" })).toBeNull()
  })
  it("says why a login is not linked", () => {
    expect(notLinkedText(undefined)).toMatch(/not linked/)
    expect(notLinkedText({ ...ME, linked: false, reason: "Your employment has ended." })).toBe("Your employment has ended.")
  })
  it("puts My pay and My leave in the People group", () => {
    const people = HR_SECTIONS.groups.find(g => g.label === "People")!
    const ids = people.sections.map(s => s.id)
    expect(ids).toContain("my-pay")
    expect(ids).toContain("my-leave")
    for (const id of ["my-pay", "my-leave"]) {
      const s = people.sections.find(x => x.id === id)! as { permission?: string; anyPermission?: string[] }
      expect(s.permission).toBeUndefined()
      expect(s.anyPermission).toBeUndefined()
    }
  })
})

describe("the HR page", () => {
  it("opens My pay and My leave from their sections", () => {
    const src = readFileSync("src/pages/hr/HrPage.tsx", "utf8")
    expect(src).toContain('case "my-pay": return <MyPay />')
    expect(src).toContain('case "my-leave": return <MyLeave />')
  })
})

describe("My pay screen", () => {
  beforeEach(() => { get.mockReset(); post.mockReset() })
  afterEach(cleanup)

  it("lists the person's issued payslips", async () => {
    get.mockImplementation((url: string) => url.endsWith("/me") ? ok(ME) : ok([slip()]))
    wrap(<MyPay />)
    expect(await screen.findByText("Payslip PR-2026-11")).toBeTruthy()
    expect(screen.getByText("R 15 499.50")).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/hr/me/payslips")
  })
  it("says so when no payslip is issued yet", async () => {
    get.mockImplementation((url: string) => url.endsWith("/me") ? ok(ME) : ok([]))
    wrap(<MyPay />)
    expect(await screen.findByText(/No payslip has been issued to you yet/)).toBeTruthy()
  })
  it("does not ask for payslips when the login is not linked", async () => {
    get.mockImplementation(() => ok({ ...ME, linked: false, employeeId: null, reason: "Your login is not linked to an employee record. Ask HR to link it." }))
    wrap(<MyPay />)
    expect(await screen.findByText(/not linked to an employee record/)).toBeTruthy()
    expect(get.mock.calls.some(c => String(c[0]).includes("/payslips"))).toBe(false)
  })
  it("downloads a payslip from the person's own address", async () => {
    get.mockImplementation((url: string) => url.endsWith("/me") ? ok(ME) : url.endsWith("/pdf") ? Promise.resolve({ data: new Blob(["x"]) }) : ok([slip()]))
    ;(URL as unknown as { createObjectURL: unknown }).createObjectURL = vi.fn(() => "blob:x")
    ;(URL as unknown as { revokeObjectURL: unknown }).revokeObjectURL = vi.fn()
    wrap(<MyPay />)
    fireEvent.click(await screen.findByText("Download PDF"))
    await waitFor(() => expect(get.mock.calls.some(c => c[0] === "/api/v1/hr/me/payslips/s1/pdf")).toBe(true))
  })
})

describe("My leave screen", () => {
  beforeEach(() => { get.mockReset(); post.mockReset() })
  afterEach(cleanup)
  const req = (over: Record<string, unknown> = {}) => ({ id: "r1", leaveType: "ANNUAL", startDate: "2026-12-10", endDate: "2026-12-11", daysRequested: 2, reason: null, status: "PENDING", rejectionReason: null, halfDay: false, certificateExpected: false, medicalCertificate: false, ...over })
  const routes = (reqs: unknown[]) => (url: string) =>
    url.endsWith("/me") ? ok(ME) : url.includes("leave-balances") ? ok([{ id: "b1", leaveType: "ANNUAL", leaveYear: 2026, entitledDays: 15, takenDays: 3, pendingDays: 2, availableDays: 10 }]) : ok({ content: reqs })

  it("shows balances and requests, and offers cancel only on a waiting request", async () => {
    get.mockImplementation(routes([req(), req({ id: "r2", status: "APPROVED" })]))
    wrap(<MyLeave />)
    expect(await screen.findByText("10 days available (3 taken, 2 waiting for approval)")).toBeTruthy()
    expect(screen.getAllByText("Cancel request").length).toBe(1)
    expect(screen.getByText(/cancelled by your manager or HR/)).toBeTruthy()
  })
  it("cancels through the person's own address", async () => {
    get.mockImplementation(routes([req()]))
    post.mockResolvedValue(ok({}))
    wrap(<MyLeave />)
    fireEvent.click(await screen.findByText("Cancel request"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/hr/me/leave-requests/r1/cancel", {}))
  })
  it("sends a new request without an employee id", async () => {
    get.mockImplementation(routes([]))
    post.mockResolvedValue(ok({}))
    wrap(<MyLeave />)
    fireEvent.click(await screen.findByText("Ask for leave"))
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-10" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-11" } })
    fireEvent.click(screen.getByText("Send request"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    const [url, body] = post.mock.calls[0]
    expect(url).toBe("/api/v1/hr/me/leave-requests")
    expect(body).toEqual({ leaveType: "ANNUAL", startDate: "2026-12-10", endDate: "2026-12-11", halfDay: false, reason: null, medicalCertificate: false })
  })
  it("asks about a medical certificate only for sick leave", async () => {
    get.mockImplementation(routes([]))
    wrap(<MyLeave />)
    fireEvent.click(await screen.findByText("Ask for leave"))
    expect(screen.queryByText(/I have a medical certificate/)).toBeNull()
    fireEvent.change(screen.getByLabelText("Type of leave"), { target: { value: "SICK" } })
    expect(screen.getByText(/I have a medical certificate/)).toBeTruthy()
  })
  it("will not send a request with no working day", async () => {
    get.mockImplementation(routes([]))
    wrap(<MyLeave />)
    fireEvent.click(await screen.findByText("Ask for leave"))
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-12" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-13" } })
    expect(screen.getByText(/no working day/)).toBeTruthy()
    expect((screen.getByText("Send request") as HTMLButtonElement).disabled).toBe(true)
  })
  it("shows the server's reason when a request is refused", async () => {
    get.mockImplementation(routes([]))
    post.mockRejectedValue({ response: { data: { message: "This overlaps leave that is already requested." } } })
    wrap(<MyLeave />)
    fireEvent.click(await screen.findByText("Ask for leave"))
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-10" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-11" } })
    fireEvent.click(screen.getByText("Send request"))
    expect(await screen.findByText(/overlaps leave/)).toBeTruthy()
  })
})
