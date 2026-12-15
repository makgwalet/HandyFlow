import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"

const api = vi.hoisted(() => ({ getPortalAccessGrants: vi.fn(), invitePortalUser: vi.fn(), resendPortalInvite: vi.fn(), revokePortalAccess: vi.fn() }))
vi.mock("../../api/bookingAgency.api", () => ({ bookingAgencyApi: api }))

import { PortalTab } from "./PortalTab"
import type { BookAgencyClient, PortalAccessGrant } from "../../types/bookingAgency.types"

const client = { id: "c1", tradingName: "Glow Salon", contactEmail: "owner@glow.co.za" } as BookAgencyClient
const grant = (o: Partial<PortalAccessGrant>): PortalAccessGrant => ({ id: "g1", inviteEmail: "a@glow.co.za", status: "PENDING", invitedAt: "2026-12-01T08:00:00Z", acceptedAt: null, revokedAt: null, state: "WAITING", inviteExpiresAt: "2026-12-08T08:00:00Z", canResend: true, ...o })

describe("portal access tab", () => {
  afterEach(cleanup)
  beforeEach(() => { vi.clearAllMocks(); vi.spyOn(window, "confirm").mockReturnValue(true) })

  it("lets staff send a waiting invite again", async () => {
    api.getPortalAccessGrants.mockResolvedValue([grant({})])
    api.resendPortalInvite.mockResolvedValue(grant({}))
    const onNotice = vi.fn()
    render(<PortalTab client={client} onNotice={onNotice} />)
    expect(await screen.findByText("Waiting to join")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Send again" }))
    await waitFor(() => expect(api.resendPortalInvite).toHaveBeenCalledWith("c1", "g1"))
    expect(onNotice).toHaveBeenCalledWith("New invite sent to a@glow.co.za")
  })

  it("shows an expired invite as such", async () => {
    api.getPortalAccessGrants.mockResolvedValue([grant({ state: "EXPIRED", inviteExpiresAt: null })])
    render(<PortalTab client={client} onNotice={vi.fn()} />)
    expect(await screen.findByText("Link ran out")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Send again" })).toBeTruthy()
  })

  it("someone who joined can be removed but not sent a link", async () => {
    api.getPortalAccessGrants.mockResolvedValue([grant({ status: "ACTIVE", state: "ACTIVE", canResend: false, acceptedAt: "2026-12-02T08:00:00Z" })])
    api.revokePortalAccess.mockResolvedValue(grant({ status: "REVOKED", state: "REMOVED" }))
    render(<PortalTab client={client} onNotice={vi.fn()} />)
    expect(await screen.findByText("Can sign in")).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Send again" })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Remove access" }))
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining("no longer be able to see"))
    await waitFor(() => expect(api.revokePortalAccess).toHaveBeenCalledWith("c1", "g1"))
  })

  it("does nothing when the confirm is declined, and a removed person has no buttons", async () => {
    ;(window.confirm as ReturnType<typeof vi.fn>).mockReturnValue(false)
    api.getPortalAccessGrants.mockResolvedValue([grant({}), grant({ id: "g2", inviteEmail: "b@glow.co.za", status: "REVOKED", state: "REMOVED", canResend: false })])
    render(<PortalTab client={client} onNotice={vi.fn()} />)
    await screen.findByText("Removed")
    expect(screen.getAllByRole("button", { name: /Cancel invite|Remove access|Send again/ })).toHaveLength(2)
    fireEvent.click(screen.getByRole("button", { name: "Cancel invite" }))
    expect(api.revokePortalAccess).not.toHaveBeenCalled()
  })

  it("shows the server's reason when sending again fails", async () => {
    api.getPortalAccessGrants.mockResolvedValue([grant({})])
    api.resendPortalInvite.mockRejectedValue({ response: { data: { message: "This person has already joined or was removed." } } })
    render(<PortalTab client={client} onNotice={vi.fn()} />)
    fireEvent.click(await screen.findByRole("button", { name: "Send again" }))
    expect(await screen.findByText(/already joined or was removed/)).toBeTruthy()
  })
})
