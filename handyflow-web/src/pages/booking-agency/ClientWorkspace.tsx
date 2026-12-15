import { useCallback, useEffect, useMemo, useState } from "react"
import { ArrowLeft, Check, MoreHorizontal, Pencil, Plus, Power } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Badge, Button, useDismiss, useToast, errorText } from "./agencyUi"
import { BookingDrawer } from "./BookingDrawer"
import { BookingsTab } from "./BookingsTab"
import { ClientSwitcher } from "./ClientSwitcher"
import { DiaryTab } from "./DiaryTab"
import { InvoicesTab } from "./InvoicesTab"
import { MessagesTab } from "./MessagesTab"
import { RulebookTab } from "./RulebookTab"
import { InteractionsTab } from "./InteractionsTab"
import { NewBookingDrawer, type NewBookingPrefill } from "./NewBookingDrawer"
import { PortalTab } from "./PortalTab"
import { PrivacyTab } from "./PrivacyTab"
import { ServicesTab } from "./ServicesTab"
import { StaffTab } from "./StaffTab"
import { friendlyDate, setupSteps } from "./grid.logic"
import { localDate } from "./bookingAgency.logic"
import { useClientData } from "./useClientData"
import type { BookAgencyBooking, BookAgencyClient, BookAgencyResource } from "../../types/bookingAgency.types"
import { useAgencyAccess } from "./access"

export type Tab = "diary" | "bookings" | "messages" | "rulebook" | "interactions" | "services" | "staff" | "invoices" | "portal" | "privacy"
const TABS: [Tab, string][] = [["diary", "Diary"], ["bookings", "Bookings"], ["messages", "Messages"], ["rulebook", "Rulebook"], ["interactions", "Interaction log"], ["services", "Services"], ["staff", "Staff and resources"], ["invoices", "Invoices"], ["portal", "Portal access"], ["privacy", "Privacy"]]

interface Props {
  client: BookAgencyClient
  clients: BookAgencyClient[]
  tab: Tab
  onTab: (t: Tab) => void
  onBack: () => void
  onSwitch: (c: BookAgencyClient) => void
  onEdit: () => void
  /** The client list changed (deactivated, reactivated); reload it. */
  onClientsChanged: () => void
}

