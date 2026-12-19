// Loyalty: find a customer's membership, enrol them, see their points, withdraw them; settings and a points report for those allowed.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import PosCustomerPicker from "./PosCustomerPicker"
import type { CustomerPick } from "./posCustomer"
import {
  REPORT_DAYS, entryText, memberStatusText, parseEarnRate, reportTrouble, signedPoints, withdrawProblem,
  type LoyaltyReport, type LoyaltySettings, type MemberView, type PointsEntry,
} from "./posLoyalty.logic"

function message(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
}
const box = { border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 16 } as const
const label = { display: "block", fontSize: 12, marginBottom: 2 } as const

function Member() {
  const canEnrol = usePermission("POS_SELL"); const canWithdraw = usePermission("POS_LOYALTY_ADMIN")
  const [text, setText] = useState(""); const [picked, setPicked] = useState<CustomerPick | null>(null)
  const [member, setMember] = useState<MemberView | null>(null); const [notMember, setNotMember] = useState(false)
  const [entries, setEntries] = useState<PointsEntry[]>([]); const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null)
  const [reason, setReason] = useState(""); const [arm, setArm] = useState(false)

  async function find(c: CustomerPick) {
    setError(null); setNote(null); setMember(null); setNotMember(false); setEntries([]); setArm(false)
    try {
      const r = await apiClient.get(`/api/v1/pos/loyalty/members/${c.id}`); setMember((r.data?.data ?? r.data) as MemberView)
      try { const p = await apiClient.get(`/api/v1/pos/loyalty/members/${c.id}/points`); setEntries((p.data?.data ?? p.data) as PointsEntry[]) } catch { /* the balance is still shown */ }
    } catch (e) {
      if ((e as { response?: { status?: number } } | null)?.response?.status === 404) setNotMember(true)
      else setError(message(e, "Could not look that customer up."))
    }
  }
  function choose(c: CustomerPick | null) { setPicked(c); if (c) void find(c); else { setMember(null); setNotMember(false); setEntries([]) } }

  async function enrol() {
    if (!picked) return
    setError(null)
    try { const r = await apiClient.post("/api/v1/pos/loyalty/members", { customerId: picked.id }); setMember((r.data?.data ?? r.data) as MemberView); setNotMember(false); setNote("Enrolled.") }
    catch (e) { setError(message(e, "The customer could not be enrolled.")) }
  }
  async function withdraw() {
    if (!picked) return
    const why = withdrawProblem(reason)
    if (why) { setError(why); return }
    setError(null)
    try { const r = await apiClient.post(`/api/v1/pos/loyalty/members/${picked.id}/withdraw`, { reason: reason.trim() }); setMember((r.data?.data ?? r.data) as MemberView); setArm(false); setReason(""); setNote("Withdrawn. Their history is kept.") }
    catch (e) { setError(message(e, "The member could not be withdrawn.")) }
  }

  return (
    <div style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>A customer's membership</h3>
      <PosCustomerPicker text={text} picked={picked} onText={setText} onPick={choose} />
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {note && <p role="status" style={{ fontSize: 12 }}>{note}</p>}
      {notMember && (
        <div style={{ marginTop: 8, fontSize: 13 }}>
          {picked?.name} is not a member.
          {canEnrol && <> Joining needs the customer's consent for loyalty recorded in CRM first. <button type="button" onClick={enrol}>Enrol</button></>}
        </div>
      )}
      {member && (
        <div style={{ marginTop: 8, fontSize: 13 }}>
          <div><strong>{member.customerName ?? picked?.name}</strong> · {memberStatusText(member)}</div>
          <div>Points: <strong>{member.pointsBalance.toLocaleString("en-ZA")}</strong> <span style={{ fontSize: 11, opacity: 0.7 }}>(a point has no set cash value)</span></div>
          {entries.length > 0 && (
            <table style={{ borderCollapse: "collapse", marginTop: 6, fontSize: 12 }}>
              <tbody>{entries.slice(0, 10).map((x, i) => <tr key={i}><td style={{ paddingRight: 12 }}>{new Date(x.at).toLocaleDateString("en-ZA")}</td><td style={{ paddingRight: 12 }}>{entryText(x.type)}</td><td align="right">{signedPoints(x.points)}</td><td style={{ paddingLeft: 12, opacity: 0.8 }}>{x.reason}</td></tr>)}</tbody>
            </table>
          )}
          {canWithdraw && member.status === "ACTIVE" && (arm
            ? <div style={{ marginTop: 8 }}>
                <label style={label} htmlFor="lw-reason">Why</label><input id="lw-reason" value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} />{" "}
                <button type="button" onClick={withdraw}>Withdraw</button> <button type="button" onClick={() => { setArm(false); setError(null) }}>Cancel</button>
              </div>
            : <div style={{ marginTop: 8 }}><button type="button" onClick={() => setArm(true)}>Withdraw this member…</button></div>)}
        </div>
      )}
    </div>
  )
}

