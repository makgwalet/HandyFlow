// External Audit: for the business being audited. It invites its auditors, links its audit firm, answers evidence
// requests and queries, and builds the audit pack. The audit firm's own workspace is Auditor Practice.
import { useParams } from "react-router-dom"
import { AuditorAccessSection } from "../settings/AuditorAccessSection"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { EXTERNAL_AUDIT_SECTIONS } from "../../navigation/moduleSections"
import { ExternalAuditFirmSectionRedirect } from "../auditor-practice/AuditorPracticePage"

export default function ExternalAuditPage() {
  const { section } = useParams<{ section?: string }>()
  return (
    <ExternalAuditFirmSectionRedirect section={section}>
      <SectionedModulePage config={EXTERNAL_AUDIT_SECTIONS}
        subtitle="Your auditors and audit firm"
        render={(id) => <AuditorAccessSection view={id === "auditors" || id === "received" || id === "shared" || id === "requests" || id === "pack" || id === "engagements" ? id : "overview"} />} />
    </ExternalAuditFirmSectionRedirect>
  )
}
