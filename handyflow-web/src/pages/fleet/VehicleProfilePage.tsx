// src/pages/fleet/VehicleProfilePage.tsx
//
// A vehicle's own page (/fleet/vehicles/:vehicleId): header with the registration and what it is, the actions you take on a vehicle, the key facts,
// then the tabs. The open tab is kept in the address (?tab=Maintenance), so a link, refresh or the Back button returns to the same place.
import { useState } from "react"
import { Link, useParams, useSearchParams } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import { ArrowLeft, Edit2, UserCog, Car } from "lucide-react"
import { apiClient } from "../../api/client"
import { PageHeader } from "../../components/ui/PageHeader"
import VehicleDetail, { tabFromQuery } from "./VehicleDetail"
import { AssignDriverModal, StatusBadge, StatusModal } from "./VehicleActions"
import { unwrapOne } from "./apiShape"
import { daysUntil, fmtDate, fmtOdo, fmtR } from "./vehicleStatus"
import { useFleetCan } from "./useFleetCan"
import type { ListVehicle } from "./fleetBoards.logic"

const ghost: React.CSSProperties = { display: "inline-flex", alignItems: "center", gap: 6, padding: "7px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 12.5, fontWeight: 600, cursor: "pointer", textDecoration: "none" }
const label: React.CSSProperties = { fontSize: 10, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)" }

export default function VehicleProfilePage() {
  const { vehicleId = "" } = useParams<{ vehicleId: string }>()
  const [params, setParams] = useSearchParams()
  const can = useFleetCan("vehicle")
  const [changing, setChanging] = useState(false), [assigning, setAssigning] = useState(false)
  const { data: v, isLoading, isError } = useQuery<ListVehicle | null>({
    queryKey: ["fleet", "list", "vehicle", vehicleId], enabled: !!vehicleId, retry: false,
    queryFn: async () => { const x = unwrapOne<ListVehicle | null>(await apiClient.get(`/api/v1/fleet/vehicles/${vehicleId}`)); return x && typeof x === "object" && "id" in x ? x : null },
  })
  const back = <Link to="/fleet/vehicles" style={ghost}><ArrowLeft size={14} /> All vehicles</Link>

  if (isLoading) return <div><PageHeader title="Vehicle" icon={Car} breadcrumbs={[{ label: "Fleet", to: "/fleet/dashboard" }, { label: "Vehicles", to: "/fleet/vehicles" }, { label: "Loading…" }]} /><p role="status">Loading vehicle…</p></div>
  if (isError || !v) return (
    <div><PageHeader title="Vehicle not found" icon={Car} breadcrumbs={[{ label: "Fleet", to: "/fleet/dashboard" }, { label: "Vehicles", to: "/fleet/vehicles" }, { label: "Not found" }]} action={back} />
      <p role="alert" style={{ color: "var(--hf-text-muted)" }}>We couldn't open this vehicle. It may have been removed, or the link is out of date.</p></div>)

  const expiry = [["Licence disc", v.licenceDiscExpiry], ["Roadworthy", v.roadworthyExpiry], ["Insurance", v.insuranceExpiry]] as const
  const facts: [string, string][] = [["Driver", v.assignedDriverName ?? "Not assigned"], ["Odometer", v.currentOdometer == null ? "—" : fmtOdo(v.currentOdometer)], ["Type", v.vehicleType ?? "—"], ["Colour", v.colour ?? "—"], ["Fuel type", v.fuelType ?? "—"], ["Daily rate", fmtR(v.dailyRate)]]
  const name = [v.make, v.model, v.year].filter(Boolean).join(" ")
  const actionBar = (
    <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
      {back}
      {can && <button type="button" style={ghost} onClick={() => setAssigning(true)}><UserCog size={14} /> Assign driver</button>}
      {can && <button type="button" style={ghost} onClick={() => setChanging(true)}><Edit2 size={14} /> Change status</button>}
    </div>)
  return (
    <div>
      <PageHeader title={v.registration} subtitle={<span style={{ display: "inline-flex", gap: 10, alignItems: "center" }}>{name}<StatusBadge status={v.status} /></span>} icon={Car}
        breadcrumbs={[{ label: "Fleet", to: "/fleet/dashboard" }, { label: "Vehicles", to: "/fleet/vehicles" }, { label: v.registration }]} action={actionBar} />
      <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 14, padding: 24 }}>
        <dl aria-label={`${v.registration} key facts`} style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(130px, 1fr))", gap: 12, margin: "0 0 14px" }}>
          {facts.map(([k, val]) => <div key={k}><dt style={label}>{k}</dt><dd style={{ margin: 0, fontSize: 13, fontWeight: 600 }}>{val}</dd></div>)}
          {expiry.filter(([, d]) => d).map(([k, d]) => <div key={k}><dt style={label}>{k}</dt><dd style={{ margin: 0, fontSize: 13, fontWeight: 600, color: daysUntil(d) <= 30 ? "var(--hf-warning-text)" : undefined }}>{fmtDate(d)}</dd></div>)}
        </dl>
        {v.notes && <p style={{ margin: "0 0 14px", padding: "8px 12px", background: "var(--hf-warning-soft)", border: "1px solid var(--hf-warning-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-warning-text-deep)" }}>{v.notes}</p>}
        <VehicleDetail vehicleId={v.id} identity={v as never} initialTab={tabFromQuery(`?${params.toString()}`)}
          onTabChange={t => setParams(p => { const n = new URLSearchParams(p); if (t === "Overview") n.delete("tab"); else n.set("tab", t); return n }, { replace: true })} />
      </div>
      {changing && <StatusModal vehicle={v} onClose={() => setChanging(false)} />}
      {assigning && <AssignDriverModal vehicle={v} onClose={() => setAssigning(false)} />}
    </div>)
}
