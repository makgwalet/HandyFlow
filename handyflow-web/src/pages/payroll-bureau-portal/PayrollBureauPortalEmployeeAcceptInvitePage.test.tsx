// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"

const registerEmployee = vi.fn(), setAuth = vi.fn(), navigate = vi.fn()
vi.mock("../../api/payrollBureauPortal.api", () => ({ payrollBureauPortalApi: { registerEmployee: (...a: unknown[]) => registerEmployee(...a) } }))
vi.mock("../../store/portalAuth.store", () => ({ usePortalAuthStore: (sel: (s: unknown) => unknown) => sel({ setAuth }) }))
vi.mock("react-router-dom", async () => ({ ...(await vi.importActual<object>("react-router-dom")), useNavigate: () => navigate }))
import { PayrollBureauPortalEmployeeAcceptInvitePage } from "./PayrollBureauPortalEmployeeAcceptInvitePage"

const open = (url: string) => render(<MemoryRouter initialEntries={[url]}><PayrollBureauPortalEmployeeAcceptInvitePage /></MemoryRouter>)
const fill = (id: string, password: string, confirm: string) => {
  fireEvent.change(screen.getByLabelText(/last 4 characters/i), { target: { value: id } })
  fireEvent.change(screen.getByLabelText("Choose a password"), { target: { value: password } })
  fireEvent.change(screen.getByLabelText("Confirm password"), { target: { value: confirm } })
}

beforeEach(() => { [registerEmployee, setAuth, navigate].forEach(f => f.mockReset()) })
afterEach(cleanup)

describe("employee accept invite", () => {
  it("explains a link with no token", () => {
    open("/x")
    expect(screen.getByText(/missing its token/i)).toBeTruthy()
  })
  it("does not call the server when the form is wrong", () => {
    open("/x?token=abc")
    fill("12", "longenough1", "longenough1")
    fireEvent.click(screen.getByRole("button", { name: "Create my account" }))
    expect(screen.getByRole("alert").textContent).toContain("last 4")
    expect(registerEmployee).not.toHaveBeenCalled()
  })
  it("signs the employee in and opens their page", async () => {
    registerEmployee.mockResolvedValue({ token: "jwt", portalUserId: "p1", email: "t@x.co.za", fullName: "Thandi", accessId: "a1" })
    open("/x?token=abc")
    fill("1234", "longenough1", "longenough1")
    fireEvent.click(screen.getByRole("button", { name: "Create my account" }))
    await waitFor(() => expect(navigate).toHaveBeenCalledWith("/payroll-bureau/portal/employee", { replace: true }))
    expect(registerEmployee).toHaveBeenCalledWith({ inviteToken: "abc", idLast4: "1234", password: "longenough1" })
    expect(setAuth).toHaveBeenCalledWith("jwt", { portalUserId: "p1", email: "t@x.co.za", fullName: "Thandi" })
  })
  it("shows the server's message when the invite is refused", async () => {
    registerEmployee.mockRejectedValue({ response: { data: { message: "This invite is not valid." } } })
    open("/x?token=abc")
    fill("1234", "longenough1", "longenough1")
    fireEvent.click(screen.getByRole("button", { name: "Create my account" }))
    expect((await screen.findByRole("alert")).textContent).toContain("not valid")
    expect(navigate).not.toHaveBeenCalled()
  })
})
