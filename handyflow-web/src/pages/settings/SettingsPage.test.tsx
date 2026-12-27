// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"
import { AskHost } from "../../components/ui/ConfirmDialog"
import type { Setting, Value } from "./registry.api"
import { SettingsPage } from "./SettingsPage"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
let rights: string[] = []
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => rights.includes(p), usePermissions: () => false }))
vi.mock("./TeamTab", () => ({ default: () => <p>The team</p> }))
vi.mock("./VatSettingsSection", () => ({ default: () => <p>VAT from a date</p> }))

const setting = (key: string, label: string, o: Partial<Setting> = {}): Setting => ({ key, label, type: "TEXT", help: null, unit: null, required: false, standard: null, least: null, most: null, choices: [], perBranch: false, sensitive: false, reason: false, mayChange: true, ...o })
const card = (key: string, title: string, settings: Setting[], screen: string | null = null) => ({ key, title, help: null, screen, settings })
const LIMIT = setting("invoicing.approval.limit", "Approval needed from", { type: "MONEY", least: "0.01", most: "1000000", perBranch: true, help: "Including VAT." })
const DAYS = setting("invoicing.reminders.days", "Days after the due date", { type: "WHOLE_LIST", required: true, standard: [1, 3, 7] })
const NAME = setting("company.name", "Company name", { required: true })
const TRIES = setting("security.sign_in.attempts", "Wrong passwords allowed", { type: "WHOLE", required: true, standard: 5, least: "3", most: "10", reason: true })
const ACCOUNT = setting("hr.bank_file.account", "Account number that pays the salaries", { sensitive: true, help: "Up to 11 digits." })

let definitions: { sections: unknown[]; entities: unknown[]; units: unknown[] }
let values: Record<string, Value[]>
let past: unknown[]
const value = (key: string, v: Value["value"], o: Partial<Value> = {}): Value => ({ key, value: v, from: { place: "COMPANY", name: null }, own: true, without: null, withoutFrom: { place: "STANDARD", name: null }, version: "1.a", mayChange: true, booked: [], ...o })

beforeEach(() => {
  rights = []; past = []
  definitions = {
    sections: [
      { key: "business", title: "Business profile", module: null, readOnly: false, cards: [card("company.profile", "Company details", [NAME])] },
      { key: "security", title: "Security", module: null, readOnly: false, cards: [card("security.sign_in", "Sign-in protection", [TRIES])] },
      { key: "hr", title: "HR and payroll", module: "hr", readOnly: false, cards: [card("hr.bank_file", "Bank file", [ACCOUNT])] },
      { key: "invoicing", title: "Invoicing", module: "invoicing", readOnly: false, cards: [card("invoicing.approval", "Approval of large invoices", [LIMIT]), card("invoicing.reminders", "Overdue reminders", [DAYS]), card("invoicing.vat", "VAT", [], "VAT"), card("invoicing.new", "Newer than this page", [], "NOT_KNOWN_YET")] },
    ],
    entities: [{ id: "e1", name: "Zeta KZN" }],
    units: [{ id: "u2", parentId: "u1", entityId: null, type: "SITE", name: "Durban depot" }, { id: "u1", parentId: null, entityId: "e1", type: "BRANCH", name: "Durban" }],
  }
  values = {
    COMPANY: [value(NAME.key, "Zeta Fuels", { own: false }), value(TRIES.key, 5, { from: { place: "STANDARD", name: null }, own: false, without: 5 }), value(LIMIT.key, "50000"), value(DAYS.key, [2, 9], { without: [1, 3, 7] }), value(ACCOUNT.key, "•••• 6789")],
    "UNIT:u1": [value(LIMIT.key, "20000", { from: { place: "UNIT", name: "Durban" }, without: "50000", withoutFrom: { place: "COMPANY", name: null } })],
    "UNIT:u2": [value(LIMIT.key, "20000", { from: { place: "UNIT", name: "Durban" }, own: false, without: "20000", withoutFrom: { place: "UNIT", name: "Durban" }, version: "0.0" })],
  }
  api.put.mockReset(); api.delete.mockReset().mockResolvedValue({ data: {} })
  api.get.mockReset().mockImplementation(async (url: string) => {
    if (url.endsWith("/definitions")) return { data: definitions }
    if (url.includes("/history/")) return { data: past }
    const scope = decodeURIComponent(url.split("scope=")[1] ?? "COMPANY")
    return { data: { scope, name: null, values: values[scope] ?? [] } }
  })
})
afterEach(cleanup)

