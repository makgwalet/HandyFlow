import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a) } }))
import ReportsTab from "./ReportsTab"

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ReportsTab /></QueryClientProvider>)
const takings = { key: "takings", title: "Takings 2026-12-01 to 2026-12-25", columns: ["Day", "Cash", "Card", "EFT", "Scheme payments", "Payments reversed", "Handed back to patients"],
  rows: [["2026-12-10", 100, 40, 0, 150, 0, 0], ["Total", 100, 40, 0, 150, 0, 0]], notes: ["Reversed payments are shown as their own column."] }
const debtors = { key: "debtors", title: "Debtors by scheme as at 2026-12-25", columns: ["Scheme", "Open claims", "Scheme portion", "Paid", "Written off", "Credited", "Still owed", "Oldest (days)"],
  rows: [["Discovery", 2, 1200, 150, 50, 20, 980, 24]], notes: [] }

beforeEach(() => {
  get.mockReset()
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/csv")) return { data: "a,b" }
    if (url.endsWith("/debtors")) return { data: { data: debtors } }
    if (url.endsWith("/takings")) return { data: { data: takings } }
    return { data: { data: { key: "x", title: "T", columns: ["A"], rows: [], notes: [] } } }
  })
  ;(URL as any).createObjectURL = vi.fn(() => "blob:x"); (URL as any).revokeObjectURL = vi.fn()
})
afterEach(cleanup)

describe("Reports tab", () => {
  it("opens on takings with money shown as rand and a total row, and asks for this month", async () => {
    show()
    await screen.findByText("Takings 2026-12-01 to 2026-12-25")
    expect(screen.getAllByText(/^R 100,00$/).length).toBe(2)
    expect(screen.getAllByText("Total").length).toBe(1)
    expect(screen.getByText("Reversed payments are shown as their own column.")).toBeTruthy()
    const [url, cfg] = get.mock.calls[0]
    expect(url).toBe("/api/v1/clinic/reports/takings")
    expect(cfg.params.from).toMatch(/^\d{4}-\d{2}-01$/)
    expect(cfg.params.to).toMatch(/^\d{4}-\d{2}-\d{2}$/)
  })

  it("says debtors is as at today, hides the dates and sends no period", async () => {
    show()
    await screen.findByText(/Takings/)
    fireEvent.click(screen.getByRole("tab", { name: "Debtors by scheme" }))
    await screen.findByText("Debtors by scheme as at 2026-12-25")
    expect(screen.getByText("This report is always as at today.")).toBeTruthy()
    expect(screen.queryByLabelText("First day")).toBeNull()
    const call = get.mock.calls.find(c => c[0].endsWith("/debtors"))!
    expect(call[1].params).toEqual({})
    expect(screen.getByText("R 980,00")).toBeTruthy()
    expect(screen.getByText("24")).toBeTruthy()
  })

  it("does not ask the server for a bad period, and says why", async () => {
    show()
    await screen.findByText(/Takings 2026/)
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-01" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-10" } })
    await waitFor(() => expect(get).toHaveBeenCalled())
    await screen.findByText(/Takings 2026/)
    get.mockClear()
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-25" } })
    expect((await screen.findByRole("alert")).textContent).toBe("The first day cannot be after the last day.")
    expect(get).not.toHaveBeenCalled()
    expect((screen.getByRole("button", { name: "Download CSV" }) as HTMLButtonElement).disabled).toBe(true)
    expect(screen.queryByText(/Takings 2026/)).toBeNull()
  })

  it("says so when nothing was recorded", async () => {
    show()
    await screen.findByText(/Takings 2026/)
    fireEvent.click(screen.getByRole("tab", { name: "Practice activity" }))
    await screen.findByText("Nothing was recorded in this period.")
  })

  it("shows the server's refusal", async () => {
    get.mockImplementation(async () => { throw { response: { status: 403, data: { message: "Access denied" } } } })
    show()
    expect((await screen.findByRole("alert")).textContent).toBe("Access denied")
  })

  it("sets the total row apart and lines numbers up on the right", async () => {
    show()
    await screen.findByText(/Takings 2026/)
    const totalRow = screen.getByText("Total").closest("tr") as HTMLElement
    expect(totalRow.style.fontWeight).toBe("700")
    expect((screen.getByText("2026-12-10").closest("tr") as HTMLElement).style.fontWeight).toBe("400")
    expect(screen.getByText("2026-12-10").style.textAlign).toBe("left")
    expect(screen.getAllByText(/^R 150,00$/)[0].style.textAlign).toBe("right")
  })

  it("uses a plain message when the server gives none", async () => {
    get.mockImplementation(async () => { throw new Error("network") })
    show()
    expect((await screen.findByRole("alert")).textContent).toBe("The report could not be loaded.")
  })

  it("downloads the CSV for the chosen period", async () => {
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {})
    show()
    await screen.findByText(/Takings 2026/)
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-01" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-25" } })
    await screen.findByText(/Takings 2026/)
    fireEvent.click(screen.getByRole("button", { name: "Download CSV" }))
    await waitFor(() => expect(click).toHaveBeenCalled())
    const call = get.mock.calls.find(c => c[0].endsWith("/takings/csv"))!
    expect(call[1].params).toEqual({ from: "2026-12-01", to: "2026-12-25" })
    expect(call[1].responseType).toBe("blob")
    click.mockRestore()
  })

  it("says if the download fails", async () => {
    show()
    await screen.findByText(/Takings 2026/)
    get.mockImplementation(async (u: string) => { if (u.endsWith("/csv")) throw new Error("x"); return { data: { data: takings } } })
    fireEvent.click(screen.getByRole("button", { name: "Download CSV" }))
    expect((await screen.findByText("The file could not be downloaded.")).getAttribute("role")).toBe("alert")
  })

  it("is in the Clinic menu for the report right only, and on the page", () => {
    const nav = readFileSync("src/navigation/moduleSections.ts", "utf8")
    expect(nav).toContain("{ id: 'reports', label: 'Reports', icon: FileBarChart, anyPermission: ['CLINIC_REPORT_READ'] }")
    const page = readFileSync("src/pages/clinic/ClinicPage.tsx", "utf8")
    expect(page).toContain('case "reports":       return <ReportsTab />')
  })
})
