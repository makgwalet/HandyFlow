// src/pages/agriculture/AgriculturePage.tsx
//
// Module 7 (Agriculture). Livestock and farm foundation (Farms, Species, Production Areas, Enterprises, Animals, Groups,
// Inventory) plus Crops (crop cycles, seasons, crop types) and Cost reports. Crop cycles, seasons and cost reports belong
// to a farm on the server, so those sections pick a farm first (AgFarmScope, ?farm=<id>).
//
// A third platform shape alongside every prior module this engagement:
// no external clients, no client portal — the tenant runs its own farms
// directly, structurally closest to earthmoving/fleet. Confirmed against
// za.co.handyflow.platform.agriculture's 7 Increment-1 controllers.
import { useState } from "react"
import { Navigate, useLocation, useParams } from "react-router-dom"
import type { FarmResponse } from "./AgFarmsTab"
import AgFarmScope from "./AgFarmScope"
import AgConfirmHost from "./AgConfirmHost"
import { parseFarmLink } from "./agDeepLink.logic"
import { Part } from "../../components/ui/ErrorBoundary"
import { PageHeader } from "../../components/ui/PageHeader"
import "../../styles/agriculture.css"
import { AGRICULTURE_SECTIONS, findSection } from "../../navigation/moduleSections"
import { lazyPage } from "../../lib/lazyPage"

// Each section is fetched when it is opened.
const AgDashboard = lazyPage(() => import("./AgDashboard"), "default")
const AgFarmsTab = lazyPage(() => import("./AgFarmsTab"), "default")
const AgLinkedFarm = lazyPage(() => import("./AgLinkedFarm"), "default")
const AgFarmDetail = lazyPage(() => import("./AgFarmDetail"), "default")
const AgSpeciesTab = lazyPage(() => import("./AgSpeciesTab"), "default")
const AgCropCyclesTab = lazyPage(() => import("./AgCropCyclesTab"), "default")
const AgSeasonsTab = lazyPage(() => import("./AgSeasonsTab"), "default")
const AgCropTypesTab = lazyPage(() => import("./AgCropTypesTab"), "default")
const AgCostReportsTab = lazyPage(() => import("./AgCostReportsTab"), "default")
const AgTrendsTab = lazyPage(() => import("./AgTrendsTab"), "default")
const AgCostLedgerTab = lazyPage(() => import("./AgCostLedgerTab"), "default")
const AgSalesTab = lazyPage(() => import("./AgSalesTab"), "default")
const AgLabourTab = lazyPage(() => import("./AgLabourTab"), "default")
const AgEquipmentFuelTab = lazyPage(() => import("./AgEquipmentFuelTab"), "default")
const AgProfitabilityTab = lazyPage(() => import("./AgProfitabilityTab"), "default")
const AgBudgetsTab = lazyPage(() => import("./AgBudgetsTab"), "default")
const AgJobCardsTab = lazyPage(() => import("./AgJobCardsTab"), "default")

/**
 * Sections are routes (/agriculture/:section) with navigation in the
 * sidebar. The farm drill-down is still in-page state: it is tied to the
 * current history entry, so any navigation (including clicking "Farms"
 * again) returns to the list.
 */
export default function AgriculturePage() {
  const { section: rawSection } = useParams<{ section?: string }>()
  const location = useLocation()
  const [openFarm, setOpenFarm] = useState<{ farm: FarmResponse; locationKey: string } | null>(null)

  const base = AGRICULTURE_SECTIONS.basePath
  const found = findSection(AGRICULTURE_SECTIONS, rawSection)
  if (!found) return <Navigate replace to={`${base}/${AGRICULTURE_SECTIONS.defaultSection}`} />
  const { section } = found

  // a notification opens /agriculture/farms?farm=<id>[&animal=…] straight on that farm
  const farmLink = rawSection === "farms" ? parseFarmLink(location.search) : null
  const selectedFarm = openFarm && openFarm.locationKey === location.key ? openFarm.farm : null
  const crumbs = [
    { label: AGRICULTURE_SECTIONS.title, to: `${base}/${AGRICULTURE_SECTIONS.defaultSection}` },
    { label: section.label, to: selectedFarm ? `${base}/${section.id}` : undefined },
    ...(selectedFarm ? [{ label: selectedFarm.name }] : []),
  ]

  return (
    <div className="hf-ag">
      <AgConfirmHost />
      <PageHeader title={selectedFarm ? selectedFarm.name : section.label} icon={section.icon} breadcrumbs={crumbs} />
      <Part name={section.label} shape="rows" resetKey={`${location.pathname}${selectedFarm?.id ?? ""}`}>
      {farmLink && !selectedFarm ? (
        <AgLinkedFarm key={location.key} link={farmLink} />
      ) : selectedFarm ? (
        <AgFarmDetail farm={selectedFarm} onBack={() => setOpenFarm(null)} />
      ) : (
        <>
          {section.id === "dashboard" && <AgDashboard />}
          {section.id === "farms" && <AgFarmsTab onSelectFarm={farm => setOpenFarm({ farm, locationKey: location.key })} />}
          {section.id === "species" && <AgSpeciesTab />}
          {section.id === "job-cards" && <AgFarmScope>{farm => <AgJobCardsTab farmId={farm.id} />}</AgFarmScope>}
          {section.id === "crop-cycles" && <AgFarmScope>{farm => <AgCropCyclesTab farmId={farm.id} />}</AgFarmScope>}
          {section.id === "seasons" && <AgFarmScope>{farm => <AgSeasonsTab farmId={farm.id} />}</AgFarmScope>}
          {section.id === "crop-types" && <AgCropTypesTab />}
          {section.id === "trends" && <AgTrendsTab />}
          {section.id === "budgets" && <AgFarmScope>{farm => <AgBudgetsTab key={farm.id} farmId={farm.id} farmName={farm.name} />}</AgFarmScope>}
          {section.id === "profitability" && <AgFarmScope>{farm => <AgProfitabilityTab key={farm.id} farmId={farm.id} farmName={farm.name} />}</AgFarmScope>}
          {section.id === "equipment" && <AgFarmScope>{farm => <AgEquipmentFuelTab farmId={farm.id} />}</AgFarmScope>}
          {section.id === "labour" && <AgFarmScope>{farm => <AgLabourTab farmId={farm.id} />}</AgFarmScope>}
          {section.id === "sales" && <AgFarmScope>{farm => <AgSalesTab farmId={farm.id} />}</AgFarmScope>}
          {section.id === "ledger" && <AgFarmScope>{farm => <AgCostLedgerTab farmId={farm.id} />}</AgFarmScope>}
          {section.id === "costs" && <AgFarmScope>{farm => <AgCostReportsTab farmId={farm.id} />}</AgFarmScope>}
        </>
      )}
      </Part>
    </div>
  )
}
