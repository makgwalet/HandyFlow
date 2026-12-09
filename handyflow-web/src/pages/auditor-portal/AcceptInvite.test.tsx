// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { MemoryRouter, Route, Routes } from "react-router-dom"

vi.mock("../../api/auditorPortal.api", () => ({ auditorPortalApi: { login: vi.fn(), register: vi.fn(), acceptInvite: vi.fn() } }))
import { auditorPortalApi } from "../../api/auditorPortal.api"
import { usePortalAuthStore } from "../../store/portalAuth.store"
import { AuditorPortalAcceptInvitePage } from "./AuditorPortalAcceptInvitePage"

const m = auditorPortalApi as any
afterEach(cleanup)
beforeEach(() => { vi.clearAllMocks(); usePortalAuthStore.setState({ token: null, user: null }) })
const mount = () => render(<MemoryRouter initialEntries={["/accept?token=tok1"]}><Routes><Route path="/accept" element={<AuditorPortalAcceptInvitePage />} /><Route path="/auditor/portal" element={<div>portal home</div>} /></Routes></MemoryRouter>)

describe("Accept auditor invite", () => {
  it("a new auditor sets a password and registers", async () => {
    m.register.mockResolvedValue({ token: "t", portalUserId: "p1", email: "a@x.co", fullName: "Alma" })
    mount()
    fireEvent.change(screen.getByLabelText("Full name"), { target: { value: "Alma" } })
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "secret123" } })
    fireEvent.change(screen.getByLabelText("Confirm password"), { target: { value: "secret123" } })
    fireEvent.click(screen.getByText("Accept & Sign In"))
    await waitFor(() => expect(m.register).toHaveBeenCalledWith({ inviteToken: "tok1", password: "secret123", fullName: "Alma" }))
    expect(await screen.findByText("portal home")).toBeTruthy()
  })

  it("an existing account switches to sign-in when the server says it exists, then accepts the invite", async () => {
    m.register.mockRejectedValue({ response: { data: { message: "An account already exists for this email — please log in instead" } } })
    m.login.mockResolvedValue({ token: "t", portalUserId: "p1", email: "a@x.co", fullName: "Alma" })
    m.acceptInvite.mockResolvedValue({ tenantId: "t1", engagementId: null })
    mount()
    fireEvent.change(screen.getByLabelText("Full name"), { target: { value: "Alma" } })
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "secret123" } })
    fireEvent.change(screen.getByLabelText("Confirm password"), { target: { value: "secret123" } })
    fireEvent.click(screen.getByText("Accept & Sign In"))
    fireEvent.change(await screen.findByLabelText("Email"), { target: { value: "a@x.co" } })
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "secret123" } })
    fireEvent.click(screen.getByText("Sign In & Accept"))
    await waitFor(() => expect(m.acceptInvite).toHaveBeenCalledWith("tok1"))
    expect(m.login).toHaveBeenCalledWith({ email: "a@x.co", password: "secret123" })
    expect(await screen.findByText("portal home")).toBeTruthy()
  })

  it("can be chosen up front, and a refusal (wrong email) is shown", async () => {
    m.login.mockResolvedValue({ token: "t", portalUserId: "p1", email: "b@x.co", fullName: "B" })
    m.acceptInvite.mockRejectedValue({ response: { data: { message: "This invite was sent to a different email address" } } })
    mount()
    fireEvent.click(screen.getByText("I already have an auditor account"))
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "b@x.co" } })
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "secret123" } })
    fireEvent.click(screen.getByText("Sign In & Accept"))
    expect((await screen.findByRole("alert")).textContent).toContain("different email address")
  })
})
