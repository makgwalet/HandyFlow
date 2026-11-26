// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const importEmployees = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({ payrollBureauApi: { importEmployees: (...a: unknown[]) => importEmployees(...a) } }))
import { ImportEmployees } from "./ImportEmployees"
import { templateCsv, TEMPLATE_HEADERS } from "./importTemplate"
import type { PayClient } from "../../types/payrollBureau.types"
import type { ImportPreview, ImportRow } from "../../types/payInputs.types"

const client = { id: "cl1", tradingName: "Acme" } as PayClient
const row = (o: Partial<ImportRow> = {}): ImportRow => ({ rowNumber: 2, status: "VALID", problems: [], warnings: [], firstName: "Sipho", lastName: "Dlamini", idNumber: "8001015009087",
  startDate: "2026-12-01", grossSalary: 18000, payGroup: null, employeeNumber: null, ...o })
const preview = (rows: ImportRow[], o: Partial<ImportPreview> = {}): ImportPreview => ({ fileName: "staff.csv", committed: false, missingColumns: [], ignoredColumns: [],
  total: rows.length, valid: rows.filter(r => r.status === "VALID").length, duplicates: rows.filter(r => r.status === "DUPLICATE").length, errors: rows.filter(r => r.status === "ERROR").length, imported: 0, rows, ...o })
const pick = (name = "staff.csv") => fireEvent.change(screen.getByLabelText("Employee file"), { target: { files: [new File(["x"], name)] } })

beforeEach(() => { importEmployees.mockReset() })
afterEach(cleanup)

describe("template", () => {
  it("has a header and a sample row of the same width", () => {
    const lines = templateCsv().replace("﻿", "").trim().split("\r\n")
    expect(lines[0].split(",").length).toBe(TEMPLATE_HEADERS.length)
    expect(lines[1].split(",").length).toBe(TEMPLATE_HEADERS.length)
  })
})

describe("ImportEmployees", () => {
  it("checks the file first and only shows problem rows by default", async () => {
    importEmployees.mockResolvedValue(preview([row(), row({ rowNumber: 3, status: "ERROR", firstName: "Lerato", problems: ["The ID number's check digit is wrong."] }),
      row({ rowNumber: 4, status: "DUPLICATE", firstName: "Thandi", problems: ["An employee with this ID number already exists for this client. Skipped."] })]))
    render(<ImportEmployees client={client} onClose={() => {}} onImported={() => {}} />)
    pick()
    expect(await screen.findByText("1 ready", { exact: false })).toBeTruthy()
    expect(importEmployees).toHaveBeenCalledWith("cl1", expect.any(File), false)
    expect(screen.getByText("The ID number's check digit is wrong.")).toBeTruthy()
    expect(screen.queryByText("Sipho Dlamini")).toBeNull()
    fireEvent.click(screen.getByLabelText("Show every row"))
    expect(screen.getByText("Sipho Dlamini")).toBeTruthy()
  })
  it("imports the valid rows after confirmation and refreshes the list", async () => {
    importEmployees.mockResolvedValueOnce(preview([row(), row({ rowNumber: 3, status: "ERROR", problems: ["x"] })]))
    importEmployees.mockResolvedValueOnce(preview([row({ status: "IMPORTED", employeeNumber: "EMP0007" })], { committed: true, imported: 1, errors: 1, valid: 1 }))
    const done = vi.fn()
    render(<ImportEmployees client={client} onClose={() => {}} onImported={done} />)
    pick()
    fireEvent.click(await screen.findByText("Import 1 employee"))
    await waitFor(() => expect(importEmployees).toHaveBeenLastCalledWith("cl1", expect.any(File), true))
    expect(await screen.findByText(/1 employee imported/)).toBeTruthy()
    expect(done).toHaveBeenCalled()
  })
  it("explains missing columns and offers no import", async () => {
    importEmployees.mockResolvedValue(preview([], { missingColumns: ["grossSalary", "startDate"] }))
    render(<ImportEmployees client={client} onClose={() => {}} onImported={() => {}} />)
    pick()
    expect(await screen.findByText(/missing required columns: grossSalary, startDate/)).toBeTruthy()
    expect(screen.queryByText(/Import \d/)).toBeNull()
  })
  it("shows the server's message when the file cannot be read", async () => {
    importEmployees.mockRejectedValue({ response: { data: { message: "Use a .csv or .xlsx file. Older .xls files are not supported." } } })
    render(<ImportEmployees client={client} onClose={() => {}} onImported={() => {}} />)
    pick("old.xls")
    await waitFor(() => expect(importEmployees).toHaveBeenCalled())
    expect(await screen.findByText(/Older .xls files/)).toBeTruthy()
  })
  it("cannot import when nothing is valid", async () => {
    importEmployees.mockResolvedValue(preview([row({ status: "ERROR", problems: ["x"] })]))
    render(<ImportEmployees client={client} onClose={() => {}} onImported={() => {}} />)
    pick()
    expect(((await screen.findByText("Nothing to import")) as HTMLButtonElement).disabled).toBe(true)
  })
})
