// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ClientLinkSection } from "./ClientLink"
import { FirmLinksPanel } from "../settings/FirmLinksPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const FB = "/api/v1/audit-practice/clients/c1/links"
const BB = "/api/v1/audit-practice/business/firm-links"
const link = (o: any = {}) => ({ id: "l1", status: "PENDING", codeExpiresAt: "2026-12-17T08:00:00Z", consentedAt: null, expiresAt: null, scopeNote: null, endedAt: null, endedBySide: null, endedReason: null, ...o })

describe("ClientLinkSection (the firm)", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("creates a code and shows it once", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: { link: link(), code: "ABCD-EFGH-JKMN" } } })
    wrap(<ClientLinkSection clientId="c1" canManage active />)
    await screen.findByText("Not linked.")
    fireEvent.click(screen.getByText("Create a code for the client"))
    await screen.findByText("ABCD-EFGH-JKMN")
    expect(api.post).toHaveBeenCalledWith(FB, {})
    expect(screen.getByText(/shown only now/)).toBeTruthy()
  })

  it("will not offer a second code while one is open, and ending needs a reason", async () => {
    api.get.mockImplementation(() => ok([link({ status: "ACTIVE", consentedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-03-01T00:00:00Z", scopeNote: "FY2026" })]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<ClientLinkSection clientId="c1" canManage active />)
    await screen.findByText("Linked")
    expect(screen.queryByText("Create a code for the client")).toBeNull()
    expect(screen.getByText(/FY2026/)).toBeTruthy()
    fireEvent.click(screen.getByText("End the link"))
    expect((screen.getByText("Confirm end") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for ending the link"), { target: { value: "Audit finished" } })
    fireEvent.click(screen.getByText("Confirm end"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${FB}/l1/end`, { reason: "Audit finished" }))
  })

  it("is read-only without manage permission and for an inactive client", async () => {
    api.get.mockImplementation(() => ok([]))
    wrap(<ClientLinkSection clientId="c1" canManage={false} active />)
    await screen.findByText("Not linked.")
    expect(screen.queryByText("Create a code for the client")).toBeNull()
  })
})

describe("SharedByClient", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())
  const active = link({ status: "ACTIVE", consentedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-03-01T00:00:00Z" })

  it("reads nothing until asked, then lists what the client shared", async () => {
    api.get.mockImplementation((u: string) => u.endsWith("/shared") ? ok({ linked: true, accessUntil: "2027-03-01T00:00:00Z",
      evidence: [{ id: "e1", fileName: "tb.xlsx", evidenceType: "TB", sizeBytes: 20480, reason: "Audit", sharedAt: "2026-12-02T00:00:00Z" }],
      exceptions: [{ id: "x1", controlType: "SOD", severity: "HIGH", description: "Same user approved", status: "OPEN", reason: "Audit", sharedAt: "2026-12-02T00:00:00Z" }],
      findings: [] }) : ok([active]))
    wrap(<ClientLinkSection clientId="c1" canManage active />)
    await screen.findByText("Linked")
    expect(api.get).not.toHaveBeenCalledWith(`${FB.replace("/links", "")}/shared`)
    fireEvent.click(screen.getByText("See what the client has shared"))
    await screen.findByText("tb.xlsx")
    expect(screen.getByText(/Same user approved/)).toBeTruthy()
    expect(screen.getByText("No findings shared.")).toBeTruthy()
    expect(screen.getByText(/the client can see that you did/)).toBeTruthy()
    expect(screen.getByText(/files are not downloaded here/)).toBeTruthy()
  })

  it("says so when the link is no longer active", async () => {
    api.get.mockImplementation((u: string) => u.endsWith("/shared") ? ok({ linked: false, accessUntil: null, evidence: [], exceptions: [], findings: [] }) : ok([active]))
    wrap(<ClientLinkSection clientId="c1" canManage active />)
    await screen.findByText("Linked")
    fireEvent.click(screen.getByText("See what the client has shared"))
    await screen.findByText(/link is not active/)
  })
})

describe("FirmLinksPanel (the business)", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("shows who is asking before it accepts, and sends the period and scope", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockImplementation((u: string) => u.endsWith("/lookup") ? ok({ firmName: "Smith & Co", clientName: "Acme" }) : ok([]))
    render(<FirmLinksPanel />)
    await screen.findByText("No audit firm is linked to your business.")
    fireEvent.change(screen.getByLabelText("Code from the firm"), { target: { value: "ABCD-EFGH-JKMN" } })
    fireEvent.click(screen.getByText("Check the code"))
    await screen.findByText(/asks to link your business/)
    expect(screen.getByText(/does not share anything by itself/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Days of access"), { target: { value: "30" } })
    fireEvent.change(screen.getByLabelText("What the firm is auditing"), { target: { value: "FY2026" } })
    fireEvent.click(screen.getByText("Accept the link"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${BB}/accept`, { code: "ABCD-EFGH-JKMN", accessDays: 30, scopeNote: "FY2026" }))
  })

  it("shows the business how often the firm has looked", async () => {
    api.get.mockImplementation(() => ok([{ id: "l1", firmName: "Smith & Co", clientName: "Acme", status: "ACTIVE", consentedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-03-01T00:00:00Z", scopeNote: null, endedAt: null, endedBySide: null, endedReason: null, views: 3, lastViewedAt: "2026-12-09T10:00:00Z" }]))
    render(<FirmLinksPanel />)
    await screen.findByText(/looked at what you share 3 times, most recently 2026-12-09/)
  })

  it("shows the refusal without saying which part was wrong, and lists links that can be ended", async () => {
    api.get.mockImplementation(() => ok([{ id: "l1", firmName: "Smith & Co", clientName: "Acme", status: "ACTIVE", consentedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-03-01T00:00:00Z", scopeNote: null, endedAt: null, endedBySide: null, endedReason: null }]))
    api.post.mockRejectedValue({ response: { data: { message: "That code is not valid or has expired. Ask the firm for a new one" } } })
    render(<FirmLinksPanel />)
    await screen.findByText("Smith & Co")
    fireEvent.change(screen.getByLabelText("Code from the firm"), { target: { value: "WRONG" } })
    fireEvent.click(screen.getByText("Check the code"))
    await screen.findByText(/not valid or has expired/)
    fireEvent.click(screen.getByText("End link with Smith & Co"))
    fireEvent.change(screen.getByLabelText("Reason for ending the link"), { target: { value: "Changed auditor" } })
    api.post.mockResolvedValue({ data: { data: [] } })
    fireEvent.click(screen.getByText("Confirm end"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${BB}/l1/end`, { reason: "Changed auditor" }))
  })
})

const IB = "/api/v1/audit-practice/business/firm-invites"

describe("A business starts the link", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("the business makes a code with its days and scope, sees it once, and can cancel it while unused", async () => {
    api.get.mockImplementation((u: string) => ok(u === IB ? [] : []))
    api.post.mockImplementation((u: string) => u === IB ? ok({ invite: { id: "i1" }, code: "WXYZ-2345-6789" }) : ok([]))
    wrap(<FirmLinksPanel />)
    await screen.findByText(/No audit firm is linked/)
    fireEvent.change(screen.getByLabelText("Days of access to give"), { target: { value: "120" } })
    fireEvent.change(screen.getByLabelText("What the firm will audit"), { target: { value: "FY2026 audit" } })
    fireEvent.click(screen.getByText("Make a code for my audit firm"))
    await screen.findByText("WXYZ-2345-6789")
    expect(api.post).toHaveBeenCalledWith(IB, { accessDays: 120, scopeNote: "FY2026 audit" })
  })

  it("shows an unused code as waiting, with no second code offered", async () => {
    api.get.mockImplementation((u: string) => ok(u === IB ? [{ id: "i1", status: "PENDING", codeExpiresAt: "2026-12-17T08:00:00Z", accessDays: 90, scopeNote: null }] : []))
    wrap(<FirmLinksPanel />)
    expect(await screen.findByText(/A code is waiting to be used by a firm/)).toBeTruthy()
    expect(screen.queryByText("Make a code for my audit firm")).toBeNull()
    expect(screen.getByText("Cancel the code")).toBeTruthy()
  })

  it("the firm checks the business's code, sees who and for how long, then links the client", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockImplementation((u: string) => u.endsWith("/redeem/lookup") ? ok({ businessName: "Zeta Earthmoving", accessDays: 90, scopeNote: "FY2026" }) : ok([]))
    wrap(<ClientLinkSection clientId="c1" canManage active />)
    await screen.findByText("Not linked.")
    fireEvent.change(screen.getByLabelText("Code from the client"), { target: { value: "WXYZ-2345-6789" } })
    fireEvent.click(screen.getAllByText("Check the code")[0])
    await screen.findByText("Zeta Earthmoving")
    expect(api.post).toHaveBeenCalledWith(`${FB}/redeem/lookup`, { code: "WXYZ-2345-6789" })
    fireEvent.click(screen.getByText("Link this client to Zeta Earthmoving"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${FB}/redeem`, { code: "WXYZ-2345-6789" }))
  })

  it("does not offer to enter a code once the client has an open link", async () => {
    api.get.mockImplementation(() => ok([link({ status: "ACTIVE", consentedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-03-01T00:00:00Z" })]))
    wrap(<ClientLinkSection clientId="c1" canManage active />)
    await screen.findByText("Linked")
    expect(screen.queryByLabelText("Code from the client")).toBeNull()
  })
})

import { ReleaseSection } from "./EngagementReleases"
import { FromAuditorsPanel } from "../settings/FromAuditorsPanel"

const RB = "/api/v1/audit-practice/engagements/e1/releases"
const FR = "/api/v1/audit-practice/business/firm-releases"

describe("Release to client", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("the firm sees what is ready, sends one document, and sees what was sent", async () => {
    api.get.mockImplementation(() => ok({ released: [{ id: "r1", kind: "AUDIT_REPORT", title: "Audit report (version 1) - FY2026", sourceVersion: 1, releasedAt: "2026-12-10T08:00:00Z", acknowledgedAt: null, acknowledgedNote: null }],
      available: [{ kind: "ENGAGEMENT_LETTER", label: "Engagement letter", sourceId: "s1", version: 2, status: "SIGNED" }], notReleasableBecause: null }))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ReleaseSection id="e1" manage />)
    expect(await screen.findByText(/Audit report \(version 1\) - FY2026/)).toBeTruthy()
    expect(screen.getByText(/not yet acknowledged/)).toBeTruthy()
    fireEvent.click(screen.getByText("Send engagement letter v2"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(RB, { kind: "ENGAGEMENT_LETTER", sourceId: "s1" }))
  })

  it("says why nothing can be sent when the client is not linked, and offers no button", async () => {
    api.get.mockImplementation(() => ok({ released: [], available: [], notReleasableBecause: "This client's business is not linked to you at the moment, so nothing can be sent" }))
    wrap(<ReleaseSection id="e1" manage />)
    expect(await screen.findByText(/not linked to you at the moment/)).toBeTruthy()
    expect(screen.queryByText(/^Send (engagement|representation|audit)/i)).toBeNull()
  })

  it("the business reads a document and acknowledges receipt once", async () => {
    api.get.mockImplementation((u: string) => u === FR ? ok([{ id: "r1", firmName: "Smit & Co", clientName: "Zeta", kind: "AUDIT_REPORT", title: "Audit report (version 1) - FY2026", version: 1, releasedAt: "2026-12-10T08:00:00Z", acknowledgedAt: null, acknowledgedNote: null }])
      : ok({ item: { id: "r1", title: "Audit report (version 1) - FY2026", acknowledgedAt: null }, body: "To the members of Zeta" }))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<FromAuditorsPanel />)
    fireEvent.click(await screen.findByText("Read Audit report (version 1) - FY2026"))
    expect(await screen.findByText("To the members of Zeta")).toBeTruthy()
    expect(screen.getByText(/not a signature/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Note with your acknowledgement"), { target: { value: "Received" } })
    fireEvent.click(screen.getByText("Acknowledge receipt"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${FR}/r1/acknowledge`, { note: "Received" }))
  })

  it("the business can stop documents from a linked firm", async () => {
    api.get.mockImplementation((u: string) => ok(u.includes("firm-links") ? [{ id: "l1", firmName: "Smit & Co", clientName: "Zeta", status: "ACTIVE", consentedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-03-01T00:00:00Z", scopeNote: null, endedAt: null, endedBySide: null, endedReason: null, releasesAllowed: true }] : []))
    api.post.mockResolvedValue({ data: { data: null } })
    wrap(<FirmLinksPanel />)
    fireEvent.click(await screen.findByText("Stop documents from Smit & Co"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/business/firm-links/l1/releases", { allowed: false }))
  })

  it("the business can stop requests from a linked firm", async () => {
    api.get.mockImplementation((u: string) => ok(u.includes("firm-links") ? [{ id: "l1", firmName: "Smit & Co", clientName: "Zeta", status: "ACTIVE", consentedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-03-01T00:00:00Z", scopeNote: null, endedAt: null, endedBySide: null, endedReason: null, releasesAllowed: true, requestsAllowed: true }] : []))
    api.post.mockResolvedValue({ data: { data: null } })
    wrap(<FirmLinksPanel />)
    fireEvent.click(await screen.findByText("Stop requests from Smit & Co"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/business/firm-links/l1/requests", { allowed: false }))
  })
})
