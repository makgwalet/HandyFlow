import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import PosReconciliation, { ReconciliationDetail, type Reconciliation } from "./PosReconciliation"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const rec = (o: Partial<Reconciliation> = {}): Reconciliation => ({
  sessionId: "s1", sessionNumber: "SES00009", status: "CLOSED", tillName: null, openingFloat: 200, expectedCash: 500, countedCash: 480.5, cashVariance: -19.5,
  expectedCashNow: 500, changedSinceClose: false, salesTotal: 1000, refundsTotal: 115, netTotal: 885, paymentRecordsKept: false, tenders: [],
  salesWithoutRecords: 0, salesNotMatchingRecords: 0, journalStatus: "POSTED", journalError: null, findings: [], ...o,
})

describe("ReconciliationDetail", () => {
  afterEach(cleanup)

  it("says there is nothing to flag when there are no findings", () => {
    render(<ReconciliationDetail r={rec()} />)
    expect(screen.getByText("Nothing to flag.")).toBeTruthy()
    expect(screen.getByText("Posted")).toBeTruthy()
  })

  it("lists findings and shows expected-now only when it changed", () => {
    render(<ReconciliationDetail r={rec({ findings: ["Counted cash was R480.50 against R500.00 expected, a difference of R-19.50."], changedSinceClose: true, expectedCashNow: 485 })} />)
    expect(screen.getByLabelText("Findings").textContent).toContain("R480.50")
    expect(screen.getByText("Expected now")).toBeTruthy()
  })

  it("explains the missing tender view when records are not kept, and lists tenders when they are", () => {
    const { rerender } = render(<ReconciliationDetail r={rec()} />)
    expect(screen.getByText(/No payment records for this session/)).toBeTruthy()
    rerender(<ReconciliationDetail r={rec({ paymentRecordsKept: true, tenders: [{ method: "CARD", salesCount: 3, paidIn: 600, refundCount: 1, paidBack: 115, net: 485 }] })} />)
    expect(screen.getByText("CARD (3 / 1 back)")).toBeTruthy()
  })

  it("does not pretend to know the ledger status of an old session", () => {
    render(<ReconciliationDetail r={rec({ journalStatus: null })} />)
    expect(screen.getByText(/Not known/)).toBeTruthy()
  })
})

describe("PosReconciliation", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: null } }) })
  afterEach(cleanup)

  it("lists sessions and opens one", async () => {
    get.mockImplementation((url: string) => url.endsWith("/reconciliation")
      ? Promise.resolve({ data: { data: rec({ findings: ["x finding"] }) } })
      : Promise.resolve({ data: { data: { content: [{ id: "s1", sessionNumber: "SES00009", status: "CLOSED", cashVariance: -19.5, journalStatus: "FAILED" }] } } }))
    render(<PosReconciliation />)
    fireEvent.click(await screen.findByText("SES00009"))
    await screen.findByText("x finding")
    expect(get).toHaveBeenCalledWith("/api/v1/pos/cash-sessions/s1/reconciliation")
    expect(screen.getAllByText(/not posted/).length).toBeGreaterThan(0)
  })

  it("says so when there are no sessions", async () => {
    get.mockResolvedValue({ data: { data: { content: [] } } })
    render(<PosReconciliation />)
    await screen.findByText("No cash sessions yet.")
  })

  it("shows the server's message when a session cannot be opened", async () => {
    get.mockImplementation((url: string) => url.endsWith("/reconciliation")
      ? Promise.reject({ response: { data: { message: "Cash session not found" } } })
      : Promise.resolve({ data: { data: { content: [{ id: "s1", sessionNumber: "SES00009", status: "CLOSED" }] } } }))
    render(<PosReconciliation />)
    fireEvent.click(await screen.findByText("SES00009"))
    await screen.findByText("Cash session not found")
  })
})
