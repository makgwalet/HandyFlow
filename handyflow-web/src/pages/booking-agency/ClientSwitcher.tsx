import { useMemo, useState } from "react"
import { Check, ChevronDown, Search } from "lucide-react"
import { useDismiss } from "./agencyUi"
import type { BookAgencyClient } from "../../types/bookingAgency.types"

/** The client's name as a heading that doubles as a menu to jump to another client. */
export function ClientSwitcher({ current, clients, onPick }: { current: BookAgencyClient; clients: BookAgencyClient[]; onPick: (c: BookAgencyClient) => void }) {
  const [open, setOpen] = useState(false)
  const [q, setQ] = useState("")
  const ref = useDismiss(open, () => setOpen(false))
  const shown = useMemo(() => clients.filter(c => c.tradingName.toLowerCase().includes(q.trim().toLowerCase())), [clients, q])

  return (
    <div className="ba-pop-wrap" ref={ref}>
      <button type="button" className="ba-switcher" aria-haspopup="listbox" aria-expanded={open} onClick={() => { setOpen(o => !o); setQ("") }}>
        <h1 className="ba-h1">{current.tradingName}</h1>
        <ChevronDown size={18} className="ba-muted" />
      </button>
      {open && (
        <div className="ba-pop" role="listbox" aria-label="Switch client">
          <div className="ba-search" style={{ marginBottom: 6 }}>
            <Search size={14} />
            <input className="ba-input" autoFocus placeholder="Find a client" aria-label="Find a client" value={q} onChange={e => setQ(e.target.value)} />
          </div>
          <div className="ba-list-scroll">
            {shown.length === 0 ? <div className="ba-hint" style={{ padding: 8 }}>No client matches.</div> : shown.map(c => (
              <button key={c.id} type="button" role="option" aria-selected={c.id === current.id} className="ba-menu-item" data-active={c.id === current.id}
                onClick={() => { setOpen(false); onPick(c) }}>
                <span style={{ flex: 1, opacity: c.status === "INACTIVE" ? 0.6 : 1 }}>{c.tradingName}{c.status === "INACTIVE" ? " (inactive)" : ""}</span>
                {c.id === current.id && <Check size={14} />}
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}
