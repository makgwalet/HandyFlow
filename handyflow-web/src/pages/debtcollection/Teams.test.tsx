// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import TeamsTab from "./TeamsTab"
import CaseTeamSelect from "./CaseTeamSelect"

const perm = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perm.admin }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const team = { id: "t1", name: "Retail", active: true, memberIds: ["u1"], caseCount: 3 }
const collectors = [{ userId: "u1", userName: "Thandi", active: true, openCases: 1, utilisationPercent: null, awayUntil: null }, { userId: "u2", userName: "Sipho", active: true, openCases: 0, utilisationPercent: null, awayUntil: null }]
function wire(teams: any[]) {
  api.get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/teams") ? teams : collectors } }))
  api.post.mockResolvedValue({ data: {} }); api.put.mockResolvedValue({ data: {} })
}
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("TeamsTab", () => {
  beforeEach(() => { perm.admin = true; api.get.mockReset(); api.post.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())
  it("says when there are no teams", async () => {
    wire([]); wrap(<TeamsTab />)
    expect(await screen.findByText("No teams yet.")).toBeTruthy()
  })
  it("lists a team with its case count and members ticked", async () => {
    wire([team]); wrap(<TeamsTab />)
    expect(await screen.findByText(/3 cases/)).toBeTruthy()
    expect((screen.getByLabelText("Thandi") as HTMLInputElement).checked).toBe(true)
    expect((screen.getByLabelText("Sipho") as HTMLInputElement).checked).toBe(false)
  })
  it("adds a person to a team", async () => {
    wire([team]); wrap(<TeamsTab />)
    fireEvent.click(await screen.findByLabelText("Sipho"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/teams/t1/members", { userIds: ["u1", "u2"] }))
  })
  it("creates a team and will not send a blank name", async () => {
    wire([]); wrap(<TeamsTab />)
    await screen.findByText("No teams yet.")
    expect((screen.getByText("Add team") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("New team name"), { target: { value: " Legal " } })
    fireEvent.click(screen.getByText("Add team"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/teams", { name: "Legal" }))
  })
  it("switches a team off", async () => {
    wire([team]); wrap(<TeamsTab />)
    fireEvent.click(await screen.findByText("Switch off"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/teams/t1", { name: "Retail", active: false }))
  })
  it("a non-admin can read but not change", async () => {
    perm.admin = false; wire([team]); wrap(<TeamsTab />)
    await screen.findByText(/3 cases/)
    expect(screen.queryByText("Switch off")).toBeNull()
    expect(screen.queryByLabelText("New team name")).toBeNull()
    expect((screen.getByLabelText("Sipho") as HTMLInputElement).disabled).toBe(true)
  })
})

describe("CaseTeamSelect", () => {
  beforeEach(() => { api.get.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())
  it("an admin puts a case on a team, or takes it off", async () => {
    wire([team]); const done = vi.fn()
    wrap(<CaseTeamSelect caseId="c1" teamId={null} canAdmin onChanged={done} />)
    await screen.findByText("Retail")
    fireEvent.change(screen.getByLabelText("Team"), { target: { value: "t1" } })
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/team", { teamId: "t1" }))
    await waitFor(() => expect(done).toHaveBeenCalled())
  })
  it("a non-admin only sees the team name", async () => {
    wire([team]); wrap(<CaseTeamSelect caseId="c1" teamId="t1" canAdmin={false} onChanged={() => {}} />)
    expect(await screen.findByText("Retail")).toBeTruthy()
    expect(screen.queryByRole("combobox")).toBeNull()
  })
})
