// src/pages/security/SecurityPage.tsx
import type { ReactNode } from "react"
import { Navigate, useNavigate, useParams } from "react-router-dom"
import { Part } from "../../components/ui/ErrorBoundary"
import { PageHeader } from "../../components/ui/PageHeader"
import MySiteScopeBanner from "./MySiteScopeBanner"
import {
  SECURITY_SECTIONS, SECURITY_SECTION_ALIASES, findSection,
} from "../../navigation/moduleSections"
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const SecurityDashboard = lazyPage(() => import("./SecurityDashboard"), "default")
const GuardsTab = lazyPage(() => import("./GuardsTab"), "default")
const SitesTab = lazyPage(() => import("./SitesTab"), "default")
const PostOrdersTab = lazyPage(() => import("./PostOrdersTab"), "default")
const GateAccessTab = lazyPage(() => import("./GateAccessTab"), "default")
const PatrolRoutesTab = lazyPage(() => import("./PatrolRoutesTab"), "default")
const RotationPatternsTab = lazyPage(() => import("./RotationPatternsTab"), "default")
const ShiftSwapsTab = lazyPage(() => import("./ShiftSwapsTab"), "default")
const GuardScreeningTab = lazyPage(() => import("./GuardScreeningTab"), "default")
const ComplaintsTab = lazyPage(() => import("./ComplaintsTab"), "default")
const RiskRulesTab = lazyPage(() => import("./RiskRulesTab"), "default")
const ShiftsTab = lazyPage(() => import("./ShiftsTab"), "default")
const SchedulerTab = lazyPage(() => import("./SchedulerTab"), "default")
const PatrolsTab = lazyPage(() => import("./PatrolsTab"), "default")
const CheckpointsTab = lazyPage(() => import("./CheckpointsTab"), "default")
const GateDashboardTab = lazyPage(() => import("./GateDashboardTab"), "default")
const CoverageTab = lazyPage(() => import("./CoverageTab"), "default")
const IncidentsTab = lazyPage(() => import("./IncidentsTab"), "default")
const LiveMapTab = lazyPage(() => import("./LiveMapTab"), "default")
const ArmouryTab = lazyPage(() => import("./ArmouryTab"), "default")
const ControlRoomTab = lazyPage(() => import("./ControlRoomTab"), "default")
const DeviceSessionsTab = lazyPage(() => import("./DeviceSessionsTab"), "default")
const CctvTab = lazyPage(() => import("./CctvTab"), "default")
const ReportsTab = lazyPage(() => import("./ReportsTab"), "default")
const CloseProtectionTab = lazyPage(() => import("./CloseProtectionTab"), "default")
const PayrollTab = lazyPage(() => import("./PayrollTab"), "default")
const BranchesTab = lazyPage(() => import("./BranchesTab"), "default")
const PublicApiTab = lazyPage(() => import("./PublicApiTab"), "default")
const AccessLogTab = lazyPage(() => import("./AccessLogTab"), "default")
const InvoiceDraftsTab = lazyPage(() => import("./InvoiceDraftsTab"), "default")
const SlaTab = lazyPage(() => import("./SlaTab"), "default")
const SiteAccessOverviewTab = lazyPage(() => import("./SiteAccessOverviewTab"), "default")

/**
 * Security module. Each section is a route (/security/:section), with
 * navigation in the sidebar (see navigation/moduleSections.ts). This replaces
 * the previous three-level in-page tab strips, which needed a horizontal
 * scrollbar and could not be deep-linked.
 */
export function SecurityPage() {
  const { section: rawSection } = useParams<{ section?: string }>()
  const navigate = useNavigate()
  const base = SECURITY_SECTIONS.basePath

  const sectionId = rawSection ? (SECURITY_SECTION_ALIASES[rawSection] ?? rawSection) : undefined
  const found = findSection(SECURITY_SECTIONS, sectionId)
  if (!found || sectionId !== rawSection) {
    // Bare /security, a renamed id, or an unknown one: land on a real section.
    return <Navigate replace to={`${base}/${found ? found.section.id : SECURITY_SECTIONS.defaultSection}`} />
  }
  const { section, group } = found
  const goTo = (id: string) => navigate(`${base}/${id}`)

  const content: Record<string, ReactNode> = {
    "dashboard":         <SecurityDashboard onNavigate={goTo} />,
    "control-room":      <ControlRoomTab />,
    "live":              <LiveMapTab />,
    "shifts":            <ShiftsTab />,
    "scheduler":         <SchedulerTab />,
    "coverage":          <CoverageTab />,
    "patrols":           <PatrolsTab />,
    "checkpoints":       <CheckpointsTab />,
    "gate-dashboard":    <GateDashboardTab />,
    "incidents":         <IncidentsTab />,
    "sla":               <SlaTab />,
    "patrol-routes":     <PatrolRoutesTab />,
    "post-orders":       <PostOrdersTab />,
    "gate-access":       <GateAccessTab />,
    "guards":            <GuardsTab />,
    "guard-screening":   <GuardScreeningTab />,
    "complaints":        <ComplaintsTab />,
    "risk-rules":        <RiskRulesTab />,
    "rotation-patterns": <RotationPatternsTab />,
    "shift-swaps":       <ShiftSwapsTab />,
    "payroll":           <PayrollTab />,
    "sites":             <SitesTab />,
    "branches":          <BranchesTab />,
    "armoury":           <ArmouryTab />,
    "cctv":              <CctvTab />,
    "sessions":          <DeviceSessionsTab />,
    "close-protection":  <CloseProtectionTab />,
    "reports":           <ReportsTab />,
    "public-api":        <PublicApiTab />,
    "access-log":        <AccessLogTab />,
    "site-access":       <SiteAccessOverviewTab />,
    "invoice-drafts":    <InvoiceDraftsTab />,
  }

  return (
    <div>
      <PageHeader
        title={section.label}
        icon={section.icon}
        breadcrumbs={[
          { label: SECURITY_SECTIONS.title, to: `${base}/${SECURITY_SECTIONS.defaultSection}` },
          { label: group.label },
          { label: section.label },
        ]}
      />
      <MySiteScopeBanner />
      {/* key: remount on section change so each section starts fresh, as it
          did when it was a conditionally rendered tab. */}
      <div key={section.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 14, padding: 24 }}>
        <Part name={section.label} shape="rows">{content[section.id]}</Part>
      </div>
    </div>
  )
}
