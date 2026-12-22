import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import TrainingReportPanel from "./TrainingReportPanel"
import { canSeeTraining, hoursText, trainingCsvUrl, trainingFile, trainingPeriodProblem, trainingUrl, type TrainingWorksheet } from "./trainingReport.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))

const counts = (n: number) => ({ AFRICAN_FEMALE: n })
const sheet: TrainingWorksheet = {
  from: "2026-04-01", to: "2027-03-31", columns: ["AFRICAN_MALE", "AFRICAN_FEMALE"], people: 2, events: 3, totalHours: 12.5, totalCost: 150,
  peopleGrid: [{ level: "SEMI_SKILLED", label: "Semi-skilled", counts: counts(1), total: 1, disabled: 0 }, { level: "TOTAL", label: "Total", counts: counts(2), total: 2, disabled: 0 }],
  eventsGrid: [{ level: "TOTAL", label: "Total", counts: counts(3), total: 3, disabled: 0 }],
  levels: [{ level: "SEMI_SKILLED", label: "Semi-skilled", people: 1, events: 2, hours: 12.5, cost: 150 }],
  courses: [{ courseCode: "C1", courseTitle: "First aid", people: 2, hours: 12.5, cost: 150 }],
  lines: [{ employeeNumber: "E1", name: "Ann One", level: "SEMI_SKILLED", courseCode: "C1", courseTitle: "First aid", on: "2026-05-04", hours: 8, cost: 75, status: "FAILED" },
    { employeeNumber: "E2", name: "Bob Two", level: "SEMI_SKILLED", courseCode: "C2", courseTitle: "Fire", on: "2026-05-05", hours: null, cost: null, status: "COMPLETED" }],
  notes: ["A worksheet from the sessions recorded in Training."],
}
const all = ["HR_SENSITIVE_READ", "HR_REPORT_READ"]

afterEach(() => cleanup())
beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.get).mockResolvedValue({ data: { data: sheet } }) })

describe("training report logic", () => {
  it("builds urls, names and checks the period and the right", () => {
    expect(trainingUrl("2026-04-01", "2027-03-31")).toBe("/api/v1/hr/training-report?from=2026-04-01&to=2027-03-31")
    expect(trainingCsvUrl("2026-04-01", "2027-03-31")).toBe("/api/v1/hr/training-report/file.csv?from=2026-04-01&to=2027-03-31")
    expect(trainingFile("2026-04-01", "2027-03-31")).toBe("Training-report-2026-04-01-to-2027-03-31.csv")
    expect(trainingPeriodProblem("2026-04-01", "2027-03-31")).toBeNull()
    expect(trainingPeriodProblem("2026-04-01", "2027-04-02")).not.toBeNull()
    expect(trainingPeriodProblem("2026-04-02", "2026-04-01")).not.toBeNull()
    expect(canSeeTraining(all)).toBe(true); expect(canSeeTraining(["HR_SENSITIVE_READ", "HR_MANAGE"])).toBe(true)
    expect(canSeeTraining(["HR_REPORT_READ"])).toBe(false); expect(canSeeTraining(["HR_SENSITIVE_READ"])).toBe(false)
    expect(hoursText(null)).toBe("none recorded")
  })
})

describe("TrainingReportPanel", () => {
  it("shows nothing without the sensitive-records right", () => {
    const { container } = render(<TrainingReportPanel permissions={["HR_REPORT_READ"]} />)
    expect(container.textContent).toBe("")
  })
  it("asks nothing until the button is pressed", () => {
    render(<TrainingReportPanel permissions={all} />)
    expect(apiClient.get).not.toHaveBeenCalled()
  })
  it("shows the grids, totals, lines and notes", async () => {
    render(<TrainingReportPanel permissions={all} />)
    fireEvent.change(screen.getByLabelText("Training from"), { target: { value: "2026-04-01" } })
    fireEvent.change(screen.getByLabelText("Training to"), { target: { value: "2027-03-31" } })
    fireEvent.click(screen.getByText("Show training"))
    const region = await screen.findByLabelText("Training worksheet")
    expect(vi.mocked(apiClient.get).mock.calls[0][0]).toBe("/api/v1/hr/training-report?from=2026-04-01&to=2027-03-31")
    expect(region.textContent).toContain("2 people · 3 places on sessions")
    expect(screen.getByLabelText("People trained")).toBeTruthy(); expect(screen.getByLabelText("Places on sessions")).toBeTruthy()
    const lines = screen.getByLabelText("Training lines").textContent ?? ""
    expect(lines).toContain("Did not pass"); expect(lines).toContain("E2 · Bob Two"); expect(lines).toContain("——")
    expect(region.textContent).toContain("A worksheet from the sessions recorded in Training.")
    expect(screen.getByText(/Download as spreadsheet/)).toBeTruthy()
  })
  it("blocks a period over a year and explains a refusal", async () => {
    render(<TrainingReportPanel permissions={all} />)
    fireEvent.change(screen.getByLabelText("Training to"), { target: { value: "2099-01-01" } })
    expect((screen.getByText("Show training") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Training to"), { target: { value: `${new Date().getFullYear()}-03-31` } })
    vi.mocked(apiClient.get).mockRejectedValue({ response: { data: { message: "The period is at most one year." } } })
    fireEvent.click(screen.getByText("Show training"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("at most one year"))
  })
})
