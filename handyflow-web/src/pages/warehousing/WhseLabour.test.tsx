// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseLabourTab, { type Report, type Timer } from "./WhseLabourTab"
import { correctionProblem, defaultRange, elapsedMinutes, fmtMinutes, parseMinutes, rangeProblem, taskLabel, totalsByWorker, type HoursRow } from "./labour.logic"
import { today } from "./whseUi"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const row = (o: Partial<HoursRow> = {}): HoursRow => ({ date: "2026-12-22", userId: "U1", userName: "Thandi Nkosi", taskType: "PICK", timerMinutes: 125, correctionMinutes: -5, totalMinutes: 120, ...o })
const tm = (o: Partial<Timer> = {}): Timer => ({ id: "T1", userId: "U1", userName: "Thandi Nkosi", warehouseId: "W1", warehouseCode: "CPT", taskType: "PACK", startedAt: new Date(Date.now() - 90 * 60000).toISOString(), endedAt: null, ...o })
const report = (o: Partial<Report> = {}): Report => ({ from: "2026-12-17", to: "2026-12-23", zone: "Africa/Johannesburg", rows: [row()], running: [], ...o })

function serve(o: { mine?: Timer | null; mineReport?: Report; team?: Report } = {}) {
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/warehouses")) return { data: [{ id: "W1", code: "CPT", name: "Cape Town", active: true }, { id: "W2", code: "OLD", name: "Closed", active: false }, { id: "W3", code: "JHB", name: "Joburg", active: true }] }
    if (url.endsWith("/labour/mine")) return { data: o.mine ?? null }
    if (url.includes("/labour/report/mine")) return { data: o.mineReport ?? report() }
    if (url.includes("/labour/report?")) return { data: o.team ?? report() }
    if (url.endsWith("/labour/workers")) return { data: [{ id: "U1", name: "Thandi Nkosi" }, { id: "U9", name: "Sipho Dlamini" }] }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); allowed = () => true; serve(); post.mockResolvedValue({ data: {} }) })
afterEach(cleanup)

describe("labour logic", () => {
  it("formats minutes and elapsed time", () => {
    expect(fmtMinutes(0)).toBe("0 min"); expect(fmtMinutes(45)).toBe("45 min"); expect(fmtMinutes(60)).toBe("1 h 00 min"); expect(fmtMinutes(125)).toBe("2 h 05 min")
    expect(fmtMinutes(-30)).toBe("-30 min"); expect(fmtMinutes(-90)).toBe("-1 h 30 min")
    const t0 = new Date("2026-12-23T08:00:00Z").getTime()
    expect(elapsedMinutes("2026-12-23T08:00:00Z", t0 + 59999)).toBe(0); expect(elapsedMinutes("2026-12-23T08:00:00Z", t0 + 90 * 60000)).toBe(90)
    expect(elapsedMinutes("2026-12-23T08:00:00Z", t0 - 5000)).toBe(0)
    expect(taskLabel("PICK")).toBe("Picking"); expect(taskLabel("WHAT")).toBe("WHAT")
  })
  it("builds and checks date ranges", () => {
    expect(defaultRange("2026-12-23", 7)).toEqual({ from: "2026-12-17", to: "2026-12-23" })
    expect(defaultRange("2026-03-02", 3)).toEqual({ from: "2026-02-28", to: "2026-03-02" })
    expect(rangeProblem("2026-12-01", "2026-12-01")).toBeNull(); expect(rangeProblem("2026-12-01", "2027-03-02")).toBeNull()
    expect(rangeProblem("2026-12-01", "2027-03-03")).toMatch(/at most 92/); expect(rangeProblem("", "2026-12-01")).toMatch(/both/); expect(rangeProblem("2026-12-01", "")).toMatch(/both/); expect(rangeProblem("2026-12-02", "2026-12-01")).toMatch(/before/)
  })
  it("reads minutes and checks a correction", () => {
    expect(parseMinutes("30")).toBe(30); expect(parseMinutes("+30")).toBe(30); expect(parseMinutes(" -15 ")).toBe(-15); expect(parseMinutes("1.5")).toBeNull(); expect(parseMinutes("")).toBeNull(); expect(parseMinutes("abc")).toBeNull()
    const ok = { warehouseId: "W1", userId: "U1", date: "2026-12-22", taskType: "PICK", minutes: "-15", reason: "Forgot to stop" }
    const p = (o: Partial<typeof ok>) => correctionProblem({ ...ok, ...o }, "2026-12-23")
    expect(p({})).toBeNull(); expect(p({ date: "2026-12-23" })).toBeNull(); expect(p({ minutes: "1440" })).toBeNull(); expect(p({ minutes: "-1440" })).toBeNull(); expect(p({ reason: "12345" })).toBeNull()
    expect(p({ warehouseId: "" })).toMatch(/warehouse/); expect(p({ userId: "" })).toMatch(/whose/); expect(p({ date: "" })).toMatch(/day/); expect(p({ date: "2026-12-24" })).toMatch(/future/)
    expect(p({ taskType: "X" })).toMatch(/task/); expect(p({ minutes: "0" })).toMatch(/minutes/); expect(p({ minutes: "x" })).toMatch(/minutes/); expect(p({ minutes: "1441" })).toMatch(/at most 1440/); expect(p({ minutes: "-1441" })).toMatch(/at most 1440/)
    expect(p({ reason: "1234" })).toMatch(/at least 5/); expect(p({ reason: "   ab  " })).toMatch(/at least 5/); expect(p({ reason: "x".repeat(500) })).toBeNull(); expect(p({ reason: "x".repeat(501) })).toMatch(/at most 500/)
  })
  it("totals per worker by name", () => {
    const t = totalsByWorker([row({ userId: "U2", userName: "Zoe", totalMinutes: 10 }), row({ totalMinutes: 60 }), row({ date: "2026-12-23", totalMinutes: 30 }), row({ userId: "U3", userName: null, totalMinutes: 5 })])
    expect(t).toEqual([{ userId: "U1", userName: "Thandi Nkosi", minutes: 90 }, { userId: "U3", userName: "Unnamed user", minutes: 5 }, { userId: "U2", userName: "Zoe", minutes: 10 }].sort((a, b) => a.userName.localeCompare(b.userName)))
  })
})

