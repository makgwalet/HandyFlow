// src/pages/fleet/fleetImport.logic.ts
//
// Reading a vehicle or driver CSV in the browser, before it is sent: delimiter (comma, semicolon or tab, because South African Excel
// saves with semicolons), quotes, a byte-order mark, headers in any order and in the usual spellings. The server checks every row
// again and decides what is created (POST /api/v1/fleet/import/vehicles and /drivers); this only turns the file into rows.

export type ImportKind = "vehicles" | "drivers"

type Spec = { fields: Record<string, { label: string; names: string[] }>; required: string[]; noun: [string, string]; template: string; fileName: string; path: string }

const VEHICLES: Spec = {
  fields: {
    registration: { label: "Registration", names: ["registration", "reg", "reg number", "reg no", "registration number", "plate", "number plate", "license plate", "licence plate"] },
    make: { label: "Make", names: ["make", "brand", "manufacturer"] },
    model: { label: "Model", names: ["model"] },
    year: { label: "Year", names: ["year", "model year", "year model"] },
    vehicleType: { label: "Vehicle type", names: ["vehicle type", "type", "body"] },
    fuelType: { label: "Fuel type", names: ["fuel type", "fuel"] },
    colour: { label: "Colour", names: ["colour", "color"] },
    vin: { label: "VIN", names: ["vin", "vin number", "chassis", "chassis number"] },
    engineNumber: { label: "Engine number", names: ["engine number", "engine no", "engine"] },
    odometer: { label: "Odometer", names: ["odometer", "odo", "km", "mileage", "current odometer", "current km"] },
    licenceDiscExpiry: { label: "Licence disc expiry", names: ["licence disc expiry", "license disc expiry", "disc expiry", "licence expiry", "license expiry", "disc"] },
    roadworthyExpiry: { label: "Roadworthy expiry", names: ["roadworthy expiry", "roadworthy", "rwc", "rwc expiry", "roadworthy certificate expiry"] },
    insuranceExpiry: { label: "Insurance expiry", names: ["insurance expiry", "insurance", "insurance renewal"] },
    serviceIntervalKm: { label: "Service interval (km)", names: ["service interval", "service interval km", "interval", "service km"] },
    tankCapacityLitres: { label: "Tank capacity (litres)", names: ["tank capacity", "tank", "tank size", "tank litres", "tank capacity litres"] },
    gvmKg: { label: "GVM (kg)", names: ["gvm", "gvm kg", "gross vehicle mass"] },
    notes: { label: "Notes", names: ["notes", "comments", "comment"] },
  },
  required: ["registration", "make", "model"], noun: ["vehicle", "vehicles"], fileName: "vehicles-template.csv", path: "/api/v1/fleet/import/vehicles",
  template:
    "Registration,Make,Model,Year,Vehicle type,Fuel type,Colour,VIN,Engine number,Odometer,Licence disc expiry,Roadworthy expiry,Insurance expiry,Service interval (km),Tank capacity (litres),GVM (kg),Notes\n" +
    "CA 123-456,Toyota,Hilux,2021,Bakkie,Diesel,White,AHTFR22G600123456,2GD1234567,154320,2027-03-31,2027-01-15,2027-06-30,15000,80,2800,Site manager\n" +
    "GP 98 ZZ GP,Isuzu,FTR 850,2019,Truck,Diesel,,,,412000,31/08/2027,,,10000,200,8500,\n",
}

const DRIVERS: Spec = {
  fields: {
    firstName: { label: "First name", names: ["first name", "firstname", "first", "name", "given name"] },
    lastName: { label: "Last name", names: ["last name", "lastname", "surname", "family name"] },
    phone: { label: "Phone", names: ["phone", "cell", "cellphone", "mobile", "phone number", "cell number"] },
    email: { label: "Email", names: ["email", "email address", "e-mail"] },
    idNumber: { label: "ID number", names: ["id number", "id", "id no", "identity number", "sa id", "id or passport"] },
    licenseNumber: { label: "Licence number", names: ["licence number", "license number", "licence no", "license no", "driver licence number", "driver license number"] },
    licenseCode: { label: "Licence code", names: ["licence code", "license code", "code"] },
    licenseExpiry: { label: "Licence expiry", names: ["licence expiry", "license expiry", "driver licence expiry", "driver license expiry"] },
    prdpRequired: { label: "PrDP required", names: ["prdp required", "prdp", "needs prdp"] },
    prdpNumber: { label: "PrDP number", names: ["prdp number", "prdp no"] },
    prdpCategory: { label: "PrDP category", names: ["prdp category", "prdp cat"] },
    prdpExpiry: { label: "PrDP expiry", names: ["prdp expiry", "prdp expiry date"] },
    department: { label: "Department", names: ["department", "dept", "branch"] },
  },
  required: ["firstName", "lastName"], noun: ["driver", "drivers"], fileName: "drivers-template.csv", path: "/api/v1/fleet/import/drivers",
  template:
    "First name,Last name,Phone,Email,ID number,Licence number,Licence code,Licence expiry,PrDP required,PrDP number,PrDP category,PrDP expiry,Department\n" +
    "Thabo,Mokoena,082 555 0101,thabo@example.co.za,8001015009087,ABC123456,EC1,2028-06-30,Yes,PRDP778899,G,2027-01-31,Operations\n" +
    "Anele,Dlamini,,,,XYZ987654,B,31/10/2027,No,,,,Admin\n",
}

const SPECS: Record<ImportKind, Spec> = { vehicles: VEHICLES, drivers: DRIVERS }

