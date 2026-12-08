import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import FleetImport from "./FleetImport"
import { doneMessage, importButtonLabel, readCsv, resultSummary, rowsNeedingAttention, templateCsv, type ImportResult } from "./fleetImport.logic"

const post = vi.fn()
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { post: (...a: unknown[]) => post(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const show = () => render(<QueryClientProvider client={new QueryClient()}><FleetImport /></QueryClientProvider>)
const fileOf = (text: string, name = "list.csv") => { const f = new File([text], name, { type: "text/csv" }); Object.defineProperty(f, "text", { value: () => Promise.resolve(text) }); return f }
const result = (o: Partial<ImportResult> = {}): ImportResult => ({ dryRun: true, total: 3, ready: 2, duplicates: 1, errors: 0, rows: [{ line: 2, key: "CA 1", status: "OK", message: null }, { line: 3, key: "CA 2", status: "OK", message: null }, { line: 4, key: "CA 3", status: "DUPLICATE", message: "Already on file." }], ...o })
beforeEach(() => { perms = new Set(["FLEET_READ", "FLEET_MANAGE"]); post.mockReset() })
afterEach(cleanup)

describe("reading a vehicle file", () => {
  it("reads headers in the usual spellings, in any order, with semicolons", () => {
    const r = readCsv("vehicles", "Model;Reg Number;Make;Odometer;Colour\nHilux;CA 123-456;Toyota;154 320;White\n")
    expect(r.problems).toEqual([])
    expect(r.rows[0]).toMatchObject({ registration: "CA 123-456", make: "Toyota", model: "Hilux", odometer: "154 320", colour: "White", vin: "" })
  })
  it("reads the template it hands out", () => {
    const r = readCsv("vehicles", templateCsv("vehicles"))
    expect(r.problems).toEqual([]); expect(r.rows).toHaveLength(2)
    expect(r.rows[0]).toMatchObject({ registration: "CA 123-456", serviceIntervalKm: "15000", tankCapacityLitres: "80", gvmKg: "2800", licenceDiscExpiry: "2027-03-31" })
    expect(r.ignored).toEqual([])
  })
  it("names the columns that are missing and lists the ones it does not use", () => {
    const r = readCsv("vehicles", "Registration,Make,Favourite song\nCA 1,Toyota,x\n")
    expect(r.problems[0]).toMatch(/Model/); expect(r.ignored).toEqual(["Favourite song"]); expect(r.rows).toEqual([])
  })
  it("refuses an empty file, a header with no rows and more than 500 rows", () => {
    expect(readCsv("vehicles", "  \n").problems).toEqual(["The file is empty."])
    expect(readCsv("vehicles", "Registration,Make,Model\n").problems[0]).toMatch(/no vehicles/)
    const big = "Registration,Make,Model\n" + Array.from({ length: 501 }, (_, i) => `CA ${i},Ford,Ranger`).join("\n")
    expect(readCsv("vehicles", big).problems[0]).toMatch(/at most 500/)
  })
  it("keeps commas inside quotes and a leading byte-order mark", () => {
    const r = readCsv("vehicles", "﻿Registration,Make,Model,Notes\nCA 1,Ford,Ranger,\"Site, north gate\"\n")
    expect(r.rows[0].notes).toBe("Site, north gate"); expect(r.rows[0].registration).toBe("CA 1")
  })
})

describe("reading a driver file", () => {
  it("reads the template it hands out", () => {
    const r = readCsv("drivers", templateCsv("drivers"))
    expect(r.problems).toEqual([]); expect(r.rows).toHaveLength(2)
    expect(r.rows[0]).toMatchObject({ firstName: "Thabo", lastName: "Mokoena", licenseCode: "EC1", prdpRequired: "Yes", prdpExpiry: "2027-01-31", department: "Operations" })
  })
  it("needs a first and last name", () => {
    expect(readCsv("drivers", "Surname,Phone\nMokoena,082\n").problems[0]).toMatch(/First name/)
  })
})

describe("what the person is told", () => {
  it("summarises the check", () => {
    expect(resultSummary(result())).toBe("2 ready, 1 already on file or repeated.")
    expect(resultSummary(result({ duplicates: 0, errors: 2 }))).toBe("2 ready, 2 with a problem.")
  })
  it("words the button and the result by what is being imported", () => {
    expect(importButtonLabel("vehicles", result())).toBe("Import 2 vehicles")
    expect(importButtonLabel("drivers", result({ ready: 1 }))).toBe("Import 1 driver")
    expect(importButtonLabel("drivers", result({ ready: 0 }))).toBeNull()
    expect(importButtonLabel("drivers", null)).toBeNull()
    expect(doneMessage("vehicles", result({ dryRun: false }))).toBe("2 vehicles imported, 1 skipped.")
    expect(doneMessage("drivers", result({ ready: 1, duplicates: 0 }))).toBe("1 driver imported.")
  })
  it("lists only rows that need attention", () => { expect(rowsNeedingAttention(result()).map(r => r.line)).toEqual([4]) })
})

describe("the import screen", () => {
  it("checks the file first and imports only after the check", async () => {
    post.mockResolvedValueOnce({ data: { data: result() } }).mockResolvedValueOnce({ data: { data: result({ dryRun: false }) } })
    show()
    fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [fileOf("Registration,Make,Model\nCA 1,Toyota,Hilux\nCA 2,Ford,Ranger\n")] } })
    await screen.findByText(/list\.csv · 2 rows/)
    fireEvent.click(screen.getByRole("button", { name: "Check file" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/import/vehicles", { rows: expect.any(Array), dryRun: true }))
    expect(await screen.findByText("2 ready, 1 already on file or repeated.")).toBeTruthy()
    expect(screen.getByText("Already on file.")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Import 2 vehicles" }))
    await waitFor(() => expect(post).toHaveBeenLastCalledWith("/api/v1/fleet/import/vehicles", { rows: expect.any(Array), dryRun: false }))
    expect(await screen.findByText("2 vehicles imported, 1 skipped.")).toBeTruthy()
  })
  it("sends drivers to the driver endpoint", async () => {
    post.mockResolvedValue({ data: { data: result({ ready: 1, duplicates: 0, rows: [] }) } })
    show(); fireEvent.click(screen.getByRole("radio", { name: "Drivers" }))
    fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [fileOf("First name,Last name\nThabo,Mokoena\n")] } })
    await screen.findByText(/list\.csv · 1 rows/)
    fireEvent.click(screen.getByRole("button", { name: "Check file" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/import/drivers", { rows: [expect.objectContaining({ firstName: "Thabo", lastName: "Mokoena" })], dryRun: true }))
  })
  it("will not check a file that cannot be read", async () => {
    show(); fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [fileOf("Registration\nCA 1\n")] } })
    expect((await screen.findByRole("alert")).textContent).toMatch(/Make, Model/)
    expect((screen.getByRole("button", { name: "Check file" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("shows the server's reason when the import fails", async () => {
    post.mockRejectedValue({ response: { data: { message: "Import at most 500 rows at a time." } } })
    show(); fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [fileOf("Registration,Make,Model\nCA 1,Toyota,Hilux\n")] } })
    await screen.findByText(/1 rows/); fireEvent.click(screen.getByRole("button", { name: "Check file" }))
    expect((await screen.findByRole("alert")).textContent).toBe("Import at most 500 rows at a time.")
  })
  it("a person without the permission can look but not import", () => {
    perms = new Set(["FLEET_READ"]); show()
    expect(screen.getByText(/needs permission to manage vehicles/)).toBeTruthy()
    expect((screen.getByLabelText("CSV file") as HTMLInputElement).disabled).toBe(true)
  })
  it("a narrow driver permission opens only the drivers import", () => {
    perms = new Set(["FLEET_READ", "FLEET_DRIVER_MANAGE"]); show()
    expect(screen.getByText(/needs permission to manage vehicles/)).toBeTruthy()
    fireEvent.click(screen.getByRole("radio", { name: "Drivers" }))
    expect(screen.queryByText(/needs permission/)).toBeNull()
  })
})
