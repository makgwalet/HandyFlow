import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn(); const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a), post: (...a: any[]) => post(...a) } }))
const perms: Record<string, boolean> = {}
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => !!perms[p] }))
const downloadPdf = vi.fn()
vi.mock("./patientFile.shared", async () => ({ ...(await vi.importActual<any>("./patientFile.shared")), downloadPdf: (...a: any[]) => downloadPdf(...a) }))
import PatientAccountTab from "./PatientAccountTab"

const account: any = { patientId: "p1", totalCharged: 800, schemeShare: 400, patientShare: 400, paidByPatient: 150, balanceOwing: 250, schemeOutstanding: 400, visitsNotBilled: 1,
  visits: [
    { consultationId: "c1", claimId: "k1", visitDate: "2026-10-07T08:00:00Z", chiefComplaint: "Cough", claimStatus: "ACCEPTED", schemeName: "Discovery", charged: 500, schemePortion: 400, patientPortion: 100, schemeOutstanding: 400, paidAgainstVisit: 0 },
    { consultationId: "c2", claimId: null, visitDate: "2026-10-08T08:00:00Z", chiefComplaint: "Rash", claimStatus: "NOT_BILLED", charged: 350, paidAgainstVisit: 0 }],
  payments: [{ id: "pay1", claimId: null, paidAt: "2026-10-08T09:00:00Z", method: "CASH", amount: 150, reference: "R-1" }] }

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PatientAccountTab patientId="p1" /></QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { get.mockReset(); post.mockReset(); downloadPdf.mockReset(); for (const k of Object.keys(perms)) delete perms[k]
  get.mockResolvedValue({ data: { data: account } }) })

