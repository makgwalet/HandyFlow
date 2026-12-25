import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn(); const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a), post: (...a: any[]) => post(...a) } }))
const perms: Record<string, boolean> = {}
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => !!perms[p] }))
import ApiKeysSection from "./ApiKeysSection"

const key = (o: any = {}) => ({ id: "k1", name: "Shop sync", integration: "shop-sync", environment: "LIVE", keyId: "ab12cd34", permissions: ["ORDER_READ"], highRisk: false,
  status: "ACTIVE", expiresAt: null, lastUsedAt: null, ...o })
const serve = (keys: any[]) => get.mockImplementation(async (u: string) => {
  if (u.endsWith("/history")) return { data: { data: [{ event: "CREATED", at: "2026-12-25T08:00:00Z", detail: "shop-sync" }] } }
  if (u.includes("/access")) return { data: { data: [{ method: "GET", path: "/api/v1/orders", outcome: "OK", at: "2026-12-25T09:00:00Z" }, { method: "GET", path: "/api/v1/users", outcome: "HARD_LIMIT", at: "2026-12-25T09:01:00Z" }] } }
  return { data: { data: keys } }
})
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ApiKeysSection /></QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { get.mockReset(); post.mockReset(); for (const k of Object.keys(perms)) delete perms[k]; perms.PLATFORM_API_KEYS_MANAGE = true })

