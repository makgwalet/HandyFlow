// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn()
const put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a), post: vi.fn(), delete: vi.fn(), patch: vi.fn() } }))

import ReminderSettingsSection from "./ReminderSettingsSection"

afterEach(cleanup)
const settings = (o: Record<string, unknown> = {}) => ({ enabled: true, ladder: [1, 3, 7, 14, 30], sendHour: 8, weekdaysOnly: true, configured: false, ...o })
const mount = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ReminderSettingsSection /></QueryClientProvider>)

beforeEach(() => {
  vi.clearAllMocks()
  get.mockResolvedValue({ data: { data: settings() } })
  put.mockImplementation((_u: string, body: Record<string, unknown>) => Promise.resolve({ data: { data: settings({ ...body, configured: true }) } }))
})

describe("reminder settings", () => {
  it("shows what the company does today", async () => {
    mount()
    expect(await screen.findByText(/emailed 1, 3, 7, 14 and 30 days after an invoice is due, from 08:00 on weekdays/)).toBeTruthy()
    expect((screen.getByLabelText("Reminder days") as HTMLInputElement).value).toBe("1, 3, 7, 14, 30")
  })

  it("saves a new ladder and hour", async () => {
    mount()
    const input = await screen.findByLabelText("Reminder days")
    fireEvent.change(input, { target: { value: "2, 10" } })
    fireEvent.change(screen.getByLabelText("Send from"), { target: { value: "9" } })
    fireEvent.click(screen.getByLabelText("Weekdays only"))
    fireEvent.click(screen.getByRole("button", { name: "Save reminder settings" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/invoicing/reminder-settings", { enabled: true, ladder: [2, 10], sendHour: 9, weekdaysOnly: false }))
    expect(await screen.findByText("Reminder settings saved.")).toBeTruthy()
  })

  it("will not save days that are out of order", async () => {
    mount()
    fireEvent.change(await screen.findByLabelText("Reminder days"), { target: { value: "7, 3" } })
    expect(screen.getByText(/increasing order/)).toBeTruthy()
    expect((screen.getByRole("button", { name: "Save reminder settings" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("turns reminders off and keeps the stored days", async () => {
    mount()
    fireEvent.click(await screen.findByLabelText("Send overdue reminders"))
    expect(screen.getByText(/reminders are off/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Save reminder settings" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/invoicing/reminder-settings", { enabled: false, ladder: [1, 3, 7, 14, 30], sendHour: 8, weekdaysOnly: true }))
  })

  it("shows the server's reason when saving fails", async () => {
    put.mockRejectedValue({ response: { data: { message: "Use at most 6 reminders." } } })
    mount()
    await screen.findByLabelText("Reminder days")
    fireEvent.click(screen.getByRole("button", { name: "Save reminder settings" }))
    expect(await screen.findByRole("alert")).toBeTruthy()
    expect(screen.getByRole("alert").textContent).toBe("Use at most 6 reminders.")
  })
})