/** One client: header, setup checklist, tabs, and the panels that open on top (new booking, booking details). */
export function ClientWorkspace({ client, clients, tab, onTab, onBack, onSwitch, onEdit, onClientsChanged }: Props) {
  const data = useClientData(client.id)
  const { canBook, canSetup, canBilling, canManage, canAdmin } = useAgencyAccess()
  const [version, setVersion] = useState(0)
  const [date, setDate] = useState(localDate(new Date()))
  const [open, setOpen] = useState<BookAgencyBooking | null>(null)
  const [draft, setDraft] = useState<NewBookingPrefill | null>(null)
  const [hoursFor, setHoursFor] = useState<BookAgencyResource | null>(null)
  const [menuOpen, setMenuOpen] = useState(false)
  const [toast, say] = useToast()
  const menuRef = useDismiss(menuOpen, () => setMenuOpen(false))
  const inactive = client.status === "INACTIVE"
  // Tabs the person may not use are left out; a link to one lands on the diary.
  const allowed: Record<Tab, boolean> = { diary: true, bookings: true, messages: true, rulebook: true, interactions: true, services: true, staff: true, invoices: canBilling, portal: canManage, privacy: canAdmin }
  const visibleTabs = TABS.filter(([id]) => allowed[id])
  const activeTab: Tab = allowed[tab] ? tab : "diary"
  const today = localDate(new Date())

  const bump = useCallback(() => setVersion(v => v + 1), [])
  const changed = (message: string) => { say(message); data.reload(); bump() }

  // Another client: start from today and close anything left open.
  useEffect(() => { setOpen(null); setDraft(null); setDate(localDate(new Date())) }, [client.id])

  // Press N anywhere on the page (not while typing) to start a booking.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key.toLowerCase() !== "n" || e.ctrlKey || e.metaKey || e.altKey || inactive || !canBook) return
      const el = document.activeElement as HTMLElement | null
      if (el && (el.tagName === "INPUT" || el.tagName === "TEXTAREA" || el.tagName === "SELECT" || el.isContentEditable)) return
      if (document.querySelector(".ba-overlay")) return
      e.preventDefault()
      setDraft({ date })
    }
    document.addEventListener("keydown", onKey)
    return () => document.removeEventListener("keydown", onKey)
  }, [date, inactive, canBook])

  const steps = useMemo(() => {
    const activeRes = data.resources.filter(r => r.active)
    return setupSteps(data.offerings.some(o => o.active), activeRes.length > 0, activeRes.some(r => data.hours[r.id]?.custom))
  }, [data.offerings, data.resources, data.hours])
  const needsSetup = !data.loading && !data.error && (!steps[0].done || !steps[1].done)

  const toggleActive = async () => {
    setMenuOpen(false)
    if (!inactive && !window.confirm(`Deactivate ${client.tradingName}? It stays in your list as inactive and nothing is deleted.`)) return
    try {
      if (inactive) await bookingAgencyApi.reactivateClient(client.id); else await bookingAgencyApi.deactivateClient(client.id)
      say(inactive ? "Client reactivated" : "Client deactivated")
      onClientsChanged()
    } catch (e) { say(errorText(e, "Could not change the client")) }
  }

  const goStep = (id: "service" | "staff" | "hours") => {
    if (id === "service") onTab("services")
    else {
      onTab("staff")
      const res = data.resources.filter(r => r.active)
      if (id === "hours" && res.length === 1) setHoursFor(res[0])
    }
  }

  return (
    <div className="ba-page">
      <button type="button" className="ba-back" onClick={onBack}><ArrowLeft size={14} />All clients</button>
      <div className="ba-head">
        <div style={{ minWidth: 0 }}>
          <ClientSwitcher current={client} clients={clients} onPick={onSwitch} />
          <div className="ba-row-flex" style={{ marginTop: 4 }}>
            {inactive && <Badge tone="neutral">Inactive</Badge>}
            {client.businessType && <span className="ba-muted">{client.businessType}</span>}
            {client.contactName && <span className="ba-muted">{client.contactName}{client.contactPhone ? `, ${client.contactPhone}` : ""}</span>}
          </div>
        </div>
        <div className="ba-spacer" />
        {canBook && <Button variant="primary" disabled={inactive} title={inactive ? "Reactivate this client to take bookings" : "Press N"} onClick={() => setDraft({ date })}><Plus size={15} />New booking</Button>}
        {canSetup && <div className="ba-pop-wrap" ref={menuRef}>
          <Button icon aria-label="More" aria-haspopup="menu" aria-expanded={menuOpen} onClick={() => setMenuOpen(o => !o)}><MoreHorizontal size={16} /></Button>
          {menuOpen && (
            <div className="ba-pop ba-pop-right" role="menu" style={{ minWidth: 220 }}>
              <button type="button" role="menuitem" className="ba-menu-item" onClick={() => { setMenuOpen(false); onEdit() }}><Pencil size={14} />Edit client details</button>
              <div className="ba-menu-sep" />
              <button type="button" role="menuitem" className="ba-menu-item" data-danger={!inactive} onClick={toggleActive}><Power size={14} />{inactive ? "Reactivate client" : "Deactivate client"}</button>
            </div>
          )}
        </div>}
      </div>

      {needsSetup && canSetup && (
        <div className="ba-card ba-setup">
          <div className="ba-h2">Get {client.tradingName} ready for bookings</div>
          <div className="ba-sub">Two quick steps and the diary is ready.</div>
          <div className="ba-setup-steps">
            {steps.map(s => (
              <button key={s.id} type="button" className="ba-setup-step" data-done={s.done} disabled={s.done} onClick={() => goStep(s.id)}>
                <span className="ba-check"><Check size={13} /></span>
                <span><b>{s.label}</b><br /><span className="ba-li-sub">{s.hint}</span></span>
              </button>
            ))}
          </div>
        </div>
      )}
      {data.error && <div className="ba-alert ba-alert-danger" role="alert">{data.error} <Button size="sm" onClick={data.reload}>Try again</Button></div>}

      <div className="ba-tabs" role="tablist" aria-label="Client sections">
        {visibleTabs.map(([id, label]) => (
          <button key={id} type="button" role="tab" className="ba-tab" aria-selected={activeTab === id} onClick={() => onTab(id)}>{label}</button>
        ))}
      </div>

      <div role="tabpanel">
        {activeTab === "diary" && <DiaryTab client={client} data={data} version={version} date={date} onDate={setDate} onOpen={setOpen} onNew={p => !inactive && canBook && setDraft(p ?? { date })} onNotice={say} />}
        {activeTab === "bookings" && <BookingsTab client={client} version={version} onOpen={setOpen} onNew={canBook ? () => setDraft({ date }) : undefined} />}
        {activeTab === "interactions" && <InteractionsTab client={client} onNotice={say} />}
        {activeTab === "messages" && <MessagesTab client={client} onNotice={say} />}
        {activeTab === "rulebook" && <RulebookTab client={client} onNotice={say} />}
        {activeTab === "services" && <ServicesTab client={client} data={data} onChanged={changed} />}
        {activeTab === "staff" && <StaffTab client={client} data={data} onChanged={changed} hoursFor={hoursFor} onHoursClose={() => setHoursFor(null)} />}
        {activeTab === "invoices" && <InvoicesTab client={client} onEditClient={onEdit} onNotice={say} />}
        {activeTab === "portal" && <PortalTab client={client} onNotice={say} />}
        {activeTab === "privacy" && <PrivacyTab client={client} onNotice={say} />}
      </div>

      {draft && (
        <NewBookingDrawer client={client} offerings={data.offerings} resources={data.resources} prefill={draft} onClose={() => setDraft(null)}
          onCreated={b => {
            setDraft(null)
            const day = b.startDatetime.slice(0, 10)
            setDate(day)
            changed(`Booked ${b.customerName}, ${friendlyDate(day, today)} at ${b.startDatetime.slice(11, 16)} with ${b.resourceName}`)
          }} />
      )}
      {open && (
        <BookingDrawer booking={open} offerings={data.offerings} resources={data.resources} onClose={() => setOpen(null)}
          onChanged={m => { setOpen(null); changed(m) }} />
      )}
      {toast}
    </div>
  )
}
