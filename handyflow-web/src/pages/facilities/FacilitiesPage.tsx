// src/pages/facilities/FacilitiesPage.tsx
//
// Internal Facilities module. Sections are routes (/facilities/:section), registered in
// navigation/moduleSections.ts (FACILITIES_SECTIONS). The backend is /api/v1/facilities (see api/facilities.api.ts).
import { SectionedModulePage } from '../../components/shell/SectionedModulePage'
import { FACILITIES_SECTIONS } from '../../navigation/moduleSections'
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const FacilitiesDashboard = lazyPage(() => import("./FacilitiesDashboard"), "default")
const ActionCentreTab = lazyPage(() => import("./ActionCentreTab"), "default")
const WorkOrdersTab = lazyPage(() => import("./WorkOrdersTab"), "default")
const SitesTab = lazyPage(() => import("./SitesTab"), "default")
const AssetsTab = lazyPage(() => import("./AssetsTab"), "default")
const ComplianceTab = lazyPage(() => import("./ComplianceTab"), "default")
const StockTab = lazyPage(() => import("./StockTab"), "default")
const PurchaseOrdersTab = lazyPage(() => import("./PurchaseOrdersTab"), "default")
const VendorsTab = lazyPage(() => import("./VendorsTab"), "default")
const TechniciansTab = lazyPage(() => import("./TechniciansTab"), "default")
const ReportsTab = lazyPage(() => import("./ReportsTab"), "default")
const StoresTab = lazyPage(() => import("./StoresTab"), "default")
const VendorInvoicesTab = lazyPage(() => import("./VendorInvoicesTab"), "default")
const InspectionSchedulesTab = lazyPage(() => import("./InspectionSchedulesTab"), "default")
const InspectionsTab = lazyPage(() => import("./InspectionsTab"), "default")
const CorrectiveActionsTab = lazyPage(() => import("./CorrectiveActionsTab"), "default")
const PlannedMaintenanceTab = lazyPage(() => import("./PlannedMaintenanceTab"), "default")

export function FacilitiesPage() {
  return (
    <SectionedModulePage config={FACILITIES_SECTIONS} render={(id, goTo) => {
      switch (id) {
        case 'dashboard':       return <FacilitiesDashboard onNavigate={goTo} />
        case 'action-centre':   return <ActionCentreTab onNavigate={goTo} />
        case 'work-orders':     return <WorkOrdersTab />
        case 'inspections':     return <InspectionsTab />
        case 'corrective-actions': return <CorrectiveActionsTab onOpenWorkOrder={wo => goTo(`work-orders?wo=${wo}`)} />
        case 'ppm':             return <PlannedMaintenanceTab />
        case 'sites':           return <SitesTab />
        case 'assets':          return <AssetsTab />
        case 'compliance':      return <ComplianceTab />
        case 'stock':           return <StockTab />
        case 'purchase-orders': return <PurchaseOrdersTab />
        case 'vendors':        return <VendorsTab />
        case 'technicians':    return <TechniciansTab />
        case 'vendor-invoices': return <VendorInvoicesTab />
        case 'stores':         return <StoresTab />
        case 'reports':        return <ReportsTab />
        case 'inspection-schedules': return <InspectionSchedulesTab />
        default:                return null
      }
    }} />
  )
}