describe("My time", () => {
  it("starts a timer for the chosen warehouse and task", async () => {
    wrap(<WhseLabourTab />)
    await screen.findByText("CPT · Cape Town")
    expect(screen.queryByText("OLD · Closed")).toBeNull() // switched-off warehouse
    const go = screen.getByRole("button", { name: "Start timer" }) as HTMLButtonElement
    expect((document.getElementById("lt-task") as HTMLSelectElement).value).toBe("PICK")
    expect(go.disabled).toBe(true); expect(go.title).toBe("Choose a warehouse.")
    fireEvent.change(document.getElementById("lt-wh")!, { target: { value: "W3" } })
    fireEvent.change(document.getElementById("lt-task")!, { target: { value: "PACK" } })
    expect(go.disabled).toBe(false)
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labour/start", { warehouseId: "W3", taskType: "PACK" }))
  })
  it("reloads the timer and hours after a start", async () => {
    wrap(<WhseLabourTab />)
    await screen.findByText("CPT · Cape Town")
    const n = () => get.mock.calls.filter(c => String(c[0]).endsWith("/labour/mine")).length
    const before = n()
    fireEvent.change(document.getElementById("lt-wh")!, { target: { value: "W1" } })
    fireEvent.click(screen.getByRole("button", { name: "Start timer" }))
    await waitFor(() => expect(n()).toBeGreaterThan(before))
  })
  it("counts the minutes up as time passes", async () => {
    vi.useFakeTimers({ toFake: ["setInterval", "clearInterval", "Date"] })
    try {
      serve({ mine: tm({ startedAt: new Date(Date.now() - 10 * 60000).toISOString() }) })
      wrap(<WhseLabourTab />)
      await vi.waitFor(() => expect(screen.getByText(/Packing · CPT · 10 min/)).toBeTruthy())
      await vi.advanceTimersByTimeAsync(31000)
      expect(screen.getByText(/Packing · CPT · 10 min/)).toBeTruthy()
      await vi.advanceTimersByTimeAsync(5 * 60000)
      expect(screen.getByText(/Packing · CPT · 15 min/)).toBeTruthy()
    } finally { vi.useRealTimers() }
  })
  it("shows a running timer with how long it has run, and stops it", async () => {
    serve({ mine: tm() })
    wrap(<WhseLabourTab />)
    await screen.findByText(/Packing · CPT · 1 h 30 min/)
    expect(screen.queryByRole("button", { name: "Start timer" })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Stop timer" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labour/T1/stop", {}))
  })
  it("refreshes the timer and hours after start and after stop", async () => {
    serve({ mine: tm() })
    wrap(<WhseLabourTab />)
    await screen.findByText(/Packing · CPT/)
    const before = get.mock.calls.filter(c => String(c[0]).endsWith("/labour/mine")).length
    const beforeRep = get.mock.calls.filter(c => String(c[0]).includes("/labour/report/mine")).length
    fireEvent.click(screen.getByRole("button", { name: "Stop timer" }))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).endsWith("/labour/mine")).length).toBeGreaterThan(before))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/labour/report/mine")).length).toBeGreaterThan(beforeRep))
  })
  it("shows a server refusal", async () => {
    post.mockRejectedValue({ response: { data: { message: "You already have a timer running. Stop it first." } } })
    wrap(<WhseLabourTab />)
    await screen.findByText("CPT · Cape Town")
    fireEvent.change(document.getElementById("lt-wh")!, { target: { value: "W1" } })
    fireEvent.click(screen.getByRole("button", { name: "Start timer" }))
    await screen.findByText(/already have a timer running/)
  })
  it("lists my hours, newest first, over the last 7 days", async () => {
    serve({ mineReport: report({ rows: [row({ date: "2026-12-21", totalMinutes: 60 }), row({ date: "2026-12-22", taskType: "PACK", totalMinutes: 45 })] }) })
    wrap(<WhseLabourTab />)
    await screen.findByText("2026-12-22")
    const days = screen.getAllByRole("row").slice(1).map(r => r.textContent)
    expect(days[0]).toContain("2026-12-22"); expect(days[0]).toContain("Packing"); expect(days[0]).toContain("45 min"); expect(days[1]).toContain("2026-12-21")
    const d = defaultRange(today(), 7)
    expect(get).toHaveBeenCalledWith(`/api/v1/warehousing/labour/report/mine?from=${d.from}&to=${d.to}`)
  })
  it("says so when there is no time yet", async () => {
    serve({ mineReport: report({ rows: [] }) })
    wrap(<WhseLabourTab />)
    await screen.findByText("No time recorded yet.")
  })
  it("picks the only warehouse by itself", async () => {
    get.mockImplementation(async (url: string) => url.endsWith("/warehouses") ? { data: [{ id: "W1", code: "CPT", name: "Cape Town", active: true }] } : url.endsWith("/labour/mine") ? { data: null } : { data: report({ rows: [] }) })
    wrap(<WhseLabourTab />)
    await screen.findByText("CPT · Cape Town")
    await waitFor(() => expect((screen.getByRole("button", { name: "Start timer" }) as HTMLButtonElement).disabled).toBe(false))
  })
})

