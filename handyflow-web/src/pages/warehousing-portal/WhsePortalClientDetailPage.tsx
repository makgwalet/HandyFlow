// src/pages/warehousing-portal/WhsePortalClientDetailPage.tsx — a client's stock, shipments in, orders out, and storage and handling invoices. Read only.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { useParams } from "react-router-dom"
import { whseClients, warehousingPortalClient as api } from "../../api/warehousingPortal.client"
import Chip, { type ChipTone } from "../../components/ui/Chip"
import StatTile from "../../components/ui/StatTile"
import { PortalFrame } from "../portal/PortalFrame"
import { useBack } from "../portal/session"
import { PortalTable } from "../portal/PortalTable"
import { day, rand, words } from "../portal/format"
import { byItem, type StockRow } from "./stock"

const count = (n: number) => n.toLocaleString("en-ZA")
const tone = (s: string): ChipTone => /CANCEL/.test(s) ? "neutral" : /PARTIAL|PICK|PACK/.test(s) ? "warn" : /RECEIVED|SHIPPED/.test(s) ? "ok" : "info"

interface Inbound { id: string; referenceNumber: string | null; expectedDate: string | null; receivedDate: string | null; status: string }
interface Outbound { id: string; orderReference: string | null; shipToName: string | null; requestedShipDate: string | null; shippedDate: string | null; status: string; carrier: string | null; trackingNumber: string | null }
interface Invoice { id: string; invoiceNumber: string; periodStart: string; periodEnd: string; dueDate: string; total: number; amountPaid: number; balance: number; status: string }

type Part = "inventory" | "inbound-shipments" | "outbound-orders" | "billing-invoices"
const PARTS: [Part, string][] = [["inventory", "Stock"], ["inbound-shipments", "Coming in"], ["outbound-orders", "Going out"], ["billing-invoices", "Invoices"]]

export function WhsePortalClientDetailPage() {
  const { clientId = "" } = useParams<{ clientId: string }>()
  const [part, setPart] = useState<Part>("inventory")
  const back = useBack("/warehousing/portal")
  const name = useQuery(whseClients).data?.find(c => c.clientId === clientId)?.tradingName
  return (
    <PortalFrame back={back} tabs={PARTS.map(([id, label]) => ({ id, label, on: part === id, onClick: () => setPart(id) }))}>
      <div className="hf-portal-head"><h1>{name ?? "Your account"}</h1></div>
      {part === "inventory" && <Stock clientId={clientId} />}
      {part === "inbound-shipments" && <Inbounds clientId={clientId} />}
      {part === "outbound-orders" && <Outbounds clientId={clientId} />}
      {part === "billing-invoices" && <Invoices clientId={clientId} />}
    </PortalFrame>
  )
}

function usePart<T>(clientId: string, part: Part) {
  return useQuery<T[]>({ queryKey: ["whse-portal", part, clientId], queryFn: async () => (await api.get(`/api/v1/warehousing/portal/clients/${clientId}/${part}`)).data ?? [], enabled: !!clientId })
}

function Stock({ clientId }: { clientId: string }) {
  const q = usePart<StockRow>(clientId, "inventory")
  const items = byItem(q.data ?? [])
  return (
    <>
      {items.length > 0 && <div className="hf-portal-tiles">
        <StatTile label="Items in store" value={count(items.length)} />
        <StatTile label="Items with nothing free" value={count(items.filter(i => i.available <= 0).length)} hint="All of it is set aside for orders" />
      </div>}
      <PortalTable query={q} rows={items} what="Your stock" empty="No stock is held for you now" emptyText="What the warehouse receives for you appears here." id={i => i.itemId}
        head={["Item", "In store", "Set aside", "Free"]} numbers={[1, 2, 3]}
        cells={i => [<><strong>{i.name}</strong>{i.sku && <span className="sub">{i.sku}</span>}</>, <>{count(i.onHand)}{i.uom && <span className="sub">{i.uom.toLowerCase()}</span>}</>, count(i.allocated), <strong>{count(i.available)}</strong>]} />
    </>
  )
}

function Inbounds({ clientId }: { clientId: string }) {
  const q = usePart<Inbound>(clientId, "inbound-shipments")
  return <PortalTable query={q} rows={q.data} what="Your shipments" empty="No shipments are booked in" id={s => s.id} head={["Shipment", "Expected", "Received", "Status"]}
    cells={s => [<strong>{s.referenceNumber ?? `Shipment ${s.id.slice(0, 8)}`}</strong>, day(s.expectedDate), day(s.receivedDate), <Chip tone={tone(s.status)}>{words(s.status)}</Chip>]} />
}

function Outbounds({ clientId }: { clientId: string }) {
  const q = usePart<Outbound>(clientId, "outbound-orders")
  return <PortalTable query={q} rows={q.data} what="Your orders" empty="No orders have gone out yet" id={o => o.id} head={["Order", "Wanted", "Sent", "Tracking", "Status"]}
    cells={o => [<><strong>{o.orderReference ?? `Order ${o.id.slice(0, 8)}`}</strong>{o.shipToName && <span className="sub">To {o.shipToName}</span>}</>, day(o.requestedShipDate), day(o.shippedDate),
      o.trackingNumber ? `${o.carrier ? `${o.carrier} ` : ""}${o.trackingNumber}` : "—", <Chip tone={tone(o.status)}>{words(o.status)}</Chip>]} />
}

function Invoices({ clientId }: { clientId: string }) {
  const q = usePart<Invoice>(clientId, "billing-invoices")
  return <PortalTable query={q} rows={q.data} what="Your invoices" empty="No invoices yet" id={i => i.id} head={["Invoice", "Period", "Due", "Total", "Still to pay"]} numbers={[3, 4]}
    cells={i => [<strong>{i.invoiceNumber}</strong>, `${day(i.periodStart)} to ${day(i.periodEnd)}`, day(i.dueDate), rand(i.total), i.balance > 0 ? <strong>{rand(i.balance)}</strong> : <Chip tone="ok">Paid</Chip>]} />
}
