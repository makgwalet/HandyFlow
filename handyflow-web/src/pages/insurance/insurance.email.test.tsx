import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { EmailPdfButton } from "./EmailPdfButton"
import { mailProblem, mailRequest } from "./insurance.logic"

const post = vi.fn()
let allowed = true
vi.mock("../../api/client", () => ({ apiClient: { post: (...a: unknown[]) => post(...a), get: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => allowed, usePermission: () => allowed }))
afterEach(() => { cleanup(); post.mockReset(); allowed = true })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient()}>{ui}</QueryClientProvider>)

describe("mail logic", () => {
  it("wants one valid address", () => {
    expect(mailProblem("", "")).toMatch(/address/)
    expect(mailProblem("a@b.co, c@d.co", "")).toMatch(/one valid/)
    expect(mailProblem("Name <a@b.co>", "")).toMatch(/one valid/)
    expect(mailProblem("a@b", "")).toMatch(/one valid/)
    expect(mailProblem("a@b.co", "x".repeat(1001))).toMatch(/too long/)
    expect(mailProblem(" a@b.co ", "hi")).toBeNull()
    expect(mailRequest(" a@b.co ", "  ")).toEqual({ to: "a@b.co", message: null })
  })
})

describe("EmailPdfButton", () => {
  const docs = [{ path: "/schedule/email", label: "Policy schedule" }, { path: "/proof-of-cover/email", label: "Proof of cover" }]
  it("sends the chosen document to the address", async () => {
    post.mockResolvedValue({ data: {} })
    wrap(<EmailPdfButton base="/api/v1/insurance/policies/p1/pdf" docs={docs} />)
    await userEvent.click(screen.getByText("Email a PDF…"))
    const send = screen.getByText("Send").closest("button") as HTMLButtonElement
    expect(send.disabled).toBe(true)
    await userEvent.selectOptions(screen.getByRole("combobox"), "/proof-of-cover/email")
    await userEvent.type(screen.getByLabelText(/Send to/), "broker@x.co.za")
    expect(send.disabled).toBe(false)
    await userEvent.click(send)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/insurance/policies/p1/pdf/proof-of-cover/email", { to: "broker@x.co.za", message: null }))
  })
  it("is hidden from people who may not export", () => {
    allowed = false
    const { container } = wrap(<EmailPdfButton base="/x" docs={docs} />)
    expect(container.textContent).toBe("")
  })
})
