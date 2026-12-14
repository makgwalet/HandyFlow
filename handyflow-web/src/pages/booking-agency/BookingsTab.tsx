import { useCallback, useEffect, useMemo, useState } from "react"
import { ChevronRight, ClipboardList, Plus, Search } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Chip, EmptyState, Skeleton, StatusBadge, errorText } from "./agencyUi"
import { filterBookings, filterCounts, friendlyDate, type BookingFilter } from "./grid.logic"
import { timeOf } from "./diary.logic"
import { localDate } from "./bookingAgency.logic"
import type { BookAgencyBooking, BookAgencyClient } from "../../types/bookingAgency.types"

const FILTERS: [BookingFilter, string][] = [["upcoming", "Upcoming"], ["today", "Today"], ["done", "Done"], ["cancelled", "Cancelled"], ["all", "All"]]

/** Every booking of the client as a searchable list. Click a row for the full panel. */
export function BookingsTab({ client, version, onOpen, onNew }: { client: BookAgencyClient; version: number; onOpen: (b: BookAgencyBooking) => void; onNew?: () => void }) {
  const today = localDate(new Date())
  const [rows, setRows] = useState<BookAgencyBooking[]>([])
  const [page, setPage] = useState(0)
  const [pages, setPages] = useState(1)
  const [loading, setLoading] = useState(true)
  const [more, setMore] = useState(false)
  const [error, setError] = useState("")
  const [filter, setFilter] = useState<BookingFilter>("upcoming")
  const [query, setQuery] = useState("")

  const load = useCallback(() => {
    let live = true
    bookingAgencyApi.getBookings(client.id, 0)
      .then(p => { if (live) { setRows(p.content); setPage(0); setPages(p.totalPages) } })
      .catch(e => { if (live) setError(errorText(e, "Could not load the bookings")) })
      .finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [client.id])
  useEffect(() => { setLoading(true) }, [client.id])
  useEffect(load, [load, version])

  const loadMore = async () => {
    setMore(true)
    try {
      const p = await bookingAgencyApi.getBookings(client.id, page + 1)
      setRows(prev => [...prev, ...p.content.filter(n => !prev.some(o => o.id === n.id))])
      setPage(page + 1); setPages(p.totalPages)
    } catch (e) { setError(errorText(e, "Could not load more")) } finally { setMore(false) }
  }

  const counts = useMemo(() => filterCounts(rows, today), [rows, today])
  const shown = useMemo(() => filterBookings(rows, filter, query, today), [rows, filter, query, today])

  return (
    <div>
      <div className="ba-bar">
        <div className="ba-search" style={{ flex: "1 1 240px", maxWidth: 420 }}>
          <Search size={15} />
          <input className="ba-input" type="search" placeholder="Search name, phone, booking number" aria-label="Search bookings" value={query} onChange={e => setQuery(e.target.value)} />
        </div>
      </div>
      <div className="ba-chips" style={{ marginBottom: 12 }} role="group" aria-label="Show">
        {FILTERS.map(([id, label]) => <Chip key={id} pressed={filter === id} count={counts[id]} onClick={() => setFilter(id)}>{label}</Chip>)}
      </div>

      {error && <Alert>{error}</Alert>}
      {loading ? <Skeleton rows={6} height={56} /> : shown.length === 0 ? (
        <div className="ba-card">
          <EmptyState icon={<ClipboardList size={32} />}
            title={query ? "No bookings match your search" : rows.length === 0 ? "No bookings yet" : "Nothing here"}
            text={query ? "Check the spelling, or try the phone number." : rows.length === 0 ? "Take the first booking and it will show up here." : "Try another filter above."}
            action={rows.length === 0 && onNew ? <Button variant="primary" onClick={onNew}><Plus size={15} />New booking</Button> : undefined} />
        </div>
      ) : (
        <div className="ba-list" role="list">
          <div className="ba-list-head ba-cols-bookings"><span>When</span><span>Customer</span><span>With</span><span>Status</span><span /></div>
          {shown.map(b => (
            <div key={b.id} role="listitem" tabIndex={0} className="ba-li ba-cols-bookings" data-click="true"
              onClick={() => onOpen(b)} onKeyDown={e => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onOpen(b) } }}>
              <div><div className="ba-li-title">{friendlyDate(b.startDatetime.slice(0, 10), today)}</div><div className="ba-li-sub">{timeOf(b.startDatetime)} to {timeOf(b.endDatetime)}</div></div>
              <div style={{ minWidth: 0 }}>
                <div className="ba-li-title">{b.customerName}<span className="ba-only-mobile"><StatusBadge status={b.status} /></span></div>
                <div className="ba-li-sub">{b.offeringName}{b.customerPhone ? `, ${b.customerPhone}` : ""} <span className="ba-faint">{b.bookingNumber}</span></div>
              </div>
              <div>{b.resourceName}</div>
              <div><StatusBadge status={b.status} /></div>
              <ChevronRight size={16} className="ba-faint" />
            </div>
          ))}
        </div>
      )}
      {page + 1 < pages && !loading && <div style={{ textAlign: "center", marginTop: 12 }}><Button busy={more} onClick={loadMore}>Load older bookings</Button></div>}
    </div>
  )
}
