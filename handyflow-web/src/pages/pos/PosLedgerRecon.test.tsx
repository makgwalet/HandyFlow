import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import PosLedgerRecon from "./PosLedgerRecon"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const report = (over = {}) => ({
  from: "2026-12-01", to: "2026-12-01", timeZone: "Africa/Johannesburg", shiftsCapped: false, notInLedgerNet: 115,
  buckets: [
    { code: "POSTED", label: "In the ledger", explanation: "Posted.", notInLedger: false, shifts: 1, salesCount: 2, salesTotal: 200, refundsCount: 0, refundsTotal: 0, net: 200 },
    { code: "FAILED", label: "Failed to post", explanation: "Last attempt failed.", notInLedger: true, shifts: 1, salesCount: 1, salesTotal: 115, refundsCount: 0, refundsTotal: 0, net: 115 },
  ],
  tenders: [{ bucket: "FAILED", tender: "CARD", salesTotal: 115, refundsTotal: 0, net: 115 }],
  shifts: [{ id: "s2", number: "SES2", bucket: "FAILED", postingKey: "pos:session-closed:abc", journalError: "account 1010 is not in the chart of accounts", salesCount: 1, salesTotal: 115, refundsCount: 0, refundsTotal: 0, net: 115 }],
  notes: ["POS holds no invoice references for sales."], ...over,
})

describe("PosLedgerRecon", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: report() } }) })
  afterEach(cleanup)

  it("asks for the range and shows what is and is not in the ledger", async () => {
    render(<PosLedgerRecon />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText(/failed to post: R115.00 net is not in the ledger/)).toBeTruthy())
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/reports/ledger-reconciliation")
    expect(screen.getByText("In the ledger")).toBeTruthy()
    expect(screen.getByText("POS holds no invoice references for sales.")).toBeTruthy()
  })

  it("opens a bucket to show its shifts, the posting key and the reason it failed", async () => {
    render(<PosLedgerRecon />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => screen.getByText("Failed to post"))
    fireEvent.click(screen.getAllByText("Details")[1])
    expect(screen.getByText("SES2")).toBeTruthy()
    expect(screen.getByText("pos:session-closed:abc")).toBeTruthy()
    expect(screen.getByRole("note").textContent).toMatch(/chart of accounts/)
    fireEvent.click(screen.getByText("Hide"))
    expect(screen.queryByText("SES2")).toBeNull()
  })

  it("says so when the period has no sales", async () => {
    get.mockResolvedValue({ data: { data: report({ buckets: [], shifts: [], tenders: [], notInLedgerNet: 0 }) } })
    render(<PosLedgerRecon />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText("No sales in this period.")).toBeTruthy())
  })

  it("shows the server's message when it refuses", async () => {
    get.mockRejectedValue({ response: { data: { message: "Choose a range of at most 366 days." } } })
    render(<PosLedgerRecon />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/366/))
  })

  it("shows a difference warning and the journal number Accounting reports", async () => {
    get.mockResolvedValue({ data: { data: report({ shiftsDiffering: 1, driftChecked: 1,
      shifts: [{ id: "s3", number: "SES3", bucket: "FAILED", postingKey: "pos:session-closed:xyz", journalError: null, confirmedEntry: "JE-9",
        postedTotal: 115, currentTotal: 230, differs: true, salesCount: 1, salesTotal: 115, refundsCount: 0, refundsTotal: 0, net: 115 }] }) } })
    render(<PosLedgerRecon />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText(/1 shift in the ledger now totals something different/)).toBeTruthy())
    fireEvent.click(screen.getAllByText("Details")[1])
    expect(screen.getByText(/Accounting has journal JE-9\. Journal holds R115\.00; the shift would post R230\.00 now\./)).toBeTruthy()
  })
})
