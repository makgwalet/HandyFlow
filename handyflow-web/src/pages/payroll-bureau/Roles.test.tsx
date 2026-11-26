// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
import { BureauRolesPage } from "./Roles"
import { classifyAccess, roleMatches, BUREAU_ROLES, accessLabel } from "./bureauRoles"

const perm = (name: string) => ({ id: `id-${name}`, name })
const permissions = ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_MANAGE", "PAYROLLBUREAU_APPROVE", "PAYROLLBUREAU_ADMIN"].map(perm)
const user = (id: string, first: string, roles: string[], perms: string[]) =>
  ({ id, email: `${first}@x.co.za`, firstName: first, lastName: "Test", status: "ACTIVE", roles, permissions: perms })

beforeEach(() => {
  [get, post, put].forEach(f => f.mockReset())
  vi.spyOn(window, "confirm").mockReturnValue(true)
  get.mockImplementation((url: string) => {
    if (url.endsWith("/roles")) return Promise.resolve({ data: [{ id: "r1", name: "BUREAU_CONSULTANT", permissions: ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_MANAGE"], userCount: 1 }] })
    if (url.endsWith("/permissions")) return Promise.resolve({ data: permissions })
    return Promise.resolve({ data: [user("u1", "Thandi", ["BUREAU_CONSULTANT"], ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_MANAGE"]), user("u2", "Pieter", ["STAFF"], ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_APPROVE", "PAYROLLBUREAU_ADMIN"]), user("u3", "Lerato", ["STAFF"], ["INVOICE_READ"])] })
  })
})
afterEach(() => { cleanup(); vi.restoreAllMocks() })

describe("classifyAccess", () => {
  it("recognises each template", () => {
    BUREAU_ROLES.forEach(t => expect(classifyAccess(t.permissions)).toEqual({ kind: "ROLE", role: t }))
  })
  it("ignores other modules' permissions and calls odd sets custom", () => {
    expect(accessLabel(classifyAccess(["INVOICE_READ"]))).toBe("No access")
    expect(accessLabel(classifyAccess(["INVOICE_READ", "PAYROLLBUREAU_READ", "PAYROLLBUREAU_MANAGE"]))).toBe("Consultant")
    expect(accessLabel(classifyAccess(["PAYROLLBUREAU_READ", "PAYROLLBUREAU_ADMIN"]))).toBe("Custom")
    expect(classifyAccess(undefined).kind).toBe("NONE")
  })
  it("checks a role against its template", () => {
    expect(roleMatches(BUREAU_ROLES[0], ["PAYROLLBUREAU_MANAGE", "PAYROLLBUREAU_READ", "X"])).toBe(true)
    expect(roleMatches(BUREAU_ROLES[0], ["PAYROLLBUREAU_READ"])).toBe(false)
  })
})

describe("BureauRolesPage", () => {
  it("shows each person's bureau access", async () => {
    render(<BureauRolesPage />)
    expect(await screen.findByText("Thandi Test")).toBeTruthy()
    expect(screen.getAllByText("Consultant", { selector: "td" }).length).toBe(2)
    expect(screen.getByText("Custom")).toBeTruthy()
    expect(screen.getByText("No access")).toBeTruthy()
  })
  it("creates a missing role with the template's permission ids", async () => {
    post.mockResolvedValue({ data: {} })
    render(<BureauRolesPage />)
    await screen.findByText("Thandi Test")
    fireEvent.click(screen.getAllByText("Create role")[0])
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/identity/roles", expect.objectContaining({
      name: "BUREAU_REVIEWER", permissionIds: ["id-PAYROLLBUREAU_READ", "id-PAYROLLBUREAU_APPROVE"] })))
  })
  it("changes a user's role through the identity endpoint", async () => {
    put.mockResolvedValue({ data: {} })
    render(<BureauRolesPage />)
    await screen.findByText("Thandi Test")
    fireEvent.change(screen.getByLabelText("New role for Lerato Test"), { target: { value: "CONSULTANT" } })
    fireEvent.click(screen.getAllByText("Apply")[2])
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/identity/users/u3", { firstName: "Lerato", lastName: "Test", roleId: "r1" }))
  })
  it("shows the identity error when the caller may not see users", async () => {
    get.mockReset(); get.mockRejectedValue({ response: { data: { message: "Access denied" } } })
    render(<BureauRolesPage />)
    expect(await screen.findByText("Access denied")).toBeTruthy()
  })
})
