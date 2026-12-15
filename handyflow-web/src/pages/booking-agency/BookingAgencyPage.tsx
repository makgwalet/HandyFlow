// Booking agency: staff-facing screens.
//   All clients (overview)  ->  one client (diary, bookings, services, staff, invoices, portal access).
// The chosen client and tab live in the address (?client=...&tab=...), so refresh, back and shared links all land in the same place.
import { useCallback, useEffect, useState } from "react"
import { useSearchParams } from "react-router-dom"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { AgencyProfileDialog, ClientDialog } from "./ClientDialogs"
import { ClientOverview } from "./ClientOverview"
import { ClientWorkspace, type Tab } from "./ClientWorkspace"
import { RemindersPage } from "./RemindersPage"
import { errorText, useToast } from "./agencyUi"
import type { BookAgencyClient } from "../../types/bookingAgency.types"
import "./bookingAgency.css"

const TAB_IDS: Tab[] = ["diary", "bookings", "messages", "rulebook", "interactions", "services", "staff", "invoices", "portal", "privacy"]

export function BookingAgencyPage() {
  const [params, setParams] = useSearchParams()
  const [clients, setClients] = useState<BookAgencyClient[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [dialog, setDialog] = useState<"new" | "edit" | "profile" | null>(null)
  const [toast, say] = useToast()

  const load = useCallback(() => {
    setLoading(true)
    bookingAgencyApi.getClients(0, 200).then(p => setClients(p.content)).catch(e => setError(errorText(e, "Could not load your clients"))).finally(() => setLoading(false))
  }, [])
  useEffect(load, [load])

  const clientId = params.get("client")
  const tabParam = params.get("tab") as Tab | null
  const tab: Tab = tabParam && TAB_IDS.includes(tabParam) ? tabParam : "diary"
  const client = clientId ? clients.find(c => c.id === clientId) ?? null : null
  const remindersView = params.get("view") === "reminders" && !clientId

  const open = (c: BookAgencyClient, t: Tab = "diary") => setParams({ client: c.id, tab: t })
  const back = () => setParams({})

  return (
    <div className="ba">
      {remindersView ? (
        <RemindersPage onBack={back} onOpenClient={id => setParams({ client: id, tab: "bookings" })} />
      ) : clientId && !client && !loading ? (
        <ClientOverview clients={clients} loading={false} error="That client could not be found." onOpen={c => open(c)} onNew={() => setDialog("new")} onProfile={() => setDialog("profile")} />
      ) : client ? (
        <ClientWorkspace client={client} clients={clients} tab={tab} onTab={t => setParams({ client: client.id, tab: t }, { replace: true })}
          onBack={back} onSwitch={c => open(c, tab)} onEdit={() => setDialog("edit")} onClientsChanged={load} />
      ) : (
        <ClientOverview clients={clients} loading={loading} error={error} onOpen={c => open(c)} onNew={() => setDialog("new")} onProfile={() => setDialog("profile")} onReminders={() => setParams({ view: "reminders" })} />
      )}

      {dialog === "new" && <ClientDialog client={null} onClose={() => setDialog(null)} onSaved={c => { setDialog(null); load(); open(c, "services"); say("Client created. Add a service next.") }} />}
      {dialog === "edit" && client && <ClientDialog client={client} onClose={() => setDialog(null)} onSaved={() => { setDialog(null); load(); say("Client saved") }} />}
      {dialog === "profile" && <AgencyProfileDialog onClose={() => setDialog(null)} onSaved={() => { setDialog(null); say("Profile saved") }} />}
      {toast}
    </div>
  )
}