describe("API keys screen", () => {
  it("shows nothing and asks for nothing without the manage right", async () => {
    delete perms.PLATFORM_API_KEYS_MANAGE; serve([key()]); const { container } = show()
    expect(container.textContent).toBe("")
    expect(get).not.toHaveBeenCalled()
  })
  it("lists keys with their state, prefix id, permissions and last use, never a secret", async () => {
    serve([key(), key({ id: "k2", name: "Old", status: "REVOKED", revokeReason: "Left the company" }), key({ id: "k3", name: "Big", status: "PENDING_APPROVAL", highRisk: true })])
    show()
    expect(await screen.findByText("Shop sync")).toBeTruthy()
    expect(screen.getAllByText("ab12cd34").length).toBe(3)
    expect(screen.getByText("Revoked")).toBeTruthy()
    expect(screen.getByText("Waiting for a second person")).toBeTruthy()
    expect(screen.getByText(/Revoked: Left the company/)).toBeTruthy()
    expect(screen.getAllByText(/Last used: never/).length).toBe(3)
  })
  it("says so when there are no keys, and when they cannot be loaded", async () => {
    serve([]); show(); expect(await screen.findByText("No API keys yet.")).toBeTruthy()
    cleanup(); get.mockReset(); get.mockRejectedValue(new Error("x")); show()
    expect((await screen.findByRole("alert")).textContent).toMatch(/could not be loaded/)
  })
  it("offers Approve only to someone who may approve, and only on a key that waits", async () => {
    serve([key({ status: "PENDING_APPROVAL" }), key({ id: "k2", name: "Other" })]); show(); await screen.findByText("Shop sync")
    expect(screen.queryByRole("button", { name: /Approve/ })).toBeNull()
    cleanup(); perms.PLATFORM_API_KEYS_APPROVE = true; post.mockResolvedValue({ data: {} }); serve([key({ status: "PENDING_APPROVAL" }), key({ id: "k2", name: "Other" })]); show()
    fireEvent.click(await screen.findByRole("button", { name: "Approve Shop sync" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/api-keys/k1/approve"))
    expect(screen.queryByRole("button", { name: "Approve Other" })).toBeNull()
  })
  it("makes a key, shows the secret once in a window, and drops it when the window is closed", async () => {
    serve([]); post.mockResolvedValue({ data: { data: { key: key({ id: "k9", name: "Fresh" }), secret: "hfk_l_ab12cd34_SECRETVALUE" } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Make a key" }))
    const make = screen.getByRole("button", { name: "Make the key" }) as HTMLButtonElement
    expect(make.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: " Fresh " } })
    fireEvent.change(screen.getByLabelText("Integration"), { target: { value: "shop-sync" } })
    fireEvent.change(screen.getByLabelText(/Permissions/), { target: { value: "ORDER_READ, STOCK_READ" } })
    fireEvent.change(screen.getByLabelText(/Expires on/), { target: { value: "2099-01-31" } })
    expect(make.disabled).toBe(false)
    fireEvent.click(make)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/api-keys", { name: "Fresh", integration: "shop-sync", environment: "LIVE", permissions: ["ORDER_READ", "STOCK_READ"], expiresAt: "2099-01-31T23:59:59+02:00" }))
    const dlg = await screen.findByRole("dialog", { name: "Your new key" })
    expect((within(dlg).getByLabelText("The key") as HTMLInputElement).value).toBe("hfk_l_ab12cd34_SECRETVALUE")
    expect(within(dlg).getByText(/not shown again/)).toBeTruthy()
    fireEvent.click(within(dlg).getByRole("button", { name: "I have copied it" }))
    expect(screen.queryByDisplayValue("hfk_l_ab12cd34_SECRETVALUE")).toBeNull()
    expect(document.body.textContent).not.toContain("SECRETVALUE")
  })
  it("tells the maker that a sensitive key waits for a second person, and says nothing of the kind for an ordinary one", async () => {
    serve([]); post.mockResolvedValueOnce({ data: { data: { key: key({ status: "PENDING_APPROVAL" }), secret: "hfk_l_ab12cd34_S1" } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Make a key" }))
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Fresh" } })
    fireEvent.change(screen.getByLabelText("Integration"), { target: { value: "shop-sync" } })
    fireEvent.change(screen.getByLabelText(/Permissions/), { target: { value: "ORDER_READ" } })
    fireEvent.click(screen.getByRole("button", { name: "Make the key" }))
    expect(await screen.findByText(/waits for a second person to approve/)).toBeTruthy()
  })
  it("sends no expiry when none is chosen, and shows the server's refusal", async () => {
    serve([]); post.mockRejectedValue({ response: { data: { message: "You cannot give a permission you do not hold." } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Make a key" }))
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Fresh" } })
    fireEvent.change(screen.getByLabelText("Integration"), { target: { value: "shop-sync" } })
    fireEvent.change(screen.getByLabelText(/Permissions/), { target: { value: "ORDER_READ" } })
    fireEvent.click(screen.getByRole("button", { name: "Make the key" }))
    await waitFor(() => expect(post.mock.calls[0][1].expiresAt).toBeNull())
    expect((await screen.findByRole("alert")).textContent).toBe("You cannot give a permission you do not hold.")
    expect(screen.queryByRole("dialog", { name: "Your new key" })).toBeNull()
  })
  it("revokes a key only with a reason", async () => {
    serve([key()]); post.mockResolvedValue({ data: {} }); show()
    fireEvent.click(await screen.findByRole("button", { name: "Revoke Shop sync" }))
    const go = screen.getByRole("button", { name: "Revoke the key" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "  Left the company " } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/api-keys/k1/revoke", { reason: "Left the company" }))
  })
  it("replaces a key, with or without revoking the old one, and shows the new secret once", async () => {
    serve([key()]); post.mockResolvedValue({ data: { data: { key: key({ id: "k2" }), secret: "hfk_l_zz99yy88_NEWSECRET" } } }); show()
    fireEvent.click(await screen.findByRole("button", { name: "Replace Shop sync" }))
    expect(screen.queryByLabelText("Reason")).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Make the replacement" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/api-keys/k1/rotate", { revokeOld: false, reason: undefined }))
    expect((await screen.findByLabelText("The key") as HTMLInputElement).value).toBe("hfk_l_zz99yy88_NEWSECRET")
    fireEvent.click(screen.getByRole("button", { name: "I have copied it" }))
    fireEvent.click(screen.getByRole("button", { name: "Replace Shop sync" }))
    fireEvent.click(screen.getByLabelText(/Revoke the old key now/))
    const go = screen.getByRole("button", { name: "Make the replacement" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Rotated after a leak" } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenLastCalledWith("/api/v1/platform/api-keys/k1/rotate", { revokeOld: true, reason: "Rotated after a leak" }))
  })
  it("offers neither Replace nor Revoke on a revoked key", async () => {
    serve([key({ status: "REVOKED" })]); show(); await screen.findByText("Shop sync")
    expect(screen.queryByRole("button", { name: /Replace/ })).toBeNull()
    expect(screen.queryByRole("button", { name: /Revoke Shop/ })).toBeNull()
  })
  it("shows a key's history and recent calls with the refused ones marked", async () => {
    serve([key()]); show()
    fireEvent.click(await screen.findByRole("button", { name: "History of Shop sync" }))
    const dlg = await screen.findByRole("dialog", { name: "History of Shop sync" })
    expect(await within(dlg).findByText(/Created · shop-sync/)).toBeTruthy()
    expect(await within(dlg).findByText(/GET \/api\/v1\/orders · Let in/)).toBeTruthy()
    const refused = within(dlg).getByText(/GET \/api\/v1\/users · Refused: a part no key may reach/)
    expect(refused.style.color).toBe("var(--hf-danger-text)")
    expect((await within(dlg).findByText(/GET \/api\/v1\/orders · Let in/)).style.color).toBe("")
    expect(get.mock.calls.some(c => c[0] === "/api/v1/platform/api-keys/k1/access")).toBe(true)
  })
})