function Settings() {
  const [enabled, setEnabled] = useState(false); const [rate, setRate] = useState(""); const [loaded, setLoaded] = useState(false)
  const [error, setError] = useState<string | null>(null); const [saved, setSaved] = useState(false)
  useEffect(() => {
    apiClient.get("/api/v1/pos/loyalty/settings").then((r) => {
      const s = (r.data?.data ?? r.data) as LoyaltySettings; setEnabled(s.enabled); setRate(s.earnRate == null ? "" : String(s.earnRate)); setLoaded(true)
    }).catch((e) => setError(message(e, "Could not load the settings.")))
  }, [])
  async function save(e: React.FormEvent) {
    e.preventDefault(); setSaved(false)
    const r = parseEarnRate(rate)
    if (!r.ok) { setError(r.problem); return }
    setError(null)
    try { await apiClient.put("/api/v1/pos/loyalty/settings", { enabled, earnRate: r.value }); setSaved(true) } catch (err) { setError(message(err, "The settings could not be saved.")) }
  }
  return (
    <form onSubmit={save} style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Loyalty settings</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 8px" }}>
        Nothing earns until the programme is on and you set a rate. There is no built-in rate. A point has no cash value here; that has not been decided. Points are earned
        on the sale total, once per sale, whole points rounded down, only for an enrolled customer whose consent is still on record.
      </p>
      <label style={{ fontSize: 13 }}><input type="checkbox" checked={enabled} onChange={(e) => setEnabled(e.target.checked)} /> Loyalty is on</label>
      <div style={{ marginTop: 8 }}><label style={label} htmlFor="ls-rate">Points earned per rand (blank for none)</label><input id="ls-rate" inputMode="decimal" value={rate} onChange={(e) => setRate(e.target.value)} /></div>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {saved && <p role="status" style={{ fontSize: 12 }}>Saved.</p>}
      <button type="submit" disabled={!loaded}>Save settings</button>
    </form>
  )
}

function Report() {
  const [days, setDays] = useState<number>(30); const [r, setR] = useState<LoyaltyReport | null>(null); const [error, setError] = useState<string | null>(null)
  async function load() {
    setError(null)
    try { const x = await apiClient.get("/api/v1/pos/loyalty/report", { params: { days } }); setR((x.data?.data ?? x.data) as LoyaltyReport) } catch (e) { setError(message(e, "Could not load the report.")); setR(null) }
  }
  const trouble = r ? reportTrouble(r) : null
  const n = (v: number) => v.toLocaleString("en-ZA")
  return (
    <div style={box}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Points report</h3>
      <label style={{ fontSize: 12 }} htmlFor="lr-days">Last </label>
      <select id="lr-days" value={days} onChange={(e) => setDays(Number(e.target.value))}>{REPORT_DAYS.map((d) => <option key={d} value={d}>{d} days</option>)}</select>{" "}
      <button type="button" onClick={load}>Show</button>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {trouble && <p role="alert" style={{ color: "#b91c1c", fontSize: 13, fontWeight: 600 }}>{trouble}</p>}
      {r && (
        <div style={{ fontSize: 13, marginTop: 8 }}>
          <div>{n(r.activeMembers)} active members · {n(r.withdrawnMembers)} withdrawn · <strong>{n(r.pointsOutstanding)}</strong> points held by active members</div>
          <div>In the last {r.days} days: earned {n(r.pointsEarned)} · taken back {n(r.pointsReversed)}{r.reversedPercent != null && <> ({r.reversedPercent}%)</>} · spent {n(r.pointsRedeemed)} · expired {n(r.pointsExpired)} · adjusted {n(r.pointsAdjusted)}</div>
          <p style={{ fontSize: 11, opacity: 0.7 }}>Points only. Spending and expiry are not built yet, so they stay at zero.</p>
        </div>
      )}
    </div>
  )
}

export default function PosLoyalty() {
  const canMember = usePermission("POS_SELL") || usePermission("POS_READ")
  const canAdmin = usePermission("POS_LOYALTY_ADMIN")
  const canReport = usePermission("POS_LOYALTY_ADMIN") || usePermission("POS_MANAGE") || usePermission("POS_ADMIN")
  return (
    <div style={{ maxWidth: 760 }}>
      <h2 style={{ margin: "0 0 4px", fontSize: 18 }}>Loyalty</h2>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Points are earned on sales and taken back on refunds. They cannot be spent yet. Turn the programme on only once you have decided how it will work for your customers.
      </p>
      {canMember && <Member />}
      {canAdmin && <Settings />}
      {canReport && <Report />}
      {!canMember && !canAdmin && !canReport && <p style={{ fontSize: 13 }}>You do not have access to loyalty.</p>}
    </div>
  )
}
