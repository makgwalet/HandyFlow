// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CommunicationsPanel from "./CommunicationsPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const entry = (over: any = {}) => ({ kind: "MESSAGE", at: "2026-12-01T09:00:00Z", channel: "SMS", direction: "OUTBOUND", summary: "Reminder: R500 overdue", status: "DELIVERED", refId: "m1", ...over })

function mount(timeline: any[], canManage = true) {
  api.get.mockImplementation(async (url: string) => {
    if (url.endsWith("/timeline")) return { data: { data: timeline } }
    if (url.endsWith("/communication-channels")) return { data: { data: [{ channel: "SMS", enabled: true }, { channel: "EMAIL", enabled: true }, { channel: "WHATSAPP", enabled: false, reason: "Not approved" }] } }
    return { data: { data: [{ code: "REM1", templateVersion: 2, channel: "SMS" }] } }
  })
  api.post.mockResolvedValue({ data: { data: { status: "QUEUED" } } })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <CommunicationsPanel caseId="c1" canManage={canManage} />
  </QueryClientProvider>)
}

describe("CommunicationsPanel", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("shows the timeline", async () => {
    mount([entry(), entry({ refId: "m2", direction: "INBOUND", summary: "Will pay Friday", status: "RECEIVED" })])
    expect(await screen.findByText("Reminder: R500 overdue")).toBeTruthy()
    expect(screen.getByText("Will pay Friday")).toBeTruthy()
  })

  it("hides sending without manage permission", async () => {
    mount([entry()], false)
    await screen.findByText("Reminder: R500 overdue")
    expect(screen.queryByText("+ Send message")).toBeNull()
  })

  it("sends a message of your own", async () => {
    mount([])
    fireEvent.click(await screen.findByText("+ Send message"))
    await screen.findByText("SMS")
    fireEvent.change(screen.getByLabelText("Channel"), { target: { value: "SMS" } })
    fireEvent.change(screen.getByLabelText("Purpose"), { target: { value: "REMINDER" } })
    fireEvent.change(screen.getByLabelText("Message"), { target: { value: "Please settle your account" } })
    fireEvent.click(screen.getByText("Send"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/communications",
      { channel: "SMS", purpose: "REMINDER", templateCode: null, subject: null, body: "Please settle your account" }))
  })

  it("explains a blocked send in plain words", async () => {
    mount([])
    api.post.mockResolvedValue({ data: { data: { status: "BLOCKED", blockedReason: "Outside contact hours", suggestedAlternatives: ["EMAIL"] } } })
    fireEvent.click(await screen.findByText("+ Send message"))
    await screen.findByText("SMS")
    fireEvent.change(screen.getByLabelText("Channel"), { target: { value: "SMS" } })
    fireEvent.change(screen.getByLabelText("Purpose"), { target: { value: "DEMAND" } })
    fireEvent.change(screen.getByLabelText("Message"), { target: { value: "Final demand" } })
    fireEvent.click(screen.getByText("Send"))
    expect(await screen.findByText(/Not sent: Outside contact hours/)).toBeTruthy()
  })

  it("disables an unavailable channel", async () => {
    mount([])
    fireEvent.click(await screen.findByText("+ Send message"))
    const opt = await screen.findByText("SMS")
    expect(opt).toBeTruthy()
    const select = screen.getByLabelText("Channel") as HTMLSelectElement
    expect(Array.from(select.options).map(o => o.value)).toEqual(["", "SMS", "EMAIL"])
  })
})
