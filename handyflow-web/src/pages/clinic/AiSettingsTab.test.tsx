import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"

const get = vi.fn(), put = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a), put: (...a: any[]) => put(...a), post: (...a: any[]) => post(...a) } }))
import AiSettingsTab from "./AiSettingsTab"
import { LabsTabEnhanced } from "./LabsTab"
import { LAB_AI_NOT_SENT, LAB_AI_OFF_TEXT, LAB_AI_SENT } from "./labAi"

const client = () => new QueryClient({ defaultOptions: { queries: { retry: false } } })
const show = (ui: React.ReactElement) => render(<QueryClientProvider client={client()}>{ui}</QueryClientProvider>)
const lab = { id: "L1", source: "AMPATH", receivedAt: "2026-12-20T08:00:00Z", status: "UNREVIEWED", parsedMarkersJson: "[]", interpretation: null }

function serve(on: boolean | "denied") {
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/ai-settings")) { if (on === "denied") throw { response: { status: 403 } }; return { data: { data: { labAiEnabled: on } } } }
    if (url.includes("/results")) return { data: { data: [lab] } }
    return { data: { data: [] } }
  })
}
beforeEach(() => { get.mockReset(); put.mockReset(); post.mockReset(); put.mockResolvedValue({ data: {} }); post.mockResolvedValue({ data: {} }) })
afterEach(cleanup)

describe("AI settings", () => {
  it("is off by default, says what is and is not sent, and needs the box ticked before it can be switched on", async () => {
    serve(false)
    show(<AiSettingsTab />)
    await screen.findByText("Switched off")
    const text = document.body.textContent!
    expect(text).toContain(LAB_AI_SENT); expect(text).toContain(LAB_AI_NOT_SENT)
    expect(LAB_AI_NOT_SENT).toContain("patient's name"); expect(LAB_AI_NOT_SENT).toContain("name of the uploaded file"); expect(LAB_AI_SENT).not.toContain("name of the patient")
    const on = screen.getByRole("button", { name: "Switch on" }) as HTMLButtonElement
    expect(on.disabled).toBe(true)
    fireEvent.click(on); expect(put).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("checkbox"))
    expect(on.disabled).toBe(false)
    fireEvent.click(on)
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/clinic/ai-settings", { labAiEnabled: true }))
  })
  it("cannot be pressed twice while saving", async () => {
    serve(false)
    put.mockReturnValue(new Promise(() => {}))
    show(<AiSettingsTab />)
    await screen.findByText("Switched off")
    fireEvent.click(screen.getByRole("checkbox")); fireEvent.click(screen.getByRole("button", { name: "Switch on" }))
    const busy = await screen.findByRole("button", { name: "Saving…" }) as HTMLButtonElement
    expect(busy.disabled).toBe(true)
  })
  it("switches off in one click and reloads", async () => {
    serve(true)
    show(<AiSettingsTab />)
    await screen.findByText("Switched on")
    expect(screen.queryByRole("checkbox")).toBeNull()
    const n = get.mock.calls.length
    fireEvent.click(screen.getByRole("button", { name: "Switch off" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/clinic/ai-settings", { labAiEnabled: false }))
    await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(n))
  })
  it("clears the tick after switching on, so it must be ticked again", async () => {
    serve(false)
    show(<AiSettingsTab />)
    await screen.findByText("Switched off")
    fireEvent.click(screen.getByRole("checkbox")); fireEvent.click(screen.getByRole("button", { name: "Switch on" }))
    await waitFor(() => expect(put).toHaveBeenCalled())
    await waitFor(() => expect((screen.getByRole("checkbox") as HTMLInputElement).checked).toBe(false))
  })
  it("shows a refusal from the server", async () => {
    serve(false)
    put.mockRejectedValue({ response: { data: { message: "Your user could not be identified." } } })
    show(<AiSettingsTab />)
    await screen.findByText("Switched off")
    fireEvent.click(screen.getByRole("checkbox")); fireEvent.click(screen.getByRole("button", { name: "Switch on" }))
    await screen.findByText("Your user could not be identified.")
  })
  it("says so when the setting cannot be loaded", async () => {
    serve("denied")
    show(<AiSettingsTab />)
    await screen.findByText("The setting could not be loaded.")
    expect(screen.queryByRole("button", { name: "Switch on" })).toBeNull()
  })
})

describe("lab results", () => {
  const open = async () => { show(<LabsTabEnhanced patient={{ id: "P1", fullName: "Thandi Nkosi" }} />); fireEvent.click(await screen.findByText("AMPATH result")) }
  it("hides the AI button and says it is off while the practice has it off", async () => {
    serve(false)
    await open()
    await screen.findByText(LAB_AI_OFF_TEXT)
    expect(screen.queryByRole("button", { name: /Interpret with Claude/ })).toBeNull()
  })
  it("hides it when the user may not see the setting, and while it is still loading", async () => {
    serve("denied")
    await open()
    await screen.findByText(LAB_AI_OFF_TEXT)
    expect(screen.queryByRole("button", { name: /Interpret with Claude/ })).toBeNull()
  })
  it("shows the button when on, and never sends the patient's name", async () => {
    serve(true)
    await open()
    fireEvent.click(await screen.findByRole("button", { name: /Interpret with Claude/ }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post).toHaveBeenCalledWith("/api/v1/clinic/lab/results/L1/interpret-ai")
    expect(JSON.stringify(post.mock.calls)).not.toContain("Thandi")
  })
})

describe("wiring", () => {
  const src = (f: string) => readFileSync(f, "utf8")
  it("is under Practice setup for a practice administrator only", () => {
    expect(src("src/navigation/moduleSections.ts")).toContain("{ id: 'ai-help', label: 'AI help', icon: Sparkles, anyPermission: ['CLINIC_ADMIN'] }")
    expect(src("src/pages/clinic/ClinicPage.tsx")).toContain('case "ai-help":       return <AiSettingsTab />')
  })
})
