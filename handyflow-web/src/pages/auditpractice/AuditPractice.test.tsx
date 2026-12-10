// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ClientsTab from "./ClientsTab"
import FirmTab from "./FirmTab"
import { parentChoices, nameProblem, emailProblem, roleLabel } from "./auditPractice.logic"

const perm = vi.hoisted(() => ({ manage: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perm.manage }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })

describe("audit practice rules", () => {
  it("checks names and emails", () => {
    expect(nameProblem("client", "  ")).toMatch(/Enter a client name/)
    expect(nameProblem("client", "Acme")).toBeNull()
    expect(emailProblem("")).toBeNull()
    expect(emailProblem("nope")).toMatch(/does not look right/)
    expect(roleLabel("ENGAGEMENT_PARTNER")).toBe("Engagement partner")
  })
  it("never offers an entity or anything below it as its own parent", () => {
    const e = [{ id: "a", parentEntityId: null }, { id: "b", parentEntityId: "a" }, { id: "c", parentEntityId: "b" }, { id: "d", parentEntityId: null }]
    expect(parentChoices(e, "b").map(x => x.id)).toEqual(["a", "d"])
    expect(parentChoices(e, null).length).toBe(4)
  })
})

describe("ClientsTab", () => {
  beforeEach(() => { perm.manage = true; api.get.mockReset(); api.post.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())
  it("says when there are no clients and adds one", async () => {
    api.get.mockImplementation(() => ok([])); api.post.mockResolvedValue({ data: {} })
    wrap(<ClientsTab />)
    expect(await screen.findByText("No clients yet.")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("New client name"), { target: { value: "Acme" } })
    fireEvent.click(screen.getByText("Add client"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/clients", { name: "Acme", registrationNo: null, industry: null }))
  })
  it("can also record a registration number and industry when adding a client", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ClientsTab />)
    await screen.findByText("No clients yet.")
    fireEvent.change(screen.getByLabelText("New client name"), { target: { value: "Acme" } })
    fireEvent.change(screen.getByLabelText("New client registration number"), { target: { value: "2020/123456/07" } })
    fireEvent.change(screen.getByLabelText("New client industry"), { target: { value: "Mining" } })
    fireEvent.click(screen.getByText("Add client"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/clients", { name: "Acme", registrationNo: "2020/123456/07", industry: "Mining" }))
  })
  it("does not offer adding when the person can only read", async () => {
    perm.manage = false
    api.get.mockImplementation(() => ok([{ id: "c1", name: "Acme", registrationNo: null, industry: null, status: "ACTIVE", entityCount: 2 }]))
    wrap(<ClientsTab />)
    expect(await screen.findByText(/2 entities/)).toBeTruthy()
    expect(screen.queryByText("Add client")).toBeNull()
  })
  it("shows a server message when saving fails", async () => {
    api.get.mockImplementation(() => ok([])); api.post.mockRejectedValue({ response: { data: { message: "A client with that name already exists" } } })
    wrap(<ClientsTab />)
    await screen.findByText("No clients yet.")
    fireEvent.change(screen.getByLabelText("New client name"), { target: { value: "Acme" } })
    fireEvent.click(screen.getByText("Add client"))
    expect(await screen.findByText("A client with that name already exists")).toBeTruthy()
  })
  it("opens a client and adds an entity under another", async () => {
    const detail = { id: "c1", name: "Acme", registrationNo: null, industry: null, status: "ACTIVE", notes: null, contacts: [],
      entities: [{ id: "e1", name: "Acme Holdings", registrationNo: null, entityType: "COMPANY", country: "ZA", currency: "ZAR", parentEntityId: null, active: true }] }
    api.get.mockImplementation((u: string) => u.endsWith("/clients") ? ok([{ id: "c1", name: "Acme", registrationNo: null, industry: null, status: "ACTIVE", entityCount: 1 }]) : ok(detail))
    api.post.mockResolvedValue({ data: {} })
    wrap(<ClientsTab />)
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText("Acme Holdings")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("New entity name"), { target: { value: "Acme Trading" } })
    fireEvent.change(screen.getByLabelText("Parent entity"), { target: { value: "e1" } })
    fireEvent.click(screen.getByText("Add entity"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/clients/c1/entities", { name: "Acme Trading", entityType: "COMPANY", parentEntityId: "e1" }))
  })
})

describe("FirmTab", () => {
  beforeEach(() => { perm.manage = true; api.get.mockReset(); api.post.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())
  it("shows staff with readable roles and gives a role", async () => {
    api.get.mockImplementation((u: string) => {
      if (u.endsWith("/firm")) return ok({ name: "Smith & Co", registrationNo: null, professionalBodyNo: null, address: null, email: null, phone: null })
      if (u.endsWith("/members")) return ok([{ id: "m1", userId: "u1", userName: "Ann Auditor", role: "ENGAGEMENT_PARTNER", officeId: null, active: true }])
      if (u.endsWith("/users")) return ok([{ id: "u2", name: "Ben Brown", email: "b@x.za" }])
      return ok([])
    })
    api.post.mockResolvedValue({ data: {} })
    wrap(<FirmTab />)
    expect(await screen.findByText(/Engagement partner/)).toBeTruthy()
    expect(await screen.findByText("Ben Brown")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Person"), { target: { value: "u2" } })
    fireEvent.click(screen.getByText("Give role"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/members", { userId: "u2", role: "SENIOR_AUDITOR" }))
  })
})
