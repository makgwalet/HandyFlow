import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
vi.mock("./SeatUsage", () => ({ default: () => null }))
import TeamTab from "./TeamTab"
import { useAuthStore } from "../../store/auth.store"
import { useToastStore } from "../../store/toast.store"

const user = (id: string, firstName: string, over = {}) => ({ id, email: `${firstName.toLowerCase()}@x.co`, firstName, lastName: "Nkosi", phone: null, jobTitle: null, department: "Sales", status: "ACTIVE", roles: ["MANAGER"], permissions: [], createdAt: "2026-01-01T00:00:00Z", ...over })
const users = [user("u1", "Me"), user("u2", "Thandi"), user("u3", "Old", { status: "INACTIVE", department: null })]
const roles = [{ id: "r1", name: "OWNER", systemKey: "OWNER", description: null, permissions: ["USER_READ"], userCount: 1 }, { id: "r2", name: "MANAGER", description: "Runs a branch", permissions: ["USER_READ"], userCount: 2 }]

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><TeamTab /></MemoryRouter></QueryClientProvider>)
const said = () => useToastStore.getState().toasts.map(t => t.message)
const more = async (who: string) => fireEvent.click(await screen.findByRole("button", { name: `More for ${who} Nkosi` }))
const press = (name: string | RegExp) => fireEvent.click(screen.getByRole("button", { name }))
const type = (label: RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })

beforeEach(() => {
  for (const f of Object.values(api)) f.mockReset()
  api.get.mockImplementation((u: string) => Promise.resolve({ data: u.endsWith("/users") ? users : u.endsWith("/roles") ? roles : [] }))
  useToastStore.setState({ toasts: [] })
  useAuthStore.setState({ user: { userId: "u1", tenantId: "t", email: "me@x.co", firstName: "Me", lastName: "Nkosi", permissions: ["USER_READ", "USER_UPDATE", "USER_INVITE", "USER_DEACTIVATE", "ROLE_READ", "ROLE_MANAGE"] } })
})
afterEach(() => { cleanup(); localStorage.clear(); useAuthStore.setState({ user: null }) })

describe("Team: people", () => {
  it("unlocks the sign-in of the chosen person and says whether anything changed", async () => {
    show(); await more("Thandi")
    api.post.mockResolvedValueOnce({ data: 1 }); press("Unlock sign-in")
    await waitFor(() => expect(said()).toEqual(["Sign-in unlocked. They can try again now."]))
    expect(api.post).toHaveBeenCalledWith("/api/v1/identity/users/u2/unlock-signin")
    api.post.mockResolvedValueOnce({ data: 0 }); await more("Thandi"); press("Unlock sign-in")
    await waitFor(() => expect(said()).toContain("They were not paused. Nothing changed."))
    api.post.mockRejectedValueOnce({ response: { status: 409, data: { message: "Not allowed here" } } }); await more("Thandi"); press("Unlock sign-in")
    await waitFor(() => expect(said()).toContain("Not allowed here"))
  })

  it("offers a deactivated person nothing but coming back", async () => {
    show(); await more("Old")
    const panel = within(screen.getByRole("group", { name: "More for Old Nkosi" }))
    expect(panel.getAllByRole("button").map(b => b.textContent)).toEqual(["Reactivate Old Nkosi"])
  })

  it("asks before deactivating, by name, and shows why the server refused", async () => {
    show(); await more("Thandi"); press("Deactivate Thandi Nkosi")
    const dialog = within(screen.getByRole("alertdialog", { name: "Deactivate Thandi Nkosi?" }))
    expect(document.activeElement).toBe(dialog.getByRole("button", { name: "Cancel" }))
    expect(api.post).not.toHaveBeenCalled()
    api.post.mockRejectedValue({ response: { status: 409, data: { message: "The only administrator cannot be deactivated" } } })
    fireEvent.click(dialog.getByRole("button", { name: "Deactivate Thandi" }))
    expect((await dialog.findByRole("alert")).textContent).toBe("The only administrator cannot be deactivated")
  })

  it("finds people by any word and by role and status, and can be cleared", async () => {
    show()
    expect((await screen.findAllByRole("row")).length).toBe(4)
    fireEvent.change(screen.getByRole("searchbox", { name: "Search people" }), { target: { value: "thandi sales" } })
    await waitFor(() => expect(screen.getAllByRole("row").length).toBe(2))
    press("Clear all (1)")
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "INACTIVE" } })
    await waitFor(() => expect(screen.getAllByRole("rowheader").map(r => r.textContent)).toEqual(["Old Nkosiold@x.co"]))
  })

  it("does not send an invitation before it is complete, then sends it once", async () => {
    show(); await screen.findByText("Thandi Nkosi"); press("Invite someone")
    press("Send invitation")
    expect((await screen.findByRole("alert")).textContent).toMatch(/3 things to put right/)
    type(/First name/, " Jane "); type(/Last name/, "Dlamini"); type(/Work email/, "jane@company.co.za")
    api.post.mockResolvedValue({ data: { emailSent: false } })
    press("Send invitation")
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/identity/users/invite", { firstName: "Jane", lastName: "Dlamini", email: "jane@company.co.za", jobTitle: null, department: null, roleId: null }))
    await waitFor(() => expect(said()[0]).toMatch(/email could not be sent/))
    expect(screen.queryByRole("dialog")).toBeNull()
  })

  it("offers nothing that the person may not do", async () => {
    useAuthStore.setState(s => ({ user: { ...s.user!, permissions: ["USER_READ"] } })); show()
    await screen.findByText("Thandi Nkosi")
    expect(screen.queryByRole("button", { name: /Edit|More|Invite/ })).toBeNull()
    expect(screen.queryByRole("button", { name: /^Invitations/ })).toBeNull()
    expect(api.get.mock.calls.some(c => String(c[0]).endsWith("/invitations"))).toBe(false)
  })
})

describe("Team: roles", () => {
  it("keeps the system role as it is, and saves the permissions of another", async () => {
    const rights = [{ id: "p1", name: "USER_READ", description: "See people", group: "USER" }, { id: "p2", name: "FLEET_READ", description: "See vehicles", group: "FLEET" }]
    api.get.mockImplementation((u: string) => Promise.resolve({ data: u.endsWith("/users") ? users : u.endsWith("/roles") ? roles : u.endsWith("/permissions") ? rights : [] }))
    api.put.mockResolvedValue({ data: null })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Roles (2)" }))
    expect(screen.queryByRole("button", { name: "Edit permissions of OWNER" })).toBeNull()
    press("Edit permissions of MANAGER")
    expect(((await screen.findByRole("checkbox", { name: "USER_READ" })) as HTMLInputElement).checked).toBe(true)
    fireEvent.click(screen.getByRole("checkbox", { name: "FLEET_READ" })); press("Save permissions")
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/identity/roles/r2/permissions", ["p1", "p2"]))
  })
})
