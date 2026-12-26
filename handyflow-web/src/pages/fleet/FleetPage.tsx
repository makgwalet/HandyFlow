// src/pages/fleet/FleetPage.tsx
//
// Sections are routes (/fleet/:section) with navigation in the sidebar
// (see navigation/moduleSections.ts and components/shell/SectionedModulePage).
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { FLEET_SECTIONS } from "../../navigation/moduleSections"
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const FleetDashboard = lazyPage(() => import("./FleetDashboard"), "default")
const VehiclesTab = lazyPage(() => import("./VehiclesTab"), "default")
const MaintenanceBoard = lazyPage(() => import("./MaintenanceBoard"), "default")
const FuelEnergyBoard = lazyPage(() => import("./FuelEnergyBoard"), "default")
const ReportsTab = lazyPage(() => import("./ReportsTab"), "default")
const TripsTab = lazyPage(() => import("./TripsTab"), "default")
const ServicesTab = lazyPage(() => import("./ServicesTab"), "default")
const FuelTab = lazyPage(() => import("./FuelTab"), "default")
const ComplianceTab = lazyPage(() => import("./ComplianceTab"), "default")
const DriversTab = lazyPage(() => import("./DriversTab"), "default")
const EquipmentTab = lazyPage(() => import("./EquipmentTab"), "default")
const AccidentsTab = lazyPage(() => import("./AccidentsTab"), "default")
const FinesTab = lazyPage(() => import("./FinesTab"), "default")
const FleetImport = lazyPage(() => import("./FleetImport"), "default")
const DefectsTab = lazyPage(() => import("./DefectsTab"), "default")
const InspectionsTab = lazyPage(() => import("./InspectionsTab"), "default")
const WorkOrdersTab = lazyPage(() => import("./WorkOrdersTab"), "default")
const TyresBatteriesTab = lazyPage(() => import("./TyresBatteriesTab"), "default")
const FuelAnalyticsTab = lazyPage(() => import("./FuelAnalyticsTab"), "default")
const AlertsTab = lazyPage(() => import("./AlertsTab"), "default")
const LiveMapTab = lazyPage(() => import("./LiveMapTab"), "default")
const GeofencesTab = lazyPage(() => import("./GeofencesTab"), "default")
const TrackingSetupTab = lazyPage(() => import("./TrackingSetupTab"), "default")

export function FleetPage() {
  return (
    <SectionedModulePage config={FLEET_SECTIONS} render={(id, goTo) => {
      switch (id) {
        case "dashboard":  return <FleetDashboard onNavigate={goTo} />
        case "vehicles":   return <VehiclesTab />
        case "fleet-list": return <VehiclesTab />   // the old Fleet List address, kept so saved links still open the one Vehicles screen
        case "maintenance": return <MaintenanceBoard onNavigate={goTo} />
        case "fuel-energy": return <FuelEnergyBoard onNavigate={goTo} />
        case "reports":    return <ReportsTab />
        case "drivers":    return <DriversTab />
        case "equipment":  return <EquipmentTab />
        case "trips":      return <TripsTab />
        case "services":   return <ServicesTab />
        case "fuel":       return <FuelTab />
        case "compliance": return <ComplianceTab />
        case "accidents":  return <AccidentsTab />
        case "fines":      return <FinesTab />
        case "import":     return <FleetImport />
        case "defects":    return <DefectsTab />
        case "inspections": return <InspectionsTab />
        case "workshop":   return <WorkOrdersTab />
        case "tyres":      return <TyresBatteriesTab />
        case "fuel-analytics": return <FuelAnalyticsTab />
        case "alerts":     return <AlertsTab onNavigate={goTo} />
        case "live-map":   return <LiveMapTab onNavigate={goTo} />
        case "geofences":  return <GeofencesTab />
        case "tracking-setup": return <TrackingSetupTab />
        case "driver-scores": return <DriversTab />
        default:           return null
      }
    }} />
  )
}
