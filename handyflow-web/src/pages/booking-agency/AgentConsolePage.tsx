// Agent console: one screen for the person on the phone or chat.
// Find the client by the number that rang (or a name), read the approved script, take a message, book, and log the contact.
import { useEffect, useRef, useState } from "react"
import { Link, useSearchParams } from "react-router-dom"
import { ArrowLeft, CalendarPlus, Phone, Search } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Badge, Button, Chip, EmptyState, Skeleton, errorText, useToast } from "./agencyUi"
import { InteractionsTab } from "./InteractionsTab"
import { MessagesTab } from "./MessagesTab"
import { ConsoleBooking } from "./ConsoleBooking"
import { useAgencyAccess } from "./access"
import { ReadOnly } from "./RulebookTab"
import { SEARCH_DELAY_MS, bookedLogDraft, canSearch, filterFaqs, telHref, workspaceLink } from "./console.logic"
import type { InteractionForm } from "./interactions.logic"
import type { BookAgencyClient, ClientLookup, Rulebook, RulebookOverview } from "../../types/bookingAgency.types"
import "./bookingAgency.css"

type Panel = "script" | "message" | "log"

export function AgentConsolePage() {
  const [params, setParams] = useSearchParams()
  const clientId = params.get("client")
  const [q, setQ] = useState("")
  const [found, setFound] = useState<ClientLookup[] | null>(null)
  const [searching, setSearching] = useState(false)
  const [error, setError] = useState("")
  const [client, setClient] = useState<BookAgencyClient | null>(null)
  const [toast, say] = useToast()
  const input = useRef<HTMLInputElement>(null)

  // Search as the agent types, a moment after they stop. A newer search wins over an older one that answers late.
  useEffect(() => {
    if (!canSearch(q)) { setFound(null); return }
    let current = true
    const t = setTimeout(() => {
      setSearching(true); setError("")
      bookingAgencyApi.lookupClients(q.trim()).then(r => { if (current) setFound(r) })
        .catch(e => { if (current) setError(errorText(e, "Could not search")) })
        .finally(() => { if (current) setSearching(false) })
    }, SEARCH_DELAY_MS)
    return () => { current = false; clearTimeout(t) }
  }, [q])

  // The chosen client lives in the address, so a refresh or a shared link lands on the same client.
  useEffect(() => {
    if (!clientId) { setClient(null); return }
    let current = true
    bookingAgencyApi.getClients(0, 200).then(p => { if (current) setClient(p.content.find(c => c.id === clientId) ?? null) })
      .catch(e => { if (current) setError(errorText(e, "Could not load the client")) })
    return () => { current = false }
  }, [clientId])

  const pick = (c: ClientLookup) => { setParams({ client: c.id }); setQ(""); setFound(null) }
  const another = () => { setParams({}); setClient(null); setTimeout(() => input.current?.focus(), 0) }

  return (
    <div className="ba"><div className="ba-page" style={{ maxWidth: 980 }}>
      <div className="ba-head">
        <div><h1 className="ba-h1">Agent console</h1><p className="ba-sub">Who is calling for? Type the number that rang, or the business name.</p></div>
        <div className="ba-spacer" />
        <Link to="/booking-agency" className="ba-btn ba-btn-ghost" style={{ textDecoration: "none" }}><ArrowLeft size={14} /> All clients</Link>
      </div>
      {error && <Alert>{error}</Alert>}

      <div className="ba-card" style={{ padding: 14, marginBottom: 16 }}>
        <label className="ba-row-flex" style={{ gap: 8 }}>
          <Search size={16} />
          <input ref={input} className="ba-input" autoFocus aria-label="Number or name" placeholder="011 555 0100 or Glow Salon" value={q} onChange={e => setQ(e.target.value)} />
        </label>
        {canSearch(q) && (
          <div style={{ marginTop: 10 }}>
            {searching && !found ? <Skeleton rows={2} height={36} /> : found && found.length === 0 ? (
              <p className="ba-hint">No client matches. Check the number, or search by name.</p>
            ) : (
              <div className="ba-list">
                {(found ?? []).map(c => (
                  <button key={c.id} className="ba-li" style={{ textAlign: "left", width: "100%", cursor: "pointer" }} onClick={() => pick(c)}>
                    <div style={{ flex: 1 }}>
                      <div className="ba-row-flex" style={{ gap: 8 }}><span className="ba-li-title">{c.tradingName}</span>{c.status === "INACTIVE" && <Badge tone="warning">Inactive</Badge>}</div>
                      <div className="ba-li-sub">{[c.businessType, c.answeringNumber, c.contactName].filter(Boolean).join(" · ")}</div>
                    </div>
                    <Badge tone="info">{c.matchedOn}</Badge>
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
      </div>

      {clientId && !client ? <Skeleton rows={3} /> : client ? <ClientPanel key={client.id} client={client} onAnother={another} onNotice={say} /> : (
        !canSearch(q) && <div className="ba-card"><EmptyState icon={<Phone size={32} />} title="No client chosen" text="Search above. The script, the message form and the contact log open here once you pick the client." /></div>
      )}
      {toast}
    </div></div>
  )
}

function ClientPanel({ client, onAnother, onNotice }: { client: BookAgencyClient; onAnother: () => void; onNotice: (m: string) => void }) {
  const { canBook } = useAgencyAccess()
  const [panel, setPanel] = useState<Panel>("script")
  const [booking, setBooking] = useState(false)
  const [logStart, setLogStart] = useState<Partial<InteractionForm> | undefined>()
  const tel = telHref(client.contactPhone)
  const inactive = client.status === "INACTIVE"
  return (
    <div>
      <div className="ba-card" style={{ padding: 14, marginBottom: 14 }}>
        <div className="ba-row-flex" style={{ gap: 10, flexWrap: "wrap" }}>
          <div style={{ flex: 1, minWidth: 220 }}>
            <div className="ba-row-flex" style={{ gap: 8 }}>
              <span className="ba-h2" style={{ margin: 0 }}>{client.tradingName}</span>
              {client.status === "INACTIVE" && <Badge tone="warning">Inactive</Badge>}
            </div>
            <div className="ba-li-sub">
              {[client.businessType, client.answeringNumber ? `Line ${client.answeringNumber}` : null, client.contactName ? `Contact ${client.contactName}` : null].filter(Boolean).join(" · ")}
              {tel && <> · <a href={tel}>{client.contactPhone}</a></>}
            </div>
          </div>
          {canBook && <Button variant="primary" disabled={inactive} onClick={() => setBooking(true)}><CalendarPlus size={15} /> Book now</Button>}
          <Link to={workspaceLink(client.id, "diary")} className="ba-btn" style={{ textDecoration: "none" }}>Open the diary</Link>
          <Button variant="ghost" onClick={onAnother}>Another client</Button>
        </div>
        {client.status === "INACTIVE" && <Alert tone="warning">This client is inactive. Do not take bookings for them; take a message instead.</Alert>}
      </div>

      <div role="tablist" className="ba-row-flex" style={{ gap: 8, marginBottom: 14 }}>
        <Chip pressed={panel === "script"} onClick={() => setPanel("script")}>Script</Chip>
        <Chip pressed={panel === "message"} onClick={() => setPanel("message")}>Take a message</Chip>
        <Chip pressed={panel === "log"} onClick={() => setPanel("log")}>Log the contact</Chip>
      </div>

      {panel === "script" && <Script client={client} />}
      {panel === "message" && <MessagesTab client={client} onNotice={onNotice} />}
      {panel === "log" && <InteractionsTab key={logStart ? "booked" : "plain"} client={client} onNotice={onNotice} startWith={logStart} />}

      {booking && (
        <ConsoleBooking client={client} onClose={() => setBooking(false)}
          onCreated={b => {
            setBooking(false)
            onNotice(`Booked ${b.customerName}, ${b.startDatetime.slice(0, 10)} at ${b.startDatetime.slice(11, 16)}`)
            // The call is not over: go to the contact log with the outcome filled in, so it is one click to record.
            setLogStart(bookedLogDraft(b))
            setPanel("log")
          }} />
      )}
    </div>
  )
}

/** What to say and do for this client: the approved rulebook, with the questions searchable while the caller waits. */
function Script({ client }: { client: BookAgencyClient }) {
  const [data, setData] = useState<RulebookOverview | null>(null)
  const [error, setError] = useState("")
  const [find, setFind] = useState("")
  useEffect(() => { bookingAgencyApi.getRulebook(client.id).then(setData).catch(e => setError(errorText(e, "Could not load the script"))) }, [client.id])
  if (error) return <Alert>{error}</Alert>
  if (!data) return <Skeleton rows={4} />
  const r: Rulebook | null = data.approved
  const shown = r ? { ...r, faqs: filterFaqs(r.faqs, find) } : null
  return (
    <div>
      {!r && <Alert tone="warning">{data.open ? "This client has not approved a rulebook yet. Until they do, take bookings and messages as usual and do not improvise promises." : "There is no rulebook for this client yet."}</Alert>}
      {client.notes && <div className="ba-card" style={{ padding: 12, marginBottom: 12 }}><div className="ba-h3">Notes about this client</div><div style={{ whiteSpace: "pre-wrap" }}>{client.notes}</div></div>}
      {r && r.faqs.length > 3 && (
        <input className="ba-input" aria-label="Find a question" placeholder="Find a question or answer" value={find} onChange={e => setFind(e.target.value)} style={{ marginBottom: 10 }} />
      )}
      <ReadOnly r={shown} />
      {r && find.trim() && shown && shown.faqs.length === 0 && <p className="ba-hint">Nothing in the rulebook mentions that. Take a message rather than guess.</p>}
    </div>
  )
}