function show(at = "/settings") {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}><SettingsPage /><AskHost /></MemoryRouter></QueryClientProvider>)
  return userEvent.setup()
}
const nav = () => screen.getByRole("navigation", { name: "Settings" })
const refuse = (status: number, errorCode: string, data: unknown) => api.put.mockRejectedValueOnce({ response: { status, data: { errorCode, message: "No", data } } })

describe("the settings centre", () => {
  it("lists what the server gives, central parts first and applications at the end, with a quiet way to more", async () => {
    const u = show()
    expect(await screen.findByLabelText("Company name")).toBeTruthy()
    expect(within(nav()).getAllByRole("button").map(b => b.textContent)).toEqual(["Business profile", "People and access", "Security", "HR and payroll", "Invoicing"])
    expect(within(nav()).getByRole("link", { name: /Browse more applications/ }).getAttribute("href")).toBe("/billing/marketplace")
    expect(screen.queryByText("Fuel")).toBeNull()
    await u.click(within(nav()).getByRole("button", { name: "Invoicing" }))
    expect(await screen.findByText("VAT from a date")).toBeTruthy()
    expect(screen.queryByText("Newer than this page")).toBeNull()   // a card this page does not know yet
  })

  it("keeps old links working: the team, and company for the first part", async () => {
    show("/settings?tab=team"); expect(await screen.findByText("The team")).toBeTruthy(); cleanup()
    show("/settings?tab=company"); expect(await screen.findByLabelText("Company name")).toBeTruthy(); cleanup()
    show("/settings?tab=records"); expect(await screen.findByLabelText("Company name")).toBeTruthy()   // no right to records
  })

  it("finds a setting anywhere by its words", async () => {
    const u = show(); await screen.findByLabelText("Company name")
    await u.type(screen.getByLabelText("Search all settings"), "due reminders")
    expect(screen.getByLabelText("Days after the due date")).toBeTruthy(); expect(screen.queryByLabelText("Company name")).toBeNull(); expect(screen.getByText("1 found")).toBeTruthy()
    await u.clear(screen.getByLabelText("Search all settings")); await u.type(screen.getByLabelText("Search all settings"), "submarine")
    expect(screen.getByText(/Nothing found/)).toBeTruthy()
  })

  it("collects changes over several parts in one bar, shows before and after, and sends them together with the versions", async () => {
    const u = show(); const name = await screen.findByLabelText("Company name")
    expect(screen.queryByRole("region", { name: "Changes that are not saved" })).toBeNull()
    await u.type(name, " (Pty) Ltd")
    await u.click(within(nav()).getByRole("button", { name: "Invoicing" }))
    const days = await screen.findByLabelText("Days after the due date"); await u.clear(days); await u.type(days, "2, 9, 20")
    const bar = screen.getByRole("region", { name: "Changes that are not saved" }); expect(within(bar).getByText("2 changes")).toBeTruthy()
    await u.click(within(bar).getByRole("button", { name: "Review" }))
    const d = within(screen.getByRole("dialog")); expect(d.getByText("2, 9").tagName).toBe("DEL"); expect(d.getByText("2, 9, 20").tagName).toBe("INS")
    api.put.mockResolvedValueOnce({ data: { scope: "COMPANY", name: null, values: values.COMPANY } })
    await u.type(d.getByLabelText("Reason (optional)"), "New name"); await u.click(d.getByRole("button", { name: "Save 2 changes" }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/settings/values", { changes: [{ key: NAME.key, value: "Zeta Fuels (Pty) Ltd", version: "1.a" }, { key: DAYS.key, value: ["2", "9", "20"], version: "1.a" }], reason: "New name", startsOn: null }))
    await waitFor(() => expect(screen.queryByRole("region", { name: "Changes that are not saved" })).toBeNull())
  })

  it("typing back what was there is no change, and a wrong value is said when leaving the box and not sent", async () => {
    const u = show("/settings?tab=invoicing"); const limit = await screen.findByLabelText("Approval needed from (R)")
    await u.clear(limit); await u.type(limit, "50000.00"); expect(screen.queryByRole("region", { name: "Changes that are not saved" })).toBeNull()
    await u.clear(limit); await u.type(limit, "lots"); await u.tab()
    expect(screen.getByText("Enter a number.")).toBeTruthy()
    await u.click(screen.getByRole("button", { name: "Save" })); expect(api.put).not.toHaveBeenCalled()
    await u.clear(limit); await u.type(limit, "2000000"); await u.tab(); expect(screen.getByText("Enter a number from 0.01 to 1000000.")).toBeTruthy()
  })

  it("asks for the reason where one is needed, before anything is sent", async () => {
    const u = show("/settings?tab=security"); const tries = await screen.findByLabelText("Wrong passwords allowed")
    await u.clear(tries); await u.type(tries, "4"); await u.click(screen.getByRole("button", { name: "Save" }))
    const d = within(screen.getByRole("dialog")); expect(d.getByText("Say why, in a few words.")).toBeTruthy(); expect(api.put).not.toHaveBeenCalled()
    api.put.mockResolvedValueOnce({ data: { scope: "COMPANY", name: null, values: values.COMPANY } })
    await u.type(d.getByLabelText("Reason"), "Too many guesses"); await u.click(d.getByLabelText("From a day on"))
    await u.click(d.getByRole("button", { name: "Save 1 change" })); expect(d.getByText("Choose the day.")).toBeTruthy()
    await u.type(d.getByLabelText("First day"), "2027-02-01"); await u.click(d.getByRole("button", { name: "Save 1 change" }))
    await waitFor(() => expect(api.put.mock.calls[0][1]).toMatchObject({ reason: "Too many guesses", startsOn: "2027-02-01" }))
  })

  it("somebody else was first: says what it is now, keeps what was typed, and a second save replaces it", async () => {
    const u = show("/settings?tab=invoicing"); const limit = await screen.findByLabelText("Approval needed from (R)")
    await u.clear(limit); await u.type(limit, "70000")
    refuse(409, "VERSION_CONFLICT", [value(LIMIT.key, "60000", { version: "2.b" })])
    await u.click(screen.getByRole("button", { name: "Save" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/Approval needed from is now “R\s60.000[.,]00”/)
    expect((limit as HTMLInputElement).value).toBe("70000")
    api.put.mockResolvedValueOnce({ data: { scope: "COMPANY", name: null, values: values.COMPANY } })
    await u.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(api.put).toHaveBeenLastCalledWith("/api/v1/settings/values", { changes: [{ key: LIMIT.key, value: "70000", version: "2.b" }], reason: null, startsOn: null }))
  })

  it("puts what the server finds wrong at its field, also one in another part", async () => {
    const u = show(); await u.type(await screen.findByLabelText("Company name"), "!")
    await u.click(within(nav()).getByRole("button", { name: "Invoicing" })); const days = await screen.findByLabelText("Days after the due date"); await u.clear(days); await u.type(days, "9, 2")
    await u.click(within(nav()).getByRole("button", { name: "Security" }))
    refuse(422, "VALIDATION_FAILED", [{ field: DAYS.key, code: "INVALID", message: "List the days in increasing order." }])
    await u.click(screen.getByRole("button", { name: "Save" }))
    expect(await screen.findByText("List the days in increasing order.")).toBeTruthy()
    await waitFor(() => expect(document.activeElement).toBe(screen.getByLabelText("Days after the due date")))
  })

  it("at a branch shows only what it can have, says where a value comes from, and resets to what is above", async () => {
    const u = show("/settings?tab=invoicing"); await screen.findByLabelText("Approval needed from (R)")
    const place = screen.getByLabelText("Settings of"); expect(within(place).getAllByRole("option").map(o => o.textContent!.trim())).toEqual(["Whole company", "Zeta KZN", "Durban", "Durban depot"])
    await u.selectOptions(place, "UNIT:u1")
    expect(await screen.findByText("Set here")).toBeTruthy(); expect(screen.queryByLabelText("Days after the due date")).toBeNull(); expect(within(nav()).getAllByRole("button")).toHaveLength(1)
    await u.click(screen.getByRole("button", { name: "Reset: Approval needed from" })); expect(screen.getByText(/^Back to the company: R\s50.000/)).toBeTruthy()
    api.put.mockResolvedValueOnce({ data: { scope: "UNIT:u1", name: "Durban", values: [value(LIMIT.key, "50000", { own: false, version: "2.0" })] } })
    values["UNIT:u1"] = [value(LIMIT.key, "50000", { own: false, version: "2.0" })]
    await u.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/settings/values?scope=UNIT%3Au1", { changes: [{ key: LIMIT.key, reset: true, version: "1.a" }], reason: null, startsOn: null }))
    expect(await screen.findByText("Inherited from the company")).toBeTruthy()
    await u.selectOptions(place, "UNIT:u2"); expect(await screen.findByText("Inherited from Durban")).toBeTruthy()
  })

  it("asks before changes of one place are left for another", async () => {
    const u = show("/settings?tab=invoicing"); const limit = await screen.findByLabelText("Approval needed from (R)"); await u.type(limit, "1")
    await u.selectOptions(screen.getByLabelText("Settings of"), "UNIT:u1")
    await u.click(await screen.findByRole("button", { name: "Stay here" })); expect((limit as HTMLInputElement).value).toBe("500001")
    await u.selectOptions(screen.getByLabelText("Settings of"), "UNIT:u1"); await u.click(await screen.findByRole("button", { name: "Discard the changes" }))
    expect(await screen.findByText("Set here")).toBeTruthy(); expect(screen.queryByRole("region", { name: "Changes that are not saved" })).toBeNull()
  })

  it("history: who, before, after and why, and restoring goes through the bar", async () => {
    const u = show("/settings?tab=invoicing"); await screen.findByLabelText("Approval needed from (R)")
    past = [
      { id: "b", version: 2, kind: "SET", state: "LIVE", before: "30000", after: "50000", by: "Thandi Nkosi", at: "2026-12-20T08:00:00Z", startsAt: "2026-12-20T08:00:00Z", reason: "Fewer approvals", note: null, now: true, mayRestore: false },
      { id: "a", version: 1, kind: "FOUND", state: "LIVE", before: null, after: "30000", by: null, at: "2026-12-20T08:00:00Z", startsAt: "2026-12-20T08:00:00Z", reason: null, note: null, now: false, mayRestore: true }]
    await u.click(screen.getByRole("button", { name: "History of Approval needed from" }))
    const d = within(screen.getByRole("dialog")); expect(await d.findByText(/Thandi Nkosi, 20 Dec/)).toBeTruthy(); expect(d.getByText("“Fewer approvals”")).toBeTruthy(); expect(d.getByText("What it was before the first change here")).toBeTruthy()
    await u.click(d.getByRole("button", { name: /^Restore/ })); expect(screen.queryByRole("dialog")).toBeNull()
    expect((screen.getByLabelText("Approval needed from (R)") as HTMLInputElement).value).toBe("30000")
    api.put.mockResolvedValueOnce({ data: { scope: "COMPANY", name: null, values: values.COMPANY } }); await u.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(api.put.mock.calls[0][1].changes).toEqual([{ key: LIMIT.key, restore: 1, version: "1.a" }]))
  })

  it("a sensitive value is never in the box, and a booked change can be cancelled", async () => {
    values.COMPANY[4] = value(ACCOUNT.key, "•••• 6789", { booked: [{ id: "b9", value: "•••• 1111", reset: false, startsAt: "2027-01-31T22:00:00Z", by: "Thandi Nkosi" }] })
    const u = show("/settings?tab=hr"); const box = await screen.findByLabelText("Account number that pays the salaries") as HTMLInputElement
    expect(box.value).toBe(""); expect(screen.getByText(/Saved now: •••• 6789/)).toBeTruthy(); expect(screen.getByText(/^From .*•••• 1111, by Thandi Nkosi/)).toBeTruthy()
    await u.click(screen.getByRole("button", { name: /^Cancel the change of Account number/ })); await u.click(await screen.findByRole("button", { name: "Cancel the change" }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith("/api/v1/settings/booked/b9"))
  })

  it("without the right to change, everything can be read and nothing pressed; without any setting it says so", async () => {
    values.COMPANY[0] = value(NAME.key, "Zeta Fuels", { mayChange: false }); show()
    expect((await screen.findByLabelText("Company name") as HTMLInputElement).disabled).toBe(true); expect(screen.queryByRole("button", { name: /^History/ })).toBeNull(); cleanup()
    definitions = { sections: [], entities: [], units: [] }; show("/settings?tab=invoicing")
    expect(await screen.findByText("The team")).toBeTruthy()
  })
})
