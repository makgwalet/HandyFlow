// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getPayments = vi.fn(), getRunPayments = vi.fn(), markFileSent = vi.fn(), markFilePaid = vi.fn(), unsendFile = vi.fn()
const recordPaymentReturn = vi.fn(), repayReturn = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getPayments: () => getPayments(), getRunPayments: (...a: unknown[]) => getRunPayments(...a), markFileSent: (...a: unknown[]) => markFileSent(...a),
    markFilePaid: (...a: unknown[]) => markFilePaid(...a), unsendFile: (...a: unknown[]) => unsendFile(...a),
    recordPaymentReturn: (...a: unknown[]) => recordPaymentReturn(...a), repayReturn: (...a: unknown[]) => repayReturn(...a),
  },
}))
import { BureauPaymentsPage } from "./Payments"
import { filterPayments, groupByPayDate, referenceProblem } from "./paymentHelpers"
import type { PaymentRow } from "../../types/payPayments.types"

const row = (o: Partial<PaymentRow> = {}): PaymentRow => ({
  runId: "r1", runNumber: "PR-001", clientId: "c1", clientName: "Acme", consultantName: "Thandi Nkosi", payDate: "2026-12-25", totalNet: 50000,
  fileId: "f1", fileNumber: 1, paymentCount: 4, fileTotal: 50000, state: "MADE", madeByName: "Pieter", sentAt: null, paidOn: null, bankReference: null,
  openReturns: 0, openReturnedAmount: 0, overdue: false, ...o,
})
const overview = (rows: PaymentRow[]) => ({ today: "2026-12-20", noFile: rows.filter(r => r.state === "NO_FILE").length, made: rows.filter(r => r.state === "MADE").length,
  sent: rows.filter(r => r.state === "SENT").length, overdue: rows.filter(r => r.overdue).length, openReturns: rows.reduce((t, r) => t + r.openReturns, 0), rows })

beforeEach(() => { [getPayments, getRunPayments, markFileSent, markFilePaid, unsendFile, recordPaymentReturn, repayReturn].forEach(f => f.mockReset()) })
afterEach(cleanup)

describe("helpers", () => {
  it("hides paid runs unless they have returns", () => {
    const rows = [row(), row({ runId: "r2", state: "PAID" }), row({ runId: "r3", state: "PAID", openReturns: 1 })]
    expect(filterPayments(rows, "attention").map(r => r.runId)).toEqual(["r1", "r3"])
    expect(filterPayments(rows, "all")).toHaveLength(3)
  })
  it("groups by pay day with a total", () => {
    const g = groupByPayDate([row({ payDate: "2026-12-30", fileTotal: 10 }), row({ runId: "r2", fileTotal: 5 }), row({ runId: "r3", fileTotal: 7 })])
    expect(g.map(x => x.payDate)).toEqual(["2026-12-25", "2026-12-30"])
    expect(g[0].total).toBe(12)
  })
  it("needs a reference", () => { expect(referenceProblem("ab")).not.toBeNull(); expect(referenceProblem("EFT-9")).toBeNull() })
})

