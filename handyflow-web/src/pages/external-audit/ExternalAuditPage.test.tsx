// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import ExternalAuditPage from "./ExternalAuditPage"
import AuditorPracticePage, { AuditPracticeRedirect } from "../auditor-practice/AuditorPracticePage"
import { AUDITOR_PRACTICE_SECTIONS, EXTERNAL_AUDIT_SECTIONS, visibleGroups } from "../../navigation/moduleSections"

const auth = vi.hoisted(() => ({ permissions: [] as string[] }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { permissions: auth.permissions } }) }))
vi.mock("../../store/fuelNav.store", () => ({ useFuelNavStore: (sel: any) => sel({ divisions: null }) }))
vi.mock("../settings/AuditorAccessSection", () => ({ AuditorAccessSection: ({ view }: any) => <div>Your auditors screen ({view})</div> }))
vi.mock("../auditpractice/ClientsTab", () => ({ default: () => <div>Firm clients screen</div> }))
vi.mock("../auditpractice/FirmTab", () => ({ default: () => <div>Firm profile screen</div> }))
vi.mock("../auditpractice/EngagementsTab", () => ({ default: () => <div>Firm engagements screen</div> }))
vi.mock("../auditpractice/MethodologyTab", () => ({ default: () => <div>Firm methodology screen</div> }))
vi.mock("../auditpractice/QualityTab", () => ({ default: () => <div>Firm quality screen</div> }))
vi.mock("../auditpractice/InspectionTab", () => ({ default: () => <div>Firm inspection screen</div> }))

const at = (path: string) => render(
  <MemoryRouter initialEntries={[path]}>
    <Routes>
      <Route path="/external-audit/:section?" element={<ExternalAuditPage />} />
      <Route path="/auditor-practice/:section?" element={<AuditorPracticePage />} />
      <Route path="/audit-practice/:section?" element={<AuditPracticeRedirect />} />
    </Routes>
  </MemoryRouter>)

describe("External Audit (the business) and Auditor Practice (the firm) are separate modules", () => {
  beforeEach(() => { auth.permissions = [] })
  afterEach(() => cleanup())

  it("External Audit has no firm screens, whatever the permissions", () => {
    const groups = visibleGroups(EXTERNAL_AUDIT_SECTIONS, ["AUDITPRACTICE_READ"])
    expect(groups.flatMap(g => g.sections.map(s => s.id))).toEqual(["overview", "auditors", "received", "shared", "requests", "pack", "engagements"])
  })

  it("Auditor Practice shows its sections only with the firm permission", () => {
    expect(visibleGroups(AUDITOR_PRACTICE_SECTIONS, [])).toEqual([])
    const groups = visibleGroups(AUDITOR_PRACTICE_SECTIONS, ["AUDITPRACTICE_READ"])
    expect(groups.flatMap(g => g.sections.map(s => s.id))).toEqual(["engagements", "clients", "methodology", "quality", "inspection", "firm"])
  })

  it("opens the business screen at /external-audit", () => {
    at("/external-audit")
    expect(screen.getByText("Your auditors screen (overview)")).toBeTruthy()
    cleanup()
    at("/external-audit/requests")
    expect(screen.getByText("Your auditors screen (requests)")).toBeTruthy()
  })

  it("opens a firm section at /auditor-practice", () => {
    auth.permissions = ["AUDITPRACTICE_READ"]
    at("/auditor-practice/clients")
    expect(screen.getByText("Firm clients screen")).toBeTruthy()
  })

  it("sends old /external-audit/<firm section> links to Auditor Practice", () => {
    auth.permissions = ["AUDITPRACTICE_READ"]
    at("/external-audit/methodology")
    expect(screen.getByText("Firm methodology screen")).toBeTruthy()
  })

  it("keeps the business's own Engagements section in External Audit", () => {
    auth.permissions = ["AUDITPRACTICE_READ"]
    at("/external-audit/engagements")
    expect(screen.queryByText("Firm engagements screen")).toBeNull()
  })

  it("keeps old /audit-practice links working", () => {
    auth.permissions = ["AUDITPRACTICE_READ"]
    at("/audit-practice/methodology")
    expect(screen.getByText("Firm methodology screen")).toBeTruthy()
    cleanup()
    at("/audit-practice")
    expect(screen.getByText("Firm engagements screen")).toBeTruthy()
  })
})

import { sectionsForPath, AUDITOR_PRACTICE_SECTIONS } from "../../navigation/moduleSections"
describe("sidebar menus for the two audit modules", () => {
  it("finds the Auditor Practice menu for every one of its pages, so the sidebar shows its sections", () => {
    for (const g of AUDITOR_PRACTICE_SECTIONS.groups) for (const s of g.sections) expect(sectionsForPath(`/auditor-practice/${s.id}`)).toBe(AUDITOR_PRACTICE_SECTIONS)
    expect(sectionsForPath("/auditor-practice")).toBe(AUDITOR_PRACTICE_SECTIONS)
  })
  it("keeps External Audit and Auditor Practice menus apart", () => {
    expect(sectionsForPath("/external-audit/overview")?.moduleKey).toBe("externalaudit")
    expect(sectionsForPath("/auditor-practice/clients")?.moduleKey).toBe("auditpractice")
  })
})
