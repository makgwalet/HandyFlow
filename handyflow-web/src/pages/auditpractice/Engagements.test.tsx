// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import EngagementsTab from "./EngagementsTab"
import { nextStatuses, teamRolesFor, periodProblem, independenceState, statusLabel, hoursProblem, usedLabel, canEditLetter, letterStatusLabel, nextName, nextYearIso, dayAfterIso, canRollForward } from "./auditPractice.logic"

const perm = vi.hoisted(() => ({ manage: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perm.manage }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })

const eng = (status: string) => ({ id: "e1", reference: "ENG-0001", name: "FY2026 audit", clientId: "c1", clientName: "Acme", entityId: null, entityName: null, type: "AUDIT", periodStart: "2025-03-01", periodEnd: "2026-02-28", status })
const detail = (status: string, over: any = {}) => ({ engagement: eng(status), acceptance: null, team: [], history: [{ fromStatus: null, toStatus: "PROPOSAL", changedBy: null, note: null, changedAt: "2026-12-09T10:00:00Z" }], startBlockers: [], ...over })
let letters: any[] = []
let timeSummary: any = { budgetHours: null, budgetFee: null, hoursLogged: 0, billableHours: 0, usedPercent: null, byPerson: [], entries: [] }
function wire(d: any) {
  letters = []; timeSummary = { budgetHours: null, budgetFee: null, hoursLogged: 0, billableHours: 0, usedPercent: null, byPerson: [], entries: [] }
  api.get.mockImplementation((u: string) => {
    if (u.endsWith("/engagements")) return ok([eng(d.engagement.status)])
    if (u.endsWith("/engagements/e1")) return ok(d)
    if (u.endsWith("/members")) return ok([{ id: "m1", userName: "Ann Auditor", role: "ENGAGEMENT_PARTNER", active: true }, { id: "m2", userName: "Ben", role: "AUDIT_ASSOCIATE", active: true }])
    if (u.endsWith("/clients")) return ok([{ id: "c1", name: "Acme" }])
    if (u.endsWith("/programmes")) return ok({ programmes: [], uncoveredRisks: [] })
    if (u.endsWith("/accounts")) return ok({ accounts: [], captions: [] })
    if (u.endsWith("/pbc")) return ok({ items: [], otherEvidence: [], open: 0, overdue: 0 })
    if (u.endsWith("/workpapers")) return ok([])
    if (u.endsWith("/confirmations")) return ok({ items: [], summary: { total: 0, sent: 0, replied: 0, outstanding: 0, overdue: 0, noReply: 0, withDifference: 0 } })
    if (u.endsWith("/samples")) return ok([])
    if (u.endsWith("/lead-schedule")) return ok({ current: null, prior: null, rows: [], unmapped: [] })
    if (u.endsWith("/flux")) return ok({ settings: { percentThreshold: null, amountThreshold: null }, rows: [], flaggedCount: 0, unexplained: 0 })
    if (u.endsWith("/misstatements")) return ok({ items: [], materiality: null, summary: { identified: 0, adjusted: 0, unadjusted: 0, belowTrivial: 0, unadjustedProfitNet: 0, unadjustedProfitGross: 0, unadjustedNetAssetsNet: 0, unadjustedNetAssetsGross: 0, unadjustedAggregate: 0, against: [] } })
    if (u.endsWith("/representations")) return ok([])
    if (u.endsWith("/checklists")) return ok([])
    if (u.endsWith("/quality-review")) return ok({ hasReviewer: false, isReviewer: false, points: [], signoff: null })
    if (u.endsWith("/reports")) return ok({ reports: [], readiness: { workpapersNotLocked: 0, reviewNotesNotCleared: 0, misstatementsUnresolved: 0, misstatementsUncorrected: 0, checklistItemsOpen: 0, qualityPointsNotCleared: 0, qualityReviewSignedOff: false, representationStatus: null } })
    if (u.endsWith("/file-assembly")) return ok({ engagementStatus: "FIELDWORK", workpapers: 0, workpapersLocked: 0, latestReportIssued: null, assembly: null, history: [] })
    if (u.endsWith("/components")) return ok({ components: [], groupOverallMateriality: null })
    if (u.endsWith("/time")) return ok(timeSummary)
    if (u.endsWith("/letters")) return ok(letters)
    return ok([])
  })
  api.post.mockResolvedValue({ data: {} }); api.delete.mockResolvedValue({ data: {} })
}

