import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AgJobCardsTab from "./AgJobCardsTab"

const h = vi.hoisted(() => ({ confirm: vi.fn(), get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn(), del: vi.fn(), perms: [] as string[], userId: "w1" }))

vi.mock("../../api/client", () => ({ apiClient: { get: h.get, post: h.post, patch: h.patch, put: h.put, delete: h.del } }))
vi.mock("../../store/auth.store", () => ({
  useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: h.userId, permissions: h.perms } }),
}))
vi.mock("./agConfirm", () => ({ agConfirm: h.confirm }))
vi.mock("../../store/toast.store", () => ({ toast: { error: vi.fn(), success: vi.fn() }, errorMessage: (_e: unknown, f: string) => f }))

const base = {
  id: "c1", farmId: "f1", title: "Fix the camp 4 fence", instructions: "Posts at the north end", taskType: "FENCING", priority: "NORMAL",
  dueDate: "2026-12-30", overdue: false, productionAreaId: null, groupId: null, cropCycleId: null, assignedTo: "w1", assignedToName: "Thabo M",
  assignedAt: null, startedAt: null, submittedAt: null, completionNote: null, approvedAt: null, approvedByName: null, returnedAt: null,
  returnReason: null, cancelledAt: null, cancelReason: null, itemsTotal: 2, itemsDone: 1, hoursTotal: 3.5, createdByName: "Boss",
  createdAt: "2026-12-20T08:00:00Z", updatedAt: "2026-12-20T08:00:00Z",
  items: [{ id: "i1", position: 1, text: "Close the gate", done: true, doneAt: null, doneByName: "Thabo M" }, { id: "i2", position: 2, text: "Tension the wire", done: false, doneAt: null, doneByName: null }],
  time: [{ id: "t1", workerId: "w1", workerName: "Thabo M", workDate: "2026-12-24", hours: 3.5, note: null }],
}

function serve(card: Record<string, unknown>) {
  h.get.mockImplementation((url: string) => {
    if (url.endsWith("/job-cards") ) return Promise.resolve({ data: { content: [card] } })
    if (url.endsWith("/evidence")) return Promise.resolve({ data: [] })
    if (url.includes("/job-cards/")) return Promise.resolve({ data: card })
    return Promise.resolve({ data: [] })
  })
}

function show() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgJobCardsTab farmId="f1" /></QueryClientProvider>)
}

afterEach(cleanup)
beforeEach(() => { vi.clearAllMocks(); h.confirm.mockResolvedValue(true); h.perms = []; h.userId = "w1"; h.post.mockResolvedValue({ data: {} }) })

describe("job cards screen", () => {
  it("a worker sees their card, can start it, and has no create, approve or cancel buttons", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE"]
    serve({ ...base, status: "ASSIGNED" })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    expect(await screen.findByRole("button", { name: "Start" })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /New job card/ })).toBeNull()
    expect(screen.queryByRole("button", { name: "Approve" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Cancel card" })).toBeNull()
    await userEvent.click(screen.getByRole("button", { name: "Start" }))
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/job-cards/c1/start"))
  })

  it("a worker ticks a step and the request names the step", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE"]
    serve({ ...base, status: "IN_PROGRESS" })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    await userEvent.click(await screen.findByLabelText("Tension the wire"))
    await waitFor(() => expect(h.patch).toHaveBeenCalledWith("/api/v1/agriculture/job-cards/c1/checklist/i2", { done: true }))
  })

  it("a supervisor sees the handed-in card and can approve it or send it back with a reason", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_MANAGE"]; h.userId = "b1"
    serve({ ...base, status: "SUBMITTED", completionNote: "All done" })
    show()
    expect(await screen.findByText("1 waiting for approval")).toBeTruthy()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    expect(await screen.findByText(/All done/)).toBeTruthy()
    await userEvent.click(await screen.findByRole("button", { name: "Approve" }))
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/job-cards/c1/approve"))
    await userEvent.click(screen.getByRole("button", { name: "Send back" }))
    const send = screen.getAllByRole("button", { name: "Send back" }).at(-1)!
    expect((send as HTMLButtonElement).disabled).toBe(true)
    await userEvent.type(screen.getByRole("textbox", { name: /Why is it being sent back/ }), "Gate still open")
    await userEvent.click(send)
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/job-cards/c1/send-back", { reason: "Gate still open" }))
  })

  it("a supervisor who did the work is not offered Approve on it", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_MANAGE"]; h.userId = "w1"
    serve({ ...base, status: "SUBMITTED" })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    await screen.findByRole("button", { name: "Send back" })
    expect(screen.queryByRole("button", { name: "Approve" })).toBeNull()
  })

  it("an approved card is locked: no buttons", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_MANAGE"]; h.userId = "b1"
    serve({ ...base, status: "APPROVED", approvedByName: "Boss", approvedAt: "2026-12-26T08:00:00Z" })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    expect(await screen.findByText(/This card is locked/)).toBeTruthy()
    for (const name of ["Approve", "Send back", "Cancel card", "Start", "Hand in", "Give out", "Add hours"]) expect(screen.queryByRole("button", { name })).toBeNull()
  })

  it("a supervisor cannot cancel without a reason", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_MANAGE"]; h.userId = "b1"
    serve({ ...base, status: "IN_PROGRESS" })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    await userEvent.click(await screen.findByRole("button", { name: "Cancel card" }))
    expect((screen.getByRole("button", { name: "Cancel the card" }) as HTMLButtonElement).disabled).toBe(true)
    await userEvent.type(screen.getByRole("textbox", { name: /Why is it being cancelled/ }), "Not needed")
    await userEvent.click(screen.getByRole("button", { name: "Cancel the card" }))
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/job-cards/c1/cancel", { reason: "Not needed" }))
  })

  it("hours cannot be added until they are valid, and the body carries the number", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE"]
    serve({ ...base, status: "IN_PROGRESS" })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    const add = await screen.findByRole("button", { name: "Add hours" })
    expect((add as HTMLButtonElement).disabled).toBe(true)
    await userEvent.type(screen.getByRole("textbox", { name: "Hours" }), "25")
    expect((add as HTMLButtonElement).disabled).toBe(true)
    await userEvent.clear(screen.getByRole("textbox", { name: "Hours" }))
    await userEvent.type(screen.getByRole("textbox", { name: "Hours" }), "2.5")
    await userEvent.click(add)
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/job-cards/c1/time", expect.objectContaining({ hours: 2.5 })))
  })

  it("handing in with steps not ticked asks first, and does nothing if the worker says no", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE"]
    serve({ ...base, status: "IN_PROGRESS" })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Fix the camp 4 fence" }))
    h.confirm.mockResolvedValueOnce(false)
    await userEvent.click(await screen.findByRole("button", { name: "Hand in" }))
    await waitFor(() => expect(h.confirm).toHaveBeenCalledTimes(1))
    expect(h.confirm.mock.calls[0][0].title).toContain("1 step not ticked")
    expect(h.post).not.toHaveBeenCalled()
    await userEvent.type(screen.getByRole("textbox", { name: "Note for the supervisor" }), "Wire done")
    await userEvent.click(screen.getByRole("button", { name: "Hand in" }))
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/job-cards/c1/submit", { note: "Wire done" }))
  })

  it("a failed list shows a retry, not an empty list", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE"]
    h.get.mockRejectedValue(new Error("down"))
    show()
    expect(await screen.findByRole("alert")).toBeTruthy()
    expect(screen.queryByText(/No job cards/)).toBeNull()
  })
})
