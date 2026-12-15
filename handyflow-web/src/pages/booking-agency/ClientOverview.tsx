import { useEffect, useMemo, useState } from "react"
import { Bell, Building2, PhoneCall, Plus, Search, Settings } from "lucide-react"
import { useNavigate } from "react-router-dom"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Button, Chip, EmptyState } from "./agencyUi"
import { localDate } from "./bookingAgency.logic"
import { rand } from "./grid.logic"
import type { BookAgencyClient } from "../../types/bookingAgency.types"
import { useAgencyAccess } from "./access"

type Show = "active" | "inactive" | "all"

/** Landing screen: every client with how busy today is, so the day starts with the right question answered. */
export function ClientOverview({ clients, loading, error, onOpen, onNew, onProfile, onReminders }: {
  clients: BookAgencyClient[]; loading: boolean; error: string; onOpen: (c: BookAgencyClient) => void; onNew: () => void; onProfile: () => void; onReminders?: () => void
}) {
  const { canSetup, canManage, canBilling } = useAgencyAccess()
  const navigate = useNavigate()
  const [query, setQuery] = useState("")
  const [show, setShow] = useState<Show>("active")
  const [today, setToday] = useState<Record<string, number | null>>({})

  // Today's live bookings per active client, in one call for all of them. If it fails every client shows a dash.
  useEffect(() => {
    let live = true
    const active = clients.filter(c => c.status === "ACTIVE")
    bookingAgencyApi.getDay(localDate(new Date())).then(rows => {
      if (!live) return
      const next: Record<string, number | null> = {}
      active.forEach(c => { next[c.id] = 0 })
      rows.forEach(r => { if (r.booking.status !== "CANCELLED" && r.clientId in next) next[r.clientId] = (next[r.clientId] ?? 0) + 1 })
      setToday(next)
    }).catch(() => {
      if (!live) return
      const next: Record<string, number | null> = {}
      active.forEach(c => { next[c.id] = null })
      setToday(next)
    })
    return () => { live = false }
  }, [clients])

  const activeCount = clients.filter(c => c.status === "ACTIVE").length
  const inactiveCount = clients.length - activeCount
  const totalToday = Object.values(today).reduce<number>((n, v) => n + (v ?? 0), 0)
  const retainer = clients.filter(c => c.status === "ACTIVE").reduce((n, c) => n + (c.monthlyRetainerAmount ?? 0), 0)

  const shown = useMemo(() => clients
    .filter(c => show === "all" || (show === "active") === (c.status === "ACTIVE"))
    .filter(c => c.tradingName.toLowerCase().includes(query.trim().toLowerCase()))
    .sort((a, b) => a.tradingName.localeCompare(b.tradingName)), [clients, show, query])

  return (
    <div className="ba-page">
      <div className="ba-head">
        <div><h1 className="ba-h1">Booking agency</h1><p className="ba-sub">The businesses whose diaries you run.</p></div>
        <div className="ba-spacer" />
        {onReminders && <Button onClick={onReminders}><Bell size={15} />Reminders</Button>}
        <Button onClick={() => navigate("/booking-agency/console")}><PhoneCall size={15} />Agent console</Button>
        {canManage && <Button onClick={onProfile}><Settings size={15} />Agency profile</Button>}
        {canSetup && <Button variant="primary" onClick={onNew}><Plus size={15} />New client</Button>}
      </div>

      {error && <div className="ba-alert ba-alert-danger" role="alert">{error}</div>}

      <div className="ba-stats">
        <div className="ba-card ba-stat"><div className="ba-stat-n">{activeCount}</div><div className="ba-stat-l">Active clients</div></div>
        <div className="ba-card ba-stat"><div className="ba-stat-n">{loading ? "-" : totalToday}</div><div className="ba-stat-l">Bookings today, all clients</div></div>
        {canBilling && <div className="ba-card ba-stat"><div className="ba-stat-n">{rand(retainer)}</div><div className="ba-stat-l">Monthly retainers, excl. VAT</div></div>}
      </div>

      <div className="ba-bar">
        <div className="ba-search" style={{ flex: "1 1 240px", maxWidth: 380 }}>
          <Search size={15} />
          <input className="ba-input" type="search" placeholder="Find a client" aria-label="Find a client" value={query} onChange={e => setQuery(e.target.value)} />
        </div>
        <div className="ba-chips" role="group" aria-label="Show">
          <Chip pressed={show === "active"} count={activeCount} onClick={() => setShow("active")}>Active</Chip>
          {inactiveCount > 0 && <Chip pressed={show === "inactive"} count={inactiveCount} onClick={() => setShow("inactive")}>Inactive</Chip>}
          {inactiveCount > 0 && <Chip pressed={show === "all"} count={clients.length} onClick={() => setShow("all")}>All</Chip>}
        </div>
      </div>

      {loading ? (
        <div className="ba-clients">{Array.from({ length: 6 }, (_, i) => <div key={i} className="ba-skel" style={{ height: 120 }} />)}</div>
      ) : shown.length === 0 ? (
        <div className="ba-card">
          <EmptyState icon={<Building2 size={36} />}
            title={clients.length === 0 ? "Add your first client" : "No client matches"}
            text={clients.length === 0 ? "A client is a business whose bookings you take, such as a salon or a clinic. Add one, then set up its services and staff." : "Try a different name or filter."}
            action={clients.length === 0 && canSetup ? <Button variant="primary" onClick={onNew}><Plus size={15} />New client</Button> : undefined} />
        </div>
      ) : (
        <div className="ba-clients">
          {shown.map(c => {
            const n = today[c.id]
            return (
              <button key={c.id} type="button" className="ba-client" data-inactive={c.status === "INACTIVE"} onClick={() => onOpen(c)}>
                <div className="ba-row-flex" style={{ flexWrap: "nowrap" }}>
                  <div className="ba-avatar" aria-hidden="true">{c.tradingName.trim().slice(0, 1).toUpperCase()}</div>
                  <div style={{ minWidth: 0 }}>
                    <div className="ba-client-name">{c.tradingName}</div>
                    <div className="ba-li-sub">{c.status === "INACTIVE" ? "Inactive" : c.businessType || "No business type"}</div>
                  </div>
                </div>
                <div className="ba-client-meta">
                  {c.status === "ACTIVE" && <span><b>{n === undefined ? "..." : n === null ? "-" : n}</b> today</span>}
                  {c.monthlyRetainerAmount != null && <span><b>{rand(c.monthlyRetainerAmount)}</b> / month</span>}
                </div>
              </button>
            )
          })}
        </div>
      )}
    </div>
  )
}
