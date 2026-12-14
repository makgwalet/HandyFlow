// Loads what every tab of one client needs: staff/resources, services and each resource's weekly hours.
import { useCallback, useEffect, useRef, useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import type { BookAgencyOffering, BookAgencyResource, WeeklyHours } from "../../types/bookingAgency.types"

export interface ClientData {
  resources: BookAgencyResource[]
  offerings: BookAgencyOffering[]
  hours: Record<string, WeeklyHours>
  loading: boolean
  error: string
  reload: () => void
}

export function useClientData(clientId: string): ClientData {
  const [resources, setResources] = useState<BookAgencyResource[]>([])
  const [offerings, setOfferings] = useState<BookAgencyOffering[]>([])
  const [hours, setHours] = useState<Record<string, WeeklyHours>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const ticket = useRef(0)

  const reload = useCallback(() => {
    const mine = ++ticket.current
    setLoading(true)
    setError("")
    Promise.all([bookingAgencyApi.getResources(clientId), bookingAgencyApi.getOfferings(clientId)])
      .then(async ([r, o]) => {
        const settled = await Promise.allSettled(r.filter(x => x.active).map(x => bookingAgencyApi.getWeeklyHours(x.id)))
        if (mine !== ticket.current) return
        const map: Record<string, WeeklyHours> = {}
        for (const s of settled) if (s.status === "fulfilled") map[s.value.resourceId] = s.value
        setResources(r)
        setOfferings(o)
        setHours(map)
      })
      .catch(() => { if (mine === ticket.current) setError("Could not load this client's staff and services.") })
      .finally(() => { if (mine === ticket.current) setLoading(false) })
  }, [clientId])

  useEffect(() => { reload() }, [reload])
  return { resources, offerings, hours, loading, error, reload }
}
