// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getInputPeriods = vi.fn(), openInputPeriod = vi.fn(), getInputPeriod = vi.fn(), acceptInputLine = vi.fn(), rejectInputLine = vi.fn()
const reopenInputPeriod = vi.fn(), closeInputPeriod = vi.fn(), extendInputCutoff = vi.fn(), getInputQueue = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({ payrollBureauApi: {
  getInputPeriods: (...a: unknown[]) => getInputPeriods(...a), openInputPeriod: (...a: unknown[]) => openInputPeriod(...a),
  getInputPeriod: (...a: unknown[]) => getInputPeriod(...a), acceptInputLine: (...a: unknown[]) => acceptInputLine(...a),
  rejectInputLine: (...a: unknown[]) => rejectInputLine(...a), reopenInputPeriod: (...a: unknown[]) => reopenInputPeriod(...a),
  closeInputPeriod: (...a: unknown[]) => closeInputPeriod(...a), extendInputCutoff: (...a: unknown[]) => extendInputCutoff(...a),
  getInputQueue: () => getInputQueue(),
} }))
import { InputsTab, InputQueue } from "./Inputs"
import { describeLine } from "./inputHelpers"
import type { PayClient } from "../../types/payrollBureau.types"
import type { InputLine, InputPeriod } from "../../types/payInputs.types"

const client = { id: "cl1", tradingName: "Acme" } as PayClient
const period = (o: Partial<InputPeriod> = {}): InputPeriod => ({ id: "p1", clientId: "cl1", clientName: "Acme", periodStart: "2026-12-01", periodEnd: "2026-12-31", payDate: "2026-12-25",
  cutoffDate: "2026-12-18", status: "SUBMITTED", notes: "Two people worked Sunday", submittedAt: "2026-12-10T08:00:00Z", lines: 2, pending: 2, accepted: 0, rejected: 0, editable: false, ...o })
const line = (o: Partial<InputLine> = {}): InputLine => ({ id: "l1", type: "VARIABLE_PAY", status: "PENDING", employeeId: "e1", employeeName: "Sipho Dlamini", componentId: "c1", componentName: "Overtime",
  amount: 450, firstName: null, lastName: null, idNumber: null, taxNumber: null, startDate: null, endDate: null, grossSalary: null, bankName: null, bankAccountNumber: null, bankBranchCode: null,
  note: null, rejectReason: null, appliedNote: null, ...o })
const detail = (lines: InputLine[], p = period()) => ({ period: p, lines })

beforeEach(() => {
  [getInputPeriods, openInputPeriod, getInputPeriod, acceptInputLine, rejectInputLine, reopenInputPeriod, closeInputPeriod, extendInputCutoff, getInputQueue].forEach(f => f.mockReset())
  getInputPeriods.mockResolvedValue([period()])
  getInputPeriod.mockResolvedValue(detail([line(), line({ id: "l2", type: "LEAVER", employeeName: "Thandi Nkosi", endDate: "2026-12-15", amount: null, componentName: null })]))
})
afterEach(cleanup)

describe("describeLine", () => {
  it("says what each kind of line asks for", () => {
    expect(describeLine(line())).toContain("Sipho Dlamini: Overtime")
    expect(describeLine(line({ type: "STARTER", firstName: "Lerato", lastName: "Mokoena", grossSalary: 18000, startDate: "2026-12-01" }))).toContain("Lerato Mokoena starts")
    expect(describeLine(line({ type: "CHANGE", amount: null, grossSalary: 21000, bankName: "FNB", bankAccountNumber: "62001234567" }))).toContain("ending 4567")
    expect(describeLine(line({ type: "CHANGE", amount: null, grossSalary: 21000 }))).not.toContain("bank")
  })
})

describe("InputsTab", () => {
  it("opens a period", async () => {
    openInputPeriod.mockResolvedValue(period({ id: "p2" }))
    render(<InputsTab client={client} />)
    await screen.findByText(/sent/)
    fireEvent.change(screen.getByLabelText("Period start"), { target: { value: "2027-01-01" } })
    fireEvent.change(screen.getByLabelText("Period end"), { target: { value: "2027-01-31" } })
    fireEvent.change(screen.getByLabelText("Pay date"), { target: { value: "2027-01-25" } })
    fireEvent.click(screen.getByText("Open period"))
    await waitFor(() => expect(openInputPeriod).toHaveBeenCalledWith("cl1", { periodStart: "2027-01-01", periodEnd: "2027-01-31", payDate: "2027-01-25" }))
  })
  it("shows the client's lines and note, and accepts one", async () => {
    acceptInputLine.mockResolvedValue(detail([line({ status: "ACCEPTED", appliedNote: "Added to PR-0007" })]))
    render(<InputsTab client={client} />)
    fireEvent.click(await screen.findByText("Review"))
    expect(await screen.findByText(/Two people worked Sunday/)).toBeTruthy()
    expect(screen.getByText(/Thandi Nkosi leaves/)).toBeTruthy()
    fireEvent.click(screen.getAllByText("Accept")[0])
    await waitFor(() => expect(acceptInputLine).toHaveBeenCalledWith("l1"))
    expect(await screen.findByText("Added to PR-0007")).toBeTruthy()
  })
  it("needs a reason to reject", async () => {
    rejectInputLine.mockResolvedValue(detail([line({ status: "REJECTED", rejectReason: "Wrong employee" })]))
    render(<InputsTab client={client} />)
    fireEvent.click(await screen.findByText("Review"))
    await screen.findByText(/Two people worked Sunday/)
    fireEvent.click(screen.getAllByText("Reject")[0])
    expect((screen.getByText("Send") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for rejecting"), { target: { value: "Wrong employee" } })
    fireEvent.click(screen.getByText("Send"))
    await waitFor(() => expect(rejectInputLine).toHaveBeenCalledWith("l1", "Wrong employee"))
  })
  it("shows the server's reason when a line cannot be applied", async () => {
    acceptInputLine.mockRejectedValue({ response: { data: { message: "There is no draft pay run for 2026-12-01 to 2026-12-31. Create it first, then accept the line." } } })
    render(<InputsTab client={client} />)
    fireEvent.click(await screen.findByText("Review"))
    await screen.findByText(/Two people worked Sunday/)
    fireEvent.click(screen.getAllByText("Accept")[0])
    expect(await screen.findByText(/no draft pay run/)).toBeTruthy()
  })
})

describe("InputQueue", () => {
  it("lists submitted periods and opens the client", async () => {
    getInputQueue.mockResolvedValue([{ periodId: "p1", clientId: "cl1", clientName: "Acme", consultantName: null, periodStart: "2026-12-01", periodEnd: "2026-12-31", payDate: "2026-12-25", cutoffDate: null, submittedAt: "2026-12-10T08:00:00Z", pendingLines: 3 }])
    const open = vi.fn()
    render(<InputQueue onOpen={open} />)
    expect(await screen.findByText("Unassigned")).toBeTruthy()
    fireEvent.click(screen.getByText("Open"))
    expect(open).toHaveBeenCalledWith("cl1")
  })
  it("says when nothing is waiting", async () => {
    getInputQueue.mockResolvedValue([])
    render(<InputQueue onOpen={() => {}} />)
    expect(await screen.findByText("No client inputs are waiting.")).toBeTruthy()
  })
})
