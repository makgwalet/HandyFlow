// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import HistoryPanel from "./HistoryPanel"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const ev = (o: any = {}) => ({ id: "1", eventType: "STATUS_CHANGED", detail: "OPEN → CONTACTED", actorUserName: "Thandi", createdAt: "2026-12-01T08:00:00Z", ...o })
function mount() { render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><HistoryPanel caseId="c1" /></QueryClientProvider>) }

describe("HistoryPanel", () => {
  beforeEach(() => api.get.mockReset())
  afterEach(() => cleanup())

  it("loads nothing until opened", () => {
    mount()
    expect(api.get).not.toHaveBeenCalled()
  })
  it("shows who did what, newest first", async () => {
    api.get.mockResolvedValue({ data: { data: [ev({ id: "a" }), ev({ id: "b", eventType: "FEE_CHARGED", detail: "R50", actorUserName: null, createdAt: "2026-12-02T08:00:00Z" })] } })
    mount(); fireEvent.click(screen.getByRole("button", { name: "Show history" }))
    expect(await screen.findByText("Fee charged")).toBeTruthy()
    expect(api.get).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/history")
    const names = screen.getAllByText(/Fee charged|Status changed/).map(n => n.textContent)
    expect(names).toEqual(["Fee charged", "Status changed"])
    expect(screen.getByText(/System ·/)).toBeTruthy()
  })
  it("labels notice and promise events", async () => {
    api.get.mockResolvedValue({ data: { data: [ev({ id: "a", source: "NOTICE", eventType: "RECORDED", detail: "S129" }), ev({ id: "b", source: "PROMISE", eventType: "BROKEN", detail: "R0 of R500" })] } })
    mount(); fireEvent.click(screen.getByRole("button", { name: "Show history" }))
    expect(await screen.findByText("Notice recorded")).toBeTruthy()
    expect(screen.getByText("Promise broken")).toBeTruthy()
  })
  it("searches the history", async () => {
    api.get.mockResolvedValue({ data: { data: [ev({ id: "a" }), ev({ id: "b", eventType: "FEE_CHARGED", detail: "R50" })] } })
    mount(); fireEvent.click(screen.getByRole("button", { name: "Show history" }))
    fireEvent.change(await screen.findByLabelText("Search history"), { target: { value: "fee" } })
    expect(screen.queryByText("Status changed")).toBeNull()
    fireEvent.change(screen.getByLabelText("Search history"), { target: { value: "zzz" } })
    expect(screen.getByText(/Nothing matches/)).toBeTruthy()
  })
  it("says so when empty and when loading fails", async () => {
    api.get.mockResolvedValueOnce({ data: { data: [] } })
    mount(); fireEvent.click(screen.getByRole("button", { name: "Show history" }))
    expect(await screen.findByText(/Nothing has been recorded/)).toBeTruthy()
    cleanup(); api.get.mockRejectedValueOnce(new Error("x"))
    mount(); fireEvent.click(screen.getByRole("button", { name: "Show history" }))
    await waitFor(() => expect(screen.getByRole("alert")).toBeTruthy())
  })
})
