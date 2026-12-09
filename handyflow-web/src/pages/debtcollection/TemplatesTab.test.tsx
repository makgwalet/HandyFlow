// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import TemplatesTab from "./TemplatesTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ read: true, admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => (p === "DEBTCOLLECTION_ADMIN" ? perms.admin : perms.read) }))

const tpl = { id: "t1", code: "FIRST_REMINDER", templateVersion: 2, channel: "SMS", subject: null, body: "Dear {{debtorName}}, please pay.", latest: true, createdAt: "2026-12-01T08:00:00Z" }
function mount(rows: any[]) {
  api.get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/versions") ? [tpl, { ...tpl, id: "t0", templateVersion: 1, latest: false, body: "Old wording" }] : rows } }))
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><TemplatesTab /></QueryClientProvider>)
}

describe("TemplatesTab", () => {
  beforeEach(() => { perms.read = true; perms.admin = true; api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("shows no access and does not load without permission", () => { perms.read = false; perms.admin = false; mount([]); expect(screen.getByText(/do not have access/)).toBeTruthy(); expect(api.get).not.toHaveBeenCalled() })
  it("lists templates and shows earlier versions", async () => {
    mount([tpl])
    expect(await screen.findByText("FIRST_REMINDER")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Versions" }))
    expect(await screen.findByText("Old wording")).toBeTruthy()
  })
  it("blocks an unsupported placeholder and publishes a valid one", async () => {
    mount([])
    await screen.findByText("No templates yet.")
    fireEvent.change(screen.getByLabelText("Template code"), { target: { value: "NEW_ONE" } })
    fireEvent.change(screen.getByLabelText("Template text"), { target: { value: "Pay {{amount}}" } })
    const publish = screen.getByRole("button", { name: "Publish" }) as HTMLButtonElement
    expect(publish.disabled).toBe(true)
    expect(screen.getByText(/Not allowed: \{\{amount\}\}/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Template text"), { target: { value: "Dear {{debtorName}}" } })
    expect(screen.getByText(/Example: Dear A. Debtor/)).toBeTruthy()
    fireEvent.click(publish)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/communication-templates", { code: "NEW_ONE", channel: "SMS", subject: null, body: "Dear {{debtorName}}" }))
  })
  it("fills the form for a new version", async () => {
    mount([tpl])
    fireEvent.click(await screen.findByRole("button", { name: "New version" }))
    expect((screen.getByLabelText("Template code") as HTMLInputElement).value).toBe("FIRST_REMINDER")
    expect((screen.getByLabelText("Template text") as HTMLTextAreaElement).value).toContain("Dear")
  })
  it("hides publishing from non-admins", async () => {
    perms.admin = false; mount([tpl])
    await screen.findByText("FIRST_REMINDER")
    expect(screen.queryByRole("button", { name: "Publish" })).toBeNull()
    expect(screen.getByText(/Only supervisors/)).toBeTruthy()
  })
})
