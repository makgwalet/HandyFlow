// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getCorrections = vi.fn(), raiseCorrection = vi.fn(), approveCorrection = vi.fn(), rejectCorrection = vi.fn(), cancelCorrection = vi.fn()
const getCorrectionRuns = vi.fn(), applyInstalment = vi.fn(), unapplyInstalment = vi.fn(), getClients = vi.fn(), getEmployees = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getCorrections: () => getCorrections(), raiseCorrection: (...a: unknown[]) => raiseCorrection(...a), approveCorrection: (...a: unknown[]) => approveCorrection(...a),
    rejectCorrection: (...a: unknown[]) => rejectCorrection(...a), cancelCorrection: (...a: unknown[]) => cancelCorrection(...a),
    getCorrectionRuns: (...a: unknown[]) => getCorrectionRuns(...a), applyInstalment: (...a: unknown[]) => applyInstalment(...a),
    unapplyInstalment: (...a: unknown[]) => unapplyInstalment(...a), getClients: (...a: unknown[]) => getClients(...a), getEmployees: (...a: unknown[]) => getEmployees(...a),
  },
}))
import { BureauCorrectionsPage } from "./Corrections"
import { planInstalments, raiseProblem, filterCorrections } from "./correctionHelpers"
import type { Correction } from "../../types/payCorrections.types"

const inst = (o = {}) => ({ id: "i1", sequence: 1, amount: 500, status: "PLANNED" as const, runId: null, runNumber: null, runStatus: null, appliedAt: null, ...o })
const corr = (o: Partial<Correction> = {}): Correction => ({
  id: "c1", number: "COR-0001", clientId: "cl1", clientName: "Acme", employeeId: "e1", employeeName: "Sipho Dlamini", kind: "RECOVERY", totalAmount: 1000,
  instalmentCount: 2, reason: "Paid twice in November", agreementOnFile: true, status: "RAISED", raisedAt: "2026-11-26T08:00:00Z", raisedByName: "Thandi",
  decidedByName: null, decidedAt: null, decisionNote: null, warnings: [], instalments: [inst(), inst({ id: "i2", sequence: 2 })], ...o,
})

beforeEach(() => {
  [getCorrections, raiseCorrection, approveCorrection, rejectCorrection, cancelCorrection, getCorrectionRuns, applyInstalment, unapplyInstalment, getClients, getEmployees].forEach(f => f.mockReset())
  getCorrectionRuns.mockResolvedValue([])
})
afterEach(() => { cleanup(); vi.restoreAllMocks() })

describe("helpers", () => {
  it("plans to the cent with the remainder first", () => {
    expect(planInstalments(100, 3)).toEqual([33.34, 33.33, 33.33])
    expect(planInstalments(500, 1)).toEqual([500])
    expect(planInstalments(0, 3)).toEqual([])
  })
  it("checks the form", () => {
    const ok = { employeeId: "e1", amount: "1500", instalments: 3, reason: "Paid twice in November" }
    expect(raiseProblem(ok)).toBeNull()
    expect(raiseProblem({ ...ok, employeeId: "" })).not.toBeNull()
    expect(raiseProblem({ ...ok, amount: "0" })).not.toBeNull()
    expect(raiseProblem({ ...ok, amount: "10.555" })).not.toBeNull()
    expect(raiseProblem({ ...ok, reason: "no" })).not.toBeNull()
  })
  it("hides finished corrections by default", () => {
    const items = [corr(), corr({ id: "c2", status: "COMPLETED" }), corr({ id: "c3", status: "APPROVED" })]
    expect(filterCorrections(items, "open").map(c => c.id)).toEqual(["c1", "c3"])
    expect(filterCorrections(items, "all")).toHaveLength(3)
  })
})

