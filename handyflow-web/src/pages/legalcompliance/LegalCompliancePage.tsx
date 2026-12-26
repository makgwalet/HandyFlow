// src/pages/legalcompliance/LegalCompliancePage.tsx
//
// Legal & Compliance. Each screen is a route-based sidebar section
// (LEGAL_COMPLIANCE_SECTIONS in navigation/moduleSections.ts), like Contracting
// and Fuel. The section ids are also what the backend sends as `tab` in the
// executive overview's indicators and attention items, so they must stay in
// step with that menu.
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { LEGAL_COMPLIANCE_SECTIONS } from "../../navigation/moduleSections"
import { usePermission } from "../../hooks/usePermission"
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const LegalComplianceDashboard = lazyPage(() => import("./LegalComplianceDashboard"), "default")
const ObligationsTab = lazyPage(() => import("./ObligationsTab"), "default")
const RegulatoryRegisterTab = lazyPage(() => import("./RegulatoryRegisterTab"), "default")
const ApplicabilityTab = lazyPage(() => import("./ApplicabilityTab"), "default")
const RegulatoryChangesTab = lazyPage(() => import("./RegulatoryChangesTab"), "default")
const RiskRegisterTab = lazyPage(() => import("./RiskRegisterTab"), "default")
const ControlsTab = lazyPage(() => import("./ControlsTab"), "default")
const ControlTestsTab = lazyPage(() => import("./ControlTestsTab"), "default")
const FindingsTab = lazyPage(() => import("./FindingsTab"), "default")
const AuditsTab = lazyPage(() => import("./AuditsTab"), "default")
const CapaTab = lazyPage(() => import("./CapaTab"), "default")
const PoliciesTab = lazyPage(() => import("./PoliciesTab"), "default")
const AttestationsTab = lazyPage(() => import("./AttestationsTab"), "default")
const IncidentsTab = lazyPage(() => import("./IncidentsTab"), "default")
const PrivacyTab = lazyPage(() => import("./PrivacyTab"), "default")
const FicaTab = lazyPage(() => import("./FicaTab"), "default")
const ThirdPartiesTab = lazyPage(() => import("./ThirdPartiesTab"), "default")
const LicencesTab = lazyPage(() => import("./LicencesTab"), "default")
const CommitteesTab = lazyPage(() => import("./CommitteesTab"), "default")
const EthicsTab = lazyPage(() => import("./EthicsTab"), "default")
const ExecutiveTab = lazyPage(() => import("./ExecutiveTab"), "default")
const ReportsTab = lazyPage(() => import("./ReportsTab"), "default")
const ProvidersTab = lazyPage(() => import("./ProvidersTab"), "default")
const ContinuityTab = lazyPage(() => import("./ContinuityTab"), "default")
const EsgTab = lazyPage(() => import("./EsgTab"), "default")
const MonitoringTab = lazyPage(() => import("./MonitoringTab"), "default")
const EcosystemTab = lazyPage(() => import("./EcosystemTab"), "default")
const LitigationTab = lazyPage(() => import("./LitigationTab"), "default")
const PopiaTab = lazyPage(() => import("./PopiaTab"), "default")
const DsarTab = lazyPage(() => import("./DsarTab"), "default")
const CalendarTab = lazyPage(() => import("./CalendarTab"), "default")
const DeclarationCampaignsTab = lazyPage(() => import("./DeclarationCampaignsTab"), "default")
const WrittenResolutionsTab = lazyPage(() => import("./WrittenResolutionsTab"), "default")

export function LegalCompliancePage() {
  // FICA is restricted (escalations must not be visible to people who do not need them) and applies only to accountable institutions.
  const hasFica = usePermission("LEGALCOMPLIANCE_FICA_MANAGE")
  const hasAdmin = usePermission("LEGALCOMPLIANCE_ADMIN")
  // Provider tools are for consultancies (and for administrators, who also manage which providers may see their own organisation).
  const hasProviderManage = usePermission("LEGALCOMPLIANCE_PROVIDER_MANAGE")
  const hasProviderConsult = usePermission("LEGALCOMPLIANCE_PROVIDER_CONSULT")
  const showProviders = hasProviderManage || hasProviderConsult || hasAdmin
  const showFica = hasFica || hasAdmin
  // "Across HandyFlow" shows other modules' compliance counts; it follows the same permission as its menu entry.
  const hasManage = usePermission("LEGALCOMPLIANCE_MANAGE")
  const showEcosystem = hasManage || hasAdmin

  return (
    <SectionedModulePage
      config={LEGAL_COMPLIANCE_SECTIONS}
      subtitle="Regulatory library, risks and controls, audits, policies, privacy, third parties, licences, ethics, FICA, continuity and ESG."
      render={(id, goTo) => {
        switch (id) {
          case "dashboard":     return <LegalComplianceDashboard onNavigate={goTo} />
          case "executive":     return <ExecutiveTab onNavigate={goTo} />
          case "reports":       return <ReportsTab />
          case "providers":     return showProviders ? <ProvidersTab /> : null
          case "continuity":    return <ContinuityTab />
          case "esg":           return <EsgTab />
          case "regulatory":    return <RegulatoryRegisterTab />
          case "applicability": return <ApplicabilityTab />
          case "changes":       return <RegulatoryChangesTab />
          case "monitoring":    return <MonitoringTab />
          case "risks":         return <RiskRegisterTab />
          case "controls":      return <ControlsTab />
          case "testing":       return <ControlTestsTab />
          case "findings":      return <FindingsTab />
          case "audits":        return <AuditsTab />
          case "capa":          return <CapaTab />
          case "policies":      return <PoliciesTab />
          case "attestations":  return <AttestationsTab />
          case "declarations":  return <DeclarationCampaignsTab />
          case "incidents":     return <IncidentsTab />
          case "privacy":       return <PrivacyTab />
          case "thirdparties":  return <ThirdPartiesTab />
          case "licences":      return <LicencesTab />
          case "committees":    return <CommitteesTab />
          case "written-resolutions":  return <WrittenResolutionsTab />
          case "ethics":        return <EthicsTab />
          case "ecosystem":     return showEcosystem ? <EcosystemTab /> : null
          case "fica":          return showFica ? <FicaTab /> : null
          case "obligations":   return <ObligationsTab />
          case "litigation":    return <LitigationTab />
          case "popia":         return <PopiaTab />
          case "dsar":          return <DsarTab />
          case "calendar":      return <CalendarTab />
          default:              return null
        }
      }}
    />
  )
}
