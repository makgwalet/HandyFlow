// src/pages/property/PropertyPage.tsx
//
// Sections are routes (/property/:section) with navigation in the sidebar (see navigation/moduleSections.ts and
// components/shell/SectionedModulePage). The Dashboard hands a filter or lease id to Leases and Payments through the URL
// (/property/leases?filter=EXPIRING_SOON, /property/payments?lease=<id>), so it survives refresh and can be shared.
// PR-6 adds Billing run, Tenant accounts (?lease=<id>), Arrears, Deposits, Notices and Settings.
import { useNavigate, useSearchParams } from "react-router-dom"
import PropertyDashboard  from "./PropertyDashboard"
import PropertiesTab      from "./PropertiesTab"
import LeasesTab          from "./LeasesTab"
import PaymentsTab        from "./PaymentsTab"
import InspectionsTab     from "./InspectionsTab"
import BillingTab         from "./BillingTab"
import LedgerTab          from "./LedgerTab"
import ArrearsTab         from "./ArrearsTab"
import DepositsTab        from "./DepositsTab"
import NoticesTab         from "./NoticesTab"
import MaintenanceTab     from "./MaintenanceTab"
import GovernanceTab      from "./GovernanceTab"
import CollectionsTab     from "./CollectionsTab"
import CommercialTab      from "./CommercialTab"
import OwnersTab          from "./OwnersTab"
import AccessTab          from "./AccessTab"
import PropertySettingsTab from "./PropertySettingsTab"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { PROPERTY_SECTIONS } from "../../navigation/moduleSections"

export function PropertyPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const leasesFilter    = searchParams.get("filter") ?? undefined
  const paymentsLeaseId = searchParams.get("lease")  ?? undefined

  const navigateFromDashboard = (id: string, payload?: { leasesFilter?: string; paymentsLeaseId?: string }) => {
    const q = new URLSearchParams()
    if (id === "leases"   && payload?.leasesFilter)    q.set("filter", payload.leasesFilter)
    if (id === "payments" && payload?.paymentsLeaseId) q.set("lease",  payload.paymentsLeaseId)
    const qs = q.toString()
    navigate(`${PROPERTY_SECTIONS.basePath}/${id}${qs ? `?${qs}` : ""}`)
  }

  return (
    <SectionedModulePage config={PROPERTY_SECTIONS}
      subtitle="Portfolio management · Leases · Rent billing · Deposits · Notices"
      render={id => {
        switch (id) {
          case "dashboard":   return <PropertyDashboard onNavigate={navigateFromDashboard} />
          case "properties":  return <PropertiesTab />
          case "leases":      return <LeasesTab key={leasesFilter ?? "all"} initialFilter={leasesFilter} />
          case "payments":    return <PaymentsTab key={paymentsLeaseId ?? "all"} initialLeaseId={paymentsLeaseId} />
          case "inspections": return <InspectionsTab />
          case "billing":     return <BillingTab />
          case "ledger":      return <LedgerTab key={paymentsLeaseId ?? "none"} initialLeaseId={paymentsLeaseId} />
          case "arrears":     return <ArrearsTab onOpenLease={leaseId => navigate(`${PROPERTY_SECTIONS.basePath}/ledger?lease=${leaseId}`)} />
          case "deposits":    return <DepositsTab />
          case "notices":     return <NoticesTab />
          case "maintenance": return <MaintenanceTab />
          case "bank":        return <CollectionsTab part="bank" />
          case "debit":       return <CollectionsTab part="debit" />
          case "screening":   return <CollectionsTab part="screening" />
          case "commercial":  return <CommercialTab part="commercial" />
          case "late":        return <CommercialTab part="late" />
          case "owners":      return <OwnersTab part="owners" />
          case "ownerstatements": return <OwnersTab part="statements" />
          case "trust":       return <OwnersTab part="trust" />
          case "access":      return <AccessTab />
          case "approvals":   return <GovernanceTab part="approvals" />
          case "rules":       return <GovernanceTab part="rules" />
          case "privacy":     return <GovernanceTab part="privacy" />
          case "settings":    return <PropertySettingsTab />
          default:            return null
        }
      }} />
  )
}
