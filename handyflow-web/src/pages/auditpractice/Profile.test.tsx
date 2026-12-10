// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ClientProfilePanel, EngagementProfilePanel, yearEndProblem } from "./ProfilePanels"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const cp = (o: any = {}) => ({ publicInterest: false, reportingFramework: null, yearEndMonth: null, yearEndDay: null, firstAuditYear: null, previousAuditor: null, taxNo: null, vatNo: null, address: null, recorded: false, ...o })
const ep = (o: any = {}) => ({ publicInterest: null, reportingFramework: null, firstYear: false, note: null, effectivePublicInterest: false, effectiveFramework: null, recorded: false, ...o })

describe("year-end check", () => {
  it("needs both parts and a real date", () => {
    expect(yearEndProblem("", "")).toBeNull()
    expect(yearEndProblem("2", "29")).toBeNull()
    expect(yearEndProblem("2", "30")).not.toBeNull()
    expect(yearEndProblem("3", "")).not.toBeNull()
    expect(yearEndProblem("", "5")).not.toBeNull()
  })
})

describe("ClientProfilePanel", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("saves what was entered and sends empty fields as null", async () => {
    api.get.mockImplementation(() => ok(cp()))
    api.put.mockResolvedValue({ data: { data: {} } })
    wrap(<ClientProfilePanel clientId="c1" canManage />)
    await screen.findByLabelText("Reporting framework")
    fireEvent.click(screen.getByLabelText(/Public-interest or listed entity/))
    fireEvent.change(screen.getByLabelText("Reporting framework"), { target: { value: "IFRS" } })
    fireEvent.change(screen.getByLabelText("Year-end month"), { target: { value: "6" } })
    fireEvent.change(screen.getByLabelText("Year-end day"), { target: { value: "30" } })
    fireEvent.click(screen.getByText("Save profile"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/audit-practice/clients/c1/profile", {
      publicInterest: true, reportingFramework: "IFRS", yearEndMonth: 6, yearEndDay: 30, firstAuditYear: null, previousAuditor: null, taxNo: null, vatNo: null, address: null }))
  })

  it("will not save half a year-end", async () => {
    api.get.mockImplementation(() => ok(cp()))
    wrap(<ClientProfilePanel clientId="c1" canManage />)
    await screen.findByLabelText("Year-end month")
    fireEvent.change(screen.getByLabelText("Year-end month"), { target: { value: "3" } })
    expect(screen.getByRole("alert").textContent).toMatch(/both the month and the day/)
    expect((screen.getByText("Save profile") as HTMLButtonElement).disabled).toBe(true)
  })

  it("is read-only without the manage permission", async () => {
    api.get.mockImplementation(() => ok(cp({ recorded: true, publicInterest: true, reportingFramework: "GRAP", yearEndMonth: 3, yearEndDay: 31 })))
    wrap(<ClientProfilePanel clientId="c1" canManage={false} />)
    await screen.findByText(/Public-interest or listed entity · GRAP · Year-end 31 March/)
    expect(screen.queryByText("Save profile")).toBeNull()
  })
})

describe("EngagementProfilePanel", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("shows the client's values when the engagement has none, and saves an override", async () => {
    api.get.mockImplementation(() => ok(ep({ effectivePublicInterest: true, effectiveFramework: "IFRS" })))
    api.put.mockResolvedValue({ data: { data: {} } })
    wrap(<EngagementProfilePanel id="e1" manage />)
    await screen.findByText(/Public-interest or listed entity · IFRS \(taken from the client\)/)
    fireEvent.change(screen.getByLabelText("Engagement public-interest"), { target: { value: "no" } })
    fireEvent.click(screen.getByLabelText(/First-year engagement/))
    fireEvent.click(screen.getByText("Save engagement profile"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/profile", { publicInterest: false, reportingFramework: null, firstYear: true, note: null }))
  })

  it("shows a server refusal", async () => {
    api.get.mockImplementation(() => ok(ep()))
    api.put.mockRejectedValue({ response: { data: { message: "Reporting framework must be one of IFRS" } } })
    wrap(<EngagementProfilePanel id="e1" manage />)
    await screen.findByText("Save engagement profile")
    fireEvent.click(screen.getByText("Save engagement profile"))
    await screen.findByText(/Reporting framework must be one of/)
  })
})
