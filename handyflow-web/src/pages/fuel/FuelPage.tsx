// src/pages/fuel/FuelPage.tsx
//
// Sections are routes (/fuel/:section) with navigation in the sidebar (see
// navigation/moduleSections.ts). "Cost & Margin" requires FUEL_MARGIN_READ:
// the sidebar hides it and SectionedModulePage redirects away from it without
// the permission, mirroring (not replacing) the server-side check.
import { useEffect } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useFuelNavStore } from "../../store/fuelNav.store"
import type { Profile } from "./setupOps"
import { Link } from "react-router-dom"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { FUEL_SECTIONS } from "../../navigation/moduleSections"
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const FuelDashboard = lazyPage(() => import("./FuelDashboard"), "default")
const TanksTab = lazyPage(() => import("./TanksTab"), "default")
const ReceiptsTab = lazyPage(() => import("./ReceiptsTab"), "default")
const DispatchesTab = lazyPage(() => import("./DispatchesTab"), "default")
const DeliveriesTab = lazyPage(() => import("./DeliveriesTab"), "default")
const SuppliersTab = lazyPage(() => import("./SuppliersTab"), "default")
const MarginTab = lazyPage(() => import("./MarginTab"), "default")
const CustomersTab = lazyPage(() => import("./CustomersTab"), "default")
const OrdersTab = lazyPage(() => import("./OrdersTab"), "default")
const InvoicingTab = lazyPage(() => import("./InvoicingTab"), "default")
const PlanningTab = lazyPage(() => import("./PlanningTab"), "default")
const DriverTab = lazyPage(() => import("./DriverTab"), "default")
const StockTab = lazyPage(() => import("./StockTab"), "default")
const PricingTab = lazyPage(() => import("./PricingTab"), "default")
const ComplianceTab = lazyPage(() => import("./ComplianceTab"), "default")
const PurchaseOrdersTab = lazyPage(() => import("./PurchaseOrdersTab"), "default")
const OverviewTab = lazyPage(() => import("./OverviewTab"), "default")
const ForecourtTab = lazyPage(() => import("./ForecourtTab"), "default")
const TruckStopTab = lazyPage(() => import("./TruckStopTab"), "default")
const EnquiriesTab = lazyPage(() => import("./EnquiriesTab"), "default")
const SupplierInvoicesTab = lazyPage(() => import("./SupplierInvoicesTab"), "default")
const CostToServeTab = lazyPage(() => import("./CostToServeTab"), "default")
const LandedCostTab = lazyPage(() => import("./LandedCostTab"), "default")
const ReturnedFuelTab = lazyPage(() => import("./ReturnedFuelTab"), "default")
const ContractsTab = lazyPage(() => import("./ContractsTab"), "default")
const StaysTab = lazyPage(() => import("./StaysTab"), "default")
const GroupReportTab = lazyPage(() => import("./GroupReportTab"), "default")
const DivisionSalesTab = lazyPage(() => import("./DivisionSalesTab"), "default")
const FleetMapTab = lazyPage(() => import("./FleetMapTab"), "default")
const CompartmentsTab = lazyPage(() => import("./CompartmentsTab"), "default")
const AutomationTab = lazyPage(() => import("./AutomationTab"), "default")
const SettingsTab = lazyPage(() => import("./SettingsTab"), "default")
const VariancesTab = lazyPage(() => import("./VariancesTab"), "default")
const SetupTab = lazyPage(() => import("./SetupTab"), "default")
const AccessLimitsTab = lazyPage(() => import("./AccessLimitsTab"), "default")
const TabsTab = lazyPage(() => import("./TabsTab"), "default")
const StatementsTab = lazyPage(() => import("./StatementsTab"), "default")
const ImportsTab = lazyPage(() => import("./ImportsTab"), "default")
const StayRequestsTab = lazyPage(() => import("./StayRequestsTab"), "default")
const GaugeImportsTab = lazyPage(() => import("./GaugeImportsTab"), "default")
const LegalEntitiesTab = lazyPage(() => import("./LegalEntitiesTab"), "default")
const EligibilityTab = lazyPage(() => import("./EligibilityTab"), "default")
const OperationsPolicyTab = lazyPage(() => import("./OperationsPolicyTab"), "default")