describe("patient account", () => {
  it("shows the totals, each visit with its claim state, and the payments", async () => {
    show()
    expect(await screen.findByText("Scheme accepted")).toBeTruthy()
    expect(screen.getByText("Not billed yet")).toBeTruthy()
    expect(screen.getByText("Discovery")).toBeTruthy()
    expect(screen.getByText((_, el) => el?.tagName === "STRONG" && /150/.test(el.textContent ?? ""))).toBeTruthy()
    expect(screen.getByText(/1 visit has not been billed yet/)).toBeTruthy()
    expect(screen.queryByText(/Add item/i)).toBeNull()
  })
  it("downloads the statement and a visit's invoice", async () => {
    show()
    fireEvent.click(await screen.findByRole("button", { name: /Statement/ }))
    expect(downloadPdf).toHaveBeenCalledWith("/api/v1/clinic/billing/patients/p1/statement-pdf", "statement-p1.pdf")
    fireEvent.click(screen.getByRole("button", { name: "Invoice" }))
    expect(downloadPdf.mock.calls[1][0]).toBe("/api/v1/clinic/billing/claims/k1/patient-invoice-pdf")
  })
  it("hides Record payment without the permission", async () => {
    show(); await screen.findByText("Scheme accepted")
    expect(screen.queryByRole("button", { name: /Record payment/ })).toBeNull()
  })
  it("records a payment for this patient and reloads the account", async () => {
    perms["CLINIC_PAYMENT_CREATE"] = true
    post.mockResolvedValue({ data: {} })
    show()
    fireEvent.click(await screen.findByRole("button", { name: /Record payment/ }))
    const save = screen.getByRole("button", { name: "Save payment" }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Amount"), { target: { value: "100" } })
    fireEvent.change(screen.getByLabelText("Method"), { target: { value: "EFT" } })
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/payments", { patientId: "p1", method: "EFT", amount: 100, reference: undefined }))
    await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(1))
  })
  it("says so when the account cannot be loaded", async () => {
    get.mockRejectedValue(new Error("x")); show()
    expect(await screen.findByRole("alert")).toBeTruthy()
  })
  it("offers the visits that owe in the payment window and sends the one chosen", async () => {
    perms.CLINIC_PAYMENT_CREATE = true; post.mockResolvedValue({ data: {} }); show()
    fireEvent.click(await screen.findByRole("button", { name: /Record payment/ }))
    const pick = screen.getByLabelText("Pay towards") as HTMLSelectElement
    expect(Array.from(pick.options).map(o => o.value)).toEqual(["", "k1"])
    fireEvent.change(screen.getByLabelText("Amount"), { target: { value: "60" } })
    fireEvent.change(pick, { target: { value: "k1" } })
    fireEvent.click(screen.getByRole("button", { name: "Save payment" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/payments", { patientId: "p1", method: "CASH", amount: 60, reference: undefined, claimId: "k1" }))
  })
  it("shows money not linked to a visit and links it for someone who may allocate", async () => {
    perms.CLINIC_PAYMENT_ALLOCATE = true; post.mockResolvedValue({ data: {} })
    get.mockResolvedValue({ data: { data: { ...account, paidOnAccount: 150 } } }); show()
    expect(await screen.findByText(/not linked to a visit/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Link to the visits that owe" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/patients/p1/payments/link-on-account"))
  })
  it("shows the unlinked money to everyone but the link button only to those who may allocate", async () => {
    get.mockResolvedValue({ data: { data: { ...account, paidOnAccount: 150 } } }); show()
    expect(await screen.findByText(/not linked to a visit/)).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Link to the visits that owe" })).toBeNull()
  })
})

describe("handing money back", () => {
  const refundsList = [{ id: "r1", paymentId: "pay1", amount: 50, reason: "Overpaid by mistake", refundedAt: "2026-10-09T09:00:00Z" }]
  const serve = (refunds: any[] = []) => get.mockImplementation(async (u: string) => {
    if (u.endsWith("/refunds")) return { data: { data: refunds } }
    if (u.endsWith("/refund-banks")) return { data: { data: [{ id: "b1", label: "FNB Cheque" }] } }
    return { data: { data: account } }
  })
  const open = async () => { fireEvent.click(await screen.findByRole("button", { name: /Hand back money from the payment of R 150/ })) }
  const fill = (amount = "40") => {
    fireEvent.change(screen.getByLabelText("Amount (R)"), { target: { value: amount } })
    fireEvent.change(screen.getByLabelText("Bank account the money left"), { target: { value: "b1" } })
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "  Overpaid by mistake  " } })
  }
  it("shows no Hand back button without the payment reversal right", async () => {
    perms.CLINIC_PAYMENT_READ = true; serve(); show(); await screen.findByText("Scheme accepted")
    expect(screen.queryByRole("button", { name: /Hand back/ })).toBeNull()
    expect(get.mock.calls.some(c => String(c[0]).endsWith("/refund-banks"))).toBe(false)
  })
  it("records a refund with the bank and the trimmed reason, then reloads the refunds", async () => {
    perms.CLINIC_PAYMENT_REVERSE = true; perms.CLINIC_PAYMENT_READ = true; serve(); post.mockResolvedValue({ data: {} }); show()
    await open()
    await screen.findByRole("option", { name: "FNB Cheque" })
    const save = screen.getByRole("button", { name: "Record refund" }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fill("40")
    expect(save.disabled).toBe(false)
    const before = get.mock.calls.filter(c => String(c[0]).endsWith("/refunds")).length
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/payments/pay1/refund", { amount: 40, bankAccountId: "b1", reason: "Overpaid by mistake" }))
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull())
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).endsWith("/refunds")).length).toBeGreaterThan(before))
  })
  it("will not take more than is left on the payment and says how much is", async () => {
    perms.CLINIC_PAYMENT_REVERSE = true; perms.CLINIC_PAYMENT_READ = true; serve(refundsList); show()
    await open()
    expect(screen.getByText(/Up to R 100.00 can still be handed back/)).toBeTruthy()
    await screen.findByRole("option", { name: "FNB Cheque" })
    fill("100.01")
    const save = screen.getByRole("button", { name: "Record refund" }) as HTMLButtonElement
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/At most 100/)
    fill("100")
    expect(save.disabled).toBe(false)
  })
  it("hides the button once a payment is fully handed back", async () => {
    perms.CLINIC_PAYMENT_REVERSE = true; perms.CLINIC_PAYMENT_READ = true; serve([{ ...refundsList[0], amount: 150 }]); show()
    await screen.findByText("Handed back to the patient")
    expect(screen.queryByRole("button", { name: /Hand back money/ })).toBeNull()
  })
  it("lists what was handed back with a total, and says older refunds do not change the balances", async () => {
    perms.CLINIC_PAYMENT_READ = true; serve([...refundsList, { id: "r2", paymentId: "pay1", amount: 25.5, reason: "Wrong patient", refundedAt: "2026-10-10T09:00:00Z" }]); show()
    expect(await screen.findByText("Handed back to the patient")).toBeTruthy()
    expect(screen.getByText(/does not change the figures above/)).toBeTruthy()
    expect(screen.getByText(/Overpaid by mistake/)).toBeTruthy()
    expect(screen.getByText((_, el) => el?.tagName === "STRONG" && /75[.,]50/.test(el.textContent ?? ""))).toBeTruthy()
    expect(screen.getByText(/Total handed back:/)).toBeTruthy()
  })
  it("says money handed back since refunds counted is taken off what was paid, and marks each row", async () => {
    perms.CLINIC_PAYMENT_READ = true; serve([{ ...refundsList[0], counted: 50 }, { id: "r2", paymentId: "pay1", amount: 25.5, reason: "Older", refundedAt: "2026-09-10T09:00:00Z", counted: 0 }]); show()
    await screen.findByText("Handed back to the patient")
    expect(screen.getByText(/Money handed back since refunds started counting is taken off what the patient paid/)).toBeTruthy()
    expect(screen.getByText("Taken off paid")).toBeTruthy()
    expect(screen.getByText("Record only")).toBeTruthy()
  })
  it("says it is already in the figures when every refund counts", async () => {
    perms.CLINIC_PAYMENT_READ = true; serve([{ ...refundsList[0], counted: 50 }]); show()
    expect(await screen.findByText("Money handed back is taken off what the patient paid, so it is already in the figures above.")).toBeTruthy()
    expect(screen.queryByText("Record only")).toBeNull()
  })
  it("does not show the section, or ask, when nothing was handed back or the person may not read payments", async () => {
    serve(refundsList); show(); await screen.findByText("Scheme accepted")
    expect(screen.queryByText("Handed back to the patient")).toBeNull()
    expect(get.mock.calls.some(c => String(c[0]).endsWith("/refunds"))).toBe(false)
    cleanup(); perms.CLINIC_PAYMENT_READ = true; serve([]); show(); await screen.findByText("Scheme accepted")
    expect(screen.queryByText("Handed back to the patient")).toBeNull()
  })
  it("keeps the box open and shows the server's refusal", async () => {
    perms.CLINIC_PAYMENT_REVERSE = true; perms.CLINIC_PAYMENT_READ = true; serve(); show()
    post.mockRejectedValueOnce({ response: { data: { message: "Everything paid on this payment has already been handed back." } } })
    await open(); await screen.findByRole("option", { name: "FNB Cheque" }); fill("40")
    fireEvent.click(screen.getByRole("button", { name: "Record refund" }))
    expect(await screen.findByText(/already been handed back/)).toBeTruthy()
    expect(screen.getByRole("dialog")).toBeTruthy()
  })
  it("clears an old refusal when the box is opened again", async () => {
    perms.CLINIC_PAYMENT_REVERSE = true; perms.CLINIC_PAYMENT_READ = true; serve(); show()
    post.mockRejectedValueOnce({ response: { data: { message: "Everything paid on this payment has already been handed back." } } })
    await open(); await screen.findByRole("option", { name: "FNB Cheque" }); fill("40")
    fireEvent.click(screen.getByRole("button", { name: "Record refund" }))
    await screen.findByText(/already been handed back/)
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }))
    await open()
    expect(screen.queryByText(/already been handed back/)).toBeNull()
  })
  it("says so when the bank accounts cannot be loaded", async () => {
    perms.CLINIC_PAYMENT_REVERSE = true
    get.mockImplementation(async (u: string) => { if (u.endsWith("/refund-banks")) throw new Error("403"); return { data: { data: account } } })
    show(); await open()
    expect(await screen.findByText(/bank accounts could not be loaded/)).toBeTruthy()
  })
})

