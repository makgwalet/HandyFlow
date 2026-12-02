// External Audit: where the business invites its external auditors, sets up engagements, answers evidence requests and queries,
// and builds the audit pack. All of it was built as one section (AuditorAccessSection) that no page ever showed; this page shows it.
import { AuditorAccessSection } from "../settings/AuditorAccessSection"

export default function ExternalAuditPage() {
  return (
    <div style={{ padding: 24, maxWidth: 1100 }}>
      <AuditorAccessSection />
    </div>
  )
}
