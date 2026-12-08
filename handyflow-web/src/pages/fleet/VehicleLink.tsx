// src/pages/fleet/VehicleLink.tsx
//
// A registration that opens the vehicle's own page. Used wherever a list or card names a vehicle, so one click gets from "CA 123 456 failed
// its inspection" to the vehicle. Falls back to plain text when there is no vehicle id or no router (tests, embeds).
import { Link, useInRouterContext } from "react-router-dom"

export const vehiclePath = (vehicleId: string, tab?: string) => `/fleet/vehicles/${encodeURIComponent(vehicleId)}${tab ? `?tab=${encodeURIComponent(tab)}` : ""}`

export default function VehicleLink({ vehicleId, registration, tab, label, style }: { vehicleId?: string | null; registration?: string | null; tab?: string; label?: string; style?: React.CSSProperties }) {
  const inRouter = useInRouterContext()
  const text = label ?? registration ?? "—"
  if (!vehicleId || !registration || !inRouter) return <>{text}</>
  return <Link to={vehiclePath(vehicleId, tab)} onClick={e => e.stopPropagation()} title={`Open ${registration}`} style={{ color: "inherit", fontWeight: "inherit", textDecoration: "underline", textDecorationColor: "var(--hf-border-strong, var(--hf-border))", textUnderlineOffset: 3, ...style }}>{text}</Link>
}