describe("engagement rules in the screen", () => {
  it("offers only the right next steps", () => {
    expect(nextStatuses("ACCEPTED")).toEqual(["PLANNING"])
    expect(nextStatuses("REVIEW")).toEqual(["REPORTING", "FIELDWORK"])
    expect(nextStatuses("PROPOSAL")).toEqual([])
    expect(nextStatuses("ACCEPTANCE_PENDING")).toEqual([])
    expect(statusLabel("ACCEPTANCE_PENDING")).toMatch(/Waiting/)
  })
  it("limits team places to the person's firm role", () => {
    expect(teamRolesFor("ENGAGEMENT_PARTNER").map(r => r.value)).toEqual(["PARTNER"])
    expect(teamRolesFor("TAX_SPECIALIST").map(r => r.value)).toEqual(["SPECIALIST"])
    expect(teamRolesFor("READ_ONLY_INSPECTOR")).toEqual([])
  })
  it("checks the period and reads independence", () => {
    expect(periodProblem("2026-03-01", "2025-03-01")).toMatch(/cannot end before/)
    expect(periodProblem("2025-03-01", "2026-02-28")).toBeNull()
    expect(independenceState(null, null)).toBe("NOT_DECLARED")
    expect(independenceState("INDEPENDENT", null)).toBe("CLEARED")
    expect(independenceState("THREAT", null)).toBe("OPEN_THREAT")
    expect(independenceState("THREAT", "ACCEPTED_WITH_SAFEGUARDS")).toBe("CLEARED")
    expect(independenceState("THREAT", "REMOVE_FROM_TEAM")).toBe("OPEN_THREAT")
  })
})

