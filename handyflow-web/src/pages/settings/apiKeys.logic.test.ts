import { describe, it, expect } from "vitest"
import { chosenSensitive, filterGrantable, togglePermission, EMPTY_FORM, KEYS_NOTE, SECRET_NOTE, canApprove, canRevoke, canRotate, createProblem, eventLabel, expiryInstant, keyState, outcomeLabel, outcomeOk, parsePermissions, reasonProblem } from "./apiKeys.logic"

const NOW = Date.parse("2026-12-25T10:00:00Z")
const ok = { ...EMPTY_FORM, name: "Shop sync", integration: "shop-sync", permissions: "ORDER_READ\nSTOCK_READ" }

describe("key state", () => {
  it("shows revoked, waiting, expired and active in that order of importance", () => {
    expect(keyState({ status: "REVOKED", expiresAt: null }, NOW).label).toBe("Revoked")
    expect(keyState({ status: "REVOKED", expiresAt: "2020-01-01T00:00:00Z" }, NOW).label).toBe("Revoked")
    expect(keyState({ status: "PENDING_APPROVAL", expiresAt: null }, NOW).label).toBe("Waiting for a second person")
    expect(keyState({ status: "ACTIVE", expiresAt: "2026-12-25T09:59:59Z" }, NOW).label).toBe("Expired")
    expect(keyState({ status: "ACTIVE", expiresAt: "2026-12-25T10:00:00Z" }, NOW).label).toBe("Expired")
    expect(keyState({ status: "ACTIVE", expiresAt: "2026-12-26T10:00:00Z" }, NOW)).toEqual({ label: "Active", tone: "ok" })
    expect(keyState({ status: "ACTIVE", expiresAt: null }, NOW).label).toBe("Active")
    expect(keyState({ status: "SOMETHING_NEW" }, NOW).label).toBe("something new")
  })
  it("lets only a key that is not revoked be replaced or revoked, and only a waiting one be approved", () => {
    expect(canRotate({ status: "ACTIVE" }) && canRevoke({ status: "PENDING_APPROVAL" })).toBe(true)
    expect(canRotate({ status: "REVOKED" }) || canRevoke({ status: "REVOKED" })).toBe(false)
    expect(canApprove({ status: "PENDING_APPROVAL" })).toBe(true)
    expect(canApprove({ status: "ACTIVE" })).toBe(false)
  })
})

describe("making a key", () => {
  it("reads the permission names from spaces, commas and new lines", () => {
    expect(parsePermissions(" A_B ,C_D\nE_F;  G_H ")).toEqual(["A_B", "C_D", "E_F", "G_H"])
    expect(parsePermissions("  \n ")).toEqual([])
  })
  it("accepts a good key and says in plain words what is wrong with a bad one", () => {
    expect(createProblem(ok, NOW)).toBeNull()
    expect(createProblem({ ...ok, name: "ab" }, NOW)).toMatch(/name of 3 to 80/)
    expect(createProblem({ ...ok, name: "x".repeat(81) }, NOW)).toMatch(/name of 3 to 80/)
    expect(createProblem({ ...ok, name: "x".repeat(80) }, NOW)).toBeNull()
    expect(createProblem({ ...ok, integration: "Shop" }, NOW)).toMatch(/Integration/)
    expect(createProblem({ ...ok, integration: "s" }, NOW)).toMatch(/Integration/)
    expect(createProblem({ ...ok, integration: "1shop" }, NOW)).toMatch(/Integration/)
    expect(createProblem({ ...ok, environment: "PROD" }, NOW)).toMatch(/Live or Test/)
    expect(createProblem({ ...ok, environment: "TEST" }, NOW)).toBeNull()
    expect(createProblem({ ...ok, permissions: "" }, NOW)).toMatch(/at least one permission/)
    expect(createProblem({ ...ok, permissions: "ORDER_*" }, NOW)).toMatch(/Wildcard/)
    expect(createProblem({ ...ok, permissions: "ORDER_%" }, NOW)).toMatch(/Wildcard/)
    expect(createProblem({ ...ok, permissions: "ORDER_?" }, NOW)).toMatch(/Wildcard/)
    expect(createProblem({ ...ok, permissions: "order_read" }, NOW)).toMatch(/not a permission name/)
    expect(createProblem({ ...ok, permissions: "PLATFORM_API_KEYS_MANAGE" }, NOW)).toMatch(/key-management/)
    expect(createProblem({ ...ok, permissions: "PLATFORM_API_KEYS" }, NOW)).toMatch(/key-management/)
    expect(createProblem({ ...ok, permissions: "A_B A_B" }, NOW)).toMatch(/listed twice/)
    expect(createProblem({ ...ok, permissions: Array.from({ length: 101 }, (_, i) => `P_${i}`).join(" ") }, NOW)).toMatch(/at most 100/)
  })
  it("needs an expiry in the future when one is given, and sends the end of the day in South African time", () => {
    expect(createProblem({ ...ok, expiresOn: "2026-12-25" }, NOW)).toBeNull() // 23:59:59 SAST is still ahead of 12:00 SAST
    expect(createProblem({ ...ok, expiresOn: "2026-12-24" }, NOW)).toMatch(/in the future/)
    expect(createProblem({ ...ok, expiresOn: "2027-01-31" }, NOW)).toBeNull()
    expect(createProblem({ ...ok, expiresOn: "soon" }, NOW)).toMatch(/as a date/)
    expect(expiryInstant("2027-01-31")).toBe("2027-01-31T23:59:59+02:00")
    expect(expiryInstant("")).toBeUndefined()
  })
  it("wants a reason of at least five characters", () => {
    expect(reasonProblem("abcd")).toMatch(/Give a reason/)
    expect(reasonProblem("  abcd ")).toMatch(/Give a reason/)
    expect(reasonProblem("abcde")).toBeNull()
  })
})

