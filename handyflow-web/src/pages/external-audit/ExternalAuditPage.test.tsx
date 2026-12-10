// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import ExternalAuditPage, { AuditPracticeRedirect } from "./ExternalAuditPage"
import { EXTERNAL_AUDIT_SECTIONS, visibleGroups } from "../../navigation/moduleSections"

const auth = vi.hoisted(() => ({ permissions: [] as string[] }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { permissions: auth.permissions } }) }))
vi.mock("../../store/fuelNav.store", () => ({ useFuelNavStore: (sel: any) => sel({ divisions: null }) }))
vi.mock("../settings/AuditorAccessSection", () => ({ AuditorAccessSection: () => <div>Your auditors screen</div> }))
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
      <Route path="/audit-practice/:section?" element={<AuditPracticeRedirect />} />
    </Routes>
  </MemoryRouter>)

describe("External Audit, one module", () => {
  beforeEach(() => { auth.permissions = [] })
  afterEach(() => cleanup())

  it("shows only the business side to someone with no firm permission", () => {
    const groups = visibleGroups(EXTERNAL_AUDIT_SECTIONS, [])
    expect(groups.map(g => g.label)).toEqual(["Your auditors"])
  })

  it("shows both sides to someone who can read the firm workspace", () => {
    const groups = visibleGroups(EXTERNAL_AUDIT_SECTIONS, ["AUDITPRACTICE_READ"])
    expect(groups.map(g => g.label)).toEqual(["Your auditors", "Audit firm"])
    expect(groups[1].sections.map(s => s.id)).toEqual(["engagements", "clients", "methodology", "quality", "inspection", "firm"])
  })

  it("opens on the business side by default", () => {
    at("/external-audit")
    expect(screen.getByText("Your auditors screen")).toBeTruthy()
  })

  it("opens a firm section for someone with the permission", () => {
    auth.permissions = ["AUDITPRACTICE_READ"]
    at("/external-audit/clients")
    expect(screen.getByText("Firm clients screen")).toBeTruthy()
  })

  it("sends someone without the permission from a firm section to the default", () => {
    at("/external-audit/engagements")
    expect(screen.getByText("Your auditors screen")).toBeTruthy()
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