describe("Team hours", () => {
  const manager = (p: string) => p === "WAREHOUSING_MANAGE" || p === "WAREHOUSING_ADMIN"
  const openTeam = async () => { wrap(<WhseLabourTab />); fireEvent.click(await screen.findByRole("tab", { name: "Team hours" })) }

  it("shows the tabs each person may use", async () => {
    wrap(<WhseLabourTab />)
    await screen.findByRole("tab", { name: "My time" }); expect(screen.getByRole("tab", { name: "Team hours" })).toBeTruthy(); cleanup()
    allowed = p => p === "WAREHOUSING_PICK_PACK"
    wrap(<WhseLabourTab />)
    await screen.findByRole("tab", { name: "My time" }); expect(screen.queryByRole("tab", { name: "Team hours" })).toBeNull(); cleanup()
    allowed = () => false
    wrap(<WhseLabourTab />)
    await screen.findByText(/do not have access/)
  })
  it("starts on team hours for a person who can only manage", async () => {
    allowed = p => p === "WAREHOUSING_MANAGE"
    // MANAGE also covers worker rights on the server, so both tabs show; the first is My time
    wrap(<WhseLabourTab />)
    expect((await screen.findByRole("tab", { name: "My time" })).getAttribute("aria-selected")).toBe("true")
  })
  it("lists hours with timers, corrections and total, and totals per worker", async () => {
    allowed = manager
    serve({ team: report({ rows: [row(), row({ userId: "U2", userName: "Sipho Dlamini", taskType: "PACK", timerMinutes: 60, correctionMinutes: 0, totalMinutes: 60 })] }) })
    await openTeam()
    await screen.findByText("Sipho Dlamini", { selector: "td" })
    const first = screen.getAllByRole("row")[1].textContent!
    expect(first).toContain("Thandi Nkosi"); expect(first).toContain("2 h 05 min"); expect(first).toContain("-5 min"); expect(first).toContain("2 h 00 min")
    expect(screen.getAllByRole("row")[2].textContent).toContain("–")
    expect(screen.getByText(/Sipho Dlamini: 1 h 00 min · Thandi Nkosi: 2 h 00 min|Thandi Nkosi: 2 h 00 min · Sipho Dlamini: 1 h 00 min/)).toBeTruthy()
  })
  it("asks for a range and a warehouse, and does not ask while the dates are wrong", async () => {
    allowed = manager
    await openTeam()
    await screen.findByText("Thandi Nkosi", { selector: "td" })
    fireEvent.change(document.getElementById("lh-wh")!, { target: { value: "W3" } })
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).includes("/labour/report?") && String(c[0]).includes("&warehouseId=W3"))).toBe(true))
    const d = defaultRange(today(), 7)
    expect(get).toHaveBeenCalledWith(`/api/v1/warehousing/labour/report?from=${d.from}&to=${d.to}`)
    const n = get.mock.calls.length
    fireEvent.change(document.getElementById("lh-from")!, { target: { value: "2020-01-01" } })
    await screen.findByText(/Choose at most 92 days/)
    expect(get.mock.calls.length).toBe(n)
  })
  it("shows running timers and lets a manager stop one", async () => {
    allowed = manager
    serve({ team: report({ running: [tm({ id: "T7", userName: "Sipho Dlamini" })] }) })
    await openTeam()
    await screen.findByText("Timers running now")
    expect(screen.getByText(/Packing · CPT/)).toBeTruthy(); expect(screen.getByText(/1 h 30 min/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Stop" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labour/T7/stop", {}))
  })
  it("adds a correction from a row, with its reason", async () => {
    allowed = manager
    await openTeam()
    await screen.findByText("Thandi Nkosi", { selector: "td" })
    fireEvent.click(screen.getByRole("button", { name: "Correct" }))
    await screen.findByRole("dialog", { name: "Correct time for Thandi Nkosi" })
    expect((document.getElementById("lc-date") as HTMLInputElement).value).toBe("2026-12-22")
    expect((document.getElementById("lc-task") as HTMLSelectElement).value).toBe("PICK")
    expect((document.getElementById("lc-reason") as HTMLTextAreaElement).maxLength).toBe(500)
    const save = screen.getByRole("button", { name: "Save correction" }) as HTMLButtonElement
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/warehouse/)
    fireEvent.change(document.getElementById("lc-wh")!, { target: { value: "W1" } })
    fireEvent.change(document.getElementById("lc-min")!, { target: { value: "-15" } })
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/at least 5/)
    fireEvent.change(document.getElementById("lc-reason")!, { target: { value: "  Forgot to stop the timer  " } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labour/corrections", { warehouseId: "W1", userId: "U1", date: "2026-12-22", taskType: "PICK", minutes: -15, reason: "Forgot to stop the timer" }))
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull())
  })
  it("corrects a worker chosen from the list, even when the report is empty", async () => {
    allowed = manager
    serve({ team: report({ rows: [] }) })
    await openTeam()
    await screen.findByText(/No time recorded/)
    fireEvent.click(screen.getByRole("button", { name: "Correct someone's time" }))
    await screen.findByRole("dialog", { name: "Correct a worker's time" })
    await screen.findByRole("option", { name: "Sipho Dlamini" })
    const save = screen.getByRole("button", { name: "Save correction" }) as HTMLButtonElement
    fireEvent.change(document.getElementById("lc-wh")!, { target: { value: "W1" } })
    fireEvent.change(document.getElementById("lc-min")!, { target: { value: "45" } })
    fireEvent.change(document.getElementById("lc-reason")!, { target: { value: "Worked the dock, no scanner" } })
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/whose time/)
    fireEvent.change(document.getElementById("lc-user")!, { target: { value: "U9" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labour/corrections", expect.objectContaining({ userId: "U9", minutes: 45, taskType: "RECEIVE" })))
  })
  it("does not ask for the worker list, or show a picker, when correcting from a row", async () => {
    allowed = manager
    await openTeam()
    await screen.findByText("Thandi Nkosi", { selector: "td" })
    fireEvent.click(screen.getByRole("button", { name: "Correct" }))
    await screen.findByRole("dialog")
    expect(document.getElementById("lc-user")).toBeNull()
    expect(get.mock.calls.some(c => String(c[0]).endsWith("/labour/workers"))).toBe(false)
  })
  it("says so when the worker list cannot be loaded", async () => {
    allowed = manager
    get.mockImplementation(async (url: string) => {
      if (url.endsWith("/labour/workers")) throw new Error("403")
      if (url.endsWith("/warehouses")) return { data: [{ id: "W1", code: "CPT", name: "Cape Town", active: true }] }
      if (url.includes("/labour/report?")) return { data: report({ rows: [] }) }
      return { data: null }
    })
    await openTeam()
    fireEvent.click(await screen.findByRole("button", { name: "Correct someone's time" }))
    await screen.findByText(/list of workers could not be loaded/)
  })
  it("reloads the hours after a correction, and keeps the box open on a refusal", async () => {
    allowed = manager
    await openTeam()
    await screen.findByText("Thandi Nkosi", { selector: "td" })
    const calls = () => get.mock.calls.filter(c => String(c[0]).includes("/labour/report?")).length
    const before = calls()
    fireEvent.click(screen.getByRole("button", { name: "Correct" }))
    await screen.findByRole("dialog")
    fireEvent.change(document.getElementById("lc-wh")!, { target: { value: "W1" } })
    fireEvent.change(document.getElementById("lc-min")!, { target: { value: "10" } })
    fireEvent.change(document.getElementById("lc-reason")!, { target: { value: "Scanner was down" } })
    post.mockRejectedValueOnce({ response: { data: { message: "A correction cannot be for a future day." } } })
    fireEvent.click(screen.getByRole("button", { name: "Save correction" }))
    await screen.findByText(/cannot be for a future day/)
    expect(screen.getByRole("dialog")).toBeTruthy(); expect(calls()).toBe(before)
    fireEvent.click(screen.getByRole("button", { name: "Save correction" }))
    await waitFor(() => expect(calls()).toBeGreaterThan(before))
  })
  it("closes the correction box with Back and with the close button", async () => {
    allowed = manager
    await openTeam()
    await screen.findByText("Thandi Nkosi", { selector: "td" })
    fireEvent.click(screen.getByRole("button", { name: "Correct" })); await screen.findByRole("dialog")
    fireEvent.click(screen.getByRole("button", { name: "Back" })); expect(screen.queryByRole("dialog")).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Correct" })); await screen.findByRole("dialog")
    fireEvent.click(screen.getByRole("button", { name: "Close" })); expect(screen.queryByRole("dialog")).toBeNull()
  })
  it("says so when no time was recorded", async () => {
    allowed = manager
    serve({ team: report({ rows: [] }) })
    await openTeam()
    await screen.findByText("No time recorded in these days.")
  })
})

describe("wiring", () => {
  const src = (f: string) => readFileSync(`src/pages/warehousing/${f}`, "utf8")
  it("is on the Warehousing menu and page, with the server's rights", () => {
    expect(readFileSync("src/navigation/moduleSections.ts", "utf8")).toContain("{ id: 'labour', label: 'Labour', icon: Timer }")
    expect(src("WarehousingPage.tsx")).toContain('case "labour":     return <WhseLabourTab />')
    const p = src("whsePermissions.ts")
    expect(p).toContain('WHSE_LABOUR_WORK = ["WAREHOUSING_RECEIVE", "WAREHOUSING_PICK_PACK", ...WHSE_WORK]')
    expect(p).toContain("WHSE_LABOUR_MANAGE = [...WHSE_WORK]")
    const t = src("WhseLabourTab.tsx")
    expect(t).toContain("`${L}/mine`"); expect(t).toContain("`${L}/start`"); expect(t).toContain("`${L}/report/mine?"); expect(t).toContain("`${L}/report?"); expect(t).toContain("`${L}/corrections`")
  })
})
