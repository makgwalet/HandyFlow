// src/pages/supply-chain/SupplyChainPage.tsx
//
// Sections are routes (/supply-chain/:section) with navigation in the
// sidebar (see navigation/moduleSections.ts and
// components/shell/SectionedModulePage).
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { SUPPLY_CHAIN_SECTIONS } from "../../navigation/moduleSections"
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const ScmDashboard = lazyPage(() => import("./ScmDashboard"), "ScmDashboard")
const SuppliersTab = lazyPage(() => import("./SuppliersTab"), "SuppliersTab")
const PurchaseOrdersTab = lazyPage(() => import("./PurchaseOrdersTab"), "PurchaseOrdersTab")
const InventoryTab = lazyPage(() => import("./InventoryTab"), "InventoryTab")
const InvoicesTab = lazyPage(() => import("./InvoicesTab"), "InvoicesTab")
const RequisitionsTab = lazyPage(() => import("./RequisitionsTab"), "RequisitionsTab")
const TendersTab = lazyPage(() => import("./TendersTab"), "TendersTab")
const BudgetsTab = lazyPage(() => import("./BudgetsTab"), "BudgetsTab")
const AnalyticsTab = lazyPage(() => import("./AnalyticsTab"), "AnalyticsTab")
const AccessTab = lazyPage(() => import("./AccessTab"), "AccessTab")
const PolicyTab = lazyPage(() => import("./PolicyTab"), "PolicyTab")
const ContractsTab = lazyPage(() => import("./ContractsTab"), "ContractsTab")
const ReturnsTab = lazyPage(() => import("./ReturnsTab"), "ReturnsTab")
const QualityTab = lazyPage(() => import("./QualityTab"), "QualityTab")
const StockCountsTab = lazyPage(() => import("./StockCountsTab"), "StockCountsTab")
const ReplenishmentTab = lazyPage(() => import("./ReplenishmentTab"), "ReplenishmentTab")

export function SupplyChainPage() {
  return (
    <SectionedModulePage config={SUPPLY_CHAIN_SECTIONS}
      subtitle="Suppliers · Purchase orders · Inventory · Supplier invoices"
      render={(id, goTo) => {
        switch (id) {
          case "dashboard":       return <ScmDashboard onNav={goTo} />
          case "suppliers":       return <SuppliersTab />
          case "purchase-orders": return <PurchaseOrdersTab />
          case "inventory":       return <InventoryTab />
          case "invoices":        return <InvoicesTab />
          case "requisitions":    return <RequisitionsTab />
          case "rfqs":            return <TendersTab />
          case "budgets":         return <BudgetsTab />
          case "contracts":       return <ContractsTab />
          case "returns":         return <ReturnsTab />
          case "quality":         return <QualityTab />
          case "stock-counts":    return <StockCountsTab />
          case "replenishment":   return <ReplenishmentTab />
          case "access":          return <AccessTab />
          case "policy":          return <PolicyTab />
          case "analytics":       return <AnalyticsTab />
          default:                return null
        }
      }} />
  )
}
