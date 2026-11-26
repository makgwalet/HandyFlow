// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getInputPeriods = vi.fn(), getInputPeriod = vi.fn(), getInputOptions = vi.fn(), addInputLine = vi.fn(), submitInputs = vi.fn(), removeInputLine = vi.fn(), reopenInputs = vi.fn(), setInputNotes = vi.fn()
vi.mock("../../api/payrollBureauPortal.api", () => ({ payrollBureauPortalApi: {
  getInputPeriods: (...a: unknown[]) => getInputPeriods(...a), getInputPeriod: (...a: unknown[]) => getInputPeriod(...a), getInputOptions: (...a: unknown[]) => getInputOptions(...a),
  addInputLine: (...a: unknown[]) => addInputLine(...a), submitInputs: (...a: unknown[]) => submitInputs(...a), removeInputLine: (...a: unknown[]) => removeInputLine(...a),
  reopenInputs: (...a: unknown[]) => reopenInputs(...a), setInputNotes: (...a: unknown[]) => setInputNotes(...a),
} }))
import { PortalInputs } from "./PortalInputs"
import type { InputPeriod } from "../../types/payInputs.types"

const period = (o: Partial<InputPeriod> = {}): InputPeriod => ({ id: "p1", clientId: "cl1", clientName: "Acme", periodStart: "2026-12-01", periodEnd: "2026-12-31", payDate: "2026-12-25",
  cutoffDate: "2026-12-18", status: "OPEN", notes: null, submittedAt: null, lines: 0, pending: 0, accepted: 0, rejected: 0, editable: true, ...o })
const options = { employees: [{ id: "e1", name: "Sipho Dlamini", code: "EMP0001" }], components: [{ id: "c1", name: "Overtime", code: "OVERTIME" }] }

beforeEach(() => {
  [getInputPeriods, getInputPeriod, getInputOptions, addInputLine, submitInputs, removeInputLine, reopenInputs, setInputNotes].forEach(f => f.mockReset())
  getInputPeriods.mockResolvedValue([period()])
  getInputPeriod.mockResolvedValue({ period: period(), lines: [] })
  getInputOptions.mockResolvedValue(options)
})
afterEach(cleanup)

describe("PortalInputs", () => {
  it("explains when the bureau has not opened a period", async () => {
    getInputPeriods.mockResolvedValue([])
    render(<PortalInputs clientId="cl1" />)
    expect(await screen.findByText(/Nothing to send yet/)).toBeTruthy()
  })
  it("adds a pay item line", async () => {
    addInputLine.mockResolvedValue({ period: period({ lines: 1 }), lines: [] })
    render(<PortalInputs clientId="cl1" />)
    fireEvent.click(await screen.findByText(/send by/, { exact: false }))
    await screen.findByLabelText("Employee")
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Pay item"), { target: { value: "c1" } })
    fireEvent.change(screen.getByLabelText("Amount (rand)"), { target: { value: "450" } })
    fireEvent.click(screen.getByText("Add line"))
    await waitFor(() => expect(addInputLine).toHaveBeenCalledWith("cl1", "p1", expect.objectContaining({ type: "VARIABLE_PAY", employeeId: "e1", componentId: "c1", amount: 450 })))
  })
  it("can send a period with nothing to change", async () => {
    submitInputs.mockResolvedValue({ period: period({ status: "SUBMITTED", editable: false }), lines: [] })
    render(<PortalInputs clientId="cl1" />)
    fireEvent.click(await screen.findByText(/send by/, { exact: false }))
    fireEvent.click(await screen.findByText("Send: nothing to change this period"))
    await waitFor(() => expect(submitInputs).toHaveBeenCalledWith("cl1", "p1"))
    expect(await screen.findByText(/Take back to edit/)).toBeTruthy()
  })
  it("shows a locked period when the cut-off has passed", async () => {
    getInputPeriod.mockResolvedValue({ period: period({ editable: false }), lines: [] })
    render(<PortalInputs clientId="cl1" />)
    fireEvent.click(await screen.findByText(/send by/, { exact: false }))
    expect(await screen.findByText(/cut-off has passed/)).toBeTruthy()
    expect(screen.queryByText("Add line")).toBeNull()
  })
  it("shows the bureau's reason for a rejected line", async () => {
    getInputPeriod.mockResolvedValue({ period: period({ status: "SUBMITTED", editable: false, lines: 1, rejected: 1 }), lines: [{
      id: "l1", type: "LEAVER", status: "REJECTED", employeeId: "e1", employeeName: "Sipho Dlamini", componentId: null, componentName: null, amount: null, firstName: null, lastName: null,
      idNumber: null, taxNumber: null, startDate: null, endDate: "2026-12-15", grossSalary: null, bankName: null, bankAccountNumber: null, bankBranchCode: null, note: null, rejectReason: "Wrong date", appliedNote: null }] })
    render(<PortalInputs clientId="cl1" />)
    fireEvent.click(await screen.findByText(/send by/, { exact: false }))
    expect(await screen.findByText(/Rejected: Wrong date/)).toBeTruthy()
  })
})