describe("BureauCorrectionsPage", () => {
  it("lists corrections with warnings", async () => {
    getCorrections.mockResolvedValue([corr({ warnings: ["Not agreed in writing"] })])
    render(<BureauCorrectionsPage />)
    expect(await screen.findByText("COR-0001")).toBeTruthy()
    expect(screen.getByText("1 warning")).toBeTruthy()
  })
  it("approves and reloads", async () => {
    getCorrections.mockResolvedValue([corr()])
    approveCorrection.mockResolvedValue(corr({ status: "APPROVED" }))
    render(<BureauCorrectionsPage />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(screen.getByText("Approve"))
    await waitFor(() => expect(approveCorrection).toHaveBeenCalledWith("c1"))
    await waitFor(() => expect(getCorrections).toHaveBeenCalledTimes(2))
  })
  it("shows the server's reason when approval is refused", async () => {
    getCorrections.mockResolvedValue([corr()])
    approveCorrection.mockRejectedValue({ response: { data: { message: "Someone other than the person who raised the correction must decide it." } } })
    render(<BureauCorrectionsPage />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(screen.getByText("Approve"))
    expect(await screen.findByText(/Someone other than the person who raised/)).toBeTruthy()
  })
  it("rejects with a reason", async () => {
    getCorrections.mockResolvedValue([corr()])
    rejectCorrection.mockResolvedValue(corr({ status: "REJECTED" }))
    vi.spyOn(window, "prompt").mockReturnValue("Amount is wrong")
    render(<BureauCorrectionsPage />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(screen.getByText("Reject"))
    await waitFor(() => expect(rejectCorrection).toHaveBeenCalledWith("c1", "Amount is wrong"))
  })
  it("puts the next instalment on a chosen draft run", async () => {
    getCorrections.mockResolvedValue([corr({ status: "APPROVED" })])
    getCorrectionRuns.mockResolvedValue([{ runId: "r1", runNumber: "PR-010", periodStart: "2026-12-01", periodEnd: "2026-12-31", payDate: "2026-12-25" }])
    applyInstalment.mockResolvedValue(corr({ status: "APPROVED" }))
    render(<BureauCorrectionsPage />)
    fireEvent.click(await screen.findByText("Open"))
    const select = await screen.findByLabelText("Run for instalment 1")
    await screen.findByText(/PR-010/)
    expect((screen.getByText("Put on run") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(select, { target: { value: "r1" } })
    fireEvent.click(screen.getByText("Put on run"))
    await waitFor(() => expect(applyInstalment).toHaveBeenCalledWith("i1", "r1"))
    expect(screen.queryByLabelText("Run for instalment 2")).toBeNull()
  })
  it("offers to take an instalment off a draft run", async () => {
    getCorrections.mockResolvedValue([corr({ status: "APPROVED", instalments: [inst({ status: "APPLIED", runId: "r1", runNumber: "PR-010", runStatus: "DRAFT" }), inst({ id: "i2", sequence: 2 })] })])
    unapplyInstalment.mockResolvedValue(corr())
    render(<BureauCorrectionsPage />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(await screen.findByText("Take off run"))
    await waitFor(() => expect(unapplyInstalment).toHaveBeenCalledWith("i1"))
  })
  it("does not offer to take an instalment off a finalised run", async () => {
    getCorrections.mockResolvedValue([corr({ status: "APPROVED", instalments: [inst({ status: "APPLIED", runId: "r1", runNumber: "PR-010", runStatus: "FINALISED" })] })])
    render(<BureauCorrectionsPage />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/PR-010/)
    expect(screen.queryByText("Take off run")).toBeNull()
  })
  it("raises a correction once the form is complete", async () => {
    getCorrections.mockResolvedValue([])
    getClients.mockResolvedValue({ content: [{ id: "cl1", tradingName: "Acme" }] })
    getEmployees.mockResolvedValue([{ id: "e1", fullName: "Sipho Dlamini" }])
    raiseCorrection.mockResolvedValue(corr())
    render(<BureauCorrectionsPage />)
    fireEvent.click(await screen.findByText("New correction"))
    const raise = screen.getByText("Raise correction") as HTMLButtonElement
    expect(raise.disabled).toBe(true)
    fireEvent.change(await screen.findByLabelText("Client"), { target: { value: "cl1" } })
    await screen.findByText("Sipho Dlamini")
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Amount"), { target: { value: "1000" } })
    fireEvent.change(screen.getByLabelText("Runs"), { target: { value: "2" } })
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Paid twice in November" } })
    fireEvent.click(screen.getByLabelText("Agreed in writing"))
    expect(raise.disabled).toBe(false)
    fireEvent.click(raise)
    await waitFor(() => expect(raiseCorrection).toHaveBeenCalledWith("cl1",
      { employeeId: "e1", kind: "RECOVERY", amount: 1000, instalments: 2, reason: "Paid twice in November", agreementOnFile: true }))
  })
  it("shows a load error", async () => {
    getCorrections.mockRejectedValue({ response: { data: { message: "No access" } } })
    render(<BureauCorrectionsPage />)
    expect(await screen.findByText("No access")).toBeTruthy()
  })
})
