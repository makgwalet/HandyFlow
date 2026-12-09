// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import EngagementsTab from "./EngagementsTab"
import { nextStatuses, teamRolesFor, periodProblem, independenceState, statusLabel } from "./auditPractice.logic"

const perm = vi.hoisted(() => ({ manage: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perm.manage }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })

const eng = (status: string) => ({ id: "e1", reference: "ENG-0001", name: "FY2026 audit", clientId: "c1", clientName: "Acme", entityId: null, entityName: null, type: "AUDIT", periodStart: "2025-03-01", periodEnd: "2026-02-28", status })
const detail = (status: string, over: any = {}) => ({ engagement: eng(status), acceptance: null, team: [], history: [{ fromStatus: null, toStatus: "PROPOSAL", changedBy: null, note: null, changedAt: "2026-12-09T10:00:00Z" }], startBlockers: [], ...over })
function wire(d: any) {
  api.get.mockImplementation((u: string) => {
    if (u.endsWith("/engagements")) return ok([eng(d.engagement.status)])
    if (u.endsWith("/engagements/e1")) return ok(d)
    if (u.endsWith("/members")) return ok([{ id: "m1", userName: "Ann Auditor", role: "ENGAGEMENT_PARTNER", active: true }, { id: "m2", userName: "Ben", role: "AUDIT_ASSOCIATE", active: true }])
    if (u.endsWith("/clients")) return ok([{ id: "c1", name: "Acme" }])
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
