import { Navigate, useParams } from "react-router-dom"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { INSURANCE_SECTIONS } from "../../navigation/moduleSections"
import ApprovalsTab from "./ApprovalsTab"
import CertificatesTab from "./CertificatesTab"
import ClaimsTab from "./ClaimsTab"
import CoverGapTab from "./CoverGapTab"
import OverviewTab from "./OverviewTab"
import PoliciesTab from "./PoliciesTab"
import PremiumsTab from "./PremiumsTab"
import ReviewsTab from "./ReviewsTab"
import SettingsTab from "./SettingsTab"

export function InsurancePage() {
  return (
    <SectionedModulePage config={INSURANCE_SECTIONS} render={id => {
      switch (id) {
        case "overview": return <OverviewTab />
        case "claims": return <ClaimsTab />
        case "approvals": return <ApprovalsTab />
        case "certificates": return <CertificatesTab />
        case "gaps": return <CoverGapTab />
        case "premiums": return <PremiumsTab />
        case "reviews": return <ReviewsTab />
        case "settings": return <SettingsTab />
        case "policies": return <PoliciesTab />
        default:         return null
      }
    }} />
  )
}

/** Notification links point at /insurance/policies/{id}; send them to the list with that policy opened. */
export function PolicyRedirect() {
  const { policyId } = useParams<{ policyId: string }>()
  return <Navigate replace to={`/insurance/policies?open=${encodeURIComponent(policyId ?? "")}`} />
}
