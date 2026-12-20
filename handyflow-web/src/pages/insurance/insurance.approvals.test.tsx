import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ApprovalsTab, { PendingApprovals } from "./ApprovalsTab"
import CertificatesTab from "./CertificatesTab"
import { approvalWho, certDaysText, certProblem, certRequest, emptyCert, refuseProblem, wasSentForApproval } from "./insurance.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => true, usePermission: () => true }))
afterEach(() => { cleanup(); get.mockReset(); post.mockReset(); put.mockReset() })
const wrap = (ui: React.ReactNode) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const base = { policyId: "p1", policyNumber: "POL-1", insurerName: "Santam", lineOfBusiness: "MOTOR", assetReference: "CA 123", reason: null, requestedName: "Sam", requestedAt: "2026-12-20T08:00:00Z",
  decidedName: null, decidedAt: null, decisionNote: null, status: "PENDING", mine: false, canDecide: true }
const lower = { ...base, id: "a1", kind: "LOWER_SUM", summary: "Lower the sum insured from R1000.00 to R900.00" }
const cancel = { ...base, id: "a2", kind: "CANCEL", summary: "Cancel the policy", reason: "Sold the truck", mine: true, canDecide: false }

describe("approval logic", () => {
  it("says who must decide", () => {
    expect(approvalWho({ mine: true, canDecide: false, status: "PENDING", requestedName: "Sam" })).toMatch(/Another approver/)
    expect(approvalWho({ mine: true, canDecide: true, status: "PENDING", requestedName: "Sam" })).toMatch(/nobody else can approve/)
    expect(approvalWho({ mine: false, canDecide: true, status: "PENDING", requestedName: "Sam" })).toBe("Asked by Sam")
    expect(approvalWho({ mine: false, canDecide: false, status: "APPROVED", requestedName: "Sam" })).toBe("")
  })
  it("needs a reason to refuse and spots 202", () => {
    expect(refuseProblem(" ")).toMatch(/why/); expect(refuseProblem("Too low")).toBeNull()
    expect(wasSentForApproval({ status: 202 })).toBe(true); expect(wasSentForApproval({ status: 200 })).toBe(false); expect(wasSentForApproval({})).toBe(false); expect(wasSentForApproval(null)).toBe(false)
  })
})

describe("certificate logic", () => {
  it("checks the form and builds the request", () => {
    const f = emptyCert()
    expect(certProblem(f)).toMatch(/name/)
    f.contractorName = " Acme "; expect(certProblem(f)).toMatch(/ends/)
    f.expiryDate = "2027-01-31"; expect(certProblem(f)).toBeNull()
    f.validFrom = "2027-02-01"; expect(certProblem(f)).toMatch(/before it starts/)
    f.validFrom = ""; f.coverAmount = "-5"; expect(certProblem(f)).toMatch(/0 or more/)
    f.coverAmount = "5000000"
    expect(certRequest(f)).toEqual({ contractorName: "Acme", contact: null, certType: "PUBLIC_LIABILITY", insurerName: null, policyNumber: null, coverAmount: 5000000, validFrom: null, expiryDate: "2027-01-31", notes: null, linkType: null, linkLabel: null })
  })
  it("keeps a project or contract link together", () => {
    const f = { ...emptyCert(), contractorName: "Acme", expiryDate: "2027-01-31" }
    expect(certProblem({ ...f, linkLabel: "Sandton fit-out" })).toMatch(/project or a contract/)
    expect(certProblem({ ...f, linkType: "CONTRACT" })).toMatch(/Say which contract/)
    expect(certProblem({ ...f, linkType: "CONTRACT", linkLabel: "C-12" })).toBeNull()
    expect(certRequest({ ...f, linkType: "CONTRACT", linkLabel: " C-12 " })).toMatchObject({ linkType: "CONTRACT", linkLabel: "C-12" })
    expect(certRequest({ ...f, linkType: "CONTRACT", linkLabel: " " })).toMatchObject({ linkType: null, linkLabel: null })
  })
  it("words the days left", () => {
    expect(certDaysText(-1)).toBe("Ended 1 day ago"); expect(certDaysText(-5)).toBe("Ended 5 days ago"); expect(certDaysText(0)).toBe("Ends today")
    expect(certDaysText(1)).toBe("1 day left"); expect(certDaysText(12)).toBe("12 days left"); expect(certDaysText(null)).toBe("")
  })
})