describe("EngagementsTab", () => {
  beforeEach(() => { perm.manage = true; api.get.mockReset(); api.post.mockReset(); api.delete.mockReset() })
  afterEach(() => cleanup())

  it("creates an engagement and opens it", async () => {
    wire(detail("PROPOSAL"))
    api.get.mockImplementation((u: string) => u.endsWith("/engagements") ? ok([]) : u.endsWith("/clients") ? ok([{ id: "c1", name: "Acme" }]) : ok(detail("PROPOSAL")))
    api.post.mockResolvedValue({ data: { data: detail("PROPOSAL") } })
    wrap(<EngagementsTab />)
    await screen.findByText("No engagements yet.")
    await screen.findByText("Acme")
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "c1" } })
    fireEvent.change(screen.getByLabelText("Engagement name"), { target: { value: "FY2026 audit" } })
    fireEvent.change(screen.getByLabelText("Period start"), { target: { value: "2025-03-01" } })
    fireEvent.change(screen.getByLabelText("Period end"), { target: { value: "2026-02-28" } })
    fireEvent.click(screen.getByText("Add engagement"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements", { clientId: "c1", name: "FY2026 audit", type: "AUDIT", periodStart: "2025-03-01", periodEnd: "2026-02-28" }))
  })

  it("will not add an engagement whose period ends before it starts", async () => {
    wire(detail("PROPOSAL")); api.get.mockImplementation((u: string) => u.endsWith("/engagements") ? ok([]) : ok([{ id: "c1", name: "Acme" }]))
    wrap(<EngagementsTab />)
    await screen.findByText("Acme")
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "c1" } })
    fireEvent.change(screen.getByLabelText("Engagement name"), { target: { value: "X" } })
    fireEvent.change(screen.getByLabelText("Period start"), { target: { value: "2026-03-01" } })
    fireEvent.change(screen.getByLabelText("Period end"), { target: { value: "2025-03-01" } })
    expect((screen.getByText("Add engagement") as HTMLButtonElement).disabled).toBe(true)
  })

  it("sends acceptance for a decision with the answers given", async () => {
    wire(detail("PROPOSAL"))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText("Send for a decision")
    for (const l of [/integrity/, /competent/, /time and people/, /no conflicts/]) fireEvent.click(screen.getByLabelText(l))
    fireEvent.click(screen.getByText("Send for a decision"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/acceptance",
      { integrityOk: true, competenceOk: true, resourcesOk: true, conflictsOk: true, riskRating: "MEDIUM", notes: "" }))
  })

  it("shows decision buttons while acceptance is pending and shows the server's reason when it refuses", async () => {
    wire(detail("ACCEPTANCE_PENDING", { acceptance: { integrityOk: true, competenceOk: true, resourcesOk: true, conflictsOk: true, riskRating: "LOW", notes: null, status: "PENDING", decisionNote: null } }))
    api.post.mockRejectedValue({ response: { data: { message: "Someone other than the person who asked must decide" } } })
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(await screen.findByText("Approve"))
    expect(await screen.findByText(/Someone other than the person who asked/)).toBeTruthy()
  })

  it("lists what blocks planning and offers only the right team places", async () => {
    wire(detail("ACCEPTED", { startBlockers: ["Add an engagement partner to the team"] }))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText("Add an engagement partner to the team")).toBeTruthy()
    expect(await screen.findByText(/Ann Auditor \(Engagement partner\)/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Team member"), { target: { value: "m2" } })
    const opts = Array.from((screen.getByLabelText("Team role") as HTMLSelectElement).options).map(o => o.text)
    expect(opts).toEqual(["Place on the team", "Associate"])
    fireEvent.click(screen.getByText("Move to Planning"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/status", { to: "PLANNING" }))
  })

  it("declares independence and offers to resolve an open threat", async () => {
    wire(detail("ACCEPTED", { team: [{ id: "t1", memberId: "m1", userId: "u1", userName: "Ann Auditor", firmRole: "ENGAGEMENT_PARTNER", teamRole: "PARTNER", active: true, independence: "THREAT", threat: "Holds shares", resolution: null }] }))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText(/independence threat open/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Safeguards for Ann Auditor"), { target: { value: "Shares sold" } })
    fireEvent.click(screen.getByText("Accept with safeguards"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/team/t1/independence-resolution", { resolution: "ACCEPTED_WITH_SAFEGUARDS", safeguards: "Shares sold" }))
    fireEvent.change(screen.getByLabelText("My independence"), { target: { value: "THREAT" } })
    fireEvent.change(screen.getByLabelText("Describe the threat"), { target: { value: "Family tie" } })
    fireEvent.click(screen.getByText("Declare"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/independence", { status: "THREAT", threatDescription: "Family tie" }))
  })

  it("hides the change buttons from someone who can only read", async () => {
    perm.manage = false
    wire(detail("ACCEPTED"))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/FY2026 audit/)
    expect(screen.queryByText("Move to Planning")).toBeNull()
    expect(screen.queryByText("Add to team")).toBeNull()
  })
})

describe("letters, time and budget", () => {
  beforeEach(() => { perm.manage = true; api.get.mockReset(); api.post.mockReset(); api.put.mockReset(); api.delete.mockReset() })
  afterEach(() => cleanup())

  it("checks hours and describes budget use", () => {
    expect(hoursProblem("")).toMatch(/more than zero/)
    expect(hoursProblem("0")).toMatch(/more than zero/)
    expect(hoursProblem("25")).toMatch(/at most 24/)
    expect(hoursProblem("1.234")).toMatch(/two decimals/)
    expect(hoursProblem("7.5")).toBeNull()
    expect(usedLabel(60, 120)).toBe("60 of 120 hours (50%)")
    expect(usedLabel(150, 120)).toMatch(/over budget/)
    expect(usedLabel(10, null)).toMatch(/no budget set/)
    expect(canEditLetter("DRAFT")).toBe(true)
    expect(canEditLetter("ISSUED")).toBe(false)
    expect(letterStatusLabel("SIGNED")).toBe("Signed")
  })

  it("drafts the first letter once the engagement is accepted", async () => {
    wire(detail("ACCEPTED"))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText("No letter yet.")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("New letter text"), { target: { value: "Dear client, ..." } })
    fireEvent.click(screen.getByText("Draft the letter"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/letters", { body: "Dear client, ..." }))
  })

  it("does not offer a letter while the engagement is only a proposal", async () => {
    wire(detail("PROPOSAL"))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText("No letter yet.")
    expect(screen.queryByLabelText("New letter text")).toBeNull()
  })

  it("lets an issued letter be recorded as signed and offers no edit of its text", async () => {
    wire(detail("PLANNING"))
    letters = [{ id: "l1", version: 1, body: "Dear client", status: "ISSUED", signedOn: null, signedByName: null, signedByTitle: null, signedReference: null }]
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/Issued, waiting for the client's signature/)
    expect(screen.queryByText("Edit draft")).toBeNull()
    expect(screen.queryByLabelText("New letter text")).toBeNull()   // one open letter at a time
    fireEvent.change(screen.getByLabelText("Signed on"), { target: { value: "2026-12-08" } })
    fireEvent.change(screen.getByLabelText("Signed by"), { target: { value: "J Smith" } })
    fireEvent.click(screen.getByText("Record as signed"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/letters/l1/signed", { signedOn: "2026-12-08", signedByName: "J Smith", signedReference: "" }))
  })

  it("shows the server's reason when issuing is refused", async () => {
    wire(detail("PLANNING"))
    letters = [{ id: "l1", version: 1, body: "Dear client", status: "DRAFT", signedOn: null, signedByName: null, signedByTitle: null, signedReference: null }]
    api.post.mockRejectedValue({ response: { data: { message: "Someone other than the person who asked must decide" } } })
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(await screen.findByText("Issue (a second person)"))
    expect(await screen.findByText(/Someone other than the person who asked/)).toBeTruthy()
  })

  it("logs time, shows budget use and saves a budget", async () => {
    wire(detail("FIELDWORK"))
    timeSummary = { budgetHours: 100, budgetFee: 50000, hoursLogged: 40, billableHours: 36, usedPercent: 40, byPerson: [{ userId: "u1", userName: "Ann Auditor", hours: 40 }],
      entries: [{ id: "t1", userId: "u1", userName: "Ann Auditor", workDate: "2026-12-01", hours: 7.5, description: "planning", billable: true }] }
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText(/40 of 100 hours \(40%\)/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Date worked"), { target: { value: "2026-12-02" } })
    fireEvent.change(screen.getByLabelText("Hours"), { target: { value: "25" } })
    expect((screen.getByText("Log my time") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Hours"), { target: { value: "6.5" } })
    fireEvent.click(screen.getByText("Log my time"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/time", { workDate: "2026-12-02", hours: 6.5, description: "", billable: true }))
    api.put.mockResolvedValue({ data: {} })
    fireEvent.change(screen.getByLabelText("Budget hours"), { target: { value: "120" } })
    fireEvent.click(screen.getByText("Save budget"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/budget", { budgetHours: 120, budgetFee: null }))
  })

  it("does not offer time logging before the engagement runs, and hides the budget from readers", async () => {
    perm.manage = false
    wire(detail("PROPOSAL"))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/no budget set/)
    expect(screen.queryByText("Log my time")).toBeNull()
    expect(screen.queryByText("Save budget")).toBeNull()
  })
})

describe("roll-forward", () => {
  beforeEach(() => { perm.manage = true; api.get.mockReset(); api.post.mockReset(); api.put.mockReset(); api.delete.mockReset() })
  afterEach(() => cleanup())

  it("works out next year's name and period", () => {
    expect(nextName("FY2025 audit")).toBe("FY2026 audit")
    expect(nextName("Audit 2025/2026")).toBe("Audit 2026/2027")
    expect(nextName("Group audit")).toBe("Group audit")
    expect(nextYearIso("2026-02-28")).toBe("2027-02-28")
    expect(nextYearIso("2027-02-28")).toBe("2028-02-29")
    expect(nextYearIso("2028-02-29")).toBe("2029-02-28")
    expect(nextYearIso("2025-12-31")).toBe("2026-12-31")
    expect(dayAfterIso("2026-02-28")).toBe("2026-03-01")
    expect(dayAfterIso("2025-12-31")).toBe("2026-01-01")
    expect(canRollForward("COMPLETED")).toBe(true)
    expect(canRollForward("FIELDWORK")).toBe(false)
  })

  it("is offered only for a finished engagement and sends the suggested period", async () => {
    wire(detail("COMPLETED"))
    api.post.mockResolvedValue({ data: { data: { engagement: detail("PROPOSAL", { engagement: { ...eng("PROPOSAL"), id: "e2" } }), copied: ["Team (2 people)"], startedFresh: ["Acceptance (a second person decides again)"] } } })
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(await screen.findByText("Roll forward to next period"))
    expect((screen.getByLabelText("New engagement name") as HTMLInputElement).value).toBe("FY2027 audit")
    expect((screen.getByLabelText("New period start") as HTMLInputElement).value).toBe("2026-03-01")
    expect((screen.getByLabelText("New period end") as HTMLInputElement).value).toBe("2027-02-28")
    fireEvent.click(screen.getByText("Start the new engagement"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/roll-forward", { name: "FY2027 audit", periodStart: "2026-03-01", periodEnd: "2027-02-28" }))
    expect(await screen.findByText(/Team \(2 people\)/)).toBeTruthy()
    expect(screen.getByText(/Acceptance \(a second person decides again\)/)).toBeTruthy()
  })

  it("is not offered while the engagement runs, or to someone who can only read", async () => {
    wire(detail("FIELDWORK"))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/FY2026 audit|FY2025/)
    expect(screen.queryByText("Roll forward to next period")).toBeNull()
    cleanup(); perm.manage = false
    wire(detail("COMPLETED"))
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/no budget set/)
    expect(screen.queryByText("Roll forward to next period")).toBeNull()
  })

  it("shows the server's reason when the roll-forward is refused", async () => {
    wire(detail("COMPLETED"))
    api.post.mockRejectedValue({ response: { data: { message: "This engagement has already been rolled forward" } } })
    wrap(<EngagementsTab />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.click(await screen.findByText("Roll forward to next period"))
    fireEvent.click(screen.getByText("Start the new engagement"))
    expect(await screen.findByText("This engagement has already been rolled forward")).toBeTruthy()
  })
})
