// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup, within } from "@testing-library/react"

const getDesign = vi.fn(), saveDesign = vi.fn(), previewDesign = vi.fn(), getClients = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getDesign: (...a: unknown[]) => getDesign(...a), saveDesign: (...a: unknown[]) => saveDesign(...a),
    previewDesign: (...a: unknown[]) => previewDesign(...a), getClients: (...a: unknown[]) => getClients(...a),
  },
}))
import { BureauDesignPage } from "./Design"
import { contrastWithWhite, designProblem, sameDesign, DEFAULT_DESIGN } from "./designHelpers"
import type { DesignResponse } from "../../types/payDesign.types"

const saved = (o: Partial<DesignResponse> = {}): DesignResponse => ({ ...DEFAULT_DESIGN, clientId: "c1", saved: false, hasLogo: true, ...o })

async function open() {
  render(<BureauDesignPage />)
  const select = await screen.findByLabelText("Client")
  await waitFor(() => expect(within(select).getAllByRole("option").length).toBeGreaterThan(1))
  fireEvent.change(select, { target: { value: "c1" } })
  await screen.findByLabelText("Accent colour")
}

beforeEach(() => {
  [getDesign, saveDesign, previewDesign, getClients].forEach(f => f.mockReset())
  getClients.mockResolvedValue({ content: [{ id: "c1", tradingName: "Acme" }] })
  getDesign.mockResolvedValue(saved())
})
afterEach(cleanup)

describe("design helpers", () => {
  it("measures contrast against white", () => {
    expect(contrastWithWhite("#000000")).toBeGreaterThan(20)
    expect(contrastWithWhite("#FFFF00")).toBeLessThan(2)
  })
  it("refuses a bad or light colour, and a long or multi-line footer", () => {
    expect(designProblem(DEFAULT_DESIGN)).toBeNull()
    expect(designProblem({ ...DEFAULT_DESIGN, accent: "red" })).toBeTruthy()
    expect(designProblem({ ...DEFAULT_DESIGN, accent: "#FFFF00" })).toMatch(/too light/)
    expect(designProblem({ ...DEFAULT_DESIGN, footer: "x".repeat(201) })).toBeTruthy()
    expect(designProblem({ ...DEFAULT_DESIGN, footer: "a\nb" })).toBeTruthy()
  })
  it("tells when nothing changed", () => {
    expect(sameDesign(DEFAULT_DESIGN, { ...DEFAULT_DESIGN, accent: "#1f3a5f" })).toBe(true)
    expect(sameDesign(DEFAULT_DESIGN, { ...DEFAULT_DESIGN, paper: "A5" })).toBe(false)
  })
})

describe("BureauDesignPage", () => {
  it("says no design is saved and keeps Save off until something changes", async () => {
    await open()
    expect(screen.getByText(/No design saved for this client yet/)).toBeTruthy()
    expect((screen.getByRole("button", { name: "Save design" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("saves a changed design", async () => {
    saveDesign.mockResolvedValue(saved({ saved: true, paper: "A5", footer: "Call us", updatedAt: "2026-11-27T08:00:00Z" }))
    await open()
    fireEvent.change(screen.getByLabelText("Paper"), { target: { value: "A5" } })
    fireEvent.change(screen.getByLabelText("Footer message"), { target: { value: "Call us" } })
    fireEvent.click(screen.getByRole("button", { name: "Save design" }))
    await waitFor(() => expect(saveDesign).toHaveBeenCalledWith("c1", expect.objectContaining({ paper: "A5", footer: "Call us" })))
    expect((await screen.findByRole("status")).textContent).toContain("Saved")
  })
  it("blocks a colour that is too light and says why", async () => {
    await open()
    fireEvent.change(screen.getByLabelText("Accent colour"), { target: { value: "#FFFF00" } })
    expect(screen.getByRole("alert").textContent).toContain("too light")
    expect((screen.getByRole("button", { name: "Preview payslip" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("previews with the unsaved choices", async () => {
    previewDesign.mockResolvedValue(new Blob(["x"]))
    Object.assign(window.URL, { createObjectURL: vi.fn(() => "blob:x") })
    vi.spyOn(window, "open").mockReturnValue(null)
    await open()
    fireEvent.click(screen.getByLabelText("Bank details"))
    fireEvent.click(screen.getByRole("button", { name: "Preview payslip" }))
    await waitFor(() => expect(previewDesign).toHaveBeenCalledWith("c1", "PAYSLIP", expect.objectContaining({ bankDetails: true })))
  })
  it("shows the server's message when saving fails", async () => {
    saveDesign.mockRejectedValue({ response: { data: { message: "Paper must be A4 or A5." } } })
    await open()
    fireEvent.change(screen.getByLabelText("Print size"), { target: { value: "LARGE" } })
    fireEvent.click(screen.getByRole("button", { name: "Save design" }))
    expect((await screen.findAllByRole("alert")).some(a => a.textContent?.includes("Paper must be A4 or A5."))).toBe(true)
  })
})