describe("ApprovalsTab", () => {
  it("lists waiting requests and approves one", async () => {
    get.mockResolvedValue({ data: { data: [lower, cancel] } }); post.mockResolvedValue({ data: {} })
    wrap(<ApprovalsTab />)
    expect(await screen.findByText("Lower the sum insured from R1000.00 to R900.00")).toBeTruthy()
    expect(screen.getByText("Asked by Sam")).toBeTruthy()
    expect(screen.getByText(/Another approver must decide/)).toBeTruthy()
    expect(screen.getAllByText("Approve")).toHaveLength(1)           // only the one that is not mine
    expect(screen.getByText("Withdraw")).toBeTruthy()                // only my own
    await userEvent.click(screen.getByText("Approve"))
    await userEvent.click(await screen.findAllByText("Approve").then(x => x[x.length - 1]))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/insurance/approvals/a1/approve", { note: null }))
  })
  it("will not refuse without a reason, and sends the reason", async () => {
    get.mockResolvedValue({ data: { data: [lower] } }); post.mockResolvedValue({ data: {} })
    wrap(<ApprovalsTab />)
    await userEvent.click(await screen.findByText("Refuse"))
    const buttons = await screen.findAllByText("Refuse")
    await userEvent.click(buttons[buttons.length - 1])
    expect(post).not.toHaveBeenCalled()
    await userEvent.type(screen.getByRole("textbox"), "Below replacement cost")
    const again = screen.getAllByText("Refuse")
    await userEvent.click(again[again.length - 1])
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/insurance/approvals/a1/reject", { note: "Below replacement cost" }))
  })
  it("shows an empty state", async () => {
    get.mockResolvedValue({ data: { data: [] } })
    wrap(<ApprovalsTab />)
    expect(await screen.findByText("Nothing is waiting for approval.")).toBeTruthy()
  })
})

describe("PendingApprovals", () => {
  it("shows only this policy's waiting requests", async () => {
    get.mockResolvedValue({ data: { data: [lower, { ...cancel, policyId: "other" }] } })
    wrap(<PendingApprovals policyId="p1" />)
    expect(await screen.findByText(/Waiting for approval/)).toBeTruthy()
    expect(screen.getByText(/Lower the sum insured/)).toBeTruthy()
    expect(screen.queryByText(/Cancel the policy/)).toBeNull()
  })
  it("shows nothing when none wait", async () => {
    get.mockResolvedValue({ data: { data: [{ ...cancel, policyId: "other" }] } })
    const { container } = wrap(<PendingApprovals policyId="p1" />)
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(container.textContent).toBe("")
  })
})

describe("CertificatesTab", () => {
  const cert = { id: "c1", contractorName: "Acme Builders", contact: "081 000", certType: "PUBLIC_LIABILITY", insurerName: "Santam", policyNumber: "PL-9", coverAmount: 5000000,
    validFrom: null, expiryDate: "2026-12-31", notes: null, linkType: "PROJECT", linkLabel: "Sandton fit-out", state: "EXPIRING", daysLeft: 11, hasFile: false, fileName: null }
  const answer = async (url: string) => url.includes("/totals") ? { data: { data: { valid: 3, expiring: 1, expired: 2, noFile: 1 } } } : { data: { data: [cert] } }
  it("lists certificates with their status and totals", async () => {
    get.mockImplementation(answer)
    wrap(<CertificatesTab />)
    expect(await screen.findByText("Acme Builders")).toBeTruthy()
    expect(screen.getByText("Ending soon", { selector: "span" })).toBeTruthy()
    expect(screen.getByText("11 days left")).toBeTruthy()
    expect(screen.getByText("Project: Sandton fit-out")).toBeTruthy()
    expect(screen.getByText("2 expired")).toBeTruthy()
    expect(screen.getByText("No certificate on file", { selector: "div" })).toBeTruthy()
  })
  it("adds a certificate", async () => {
    get.mockImplementation(answer); post.mockResolvedValue({ data: { data: { id: "c2" } } })
    wrap(<CertificatesTab />)
    await userEvent.click(await screen.findByText("Add a certificate"))
    const save = screen.getByText("Save").closest("button") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    await userEvent.type(screen.getByLabelText("Contractor or supplier"), "Beta Electric")
    await userEvent.type(screen.getByLabelText("Cover ends"), "2027-03-31")
    expect(save.disabled).toBe(false)
    await userEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/insurance/certificates", expect.objectContaining({ contractorName: "Beta Electric", expiryDate: "2027-03-31", certType: "PUBLIC_LIABILITY" })))
  })
  it("tells a limited person why it is not shown", async () => {
    get.mockRejectedValue({ response: { status: 403 } })
    wrap(<CertificatesTab />)
    expect(await screen.findByText(/limited to some types of cover/)).toBeTruthy()
  })
})