describe("credit notes", () => {
  const notes = [{ id: "cn1", label: "PCN-000001", claimId: "k1", amount: 25, reason: "Billed twice by mistake", issuedAt: "2026-10-09T09:00:00Z" }]
  const serve = (list: any[] = []) => get.mockImplementation(async (u: string) => {
    if (u.endsWith("/credit-notes")) return { data: { data: list } }
    if (u.endsWith("/refunds")) return { data: { data: [] } }
    return { data: { data: account } }
  })
  it("offers asking for a credit note only on a visit that can be credited and only with the right", async () => {
    serve(); show(); await screen.findByText("Scheme accepted")
    expect(screen.queryByRole("button", { name: /Ask for a credit note/ })).toBeNull()
    cleanup(); perms.CLINIC_CREDIT_NOTE_ISSUE = true; serve(); show()
    expect(await screen.findAllByRole("button", { name: /Ask for a credit note for the visit of/ })).toHaveLength(1)
  })
  it("sends the visit, amount and trimmed reason, then reloads the requests", async () => {
    perms.CLINIC_CREDIT_NOTE_ISSUE = true; serve(); post.mockResolvedValue({ data: {} }); show()
    fireEvent.click(await screen.findByRole("button", { name: /Ask for a credit note for the visit of/ }))
    expect(screen.getByText(/Nothing changes until a second person approves it/)).toBeTruthy()
    const save = screen.getByRole("button", { name: "Ask for credit note" }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Amount (R)"), { target: { value: "30" } })
    fireEvent.change(screen.getByLabelText("Reason (not printed)"), { target: { value: "  Billed twice by mistake  " } })
    expect(save.disabled).toBe(false)
    const before = get.mock.calls.length
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/credit-notes", { claimId: "k1", amount: 30, reason: "Billed twice by mistake" }))
    await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(before))
  })
  it("shows the server's refusal in the window", async () => {
    perms.CLINIC_CREDIT_NOTE_ISSUE = true; serve(); post.mockRejectedValue({ response: { data: { message: "This visit has nothing left to credit." } } }); show()
    fireEvent.click(await screen.findByRole("button", { name: /Ask for a credit note for the visit of/ }))
    fireEvent.change(screen.getByLabelText("Amount (R)"), { target: { value: "30" } })
    fireEvent.change(screen.getByLabelText("Reason (not printed)"), { target: { value: "Billed twice by mistake" } })
    fireEvent.click(screen.getByRole("button", { name: "Ask for credit note" }))
    expect((await screen.findByRole("alert")).textContent).toBe("This visit has nothing left to credit.")
  })
  it("lists credit notes for someone who can read payments, with a PDF button and the total", async () => {
    perms.CLINIC_PAYMENT_READ = true; serve(notes); show()
    expect(await screen.findByText(/PCN-000001/)).toBeTruthy()
    expect(screen.getByText(/Total credited/).textContent).toMatch(/25/)
    expect(screen.getByText(/not printed/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Download credit note PCN-000001" }))
    expect(downloadPdf).toHaveBeenCalledWith("/api/v1/clinic/billing/patients/p1/credit-notes/cn1/pdf", "credit-note-PCN-000001.pdf")
  })
  it("shows no credit note section when the patient has none", async () => {
    perms.CLINIC_PAYMENT_READ = true; serve([]); show(); await screen.findByText("Scheme accepted")
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).endsWith("/credit-notes"))).toBe(true))
    expect(screen.queryByText("Credit notes")).toBeNull()
    expect(screen.queryByText(/Total credited/)).toBeNull()
  })
  it("shows no credit note list without the right to read payments", async () => {
    serve(notes); show(); await screen.findByText("Scheme accepted")
    expect(screen.queryByText(/PCN-000001/)).toBeNull()
    expect(get.mock.calls.some(c => String(c[0]).endsWith("/credit-notes"))).toBe(false)
  })
})
