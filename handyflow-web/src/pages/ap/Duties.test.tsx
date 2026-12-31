import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

// Who may act next, rejecting a bill, the history of a bill, and the stricter payment checks.
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn() } }))
import { BillsTab } from "./BillsTab"
import { BatchesTab } from "./BatchesTab"
import { names, nextText, type NextStep, type PaymentChecks } from "./duties.logic"

const bill = { id: "b1", supplierId: null, supplierName: "Acme", billNumber: "INV-1", billDate: "2026-12-01", dueDate: "2027-01-01", category: "OTHER", description: "Stock", amount: 100, vatAmount: 15, totalAmount: 115,
  currency: "ZAR", status: "DRAFT", overdue: false, daysUntilDue: 5, hasAttachment: false, hasPop: false, paymentRef: null, batchId: null, notes: null, paidAt: null, createdAt: "2026-12-01T00:00:00Z",
  firstApprovedBy: null, firstApprovedAt: null, rejectionReason: null, paidAmount: 0, creditedAmount: 0, balance: 115 }
const batch = { id: "r1", batchNumber: "EFT-0001", bankAccountId: null, bankAccountName: null, description: null, totalAmount: 115, billCount: 1, status: "DRAFT", paymentDate: "2026-12-31", paymentRef: null, hasPop: false, bills: [],
  submittedAt: null, paidAt: null, createdAt: "2026-12-31T08:00:00Z", madeByName: "Ann X" }
const step = (o: Partial<NextStep>): NextStep => ({ action: "APPROVE", people: ["Ben X"], you: false, exception: false, problem: null, ...o })
let next: NextStep, checks: PaymentChecks, shown: object, run: object, history: object[]

beforeEach(() => {
  perms = new Set(["AP_READ", "AP_MANAGE", "AP_APPROVE", "AP_PAY"]); next = step({}); shown = bill; run = batch; history = []
  checks = { on: false, everyone: false, suppliersWithoutDetails: ["Acme"], suppliersToCheck: [], approvers: 1, payers: 2 }
  get.mockReset().mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/next") ? next : url.endsWith("/history") ? history : url.endsWith("/payment-checks") ? checks : url.includes("/batches/") ? run : url.includes("/batches") ? { content: [run] }
    : url.includes("cancelled-with-journal") || url.includes("/payments") ? [] : url.includes("bank-accounts") ? { content: [] } : { content: [shown] } } }))
  post.mockReset().mockResolvedValue({ data: { data: { ...bill, status: "REJECTED", rejectionReason: "Wrong price" } } })
})
afterEach(cleanup)
const show = (what: React.ReactNode) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{what}</QueryClientProvider>)
const openBill = async () => { show(<BillsTab onRefreshSummary={() => {}} />); fireEvent.click(await screen.findByText(/#INV-1/)) }

describe("Who may act next", () => {
  it("is said in words", () => {
    expect(nextText(step({ people: ["Ann", "Ben"] }))).toMatch(/^Ann or Ben can approve this bill\. You cannot/)
    expect(nextText(step({ you: true }))).toBe("You can approve this bill.")
    expect(nextText(step({ you: true, exception: true }))).toMatch(/because nobody else can/)
    expect(nextText(step({ action: "RELEASE", people: [] }))).toMatch(/^Nobody in your company has the right to release this batch/)
    expect(nextText(step({ action: "NONE" }))).toBe("")
    expect(names(["A", "B", "C", "D", "E"])).toBe("A, B, C or 2 more")
  })
  it("shows on the bill, with what stops a payment", async () => {
    next = step({ action: "PAY", problem: "No bank details for: Acme." }); shown = { ...bill, status: "APPROVED" }
    await openBill()
    await screen.findByText(/Ben X can pay this bill/)
    screen.getByText("First: No bank details for: Acme.")
  })
})

describe("Rejecting a bill", () => {
  it("needs a reason, and then the bill can be corrected or approved after all", async () => {
    await openBill()
    fireEvent.click(await screen.findByRole("button", { name: "Reject" }))
    const go = screen.getByRole("button", { name: "Reject bill" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What is wrong"), { target: { value: " Wrong price " } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/ap/bills/b1/reject", { reason: "Wrong price" }))
    await screen.findByText("Wrong price")
    screen.getByRole("button", { name: /Edit/ }); screen.getByRole("button", { name: /Approve after all/ })
    expect(screen.queryByRole("button", { name: "Reject" })).toBeNull()
  })
  it("is not offered without the right, nor for an approved bill", async () => {
    perms.delete("AP_APPROVE")
    await openBill()
    expect(screen.queryByRole("button", { name: "Reject" })).toBeNull()
    cleanup(); perms.add("AP_APPROVE"); shown = { ...bill, status: "APPROVED" }
    await openBill()
    expect(screen.queryByRole("button", { name: "Reject" })).toBeNull()
  })
  it("shows who changed what", async () => {
    history = [{ event: "EDITED", actorName: "Ben X", changes: { amount: ["100.00", "900"], notes: [null, "Rush"] }, reason: null, at: "2026-12-30T08:00:00Z" }]
    await openBill()
    await screen.findByText("What happened to this bill (1)")
    screen.getByText("Amount excl. VAT: 100.00 → 900"); screen.getByText("Notes: empty → Rush")
  })
})

describe("Payment batches", () => {
  it("switches the checks on after saying what that means", async () => {
    show(<BatchesTab onRefreshSummary={() => {}} />)
    await screen.findByText("Stricter payment checks are off"); screen.getByText("No bank details for Acme")
    fireEvent.click(screen.getByRole("button", { name: "Switch them on" }))
    screen.getByText(/1 person can approve bills and 2 people can pay/)
    fireEvent.click(screen.getByRole("button", { name: "Switch on" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/ap/payment-checks/on"))
  })
  it("with them on, offers the bank file only for a released batch and somebody who may pay", async () => {
    checks = { ...checks, on: true, suppliersWithoutDetails: [] }
    show(<BatchesTab onRefreshSummary={() => {}} />)
    await screen.findByText("EFT-0001")
    await waitFor(() => expect(screen.queryByRole("button", { name: "Bank file of EFT-0001" })).toBeNull())
    cleanup(); run = { ...batch, status: "SUBMITTED", releasedByName: "Ben X", exportedByName: "Ann X", exportedAt: "2026-12-31T09:00:00Z", exportSha256: "ab12", exportCount: 2 }
    show(<BatchesTab onRefreshSummary={() => {}} />)
    await screen.findByRole("button", { name: "Bank file of EFT-0001" })
    fireEvent.click(screen.getByText("EFT-0001"))
    await screen.findByText(/Made by Ann X · Released by Ben X · Bank file taken by Ann X on .*, 2 times in all/); screen.getByText("ab12")
  })
  it("without the right to switch, only says that they are off", async () => {
    perms.delete("AP_APPROVE")
    show(<BatchesTab onRefreshSummary={() => {}} />)
    await screen.findByText("Stricter payment checks are off")
    expect(screen.queryByRole("button", { name: "Switch them on" })).toBeNull()
  })
})