describe("BureauPaymentsPage", () => {
  it("shows state and amounts", async () => {
    getPayments.mockResolvedValue(overview([row({ overdue: true })]))
    render(<BureauPaymentsPage go={vi.fn()} />)
    expect(await screen.findByText("PR-001")).toBeTruthy()
    expect(screen.getByText("File made")).toBeTruthy()
    expect(screen.getAllByText("Overdue")).toHaveLength(2) // the count card and the row
  })
  it("marks a made file as sent and reloads", async () => {
    getPayments.mockResolvedValue(overview([row()]))
    markFileSent.mockResolvedValue(undefined)
    render(<BureauPaymentsPage go={vi.fn()} />)
    fireEvent.click(await screen.findByText("Mark sent"))
    await waitFor(() => expect(markFileSent).toHaveBeenCalledWith("f1"))
    await waitFor(() => expect(getPayments).toHaveBeenCalledTimes(2))
  })
  it("shows the server's reason when marking sent is refused", async () => {
    getPayments.mockResolvedValue(overview([row()]))
    markFileSent.mockRejectedValue({ response: { data: { message: "Someone other than the person who made the bank file must do this." } } })
    render(<BureauPaymentsPage go={vi.fn()} />)
    fireEvent.click(await screen.findByText("Mark sent"))
    expect(await screen.findByText(/Someone other than the person/)).toBeTruthy()
  })
  it("confirms paid only with a reference", async () => {
    getPayments.mockResolvedValue(overview([row({ state: "SENT" })]))
    markFilePaid.mockResolvedValue(undefined)
    render(<BureauPaymentsPage go={vi.fn()} />)
    fireEvent.click(await screen.findByText("Confirm paid"))
    const buttons = screen.getAllByRole("button").filter(b => b.textContent === "Confirm paid")
    const submit = buttons[buttons.length - 1] as HTMLButtonElement
    expect(submit.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Bank reference"), { target: { value: "EFT-4411" } })
    expect(submit.disabled).toBe(false)
    fireEvent.click(submit)
    await waitFor(() => expect(markFilePaid).toHaveBeenCalledWith("f1", expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/), "EFT-4411"))
  })
  it("links a run with no file to the client's runs", async () => {
    getPayments.mockResolvedValue(overview([row({ state: "NO_FILE", fileId: null })]))
    const go = vi.fn()
    render(<BureauPaymentsPage go={go} />)
    fireEvent.click(await screen.findByText("Make file"))
    expect(go).toHaveBeenCalledWith("clients", "c1", "payruns")
  })
  it("records a returned payment", async () => {
    getPayments.mockResolvedValue(overview([row({ state: "PAID", paidOn: "2026-12-24", bankReference: "EFT-1", openReturns: 0 })]))
    getRunPayments.mockResolvedValue({ runId: "r1", state: "PAID", returns: [], employees: [{ employeeId: "e1", employeeName: "Sipho", amount: 9000 }] })
    recordPaymentReturn.mockResolvedValue({})
    render(<BureauPaymentsPage go={vi.fn()} />)
    fireEvent.change(await screen.findByLabelText("Show"), { target: { value: "all" } })
    fireEvent.click(await screen.findByText("Returned payments", { selector: "button" }))
    fireEvent.change(await screen.findByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Why it was returned"), { target: { value: "Account closed" } })
    fireEvent.click(screen.getByText("Record return"))
    await waitFor(() => expect(recordPaymentReturn).toHaveBeenCalledWith("r1", "e1", "Account closed"))
  })
  it("marks a returned payment paid again", async () => {
    getPayments.mockResolvedValue(overview([row({ state: "PAID", openReturns: 1, openReturnedAmount: 9000 })]))
    getRunPayments.mockResolvedValue({ runId: "r1", state: "PAID", employees: [],
      returns: [{ id: "x1", employeeId: "e1", employeeName: "Sipho", amount: 9000, reason: "Account closed", status: "RETURNED", returnedAt: "2026-12-26T08:00:00Z", repaidOn: null, repaidReference: null }] })
    repayReturn.mockResolvedValue({})
    render(<BureauPaymentsPage go={vi.fn()} />)
    fireEvent.click(await screen.findByText("Returned payments", { selector: "button" }))
    fireEvent.change(await screen.findByLabelText("Reference for Sipho"), { target: { value: "EFT-77" } })
    fireEvent.click(screen.getByText("Paid again today"))
    await waitFor(() => expect(repayReturn).toHaveBeenCalledWith("x1", expect.any(String), "EFT-77"))
  })
  it("shows a load error", async () => {
    getPayments.mockRejectedValue({ response: { data: { message: "No access" } } })
    render(<BureauPaymentsPage go={vi.fn()} />)
    expect(await screen.findByText("No access")).toBeTruthy()
  })
})
