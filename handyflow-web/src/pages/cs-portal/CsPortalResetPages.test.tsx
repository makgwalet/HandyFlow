// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { CsPortalForgotPasswordPage, CsPortalResetPasswordPage } from "./CsPortalResetPages"

const api = vi.hoisted(() => ({ forgotPassword: vi.fn(), resetPassword: vi.fn() }))
vi.mock("../../api/csPortal.api", () => ({ csPortalApi: api }))

afterEach(cleanup)
beforeEach(() => vi.clearAllMocks())

describe("portal forgot and reset password", () => {
  it("asks for a link and shows the same answer whatever the email", async () => {
    api.forgotPassword.mockResolvedValue(null)
    render(<MemoryRouter><CsPortalForgotPasswordPage /></MemoryRouter>)
    fireEvent.change(screen.getByLabelText("Email address"), { target: { value: " c@x.com " } })
    fireEvent.click(screen.getByRole("button", { name: "Send reset link" }))
    await screen.findByText(/reset link is on its way/)
    expect(api.forgotPassword).toHaveBeenCalledWith({ email: "c@x.com" })
  })
  it("will not send a short or mismatched password", async () => {
    render(<MemoryRouter initialEntries={["/r?token=abc"]}><CsPortalResetPasswordPage /></MemoryRouter>)
    fireEvent.change(screen.getByLabelText("New password"), { target: { value: "longenough1" } })
    fireEvent.change(screen.getByLabelText("Confirm new password"), { target: { value: "different11" } })
    fireEvent.click(screen.getByRole("button", { name: "Change password" }))
    await screen.findByText("Passwords don't match")
    expect(api.resetPassword).not.toHaveBeenCalled()
  })
  it("sends the token from the link with the new password", async () => {
    api.resetPassword.mockResolvedValue(null)
    render(<MemoryRouter initialEntries={["/r?token=abc"]}><CsPortalResetPasswordPage /></MemoryRouter>)
    fireEvent.change(screen.getByLabelText("New password"), { target: { value: "longenough1" } })
    fireEvent.change(screen.getByLabelText("Confirm new password"), { target: { value: "longenough1" } })
    fireEvent.click(screen.getByRole("button", { name: "Change password" }))
    await screen.findByText(/Password changed/)
    expect(api.resetPassword).toHaveBeenCalledWith({ token: "abc", newPassword: "longenough1" })
  })
  it("shows the server's message for a dead link", async () => {
    api.resetPassword.mockRejectedValue({ response: { data: { message: "Link expired" } } })
    render(<MemoryRouter initialEntries={["/r?token=abc"]}><CsPortalResetPasswordPage /></MemoryRouter>)
    fireEvent.change(screen.getByLabelText("New password"), { target: { value: "longenough1" } })
    fireEvent.change(screen.getByLabelText("Confirm new password"), { target: { value: "longenough1" } })
    fireEvent.click(screen.getByRole("button", { name: "Change password" }))
    await screen.findByText("Link expired")
  })
  it("tells the person when the link has no code", () => {
    render(<MemoryRouter initialEntries={["/r"]}><CsPortalResetPasswordPage /></MemoryRouter>)
    expect(screen.getByText(/missing its code/)).toBeTruthy()
  })
})