export const MAX_IMPORT_ROWS = 500
export const kindLabel = (k: ImportKind) => (k === "vehicles" ? "Vehicles" : "Drivers")
export const templateCsv = (k: ImportKind) => SPECS[k].template
export const templateFileName = (k: ImportKind) => SPECS[k].fileName
export const importPath = (k: ImportKind) => SPECS[k].path
export const requiredLabels = (k: ImportKind) => SPECS[k].required.map(f => SPECS[k].fields[f].label)
export const optionalLabels = (k: ImportKind) => Object.keys(SPECS[k].fields).filter(f => !SPECS[k].required.includes(f)).map(f => SPECS[k].fields[f].label)

const normHeader = (h: string) => h.replace(/^﻿/, "").trim().toLowerCase().replace(/[_-]+/g, " ").replace(/[()]/g, " ").replace(/\s+/g, " ").trim()

/** The delimiter used on the first line, ignoring anything inside quotes. Comma wins a tie. */
export function detectDelimiter(text: string): "," | ";" | "\t" {
  const first = text.replace(/^﻿/, "").split(/\r?\n/)[0] ?? ""
  const counts: Record<string, number> = { ",": 0, ";": 0, "\t": 0 }
  let quoted = false
  for (const ch of first) {
    if (ch === '"') quoted = !quoted
    else if (!quoted && ch in counts) counts[ch]++
  }
  if (counts[";"] > counts[","] && counts[";"] >= counts["\t"]) return ";"
  if (counts["\t"] > counts[","] && counts["\t"] > counts[";"]) return "\t"
  return ","
}

/** Splits CSV text into rows of cells. Handles quoted cells with delimiters, doubled quotes and line breaks inside quotes. */
export function parseCsv(text: string): string[][] {
  const src = text.replace(/^﻿/, "")
  const delim = detectDelimiter(src)
  const rows: string[][] = []
  let row: string[] = [], cell = "", quoted = false
  for (let i = 0; i < src.length; i++) {
    const ch = src[i]
    if (quoted) {
      if (ch === '"') {
        if (src[i + 1] === '"') { cell += '"'; i++ } else quoted = false
      } else cell += ch
    } else if (ch === '"') quoted = true
    else if (ch === delim) { row.push(cell); cell = "" }
    else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && src[i + 1] === "\n") i++
      row.push(cell); cell = ""
      rows.push(row); row = []
    } else cell += ch
  }
  if (cell !== "" || row.length > 0) { row.push(cell); rows.push(row) }
  return rows
}

export interface ReadFile {
  rows: Record<string, string>[]
  /** Why the file cannot be sent at all (empty, a needed column missing, too many rows). Empty when it can. */
  problems: string[]
  /** Columns in the file that are not used. */
  ignored: string[]
}

export function readCsv(kind: ImportKind, text: string): ReadFile {
  const spec = SPECS[kind]
  const table = parseCsv(text).filter(r => r.some(c => c.trim() !== ""))
  if (table.length === 0) return { rows: [], problems: ["The file is empty."], ignored: [] }
  const index: Record<string, number> = {}
  const ignored: string[] = []
  table[0].map(normHeader).forEach((h, i) => {
    const field = Object.keys(spec.fields).find(f => spec.fields[f].names.includes(h) || normHeader(spec.fields[f].label) === h)
    if (field && index[field] === undefined) index[field] = i
    else if (h !== "") ignored.push(table[0][i].replace(/^﻿/, "").trim())
  })
  const problems: string[] = []
  const missing = spec.required.filter(f => index[f] === undefined)
  if (missing.length > 0) problems.push(`The first row must name these columns: ${missing.map(f => spec.fields[f].label).join(", ")}.`)
  const body = table.slice(1)
  if (missing.length === 0 && body.length === 0) problems.push(`The file has a header but no ${spec.noun[1]}.`)
  if (body.length > MAX_IMPORT_ROWS) problems.push(`Import at most ${MAX_IMPORT_ROWS} ${spec.noun[1]} at a time (the file has ${body.length}). Split it and import in parts.`)
  if (problems.length > 0) return { rows: [], problems, ignored }
  const rows = body.map(r => {
    const out: Record<string, string> = {}
    for (const f of Object.keys(spec.fields)) out[f] = index[f] === undefined ? "" : (r[index[f]] ?? "").trim()
    return out
  })
  return { rows, problems: [], ignored }
}

export interface ImportRowResult { line: number; key: string; status: "OK" | "DUPLICATE" | "ERROR"; message: string | null }
export interface ImportResult { dryRun: boolean; total: number; ready: number; duplicates: number; errors: number; rows: ImportRowResult[] }

/** One line under the preview: "12 ready, 2 already on file, 1 with a problem." */
export function resultSummary(r: ImportResult): string {
  const parts = [`${r.ready} ready`]
  if (r.duplicates > 0) parts.push(`${r.duplicates} already on file or repeated`)
  if (r.errors > 0) parts.push(`${r.errors} with a problem`)
  return `${parts.join(", ")}.`
}

/** The text on the button that does it, or null when there is nothing to import. */
export function importButtonLabel(kind: ImportKind, r: ImportResult | null): string | null {
  if (!r || r.ready === 0) return null
  return `Import ${r.ready} ${r.ready === 1 ? SPECS[kind].noun[0] : SPECS[kind].noun[1]}`
}

/** What to tell the person after the real import. */
export function doneMessage(kind: ImportKind, r: ImportResult): string {
  const skipped = r.duplicates + r.errors
  return `${r.ready} ${r.ready === 1 ? SPECS[kind].noun[0] : SPECS[kind].noun[1]} imported${skipped > 0 ? `, ${skipped} skipped` : ""}.`
}

/** Rows to list in the preview: every problem and duplicate, in file order. Rows that are fine are only counted. */
export const rowsNeedingAttention = (r: ImportResult): ImportRowResult[] => r.rows.filter(x => x.status !== "OK")