/** Loads which divisions are active so the sidebar can hide the rest. A failed load leaves everything visible (the server still enforces). */
function useFuelDivisions() {
  const setDivisions = useFuelNavStore(s => s.setDivisions)
  const q = useQuery<Profile>({ queryKey: ["fuel-profile"], queryFn: async () => { const r: any = await apiClient.get("/api/v1/fuel/operating-profile"); return r.data?.data ?? r.data }, retry: false })
  useEffect(() => { if (q.data) setDivisions(q.data.activeDivisions) }, [q.data, setDivisions])
  useEffect(() => () => setDivisions(null), [setDivisions])
  return q.data
}

function SetupBanner() {
  return (
    <div role="status" style={{ padding: "10px 14px", marginBottom: 12, borderRadius: 8, background: "var(--hf-warning-bg)", color: "var(--hf-warning-text)", fontSize: 13 }}>
      Fuel setup is not finished. <Link to="/fuel/setup">Choose your divisions</Link> to unlock the division screens.
    </div>
  )
}

export function FuelPage() {
  const profile = useFuelDivisions()
  const needsSetup = profile != null && profile.status !== "ACTIVE"
  return (
    <SectionedModulePage config={FUEL_SECTIONS} render={(id, goTo) => {
      switch (id) {
        case "dashboard":  return <FuelDashboard onNavigate={goTo} />
        case "tanks":      return <TanksTab />
        case "receipts":   return <ReceiptsTab />
        case "dispatches": return <DispatchesTab />
        case "deliveries": return <DeliveriesTab />
        case "suppliers":  return <SuppliersTab />
        case "stock":      return <StockTab />
        case "customers":  return <CustomersTab />
        case "orders":     return <OrdersTab />
        case "invoicing":  return <InvoicingTab />
        case "planning":   return <PlanningTab />
        case "fleet-map":  return <FleetMapTab />
        case "compartments": return <CompartmentsTab />
        case "eligibility": return <EligibilityTab />
        case "driver":     return <DriverTab />
        case "pricing":    return <PricingTab />
        case "compliance": return <ComplianceTab />
        case "purchase-orders": return <PurchaseOrdersTab />
        case "supplier-invoices": return <SupplierInvoicesTab />
        case "forecourt":  return <ForecourtTab />
        case "truck-stop": return <TruckStopTab />
        case "enquiries":  return <EnquiriesTab />
        case "overview":   return <OverviewTab onNavigate={goTo} />
        case "margin":     return <MarginTab />
        case "cost-to-serve": return <CostToServeTab onNavigate={goTo} />
        case "overnight-stays": return <StaysTab />
        case "stay-requests": return <StayRequestsTab />
        case "driver-tabs": return <TabsTab />
        case "account-statements": return <StatementsTab />
        case "contracts": return <ContractsTab />
        case "returned-fuel": return <ReturnedFuelTab />
        case "landed-cost": return <LandedCostTab />
        case "group-report": return <GroupReportTab />
        case "division-sales": return <DivisionSalesTab />
        case "automation": return <AutomationTab />
        case "settings":   return <SettingsTab />
        case "variances": return <VariancesTab />
        case "setup":      return <SetupTab />
        case "access-limits": return <AccessLimitsTab />
        case "operations-policy": return <OperationsPolicyTab />
        case "imports": return <ImportsTab />
        case "gauge-readings": return <GaugeImportsTab />
        case "legal-entities": return <LegalEntitiesTab />
        default:           return null
      }
    }} banner={needsSetup ? <SetupBanner /> : undefined} />
  )
}
