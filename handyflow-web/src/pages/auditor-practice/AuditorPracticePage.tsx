// Auditor Practice: the audit firm's own workspace (clients, engagements, methodology, quality, firm profile).
// The business being audited uses External Audit instead.
import { Navigate, useParams } from "react-router-dom"
import ClientsTab from "../auditpractice/ClientsTab"
import FirmTab from "../auditpractice/FirmTab"
import EngagementsTab from "../auditpractice/EngagementsTab"
import MethodologyTab from "../auditpractice/MethodologyTab"
import QualityTab from "../auditpractice/QualityTab"
import InspectionTab from "../auditpractice/InspectionTab"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { AUDITOR_PRACTICE_SECTIONS } from "../../navigation/moduleSections"

export default function AuditorPracticePage() {
  return (
    <SectionedModulePage config={AUDITOR_PRACTICE_SECTIONS}
      subtitle="Audit firm workspace"
      render={(id) => {
        switch (id) {
          case "clients": return <ClientsTab />
          case "methodology": return <MethodologyTab />
          case "quality": return <QualityTab />
          case "inspection": return <InspectionTab />
          case "firm": return <FirmTab />
          default: return <EngagementsTab />
        }
      }} />
  )
}

const FIRM_SECTIONS = ["engagements", "clients", "methodology", "quality", "inspection", "firm"]
/** "engagements" is also a section of External Audit (the business's own audit engagements), so there it stays where it is. */
const MOVED_FROM_EXTERNAL_AUDIT = FIRM_SECTIONS.filter(s => s !== "engagements")

/** The firm workspace lived at /audit-practice, then under /external-audit; old links and bookmarks go to the same section here. */
export function AuditPracticeRedirect() {
  const { section } = useParams<{ section?: string }>()
  return <Navigate replace to={`/auditor-practice/${section ?? "engagements"}`} />
}

/** /external-audit/<firm section> was the firm workspace; send those links to Auditor Practice. Other sections stay in External Audit. */
export function ExternalAuditFirmSectionRedirect({ section, children }: { section?: string; children: React.ReactNode }) {
  if (section && MOVED_FROM_EXTERNAL_AUDIT.includes(section)) return <Navigate replace to={`/auditor-practice/${section}`} />
  return <>{children}</>
}
