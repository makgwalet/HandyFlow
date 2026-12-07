import { Navigate, useParams } from "react-router-dom"
import { fuelDetailTarget } from "./deepLinks"

/** /fuel/tanks/:id and /fuel/deliveries/:id (the links in notifications) open the section with that record selected. */
export function FuelDetailRedirect({ section }: { section: "tanks" | "deliveries" }) {
  const { id } = useParams()
  return <Navigate to={fuelDetailTarget(section, id) ?? `/fuel/${section}`} replace />
}
