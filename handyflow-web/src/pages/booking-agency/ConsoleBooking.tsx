import { Alert, Button, Sheet, Skeleton } from "./agencyUi"
import { NewBookingDrawer } from "./NewBookingDrawer"
import { useClientData } from "./useClientData"
import type { BookAgencyBooking, BookAgencyClient } from "../../types/bookingAgency.types"

/**
 * The new-booking drawer for the agent console. The client's services and staff are loaded only when the agent asks to book, so a call that
 * is only a message does not pay for them.
 */
export function ConsoleBooking({ client, onClose, onCreated }: { client: BookAgencyClient; onClose: () => void; onCreated: (b: BookAgencyBooking) => void }) {
  const data = useClientData(client.id)
  const services = data.offerings.filter(o => o.active)
  const staff = data.resources.filter(r => r.active)

  if (data.loading) return <Sheet title="New booking" subtitle={client.tradingName} onClose={onClose}><Skeleton rows={4} height={44} /></Sheet>
  if (data.error || services.length === 0 || staff.length === 0) {
    return (
      <Sheet title="New booking" subtitle={client.tradingName} onClose={onClose} footer={<Button onClick={onClose}>Close</Button>}>
        <Alert tone="warning">
          {data.error || (services.length === 0 ? "This client has no services yet, so nothing can be booked. Take a message instead, and tell the team to set the client up." : "This client has no staff or resources yet, so nothing can be booked. Take a message instead, and tell the team to set the client up.")}
        </Alert>
      </Sheet>
    )
  }
  return <NewBookingDrawer client={client} offerings={data.offerings} resources={data.resources} onClose={onClose} onCreated={onCreated} />
}