describe("wording", () => {
  it("names each outcome and event in words, and an unknown one as words", () => {
    expect(outcomeLabel("OK")).toBe("Let in")
    expect(outcomeLabel("HARD_LIMIT")).toMatch(/no key may reach/)
    expect(outcomeLabel("NOT_REGISTERED")).toMatch(/may call/)
    expect(outcomeLabel("NEW_THING")).toBe("new thing")
    expect(outcomeOk("OK")).toBe(true); expect(outcomeOk("WRONG_SECRET")).toBe(false)
    expect(eventLabel("ROTATED")).toBe("Replaced with a new key")
    expect(eventLabel("X_Y")).toBe("x y")
  })
  it("tells the reader the key is shown once and that the server decides what keys can reach", () => {
    expect(SECRET_NOTE).toMatch(/not shown again/)
    expect(KEYS_NOTE).toMatch(/Payroll, payments, ledger, users and settings can never be reached/)
  })
})

describe("where the screen is placed", () => {
  it("is in Settings, only for people who hold the manage right", async () => {
    const { readFileSync } = await import("node:fs")
    expect(readFileSync("src/pages/settings/SettingsPage.tsx", "utf8")).toContain('API_KEYS: lazyPage(() => import("./ApiKeysSection"), "default")')
    // The server leaves the card out for everybody else.
    expect(readFileSync("../platform/src/main/java/za/co/handyflow/platform/identity/application/internal/CompanySettings.java", "utf8")).toMatch(/"API_KEYS", Set\.of\("PLATFORM_API_KEYS_MANAGE"\)/)
  })
})

describe("picking permissions", () => {
  const list = [{ name: "ORDER_READ", description: "See orders", highRisk: false }, { name: "PAYROLL_RUN", description: "Run payroll", highRisk: true }]
  it("adds and removes names, keeping order and never listing one twice", () => {
    expect(togglePermission("", "A_B")).toBe("A_B")
    expect(togglePermission("A_B", "C_D")).toBe("A_B\nC_D")
    expect(togglePermission("A_B\nC_D", "A_B")).toBe("C_D")
    expect(togglePermission("A_B A_B", "C_D")).toBe("A_B\nA_B\nC_D")
  })
  it("searches by name or description in any case, and an empty search shows all", () => {
    expect(filterGrantable(list, "")).toHaveLength(2)
    expect(filterGrantable(list, "  ")).toHaveLength(2)
    expect(filterGrantable(list, "ORDER").map(g => g.name)).toEqual(["ORDER_READ"])
    expect(filterGrantable(list, "run pay").map(g => g.name)).toEqual(["PAYROLL_RUN"])
    expect(filterGrantable(list, "RUN PAYROLL").map(g => g.name)).toEqual(["PAYROLL_RUN"])
    expect(filterGrantable(list, "nothing like it")).toEqual([])
    expect(filterGrantable(list, "payroll").map(g => g.name)).toEqual(["PAYROLL_RUN"])
    expect(filterGrantable(list, "see").map(g => g.name)).toEqual(["ORDER_READ"])
  })
  it("knows when a chosen permission makes the key sensitive, and then wants an expiry", () => {
    expect(chosenSensitive("ORDER_READ", list)).toBe(false)
    expect(chosenSensitive("ORDER_READ\nPAYROLL_RUN", list)).toBe(true)
    const f = { ...ok, permissions: "PAYROLL_RUN" }
    expect(createProblem(f, NOW, list)).toMatch(/must expire/)
    expect(createProblem({ ...f, expiresOn: "2027-01-31" }, NOW, list)).toBeNull()
    expect(createProblem({ ...ok, permissions: "ORDER_READ" }, NOW, list)).toBeNull()
    expect(createProblem(f, NOW)).toBeNull() // no list loaded: the server decides
  })
  it("uses the server's permission name rule", () => {
    expect(createProblem({ ...ok, permissions: "AB" }, NOW)).toMatch(/not a permission name/)
    expect(createProblem({ ...ok, permissions: "ABC" }, NOW)).toBeNull()
    expect(createProblem({ ...ok, permissions: "A" + "B".repeat(64) }, NOW)).toMatch(/not a permission name/)
    expect(createProblem({ ...ok, permissions: "A" + "B".repeat(63) }, NOW)).toBeNull()
  })
})
