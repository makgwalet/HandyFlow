import { useCallback, useEffect, useState } from "react"
import { KeyRound } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, EmptyState, Skeleton, StatusBadge, errorText, fmtDT } from "./agencyUi"
import type { BookAgencyClient, PortalAccessGrant } from "../../types/bookingAgency.types"

/** Lets the business owner sign in to the client portal to see their own bookings and invoices. */
export function PortalTab({ client, onNotice }: { client: BookAgencyClient; onNotice: (m: string) => void }) {
  const [grants, setGrants] = useState<PortalAccessGrant[]>([])
  const [loading, setLoading] = useState(true)
  const [email, setEmail] = useState(client.contactEmail ?? "")
  const [inviting, setInviting] = useState(false)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [error, setError] = useState("")

  const load = useCallback(() => {
    bookingAgencyApi.getPortalAccessGrants(client.id).then(setGrants).catch(e => setError(errorText(e, "Could not load the invites"))).finally(() => setLoading(false))
  }, [client.id])
  useEffect(() => { setLoading(true); load() }, [load])

  const valid = /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())

  const invite = async () => {
    if (!valid) { setError("Enter a valid email address."); return }
    setInviting(true); setError("")
    try { await bookingAgencyApi.invitePortalUser(client.id, email.trim()); onNotice(`Invite sent to ${email.trim()}`); setEmail(""); load() }
    catch (e) { setError(errorText(e, "Could not send the invite")) } finally { setInviting(false) }
  }

  const revoke = async (g: PortalAccessGrant) => {
    if (!window.confirm(`Remove portal access for ${g.inviteEmail}?`)) return
    setBusyId(g.id); setError("")
    try { await bookingAgencyApi.revokePortalAccess(client.id, g.id); onNotice("Access removed"); load() }
    catch (e) { setError(errorText(e, "Could not remove access")) } finally { setBusyId(null) }
  }

  return (
    <div style={{ maxWidth: 760 }}>
      <div className="ba-h2">Portal access</div>
      <p className="ba-sub" style={{ marginBottom: 14 }}>Invite someone at {client.tradingName} to sign in and see their own bookings and invoices.</p>
      {error && <Alert>{error}</Alert>}
      <form className="ba-row-flex" style={{ marginBottom: 18 }} onSubmit={e => { e.preventDefault(); void invite() }}>
        <input className="ba-input" type="email" style={{ flex: "1 1 260px", width: "auto" }} placeholder="owner@business.co.za" aria-label="Email to invite" value={email} onChange={e => setEmail(e.target.value)} />
        <Button type="submit" variant="primary" busy={inviting} disabled={!valid}>Send invite</Button>
      </form>
      {loading ? <Skeleton rows={2} /> : grants.length === 0 ? (
        <div className="ba-card"><EmptyState icon={<KeyRound size={32} />} title="No one has been invited" text="Once you invite someone, they get an email to set up their sign-in." /></div>
      ) : (
        <div className="ba-list">
          {grants.map(g => (
            <div key={g.id} className="ba-li" style={{ gridTemplateColumns: "minmax(0, 1fr) auto auto" }}>
              <div><div className="ba-li-title">{g.inviteEmail}</div><div className="ba-li-sub">Invited {fmtDT(g.invitedAt)}{g.acceptedAt ? `, joined ${fmtDT(g.acceptedAt)}` : ""}</div></div>
              <StatusBadge status={g.status} />
              {g.status !== "REVOKED" ? <Button size="sm" variant="danger" busy={busyId === g.id} onClick={() => revoke(g)}>Remove access</Button> : <span />}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
