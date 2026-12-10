// External Audit: one module for both sides of an audit.
//  - "Your auditors": the business being audited invites its auditors, answers evidence requests and queries, and builds the audit pack.
//  - "Audit firm": the firm's own workspace (clients, engagements, methodology, firm profile). Shown only with AUDITPRACTICE_READ.
import { Navigate, useParams } from "react-router-dom"
import { AuditorAccessSection } from "../settings/AuditorAccessSection"
import ClientsTab from "../auditpractice/ClientsTab"
import FirmTab from "../auditpractice/FirmTab"
import EngagementsTab from "../auditpractice/EngagementsTab"
import MethodologyTab from "../auditpractice/MethodologyTab"
import QualityTab from "../auditpractice/QualityTab"
import InspectionTab from "../auditpractice/InspectionTab"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { EXTERNAL_AUDIT_SECTIONS } from "../../navigation/moduleSections"

export default function ExternalAuditPage() {
  return (
    <SectionedModulePage config={EXTERNAL_AUDIT_SECTIONS}
      subtitle="Your auditors · Audit firm workspace"
      render={(id) => {
        switch (id) {
          case "engagements": return <EngagementsTab />
          case "clients": return <ClientsTab />
          case "methodology": return <MethodologyTab />
          case "quality": return <QualityTab />
          case "inspection": return <InspectionTab />
          case "firm": return <FirmTab />
          default: return <AuditorAccessSection />
        }
      }} />
  )
}

/** The firm workspace used to live at /audit-practice; old links and bookmarks go to the same section here. */
export function AuditPracticeRedirect() {
  const { section } = useParams<{ section?: string }>()
  return <Navigate replace to={`/external-audit/${section ?? "engagements"}`} />
}
